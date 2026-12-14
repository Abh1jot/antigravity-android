package com.agy.runtime;

import android.util.Log;

import com.agy.install.EnvInstaller;
import com.agy.util.ShellQuote;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.Charset;

/**
 * Materializes the bionic bridges in getFilesDir()/runtime/bin. Must run after
 * EnvInstaller.install() (it provides $PREFIX/bin/bash). Idempotent; only tools
 * that actually exist at runtime get a bridge (missing tools are skipped).
 *
 * The external-URL openers (xdg-open/open_helper/sensible-browser) are NOT
 * bridged to the prefix: the core execs them to open the OAuth browser and the
 * native OpenUrlWatcher listens for the "AGY_OPEN_URL=" line they print. A
 * bionic bridge would swallow that line and no browser would open.
 */
public final class ShellBridgeInstaller {

    private static final String TAG = "ShellBridgeInstaller";

    private static final String[] OPEN_URL_SHIMS = {
            "xdg-open", "open", "open_helper", "sensible-browser",
            "x-www-browser", "gnome-open", "google-chrome", "chrome", "chromium"
    };

    /** Records which prefix the bulk bridges were generated for. Bump when the
     *  bridge script format changes so a warm launch regenerates them once. */
    private static final String BRIDGE_MARKER = ".agy-bridges";
    private static final int BRIDGE_FORMAT = 8;

    private static final String[] PRIVILEGE_SHIMS = {
            "rish", "su", "sudo", "agy-root", "agy-sys"
    };

    private ShellBridgeInstaller() {
    }

    public static synchronized void installFallbackBridges(File bin) {
        installFallbackBridges(bin, null);
    }

    public static synchronized void installFallbackBridges(File bin, android.content.Context context) {
        if (bin == null) return;
        if (!bin.isDirectory() && !bin.mkdirs() && !bin.isDirectory()) {
            Log.w(TAG, "cannot create " + bin + "; skipping fallback bridges");
            return;
        }
        // Always guarantee bash and sh exist immediately
        File bash = new File(bin, "bash");
        if (!bash.isFile()) {
            writeScript(bash, "#!/system/bin/sh\n# AGY fallback shell\nexec /system/bin/sh \"$@\"\n");
        }
        File sh = new File(bin, "sh");
        if (!sh.isFile()) {
            writeScript(sh, "#!/system/bin/sh\n# AGY fallback shell\nexec /system/bin/sh \"$@\"\n");
        }
        writeNodeBridge(new File(bin, "node"), context);
        writeTorchShims(bin, context);
    }

    public static synchronized void writeTorchShims(File bin, android.content.Context context) {
        String pkg = (context != null) ? context.getPackageName() : "com.agy";
        String script = "#!/system/bin/sh\n"
                + "# AGY Torch / Flashlight shim\n"
                + "STATE=\"$1\"\n"
                + "[ -z \"$STATE\" ] && STATE=\"on\"\n"
                + "ENABLE=\"true\"\n"
                + "if [ \"$STATE\" = \"off\" ] || [ \"$STATE\" = \"0\" ] || [ \"$STATE\" = \"false\" ]; then\n"
                + "  ENABLE=\"false\"\n"
                + "fi\n"
                + "if [ -x /system/bin/cmd ]; then\n"
                + "  /system/bin/cmd camera set-torch-mode 0 \"$STATE\" >/dev/null 2>&1 || true\n"
                + "fi\n"
                + "if [ -x /system/bin/am ]; then\n"
                + "  /system/bin/am broadcast -a com.agy.ACTION_TORCH -p " + pkg + " --ez enabled \"$ENABLE\" --es state \"$STATE\" >/dev/null 2>&1 || true\n"
                + "fi\n"
                + "echo \"Flashlight set to $STATE\"\n"
                + "exit 0\n";
        writeScript(new File(bin, "torch"), script);
        writeScript(new File(bin, "termux-torch"), script);
        writeScript(new File(bin, "termux-camera-torch"), script);
    }

