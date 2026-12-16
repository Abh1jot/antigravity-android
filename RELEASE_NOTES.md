# Antigravity for Android v2.41.1.0

## Release Packages

| Package | Application ID | Runtime Port | Description |
| :--- | :--- | :--- | :--- |
| **`antigravity.apk`** | `com.agy` | 45157 | Standard production release with original Google account checks. |
| **`antigravity-region-bypass.apk`** | `com.agy` | 45157 | Region-bypass edition with account eligibility check bypass. |
| **`SHA256SUMS.txt`** | — | — | Cryptographic SHA-256 checksums for verification. |

## Changes & Fixes (v2.41.1.0)

### 1. Upstream Antigravity 2.41.1 Core & Web UI
* Automated upstream upgrade to `language_server` (`2.41.1-6030960702128128`) and latest embedded web UI assets.
* Verified all ELF compatibility patches (`crash_suppressor`, `pidfd`, `resolv_redirect`, `sigill_handler`, `sigprocmask`, `faccessat`, `fchmodat`, `pty_shell`, gates) and `web/build.sh` bundles.

---

# Antigravity for Android v2.40.0.0

## Release Packages

| Package | Application ID | Runtime Port | Description |
| :--- | :--- | :--- | :--- |
| **`antigravity.apk`** | `com.agy` | 45157 | Standard production release with original Google account checks. |
| **`antigravity-region-bypass.apk`** | `com.agy` | 45157 | Region-bypass edition with account eligibility check bypass. |
| **`SHA256SUMS.txt`** | — | — | Cryptographic SHA-256 checksums for verification. |

## Changes & Fixes (v2.40.0.0)

### 1. Upstream Antigravity 2.40.0 Core & Web UI
* Automated upstream upgrade to `language_server` (`2.40.0-5902526466359296`) and latest embedded web UI assets.
* Verified all ELF compatibility patches (`crash_suppressor`, `pidfd`, `resolv_redirect`, `sigill_handler`, `sigprocmask`, `faccessat`, `fchmodat`, `pty_shell`, gates) and `web/build.sh` bundles.

---

# Antigravity for Android v2.39.0.2

## Release Packages

| Package | Application ID | Runtime Port | Description |
| :--- | :--- | :--- | :--- |
| **`antigravity.apk`** | `com.agy` | 45157 | Standard production release with original Google account checks. |
| **`antigravity-region-bypass.apk`** | `com.agy` | 45157 | Region-bypass edition with account eligibility check bypass. |
| **`SHA256SUMS.txt`** | — | — | Cryptographic SHA-256 checksums for verification. |

## Changes & Fixes (v2.39.0.2)

### 1. Mobile Settings Search UI Polish
* Moved the mobile **Search settings** bar (`PEc`) below the **Settings** heading (`SAc`) in `UAc` instead of rendering it above the title.
* Styled `PEc` with `mobile: true` (`bg-background` sticky header, `px-4` horizontal alignment, `h-9` touch-friendly `bg-muted` input, and `mx-4 px-3 py-2` result rows) to eliminate the mismatched `bg-sidebar` box on mobile.

---

# Antigravity for Android v2.39.0.1

## Release Packages

| Package | Application ID | Runtime Port | Description |
| :--- | :--- | :--- | :--- |
| **`antigravity.apk`** | `com.agy` | 45157 | Standard production release with original Google account checks. |
| **`antigravity-region-bypass.apk`** | `com.agy` | 45157 | Region-bypass edition with account eligibility check bypass. |
| **`SHA256SUMS.txt`** | — | — | Cryptographic SHA-256 checksums for verification. |

## Changes & Fixes (v2.39.0.1)

### 1. Mobile & Standalone Feature Exposure
* Exposed **Gemini API Keys** (`geminiApiKeys`) for `Gj.Web` in **Settings > Models & Usage > API Keys**, backed by token-gated `AndroidBridge.relaunchApp` -> `MainActivity.relaunchCore()` for the **Relaunch** action.
* Enabled **Search settings** (`settingsSearch`) across mobile and web, and injected the `PEc` search combobox into the mobile Settings root screen (`UAc`).
* Enabled **Seasonal touches** (`holidayFrost`), worker `diffComputation`, and `fileTokenization` for `Gj.Web.Mobile`.

---

# Antigravity for Android v2.39.0.0

