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
import java.util.Iterator;
import java.util.List;
import java.util.Map;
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
 * per-server exponential backoff.
 */
public final class McpHealthMonitor {

    private static final String TAG = "McpHealthMonitor";
    private static final String SERVICE_BASE = "/exa.language_server_pb.LanguageServerService/";
    private static final int CONNECT_TIMEOUT_MS = 3000;
    private static final int READ_TIMEOUT_MS = 10000;
    private static final long MIN_TRIGGER_GAP_MS = 4000L;
    private static final long RECOVERY_LEASE_MS = 15000L;
    private static final long[] BACKOFF_MS = {15000L, 30000L, 60000L, 120000L};

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "AgyMcpRecovery");
        t.setDaemon(true);
        return t;
    });

    private static final AtomicBoolean IN_FLIGHT = new AtomicBoolean(false);
    private static final ConcurrentHashMap<String, BackoffState> BACKOFF = new ConcurrentHashMap<>();
    private static volatile long lastTriggerMs = 0L;
    private static volatile int lastReadyGeneration = -1;

    private static final class BackoffState {
        final int attempts;
        final long nextRetryAtMs;

        BackoffState(int attempts, long nextRetryAtMs) {
            this.attempts = attempts;
            this.nextRetryAtMs = nextRetryAtMs;
        }
    }

    private McpHealthMonitor() {
    }

    /**
     * Schedules an asynchronous check of MCP server states and refreshes any
     * non-interactive servers in ERROR state. Safe to invoke from any thread.
     */
    public static void triggerRecovery(Context context, boolean resetBackoff) {
        if (context == null) {
            return;
        }
        final Context appContext = context.getApplicationContext();
        final long now = SystemClock.elapsedRealtime();
        if (!resetBackoff && (now - lastTriggerMs) < MIN_TRIGGER_GAP_MS) {
            return;
        }
        if (CoreRuntimeState.serverUrl == null || CoreRuntimeState.csrfToken == null) {
            return;
        }
        if (resetBackoff) {
            BACKOFF.clear();
        }
        lastTriggerMs = now;
        if (!IN_FLIGHT.compareAndSet(false, true)) {
            return;
        }
        EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    runRecovery(appContext);
                } catch (Throwable t) {
                    Log.w(TAG, "MCP recovery failed: " + t.getMessage());
                } finally {
                    IN_FLIGHT.set(false);
                }
            }
        });
    }

    private static void runRecovery(Context appContext) throws Exception {
        String csrf = CoreRuntimeState.csrfToken;
        int port = CoreRuntimeState.httpsPort;
        int generation = CoreRuntimeState.readyGeneration;
        if (csrf == null || csrf.isEmpty() || port <= 0) {
            return;
        }
        if (generation != lastReadyGeneration) {
            BACKOFF.clear();
            lastReadyGeneration = generation;
        }

        byte[] expectedDigest = CoreReadyProbe.expectedCertDigest(appContext);
        if (expectedDigest == null || expectedDigest.length == 0) {
            Log.w(TAG, "missing expected core certificate digest; skipping native MCP recovery");
            return;
        }
        SSLSocketFactory sslFactory = createPinnedSslFactory(expectedDigest);

        WakeLockHolder.getShared().renewLease(appContext, RECOVERY_LEASE_MS);
        String baseUrl = "https://127.0.0.1:" + port + SERVICE_BASE;
        JSONObject statesResp = postRpc(sslFactory, baseUrl + "GetMcpServerStates", csrf, new JSONObject());
        if (statesResp == null) {
            return;
        }
        JSONArray states = statesResp.optJSONArray("states");
        if (states == null || states.length() == 0) {
            return;
        }

        long now = SystemClock.elapsedRealtime();
        List<String> toRefresh = new ArrayList<>();
        for (int i = 0; i < states.length(); i++) {
            JSONObject st = states.optJSONObject(i);
            if (st == null) {
                continue;
            }
            String serverName = extractServerName(st);
            if (serverName.isEmpty()) {
                continue;
            }
            Object rawStatus = st.opt("status");
            if (isReadyOrPending(rawStatus)) {
                BACKOFF.remove(serverName);
                continue;
            }
            if (!isErrorStatus(rawStatus) || needsInteractiveAuth(st)) {
                continue;
            }
            if (shouldAttempt(serverName, now)) {
                toRefresh.add(serverName);
            }
        }

        if (toRefresh.isEmpty()) {
            return;
        }

        int refreshed = 0;
        for (String serverName : toRefresh) {
            recordAttempt(serverName, SystemClock.elapsedRealtime());
            try {
                JSONObject req = new JSONObject();
                req.put("shallow", false);
                req.put("serverName", serverName);
                postRpc(sslFactory, baseUrl + "RefreshMcpServers", csrf, req);
                refreshed++;
            } catch (Exception e) {
                Log.w(TAG, "RefreshMcpServers failed for " + serverName + ": " + e.getMessage());
            }
        }
        if (refreshed > 0) {
            Log.i(TAG, "Refreshed " + refreshed + " errored MCP server(s)");
        }
        pruneExpiredBackoff(now);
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

    private static boolean isReadyOrPending(Object raw) {
        if (raw instanceof Number) {
            int val = ((Number) raw).intValue();
            return val == 1 || val == 2;
        }
        String s = raw == null ? "" : String.valueOf(raw);
        return "1".equals(s)
                || "2".equals(s)
                || "MCP_SERVER_STATUS_PENDING".equals(s)
                || "PENDING".equals(s)
                || "MCP_SERVER_STATUS_READY".equals(s)
                || "READY".equals(s);
    }

    private static boolean needsInteractiveAuth(JSONObject state) {
        if (state.optBoolean("needsPluginSignIn", false)) {
            return true;
        }
        String authUrl = state.optString("authUrl", "");
        return !authUrl.isEmpty() && !state.optBoolean("hasAuthToken", false);
    }

    private static boolean shouldAttempt(String serverName, long now) {
        BackoffState prev = BACKOFF.get(serverName);
        return prev == null || now >= prev.nextRetryAtMs;
    }

    private static void recordAttempt(String serverName, long now) {
        BackoffState prev = BACKOFF.get(serverName);
        int attempts = (prev == null) ? 1 : prev.attempts + 1;
        int idx = Math.min(attempts - 1, BACKOFF_MS.length - 1);
        BACKOFF.put(serverName, new BackoffState(attempts, now + BACKOFF_MS[idx]));
    }

    private static void pruneExpiredBackoff(long now) {
        Iterator<Map.Entry<String, BackoffState>> it = BACKOFF.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, BackoffState> entry = it.next();
            if (now - entry.getValue().nextRetryAtMs > 600000L) {
                it.remove();
            }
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