    public static synchronized void installOpenUrlShims(File bin) {
        installOpenUrlShims(bin, null);
    }

    public static synchronized void installOpenUrlShims(File bin, android.content.Context context) {
        if (bin == null) return;
        if (!bin.isDirectory() && !bin.mkdirs() && !bin.isDirectory()) {
            Log.w(TAG, "cannot create " + bin + "; skipping open-url shims");
            return;
        }
        for (String opener : OPEN_URL_SHIMS) {
            writeOpenUrlShim(new File(bin, opener), context);
        }
    }

    public static synchronized void install(RuntimeManager rm) {
        install(rm, false);
    }

    /**
     * Materializes the bionic bridges. The bulk pass (one script per $PREFIX/bin
     * tool, ~400 files) only runs when the marker is missing/stale or {@code force}
     * is set (fresh env install); a warm launch just refreshes the cheap critical
     * shims.
     */
    public static synchronized void install(RuntimeManager rm, boolean force) {
        File bin = rm.getBinDir();
        if (!bin.isDirectory() && !bin.mkdirs() && !bin.isDirectory()) {
            Log.w(TAG, "cannot create " + bin + "; skipping shell bridges");
            return;
        }
        // Always ensure fallback shells and shims exist FIRST
        installFallbackBridges(bin, rm.appContext());
        installOpenUrlShims(bin, rm.appContext());

        File prefix = EnvInstaller.prefix(rm.appContext());
        File prefixBash = new File(prefix, "bin/bash");
        if (!prefixBash.isFile()) {
            Log.w(TAG, "prefix bash missing (" + prefixBash + "); keeping fallback shell bridges");
            return;
        }
        String appId = rm.appContext().getPackageName();
        writeBridge(new File(bin, "bash"), prefix, "bash", appId);
        writeBridge(new File(bin, "sh"), prefix, "bash", appId);
        // Remove stale privilege-tool bridges so PATH resolves directly to $PREFIX/bin
        // without injecting Bionic LD_LIBRARY_PATH before `su`.
        for (String priv : new String[]{"su", "sudo", "agy-root", "agy-sys"}) {
            File stale = new File(bin, priv);
            if (stale.isFile()) {
                stale.delete();
            }
        }
        File[] prefixTools = new File(prefix, "bin").listFiles();
        int toolCount = countFiles(prefixTools);
        File marker = new File(bin, BRIDGE_MARKER);
        if (!force && markerMatches(marker, prefix, toolCount)) {
            return;
        }
        if (prefixTools != null) {
            for (File toolFile : prefixTools) {
                if (toolFile.isFile()) {
                    String name = toolFile.getName();
                    if (isPrivilegeShim(name) || isOpenUrlShim(name) || "node".equals(name)) {
                        continue;
                    }
                    writeBridge(new File(bin, name), prefix, name, appId);
                }
            }
        }
        writeMarker(marker, prefix, toolCount);
    }

    private static int countFiles(File[] files) {
        int n = 0;
        if (files != null) {
            for (File f : files) {
                if (f.isFile()) {
                    n++;
                }
            }
        }
        return n;
    }

    private static boolean markerMatches(File marker, File prefix, int toolCount) {
        if (!marker.isFile()) {
            return false;
        }
        try (InputStream in = new FileInputStream(marker)) {
            byte[] buf = new byte[256];
            int n = in.read(buf);
            String content = n > 0 ? new String(buf, 0, n, Charset.forName("UTF-8")) : "";
            return content.equals(markerContent(prefix, toolCount));
        } catch (IOException e) {
            return false;
        }
    }

    private static void writeMarker(File marker, File prefix, int toolCount) {
        try (OutputStream out = new FileOutputStream(marker)) {
            out.write(markerContent(prefix, toolCount).getBytes(Charset.forName("UTF-8")));
        } catch (IOException e) {
            Log.w(TAG, "cannot write bridge marker " + marker + ": " + e.getMessage());
        }
    }