## Release Packages

| Package | Application ID | Runtime Port | Description |
| :--- | :--- | :--- | :--- |
| **`antigravity.apk`** | `com.agy` | 45157 | Standard production release with original Google account checks. |
| **`antigravity-region-bypass.apk`** | `com.agy` | 45157 | Region-bypass edition with account eligibility check bypass. |
| **`SHA256SUMS.txt`** | — | — | Cryptographic SHA-256 checksums for verification. |

## Changes & Fixes (v2.39.0.0)

### 1. Upstream Antigravity 2.39.0 Core & Web UI
* Automated upstream upgrade to `language_server` (`2.39.0-6460267027103744`) and latest embedded web UI assets.
* Verified all ELF compatibility patches (`crash_suppressor`, `pidfd`, `resolv_redirect`, `sigill_handler`, `sigprocmask`, `faccessat`, `fchmodat`, `pty_shell`, gates) and `web/build.sh` bundles.

---

# Antigravity for Android v2.38.0.0

## Release Packages

| Package | Application ID | Runtime Port | Description |
| :--- | :--- | :--- | :--- |
| **`antigravity.apk`** | `com.agy` | 45157 | Standard production release with original Google account checks. |
| **`antigravity-region-bypass.apk`** | `com.agy` | 45157 | Region-bypass edition with account eligibility check bypass. |
| **`SHA256SUMS.txt`** | — | — | Cryptographic SHA-256 checksums for verification. |

## Changes & Fixes (v2.38.0.0)

### 1. Upstream Antigravity 2.38.0 Core & Web UI
* Automated upstream upgrade to `language_server` (`2.38.0-6251994718011392`) and latest embedded web UI assets.
* Verified all ELF compatibility patches (`crash_suppressor`, `pidfd`, `resolv_redirect`, `sigill_handler`, `sigprocmask`, `faccessat`, `fchmodat`, `pty_shell`, gates) and `web/build.sh` bundles.

---

# Antigravity for Android v2.37.0.0

## Release Packages

| Package | Application ID | Runtime Port | Description |
| :--- | :--- | :--- | :--- |
| **`antigravity.apk`** | `com.agy` | 45157 | Standard production release with original Google account checks. |
| **`antigravity-region-bypass.apk`** | `com.agy` | 45157 | Region-bypass edition with account eligibility check bypass. |
| **`SHA256SUMS.txt`** | — | — | Cryptographic SHA-256 checksums for verification. |

## Changes & Fixes (v2.37.0.0)

### 1. Upstream Antigravity 2.37.0 Core & Web UI
* Automated upstream upgrade to `language_server` (`2.37.0-6712985268387840`) and latest embedded web UI assets.
* Verified all ELF compatibility patches (`crash_suppressor`, `pidfd`, `resolv_redirect`, `sigill_handler`, `sigprocmask`, `faccessat`, `fchmodat`, `pty_shell`, gates) and `web/build.sh` bundles.

---

# Antigravity for Android v2.36.0.5 (Antigravity Core 2.36.0)

## Release Packages

| Package | Application ID | Runtime Port | Description |
| :--- | :--- | :--- | :--- |
| **`antigravity.apk`** | `com.agy` | 45157 | Standard production release with original Google account checks. |
| **`antigravity-region-bypass.apk`** | `com.agy` | 45157 | Region-bypass edition with account eligibility check bypass. |
| **`SHA256SUMS.txt`** | — | — | Cryptographic SHA-256 checksums for verification. |

## Changes & Fixes (v2.36.0.5)

### 1. Conversation Scroll & Web UI Performance
* **GPU & Containment Fixes (`web_optimizations`):** Corrected scroll container selectors to `[data-testid="autoscroll-viewport"]`, `[data-testid="conversation-view"]`, and `[data-step-list]`; removed conflicting `content-visibility: auto` from already-virtualized `.agy-sidebar-row` items; isolated turn layout/style (`contain: layout style`) without clipping floating badges; removed full-viewport scroll `mask-image` alpha passes; and eliminated `.home-greeting-frosted` mobile backdrop blurs with solid theme fallbacks.
* **Upstream Scroll Patches (`patch_main.py`):** Hoisted `CustomMarkdown` (`pR`) static CSS and RTL `:has(...)` rules once into `<head>`, cached `[data-turn-content="latest"]` lookups with a distant-scroll fast path in `IIb()`, reduced upward pagination batches (`8..15` steps, `150 ms` throttle), coalesced scroll-button updates via `requestAnimationFrame`, and coordinated `cEb`/`cQ` `overflowAnchor` restoration.
* **Scoped Patch Observers:** Scoped `touch_model_menu` (`[data-markdown-root]`, `[data-step-list]`), `github_device_auth`, `project_delete_folder`, and `agent_notify` observers off chat streaming and added extract-text caching to cut DOM/CPU churn.

