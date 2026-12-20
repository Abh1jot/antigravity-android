package com.agy.core;

import android.content.Context;
import android.os.SystemClock;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSession;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

/**
 * Native background recovery helper for MCP servers after Android Doze or
 * network drops. Queries {@code GetMcpServerStates} over pinned loopback HTTPS
 * and calls {@code RefreshMcpServers} on non-interactive errored servers with
 * shared per-server backoff and in-flight claim coordination with the WebView.
 */
public final class McpHealthMonitor {

    private static final String TAG = "McpHealthMonitor";
    private static final String SERVICE_BASE = "/exa.language_server_pb.LanguageServerService/";
    private static final int CONNECT_TIMEOUT_MS = 3000;
    private static final int READ_TIMEOUT_MS = 10000;
    private static final long MIN_TRIGGER_GAP_MS = 4000L;
    private static final long RECOVERY_LEASE_MS = 20000L;
    private static final long CLAIM_TTL_MS = 20000L;
    private static final long MAX_BACKOFF_AGE_MS = 600000L;
    private static final int MAX_BACKOFF_ENTRIES = 128;
    private static final long[] BACKOFF_MS = {15000L, 30000L, 60000L, 120000L};

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "AgyMcpRecovery");
        t.setDaemon(true);
        return t;
    });

    private static final AtomicBoolean IN_FLIGHT = new AtomicBoolean(false);
    private static final AtomicBoolean PENDING_RUN = new AtomicBoolean(false);
    private static final AtomicBoolean PENDING_RESET = new AtomicBoolean(false);
    private static final Object STATE_LOCK = new Object();
    private static final ConcurrentHashMap<String, BackoffState> BACKOFF = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, Long> IN_FLIGHT_CLAIMS = new ConcurrentHashMap<>();
    private static volatile long lastTriggerMs = 0L;
    private static volatile int lastReadyGeneration = -1;

    private static final class BackoffState {
        final int attempts;
        final long nextRetryAtMs;
        final long updatedAtMs;

        BackoffState(int attempts, long nextRetryAtMs, long updatedAtMs) {
            this.attempts = attempts;
            this.nextRetryAtMs = nextRetryAtMs;
            this.updatedAtMs = updatedAtMs;
        }
    }

    private McpHealthMonitor() {
    }

    /**
     * Schedules an asynchronous check of MCP server states and refreshes any
     * non-interactive servers in ERROR state. Triggers arriving during an active
     * run are queued and executed immediately after the active run finishes.
     */
    public static void triggerRecovery(Context context, boolean resetBackoff) {
        if (context == null) {
            return;
        }
        final Context appContext = context.getApplicationContext();
        final long now = SystemClock.elapsedRealtime();
        if (!resetBackoff && (now - lastTriggerMs) < MIN_TRIGGER_GAP_MS && !IN_FLIGHT.get()) {
            return;
        }
        if (CoreRuntimeState.serverUrl == null || CoreRuntimeState.csrfToken == null) {
            return;
        }
        lastTriggerMs = now;
        if (resetBackoff) {
            PENDING_RESET.set(true);
        }
        PENDING_RUN.set(true);
        if (!IN_FLIGHT.compareAndSet(false, true)) {
            return;
        }
        EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                drainQueue(appContext);
            }
        });
    }

    private static void drainQueue(Context appContext) {
        try {
            while (PENDING_RUN.getAndSet(false)) {
                boolean doReset = PENDING_RESET.getAndSet(false);
                if (doReset) {
                    resetAllBackoff();
                }
                try {
                    runRecovery(appContext);
                } catch (Throwable t) {
                    Log.w(TAG, "MCP recovery failed: " + t.getMessage());
                }
            }
        } finally {
            IN_FLIGHT.set(false);
            // Guard against a trigger that set PENDING_RUN just before IN_FLIGHT cleared.
            if (PENDING_RUN.get() && IN_FLIGHT.compareAndSet(false, true)) {
                EXECUTOR.execute(new Runnable() {
                    @Override
                    public void run() {
                        drainQueue(appContext);
                    }
                });
            }
        }
    }

    /**
     * Atomically claims an exclusive refresh slot for {@code serverName} shared
     * across both the native monitor and WebView monitor. Returns false if the
     * server is already being refreshed or is inside its exponential backoff window.
     */
    public static boolean tryClaimRefresh(String serverName) {
        if (serverName == null || serverName.isEmpty()) {
            return false;
        }
        long now = SystemClock.elapsedRealtime();
        synchronized (STATE_LOCK) {
            Long claimUntil = IN_FLIGHT_CLAIMS.get(serverName);
            if (claimUntil != null && now < claimUntil.longValue()) {
                return false;
            }
            BackoffState prev = BACKOFF.get(serverName);
            if (prev != null && now < prev.nextRetryAtMs) {
                return false;
            }
            int attempts = (prev == null) ? 1 : prev.attempts + 1;
            int idx = Math.min(attempts - 1, BACKOFF_MS.length - 1);
            BACKOFF.put(serverName, new BackoffState(attempts, now + BACKOFF_MS[idx], now));
            IN_FLIGHT_CLAIMS.put(serverName, Long.valueOf(now + CLAIM_TTL_MS));
            enforceMaxEntries();
            return true;
        }
    }

    /** Releases the in-flight refresh claim while keeping the recorded backoff deadline. */
    public static void releaseRefresh(String serverName) {
        if (serverName == null || serverName.isEmpty()) {
            return;
        }
        synchronized (STATE_LOCK) {
            IN_FLIGHT_CLAIMS.remove(serverName);
        }
    }

    /** Clears backoff for a server once it reaches READY. */
    public static void markServerReady(String serverName) {
        if (serverName == null || serverName.isEmpty()) {
            return;
        }
        synchronized (STATE_LOCK) {
            BACKOFF.remove(serverName);
            IN_FLIGHT_CLAIMS.remove(serverName);
        }
    }

    /** Clears recorded backoff deadlines (e.g. on real network recovery) while keeping active claims. */
    public static void resetAllBackoff() {
        synchronized (STATE_LOCK) {
            BACKOFF.clear();
        }
    }

    private static void runRecovery(Context appContext) throws Exception {
        String csrf = CoreRuntimeState.csrfToken;
        int port = CoreRuntimeState.httpsPort;
        int generation = CoreRuntimeState.readyGeneration;
        if (csrf == null || csrf.isEmpty() || port <= 0) {
            return;
        }
        if (generation != lastReadyGeneration) {
            synchronized (STATE_LOCK) {
                BACKOFF.clear();
                IN_FLIGHT_CLAIMS.clear();
            }
            lastReadyGeneration = generation;
        }

        byte[] expectedDigest = CoreReadyProbe.expectedCertDigest(appContext);
        if (expectedDigest == null || expectedDigest.length == 0) {
            Log.w(TAG, "missing expected core certificate digest; skipping native MCP recovery");
            return;
        }
        SSLSocketFactory sslFactory = createPinnedSslFactory(expectedDigest);

        String baseUrl = "https://127.0.0.1:" + port + SERVICE_BASE;
        WakeLockHolder.getShared().renewLease(appContext, RECOVERY_LEASE_MS);
        JSONObject statesResp = postRpc(sslFactory, baseUrl + "GetMcpServerStates", csrf, new JSONObject());
        if (statesResp == null) {
            return;
        }
        JSONArray states = statesResp.optJSONArray("states");
        long now = SystemClock.elapsedRealtime();
        Set<String> seenServers = new HashSet<>();
        List<String> toRefresh = new ArrayList<>();

        if (states != null) {
            for (int i = 0; i < states.length(); i++) {
                JSONObject st = states.optJSONObject(i);
                if (st == null) {
                    continue;
                }
                String serverName = extractServerName(st);
                if (serverName.isEmpty()) {
                    continue;
                }
                seenServers.add(serverName);
                Object rawStatus = st.opt("status");
                if (isReadyStatus(rawStatus)) {
                    markServerReady(serverName);
                    continue;
                }
                if (isPendingStatus(rawStatus)) {
                    // Keep existing backoff while pending so PENDING -> ERROR preserves cooldown.
                    continue;
                }
                if (!isErrorStatus(rawStatus) || needsInteractiveAuth(st)) {
                    continue;
                }
                if (shouldAttempt(serverName, now)) {
                    toRefresh.add(serverName);
                }
            }
        }

        pruneBackoff(seenServers, now);

        if (toRefresh.isEmpty()) {
            return;
        }

        int refreshed = 0;
        for (String serverName : toRefresh) {
            if (!tryClaimRefresh(serverName)) {
                continue;
            }
            WakeLockHolder.getShared().renewLease(appContext, RECOVERY_LEASE_MS);
            try {
                JSONObject req = new JSONObject();
                req.put("shallow", false);
                req.put("serverName", serverName);
                postRpc(sslFactory, baseUrl + "RefreshMcpServers", csrf, req);
                refreshed++;
            } catch (Exception e) {
                Log.w(TAG, "RefreshMcpServers failed for " + serverName + ": " + e.getMessage());
            } finally {
                releaseRefresh(serverName);
            }
        }
        if (refreshed > 0) {
            Log.i(TAG, "Refreshed " + refreshed + " errored MCP server(s)");
        }
    }

    private static String extractServerName(JSONObject state) {
        JSONObject spec = state.optJSONObject("spec");
        if (spec != null) {
            String name = spec.optString("serverName", "");
            if (!name.isEmpty()) {
                return name;
            }
        }
        String direct = state.optString("serverName", "");
        if (!direct.isEmpty()) {
            return direct;
        }
        return state.optString("name", "");
    }

    private static boolean isErrorStatus(Object raw) {
        if (raw instanceof Number) {
            return ((Number) raw).intValue() == 3;
        }
        String s = raw == null ? "" : String.valueOf(raw);
        return "3".equals(s) || "MCP_SERVER_STATUS_ERROR".equals(s) || "ERROR".equals(s);
    }

    private static boolean isReadyStatus(Object raw) {
        if (raw instanceof Number) {
            return ((Number) raw).intValue() == 2;
        }
        String s = raw == null ? "" : String.valueOf(raw);
        return "2".equals(s) || "MCP_SERVER_STATUS_READY".equals(s) || "READY".equals(s);
    }

    private static boolean isPendingStatus(Object raw) {
        if (raw instanceof Number) {
            return ((Number) raw).intValue() == 1;
        }
        String s = raw == null ? "" : String.valueOf(raw);
        return "1".equals(s) || "MCP_SERVER_STATUS_PENDING".equals(s) || "PENDING".equals(s);
    }

    private static boolean needsInteractiveAuth(JSONObject state) {
        if (state.optBoolean("needsPluginSignIn", false)) {
            return true;
        }
        String authUrl = state.optString("authUrl", "");
        return !authUrl.isEmpty() && !state.optBoolean("hasAuthToken", false);
    }

    private static boolean shouldAttempt(String serverName, long now) {
        synchronized (STATE_LOCK) {
            Long claimUntil = IN_FLIGHT_CLAIMS.get(serverName);
            if (claimUntil != null && now < claimUntil.longValue()) {
                return false;
            }
            BackoffState prev = BACKOFF.get(serverName);
            return prev == null || now >= prev.nextRetryAtMs;
        }
    }

    private static void pruneBackoff(Set<String> seenServers, long now) {
        synchronized (STATE_LOCK) {
            Iterator<Map.Entry<String, BackoffState>> it = BACKOFF.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<String, BackoffState> entry = it.next();
                boolean removed = seenServers != null && !seenServers.contains(entry.getKey());
                boolean expired = (now - entry.getValue().updatedAtMs) > MAX_BACKOFF_AGE_MS;
                if (removed || expired) {
                    it.remove();
                }
            }
            Iterator<Map.Entry<String, Long>> claimIt = IN_FLIGHT_CLAIMS.entrySet().iterator();
            while (claimIt.hasNext()) {
                Map.Entry<String, Long> entry = claimIt.next();
                if (now >= entry.getValue().longValue()) {
                    claimIt.remove();
                }
            }
            enforceMaxEntries();
        }
    }

    private static void enforceMaxEntries() {
        while (BACKOFF.size() > MAX_BACKOFF_ENTRIES) {
            String oldestKey = null;
            long oldestTs = Long.MAX_VALUE;
            for (Map.Entry<String, BackoffState> entry : BACKOFF.entrySet()) {
                if (entry.getValue().updatedAtMs < oldestTs) {
                    oldestTs = entry.getValue().updatedAtMs;
                    oldestKey = entry.getKey();
                }
            }
            if (oldestKey == null) {
                break;
            }
            BACKOFF.remove(oldestKey);
        }
    }

    private static JSONObject postRpc(
            SSLSocketFactory sslFactory, String urlStr, String csrf, JSONObject body) throws Exception {
        HttpsURLConnection conn = null;
        try {
            URL url = new URL(urlStr);
            conn = (HttpsURLConnection) url.openConnection();
            conn.setSSLSocketFactory(sslFactory);
            conn.setHostnameVerifier(new HostnameVerifier() {
                @Override
                public boolean verify(String hostname, SSLSession session) {
                    return "127.0.0.1".equals(hostname) || "localhost".equals(hostname);
                }
            });
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setRequestProperty("Connect-Protocol-Version", "1");
            conn.setRequestProperty("x-codeium-csrf-token", csrf);

            byte[] payload = body.toString().getBytes(StandardCharsets.UTF_8);
            conn.setFixedLengthStreamingMode(payload.length);
            try (OutputStream out = conn.getOutputStream()) {
                out.write(payload);
            }

            int status = conn.getResponseCode();
            if (status < 200 || status >= 300) {
                throw new IOException("HTTP " + status);
            }
            String respText = readAllUtf8(conn.getInputStream());
            if (respText.isEmpty()) {
                return new JSONObject();
            }
            return new JSONObject(respText);
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private static String readAllUtf8(InputStream in) throws IOException {
        if (in == null) {
            return "";
        }
        try (InputStream stream = in; ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = stream.read(buf)) != -1) {
                bos.write(buf, 0, n);
            }
            return new String(bos.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static SSLSocketFactory createPinnedSslFactory(final byte[] expectedDigest) throws Exception {
        TrustManager[] trustManagers = new TrustManager[]{
            new X509TrustManager() {
                @Override
                public void checkClientTrusted(X509Certificate[] chain, String authType) {
                }

                @Override
                public void checkServerTrusted(X509Certificate[] chain, String authType)
                        throws CertificateException {
                    if (chain == null || chain.length == 0 || chain[0] == null) {
                        throw new CertificateException("empty server certificate chain");
                    }
                    try {
                        byte[] actual = MessageDigest.getInstance("SHA-256")
                                .digest(chain[0].getEncoded());
                        if (!MessageDigest.isEqual(expectedDigest, actual)) {
                            throw new CertificateException("core certificate digest mismatch");
                        }
                    } catch (CertificateException ce) {
                        throw ce;
                    } catch (Exception e) {
                        throw new CertificateException("certificate verification failed", e);
                    }
                }

                @Override
                public X509Certificate[] getAcceptedIssuers() {
                    return new X509Certificate[0];
                }
            }
        };
        SSLContext sslContext = SSLContext.getInstance("TLS");
        sslContext.init(null, trustManagers, null);
        return sslContext.getSocketFactory();
    }
}