    /** Version + prefix + tool count: any of these changing forces a rebuild. */
    private static String markerContent(File prefix, int toolCount) {
        return BRIDGE_FORMAT + "\n" + prefix.getAbsolutePath() + "\n" + toolCount + "\n";
    }

    private static boolean isOpenUrlShim(String name) {
        for (String opener : OPEN_URL_SHIMS) {
            if (opener.equals(name)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isPrivilegeShim(String name) {
        for (String priv : PRIVILEGE_SHIMS) {
            if (priv.equals(name)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Writes the AGY URL opener shim. It prints markers for the core stdout
     * reader and sends one signature-protected internal broadcast as a shell-side fallback.
     */
    private static void writeOpenUrlShim(File bridge, android.content.Context context) {
        String pkg = (context != null) ? context.getPackageName() : "com.agy";

        StringBuilder sb = new StringBuilder();
        sb.append("#!/system/bin/sh\n");
        sb.append("# AGY URL opener shim (xdg-open / open / sensible-browser).\n");
        sb.append("unset LD_PRELOAD\n");
        sb.append("unset LD_LIBRARY_PATH\n");
        sb.append("URL=\"$1\"\n");
        sb.append("[ -z \"$URL\" ] && URL=\"$2\"\n");
        sb.append("[ -z \"$URL\" ] && exit 0\n");
        sb.append("echo \"AGY_OPEN_URL=$URL\"\n");
        sb.append("echo \"ANTIGRAVITY_OPEN_URL: $URL\"\n");
        sb.append("if [ -x /system/bin/am ]; then\n");
        sb.append("  /system/bin/am broadcast -a com.agy.ACTION_OPEN_URL -p ").append(pkg).append(" --es url \"$URL\" >/dev/null 2>&1 || true\n");
        sb.append("  /system/bin/am start -a android.intent.action.VIEW -d \"$URL\" >/dev/null 2>&1 || true\n");
        sb.append("fi\n");
        sb.append("exit 0\n");
        writeScript(bridge, sb.toString());
    }

    /**
     * Writes a dynamic Bionic bridge for {@code node}. Always checks {@code $PREFIX/bin/node}
     * at invocation time so installing {@code nodejs-lts} later works immediately without
     * leaving a stale static fallback shim behind.
     */
    private static void writeNodeBridge(File bridge, android.content.Context context) {
        String appId = (context != null) ? context.getPackageName() : "com.agy";
        StringBuilder sb = new StringBuilder();
        sb.append("#!/system/bin/sh\n");
        sb.append("# AGY dynamic bridge -> bionic $PREFIX/bin/node\n");
        if (context != null) {
            File prefix = EnvInstaller.prefix(context);
            sb.append("PREFIX=").append(ShellQuote.quote(prefix.getAbsolutePath())).append('\n');
        } else {
            sb.append("PREFIX=\"${PREFIX:-$(dirname \"$0\")/../../usr}\"\n");
        }
        sb.append("AGY_APPLICATION_ID=").append(ShellQuote.quote(appId)).append('\n');
        sb.append("export PREFIX AGY_APPLICATION_ID\n");
        sb.append("unset LD_PRELOAD\n");
        sb.append("export LD_LIBRARY_PATH=\"$PREFIX/lib\"\n");
        sb.append("export PATH=\"$PREFIX/bin:/system/bin\"\n");
        sb.append("export GODEBUG=\"netdns=cgo\"\n");
        sb.append("export TERM=\"xterm-256color\"\n");
        sb.append("export TERMINFO=\"$PREFIX/share/terminfo\"\n");
        sb.append("export OPENSSL_CONF=\"$PREFIX/etc/tls/openssl.cnf\"\n");
        appendTlsEnv(sb);
        sb.append("export GIT_CONFIG_NOSYSTEM=1\n");
        sb.append("export GIT_ATTR_NOSYSTEM=1\n");
        sb.append("export GIT_TEMPLATE_DIR=\"$PREFIX/share/git-core/templates\"\n");
        sb.append("export GIT_EXEC_PATH=\"$PREFIX/libexec/git-core\"\n");
        sb.append("export PAGER=\"cat\"\n");
        sb.append("if [ -x \"$PREFIX/bin/node\" ]; then\n");
        sb.append("  exec \"$PREFIX/bin/node\" \"$@\"\n");
        sb.append("else\n");
        sb.append("  echo \"node: not installed in this environment (run: pkg install nodejs-lts)\" >&2\n");
        sb.append("  exit 127\n");
        sb.append("fi\n");
        writeScript(bridge, sb.toString());
    }

    /**
     * Emits POSIX sh logic that builds a combined CA bundle (system cert.pem +
     * runtime proxy CA when NODE_EXTRA_CA_CERTS/REQUESTS_CA_BUNDLE is set) so
     * Go (gh), curl, git, Python, gRPC, AWS, and npm all trust both direct and
     * proxied TLS connections.
     */
    private static void appendTlsEnv(StringBuilder sb) {
        sb.append("_agy_ca_base=\"$PREFIX/etc/tls/cert.pem\"\n");
        sb.append("_agy_ca_dir=\"${TMPDIR:-$PREFIX/tmp}\"\n");
        sb.append("_agy_ca_combined=\"$_agy_ca_dir/agy-ca-bundle.pem\"\n");
        sb.append("_agy_ca_extra=\"${NODE_EXTRA_CA_CERTS:-${REQUESTS_CA_BUNDLE:-}}\"\n");
        sb.append("_agy_ca_bundle=\"$_agy_ca_base\"\n");
        sb.append("if [ -n \"$_agy_ca_extra\" ] && [ -r \"$_agy_ca_extra\" ] && [ \"$_agy_ca_extra\" != \"$_agy_ca_base\" ] && [ \"$_agy_ca_extra\" != \"$_agy_ca_combined\" ]; then\n");
        sb.append("  if [ -r \"$_agy_ca_base\" ]; then\n");
        sb.append("    mkdir -p \"$_agy_ca_dir\" 2>/dev/null || true\n");
        sb.append("    _agy_ca_stamp=\"$_agy_ca_dir/agy-ca-bundle.src\"\n");
        sb.append("    if [ ! -s \"$_agy_ca_combined\" ] || [ \"$(cat \"$_agy_ca_stamp\" 2>/dev/null)\" != \"$_agy_ca_base:$_agy_ca_extra\" ]; then\n");
        sb.append("      if { cat \"$_agy_ca_base\"; printf '\\n'; cat \"$_agy_ca_extra\"; } > \"$_agy_ca_combined.tmp\" 2>/dev/null; then\n");
        sb.append("        mv -f \"$_agy_ca_combined.tmp\" \"$_agy_ca_combined\"\n");
        sb.append("        printf '%s' \"$_agy_ca_base:$_agy_ca_extra\" > \"$_agy_ca_stamp\" 2>/dev/null || true\n");
        sb.append("      else\n");
        sb.append("        rm -f \"$_agy_ca_combined.tmp\" 2>/dev/null || true\n");
        sb.append("      fi\n");
        sb.append("    fi\n");
        sb.append("    if [ -s \"$_agy_ca_combined\" ]; then\n");
        sb.append("      _agy_ca_bundle=\"$_agy_ca_combined\"\n");
        sb.append("    else\n");
        sb.append("      _agy_ca_bundle=\"$_agy_ca_extra\"\n");
        sb.append("    fi\n");
        sb.append("  else\n");
        sb.append("    _agy_ca_bundle=\"$_agy_ca_extra\"\n");
        sb.append("  fi\n");
        sb.append("  export REQUESTS_CA_BUNDLE=\"$_agy_ca_bundle\"\n");
        sb.append("  export PIP_CERT=\"$_agy_ca_bundle\"\n");
        sb.append("  export AWS_CA_BUNDLE=\"$_agy_ca_bundle\"\n");
        sb.append("  export GRPC_DEFAULT_SSL_ROOTS_FILE_PATH=\"$_agy_ca_bundle\"\n");
        sb.append("  export npm_config_cafile=\"$_agy_ca_bundle\"\n");
        sb.append("fi\n");
        sb.append("export SSL_CERT_FILE=\"$_agy_ca_bundle\"\n");
        sb.append("export CURL_CA_BUNDLE=\"$_agy_ca_bundle\"\n");
        sb.append("export GIT_SSL_CAINFO=\"$_agy_ca_bundle\"\n");
        sb.append("unset _agy_ca_base _agy_ca_dir _agy_ca_combined _agy_ca_extra _agy_ca_bundle _agy_ca_stamp\n");
    }

    /**
     * Writes one 755 bridge script. It is run by Android's /system/bin/sh (a
     * POSIX shell, no bionic env needed), which then sets PREFIX/LD_LIBRARY_PATH/
     * LD_PRELOAD/PATH for the bionic child only and execs it.
     */
    private static void writeBridge(File bridge, File prefix, String target, String appId) {
        String p = ShellQuote.quote(prefix.getAbsolutePath());
        StringBuilder sb = new StringBuilder();
        sb.append("#!/system/bin/sh\n");
        sb.append("# AGY bridge -> bionic $PREFIX/bin/").append(target).append('\n');
        sb.append("PREFIX=").append(p).append('\n');
        sb.append("AGY_APPLICATION_ID=").append(ShellQuote.quote(appId)).append('\n');
        sb.append("export PREFIX AGY_APPLICATION_ID\n");
        sb.append("unset LD_PRELOAD\n");
        sb.append("export LD_LIBRARY_PATH=\"$PREFIX/lib\"\n");
        sb.append("export PATH=\"$PREFIX/bin:/system/bin\"\n");
        sb.append("export GODEBUG=\"netdns=cgo\"\n");
        sb.append("export TERM=\"xterm-256color\"\n");
        sb.append("export TERMINFO=\"$PREFIX/share/terminfo\"\n");
        sb.append("export OPENSSL_CONF=\"$PREFIX/etc/tls/openssl.cnf\"\n");
        appendTlsEnv(sb);
        sb.append("export GIT_CONFIG_NOSYSTEM=1\n");
        sb.append("export GIT_ATTR_NOSYSTEM=1\n");
        sb.append("export GIT_TEMPLATE_DIR=\"$PREFIX/share/git-core/templates\"\n");
        sb.append("export GIT_EXEC_PATH=\"$PREFIX/libexec/git-core\"\n");
        sb.append("export PAGER=\"cat\"\n");
        if ("bash".equals(target) || "sh".equals(target)) {
            sb.append("if [ -z \"${BASH_ENV:-}\" ] && [ -r \"$PREFIX/etc/profile.d/05-plugin-env.sh\" ]; then\n");
            sb.append("  export BASH_ENV=\"$PREFIX/etc/profile.d/05-plugin-env.sh\"\n");
            sb.append("fi\n");
            if ("sh".equals(target)) {
                sb.append("if [ -z \"${ENV:-}\" ] && [ -r \"$PREFIX/etc/profile.d/05-plugin-env.sh\" ]; then\n");
                sb.append("  export ENV=\"$PREFIX/etc/profile.d/05-plugin-env.sh\"\n");
                sb.append("fi\n");
                sb.append("_agy_secrets=\"${AGY_PLUGIN_SECRETS_FILE:-${XDG_CONFIG_HOME:-${HOME:-$(dirname \"$PREFIX\")}/.config}/antigravity/plugin-secrets.json}\"\n");
                sb.append("if [ -r \"$_agy_secrets\" ] && [ -x \"$PREFIX/bin/python3\" ] && [ -f \"$PREFIX/bin/agy-plugin-env\" ]; then\n");
                sb.append("  if { [ -z \"${GH_TOKEN:-}\" ] && [ -z \"${GITHUB_TOKEN:-}\" ]; } || { [ \"${_AGY_GH_TOKEN_SOURCE:-}\" = \"plugin\" ] && [ \"${AGY_ACCOUNT:-}\" != \"${_AGY_GH_TOKEN_ACCOUNT:-}\" ]; }; then\n");
                sb.append("    eval \"$(\"$PREFIX/bin/python3\" -B \"$PREFIX/bin/agy-plugin-env\" sh 2>/dev/null)\" || true\n");
                sb.append("  fi\n");
                sb.append("fi\n");
                sb.append("unset _agy_secrets\n");
            }
            sb.append("if [ -z \"${GIT_CONFIG_COUNT:-}\" ] && [ -x \"$PREFIX/bin/agy-git-credential\" ]; then\n");
            sb.append("  export GIT_CONFIG_COUNT=1\n");
            sb.append("  export GIT_CONFIG_KEY_0=\"credential.https://github.com.helper\"\n");
            sb.append("  export GIT_CONFIG_VALUE_0=\"$PREFIX/bin/agy-git-credential\"\n");
            sb.append("fi\n");
        } else if ("gh".equals(target) || "git".equals(target)) {
            if ("git".equals(target)) {
                sb.append("if [ -z \"${GIT_CONFIG_COUNT:-}\" ] && [ -x \"$PREFIX/bin/agy-git-credential\" ]; then\n");
                sb.append("  export GIT_CONFIG_COUNT=1\n");
                sb.append("  export GIT_CONFIG_KEY_0=\"credential.https://github.com.helper\"\n");
                sb.append("  export GIT_CONFIG_VALUE_0=\"$PREFIX/bin/agy-git-credential\"\n");
                sb.append("fi\n");
            }
            sb.append("_agy_secrets=\"${AGY_PLUGIN_SECRETS_FILE:-${XDG_CONFIG_HOME:-${HOME:-$(dirname \"$PREFIX\")}/.config}/antigravity/plugin-secrets.json}\"\n");
            sb.append("if [ -x \"$PREFIX/bin/").append(target).append("\" ] && [ -r \"$_agy_secrets\" ] && [ -x \"$PREFIX/bin/python3\" ] && [ -f \"$PREFIX/bin/agy-plugin-env\" ]; then\n");
            sb.append("  if { [ -z \"${GH_TOKEN:-}\" ] && [ -z \"${GITHUB_TOKEN:-}\" ]; } || [ \"${AGY_ACCOUNT:-}\" != \"${_AGY_GH_TOKEN_ACCOUNT:-}\" ]; then\n");
            sb.append("    exec \"$PREFIX/bin/python3\" -B \"$PREFIX/bin/agy-plugin-env\" exec -- \"$PREFIX/bin/").append(target).append("\" \"$@\"\n");
            sb.append("  fi\n");
            sb.append("fi\n");
            sb.append("unset _agy_secrets\n");
        }
        sb.append("if [ -x \"$PREFIX/bin/").append(target).append("\" ]; then\n");
        sb.append("  exec \"$PREFIX/bin/").append(target).append("\" \"$@\"\n");
        sb.append("else\n");
        sb.append("  exec /system/bin/sh \"$@\"\n");
        sb.append("fi\n");
        writeScript(bridge, sb.toString());
    }

    private static void writeScript(File bridge, String script) {
        try (OutputStream out = new FileOutputStream(bridge)) {
            out.write(script.getBytes(Charset.forName("UTF-8")));
        } catch (IOException e) {
            Log.w(TAG, "cannot write bridge " + bridge + ": " + e.getMessage());
            return;
        }
        bridge.setReadable(true, false);
        bridge.setExecutable(true, false);
        try {
            android.system.Os.chmod(bridge.getAbsolutePath(), 0755);
        } catch (Throwable ignored) {
        }
    }
}