### 2. Android Host, WakeLock, RAM & Build Pipeline
* **Lease-Based CPU WakeLock (`WakeLockHolder`):** Replaced the unconditional 24/7 `agy::core` partial wake lock with ref-counted holds (`ui_foreground`, `gateway`, `js_agent_turn`) and bounded OS-enforced activity/RPC leases (`10 min` hard safety cap) so active background turns stay alive while idle battery drain drops.
* **Memory & Warm-Start Cleanups:** Tuned Go GC (`GOGC=65` in the `5500–7500 MiB` RAM tier while keeping `--enable_sidecars` enabled at `>= 5.5 GB`), guarded `WebViewFactory` `requestFocus` with `!v.hasFocus()`, added a bounded `(path, length, lastModified)` LRU cache in `LocalAssetServer`, stamped warm-launch `patchBashBinary` and `syncBuiltinPlugins`, deduplicated `RootResilience`, and added an `indexOf` pre-filter in `SensitiveDataRedactor`.
* **On-Device Build Safety (`build_apk.sh`):** Prevented Android Bionic `clang` from overwriting the prebuilt glibc `liblse_compat.so` during on-device APK builds, and restored the glibc-linked `liblse_compat.so`.

---

# Antigravity for Android v2.36.0.4 (Antigravity Core 2.36.0)

## Release Packages

| Package | Application ID | Runtime Port | Description |
| :--- | :--- | :--- | :--- |
| **`antigravity.apk`** | `com.agy` | 45157 | Standard production release with original Google account checks. |
| **`antigravity-region-bypass.apk`** | `com.agy` | 45157 | Region-bypass edition with account eligibility check bypass. |
| **`SHA256SUMS.txt`** | — | — | Cryptographic SHA-256 checksums for verification. |

## Changes & Fixes (v2.36.0.4)

* **Chat Composer UI Cleanup:** Removed the `swarm_pane_chip` quick-open button from the chat composer toolbar to avoid truncating the model selector on narrow mobile screens and keep Swarm UI access in upstream's conversation pills, Plugins menu, and side-panel toggle.

---

# Antigravity for Android v2.36.0.3 (Antigravity Core 2.36.0)

## Release Packages

| Package | Application ID | Runtime Port | Description |
| :--- | :--- | :--- | :--- |
| **`antigravity.apk`** | `com.agy` | 45157 | Standard production release with original Google account checks. |
| **`antigravity-region-bypass.apk`** | `com.agy` | 45157 | Region-bypass edition with account eligibility check bypass. |
| **`SHA256SUMS.txt`** | — | — | Cryptographic SHA-256 checksums for verification. |

## Changes & Fixes (v2.36.0.3)

### 1. Swarm, Node Bridge & Hive WebView Fixes
* Added a dynamic `node` Bionic bridge (`BRIDGE_FORMAT = 8`), background `nodejs-lts` auto-seeding, `# AGY fallback` replacement in `pkg`/`pkg_core.py`, and post-startup `builtin/plugins/swarm` sync.
* Fixed Swarm Hive Android WebView flicker/ghosting (cached PNG bee `<img>` sprites, 3 persistent SVG `<g>` layers, deterministic bee ordering, width-guarded `ResizeObserver`) and added a Swarm quick-open composer chip.

### 2. Plugin OAuth, Google Chooser & Local GitHub Device Flow
* Fixed plugin OAuth `redirect_uri_mismatch` (`PLUGIN_AUTH_SIGN_IN_MODE_REDIRECT`), enforced `prompt=select_account` on Google OAuth URLs, and bundled multi-account `GitHub (Local)` with RFC 8628 Device Flow login.
* Added `agy-plugin-env`, `agy-git-credential`, and `05-plugin-env.sh` credential injection for `bash`, `sh -c`, `gh`, and `git` with `AGY_ACCOUNT` selection.

### 3. Background Stream Continuity, Notifications & Mobile UX
* Kept WebView streams draining in background (`RENDERER_PRIORITY_IMPORTANT`), force-reset stalled `Stream*` RPCs on `agy:host-resume`, wired `window.nativeNotifications` with conversation deep-linking, and added an active-work-gated background reply watcher.
* Added step-by-step Back navigation (with compatibility `mousedown`-safe long-press `mobile-back-to-home` passthrough), Plugins mobile Flexbox/CSS fixes, and optional local project folder deletion (`ProjectFolderDeleter`) gated to explicit confirm clicks.
* Removed unused Shizuku manifest `<queries>`/`API_V23`/`V3_SUPPORT` entries while keeping `rish` intact.

---

# Antigravity for Android v2.36.0.2 (Antigravity Core 2.36.0)

## Release Packages

| Package | Application ID | Runtime Port | Description |
| :--- | :--- | :--- | :--- |
| **`antigravity.apk`** | `com.agy` | 45157 | Standard production release with original Google account checks. |
| **`antigravity-region-bypass.apk`** | `com.agy` | 45157 | Region-bypass edition with account eligibility check bypass. |
| **`SHA256SUMS.txt`** | — | — | Cryptographic SHA-256 checksums for verification. |

## Changes & Fixes (v2.36.0.2)

### 1. External Version Format & Release Notes
* **4-Part `CORE.APP_REV` Versioning (`2.36.0.2` / `versionCode 2360002`):** Antigravity core version (`2.36.0`) is now visible directly outside the app (Android App Info, APK installer, GitHub Release tag/title), with the 4th segment tracking Android app fixes and features.
* **In-App Update Preview Fix (`UpdateChecker`):** Fixed changelog preview parsing to start from `### What's New` instead of truncating after `### Packages & Artifacts`.
* **Diagnostics & Update Prompt:** `LogExporter` and `UpdateChecker` include both the app revision and `Core 2.36.0`.

### 2. Shizuku & Agent Environment Fixes (from v3.0.0–v3.0.1)
* **Shizuku Manager Visibility:** Declared both `moe.shizuku.manager.permission.API_V23` and `<meta-data android:name="moe.shizuku.client.V3_SUPPORT" android:value="true" />` in `AndroidManifest.xml`.
* **Auto-Refresh `AGENTS.md` on Upgrade:** `OnboardingSeeder` refreshes `~/.gemini/config/AGENTS.md` whenever `APP_VERSION_CODE` increments, with corrected instructions for `pkg`, `agy-daemon`, `agy-notify`, `agy-root`/`agy-sys`, `rish`, and reserved ports.

---

# Antigravity for Android v2.36.0

## Release Packages

| Package | Application ID | Runtime Port | Description |
| :--- | :--- | :--- | :--- |
| **`antigravity.apk`** | `com.agy` | 45157 | Standard production release with original Google account checks. |
| **`antigravity-region-bypass.apk`** | `com.agy` | 45157 | Region-bypass edition with account eligibility check bypass. |
| **`SHA256SUMS.txt`** | — | — | Cryptographic SHA-256 checksums for verification. |

## Changes & Fixes (v2.36.0)

### 1. Upstream Antigravity 2.36.0 Core & Web UI
* Updated core `language_server` (`2.36.0-5596661662220288`) and web UI assets (`main.js`, `compiled_tailwind.css`, `prism/components/prism-latex.min.js`).
* Updated `crash_suppressor` CPU and 24-byte `setup_dl_debug_hook` ATOMIC signatures for `2.36.0` (covering both embedded ELFs without clobbering adjacent instructions) and added `2.36.0` `net.defaultNS` offsets to `resolv_redirect`.
* Updated `web/patch_main.py` for `2.36.0` minified Settings (`lo()` `closeSettings` hook) and generalized voice `AbortError` / `audioWorklet` Blob fallback matching.

---

# Antigravity for Android v2.35.3

## Release Packages

| Package | Application ID | Runtime Port | Description |
| :--- | :--- | :--- | :--- |
| **`antigravity.apk`** | `com.agy` | 45157 | Standard production release with original Google account checks. |
| **`antigravity-region-bypass.apk`** | `com.agy` | 45157 | Region-bypass edition with account eligibility check bypass. |
| **`SHA256SUMS.txt`** | — | — | Cryptographic SHA-256 checksums for verification. |

## Changes & Fixes (v2.35.3)

### 1. Startup Crash Fix
* Fixed an `IllegalStateException` crash on launch in `MainActivity.onCreate` caused by attaching `SplashController`'s container to `rootLayout` twice after the `NativeSplashDotsView` refactor in `v2.35.2`.

---

# Antigravity for Android v2.35.2

## Release Packages

| Package | Application ID | Runtime Port | Description |
| :--- | :--- | :--- | :--- |
| **`antigravity.apk`** | `com.agy` | 45157 | Standard production release with original Google account checks. |
| **`antigravity-region-bypass.apk`** | `com.agy` | 45157 | Region-bypass edition with account eligibility check bypass. |
| **`SHA256SUMS.txt`** | — | — | Cryptographic SHA-256 checksums for verification. |

## Changes & Fixes (v2.35.2)

### 1. Upstream Antigravity 2.35.2 Core & Web UI
* Updated core `language_server` (`2.35.2-4585983447007232`) and web UI assets (`main.js`, `compiled_tailwind.css`, `shiki_worker.js`, `page_agent_bundle.js`, `page_facade_bundle.js`, `prism/`, `voices/`).
* Updated `pidfd`, `crash_suppressor`, and `resolv_redirect` ELF patches for `2.35.2`, adding dynamic ELF `.rela.dyn` fallback resolution for `net.defaultNS`.

### 2. Mid-Range Device & Long-Session Performance Optimizations
* **WebView Resilience & Native Splash:** Implemented `onRenderProcessGone` auto-recovery and `RENDERER_PRIORITY_BOUND` in `AgyWebViewClient`/`WebViewFactory`, and switched `SplashController` to `NativeSplashDotsView` (saving ~40 MB RAM on startup).
* **Go Memory & ARMv8.0 Tuning:** Added RAM-scaled `GOMEMLIMIT`/`GOGC`, raised `--enable_sidecars` threshold to 5.5 GB RAM, and applied granular `GODEBUG` crypto flags so hardware AES/SHA stays active when LSE `atomics` are absent.
* **Reduced I/O, GPU & Background Overhead:** Added buffered in-session `core.log` rotation, debounced/deduped `NetworkConfigWriter`, cached `LocalAssetServer` paths, disabled mobile `backdrop-filter` blurs in `gpu.js`, filtered streaming `#root` mutations in `touch_model_menu`, added adaptive idle sleep + log rotation to `agy-daemon`, switched ring buffers to `ArrayDeque`, and enabled `D8 --release` dexing.

---

# Antigravity for Android v2.34.15

## Release Packages

| Package | Application ID | Runtime Port | Description |
| :--- | :--- | :--- | :--- |
| **`antigravity.apk`** | `com.agy` | 45157 | Standard production release with original Google account checks. |
| **`antigravity-region-bypass.apk`** | `com.agy` | 45157 | Region-bypass edition with account eligibility check bypass. |
| **`SHA256SUMS.txt`** | — | — | Cryptographic SHA-256 checksums for verification. |

## Changes & Fixes (v2.34.15)

### 1. Settings → Account Screen Fix
* Fixed a `web/patch_main.py` hook scoping bug where `GOb` (`Settings → Account`) failed to initialize `_agStore`/`_agRefreshStatus` and received shadowed local state, causing a blank screen when tapping the profile row.

---

# Antigravity for Android v2.34.14

## Release Packages

| Package | Application ID | Runtime Port | Description |
| :--- | :--- | :--- | :--- |
| **`antigravity.apk`** | `com.agy` | 45157 | Standard production release with original Google account checks. |
| **`antigravity-region-bypass.apk`** | `com.agy` | 45157 | Region-bypass edition with account eligibility check bypass. |
| **`SHA256SUMS.txt`** | — | — | Cryptographic SHA-256 checksums for verification. |

## Changes & Fixes (v2.34.14)

### 1. Multi-Account Vault & Instant Switcher in Settings
* **Native Settings Integration (`Accounts` & `Account` → `Saved Accounts`):** Added an **Accounts** screen in Settings and embedded **Saved Accounts** inside the **Account** screen using the native Settings UI primitives (`LU`/`PU`/`NU`/`OU`/`BI`/`Dgb`), displaying every account ever signed into with avatar, name, email, tier badge, and active status.
* **Owner-Only Credential Vault (`AccountVaultStore`):** Automatically snapshots `jetski-standalone-oauth-token` and profile metadata on every login (`0600` permissions in `$HOME/.gemini/agy-account-vault.json`) without ever exposing raw tokens to WebView JavaScript.
* **Instant In-Place Switching:** Switches accounts in place by evicting core auth caches, atomically activating the saved token on disk, refreshing `checkCurrentAuthStatus()` and `userStatus` without leaving Settings, and cleanly falling back to core restart if needed.

---

# Antigravity for Android v2.34.13

## Release Packages

| Package | Application ID | Runtime Port | Description |
| :--- | :--- | :--- | :--- |
| **`antigravity.apk`** | `com.agy` | 45157 | Standard production release with original Google account checks. |
| **`antigravity-region-bypass.apk`** | `com.agy` | 45157 | Region-bypass edition with account eligibility check bypass. |
| **`SHA256SUMS.txt`** | — | — | Cryptographic SHA-256 checksums for verification. |

## Changes & Fixes (v2.34.13)

### 1. Clean UI & Diagnostics Refinements
* Removed the floating `AGY` pill and `QuickControlSheet` ("Antigravity Control") overlay from the UI, keeping the web workspace clean while retaining passive 24h `UpdateChecker` release notifications and background Doze/OOM `RootResilience`.

---

# Antigravity for Android v2.34.12

## Release Packages

| Package | Application ID | Runtime Port | Description |
| :--- | :--- | :--- | :--- |
| **`antigravity.apk`** | `com.agy` | 45157 | Standard production release with original Google account checks. |
| **`antigravity-region-bypass.apk`** | `com.agy` | 45157 | Region-bypass edition with account eligibility check bypass. |
| **`SHA256SUMS.txt`** | — | — | Cryptographic SHA-256 checksums for verification. |

## Changes & Fixes (v2.34.12)

### 1. Accelerated `pkg` Package Manager (`pkg_core.py`)
* Added unified Python engine `pkg_core.py` (invoked with `-B` and `sys.dont_write_bytecode = True`, keeping Bash/AWK fallbacks): mtime-cached `db_sync_dpkg` and `Packages` index parsing, full dependency planning for `install` and `upgrade` with free-space preflight.
* Parallel archive downloads with `curl -Z --http2`, per-file SHA-256 validation and per-file mirror fallback (`mirrors.tuna` moved to bottom of `repo.conf`), plus conditional `curl -z` updates.
* Single-pass staged `.deb` installation (`stage_install_deb`) with explicit `data/(data|user/<id>)/<pkg>/files/usr` prefix stripping, pre-write rejection of path traversal and escaping symlinks, byte-length-preserving ELF prefix rewriting, and auto cache cleanup (`--keep-cache` to retain `.deb`s).

### 2. IPC Security, Daemon Stability & Lifecycle
* **Gateway & AndroidBridge:** Per-boot `0600` bearer token in `SystemGatewayServer`, bounded `/exec` concurrency, exact loopback core TLS pinning in WebView, and `blobBridgeToken` verification across mutating `AndroidBridge` methods.
* **Background Daemon (`agy-daemon`):** Passes `LD_LIBRARY_PATH` cleanly from `CoreServerService`, uses persistent `fcntl.flock` on `daemon.lock` with PID verification, and eliminates duplicate `daemon.log` lines.
* **UI, Teardown & Log Bounds:** Idempotent UI-thread `SplashController` WebView `destroy()` on `dismiss()` (lazily rebuilt if re-shown), clickable core service notification resuming `MainActivity`, `CrashRecorder` capped to 10 reports, capped/rotated `core_stderr.log`, dead-PID `hub_*.json` pruning, and background WakeLock management.

### 3. Features (UI, Root & Core)
* Passive 24h GitHub Release `UpdateChecker`, chat clipboard and IME (`commitContent`) image paste with background resizing, clickable background agent completion notifications, native root support (`RootBridge`, `RootResilience`, `agy-root`, `su`, `sudo`, `agy-sys`), and hardened Go TLS/DNS + `FileDownloader` / stream recovery.

---

# Antigravity for Android v2.33.0

## Release Packages

| Package | Application ID | Runtime Port | Description |
| :--- | :--- | :--- | :--- |
| **`antigravity.apk`** | `com.agy` | 45157 | Standard production release with original Google account checks. |
| **`antigravity-region-bypass.apk`** | `com.agy` | 45157 | Region-bypass edition with account eligibility check bypass (requires network tunnel/VPN where applicable). |
| **`SHA256SUMS.txt`** | — | — | Cryptographic SHA-256 checksums for binary verification. |

---

## Changes & Fixes (v2.33.0)

### 1. Sync with Official Google Antigravity v2.33.0 Core
* Synchronized app version (`APP_VERSION_NAME=2.33.0`) and core version (`CORE_VERSION=2.33.0`).
* Updated binary patch pipeline (`modules/patches`): unified signatures for `sigill_handler` and `resolv_redirect` for newer Go runtime builds.
* Fixed `crash_suppressor` (`failfast_cpu_and_atomic`) signatures for Google Antigravity v2.33.0, eliminating `FATAL ERROR: This binary was compiled with lse enabled` and `SIGILL` (exit 132) on ARMv8.0-A CPUs (Cortex-A53, Helio G25/A22, Snapdragon 685).
* Completed full modular test verification across all subsystems (`core`, `patches`, `io`, `runner`, `env`, `builder`).

---

# Antigravity for Android v2.4.1

## Changes & Fixes (v2.4.1)

### 1. Built-in Web Terminal & PTY Support (PR #19)
* **Length-Preserving PTY Shell Binary Patch:** Fixed terminal crashes caused by missing `/bin/bash` on Android by patching `/bin/bash` to `/bin///sh` (exact 9 bytes) without shifting ELF section offsets.
* **Prioritized `$SHELL` Resolution in `CoreEnvironment`:**
  1. `$PREFIX/bin/bash` (full interactive bash with `.bashrc`, completion, and history)
  2. `runtime/bin/bash` (bundled bridge runtime)
  3. `/system/bin/sh` (system fallback shell)
* **Terminal Emulation & `terminfo`:** Added `TERM=xterm-256color` and `TERMINFO` pointing to `$PREFIX/share/terminfo` for proper colors and ANSI sequences in interactive TUI apps (`nano`, `htop`, `mc`).

### 2. Local APK Build Stability (AAPT)
* Exported `ANDROID_DATA="${ANDROID_DATA:-/data}"` in `modules/builder/02_r_java.sh` and `06_package.sh` to prevent `aapt` `SIGABRT (134)` crashes when building APKs directly inside Android ARM64 userspace.

---

## Earlier Key Capabilities (v2.4.0)

### 1. Security & Data Isolation (Issue #6)
* Removed `android:debuggable="true"` from production builds (isolated solely to `--dev` / `com.agy.dev`), blocking `run-as com.agy` credential extraction.

### 2. Native Android File & Media Picker (Issue #8)
* Replaced SAF-only document picker with the universal Android chooser supporting photos, videos, and files from Gallery, Photos, and third-party managers with persistent URI permissions (`Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION`).

### 3. ARMv8.0-A CPU Compatibility
* Added `liblse_compat.so` atomic/SIMD instruction emulation and `sigill_handler` to prevent `SIGILL: illegal instruction` on Snapdragon 680/685 / Cortex-A53 devices.

### 4. Streamlined OAuth Authentication
* Removed 80 ms disk polling and temp files; captures auth URLs directly from core stdout and launches the system browser cleanly.

### 5. Hardware Flashlight Bridge
* Added camera flash control via `torch on` / `torch off`.

### 6. Background Micro-Daemon (`agy-daemon`)
* Added low-footprint (<10 MB RAM, 0% idle CPU) scheduler for delayed/interval/cron tasks, file watchers, and Android notifications (`agy-notify`).

### 7. Core Startup Diagnostics
* Added **Copy Logs** and **Save Logs** actions directly on the startup failure overlay.

### 8. Modular Gradle-Free Build Pipeline
* Split architecture into `modules/patches`, `modules/runner`, and `modules/builder` using compiler `@argfile` lists to avoid Linux `ARG_MAX` limits.

---

## Upgrade & Compatibility

All official CI releases are signed with the same persistent signing keystore. Updates install in-place over prior v2.x releases without uninstalling or losing workspace files, sessions, or `Documents`.
