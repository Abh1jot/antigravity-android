# Antigravity Web Frontend (`web/`)

> React single-page application running inside Android WebView, talking to the local Go `language_server` over loopback HTTPS and native Android via `AndroidBridge`.

---

## 1. Architecture Overview

Rather than loading from `file:///android_asset/` (which breaks modern browser APIs and ConnectRPC streaming), the frontend loads via `loadDataWithBaseURL` against the trusted loopback origin `https://127.0.0.1:<port>/`.

```mermaid
sequenceDiagram
    autonumber
    participant Host as Android (Activity/AppLoader)
    participant Injector as AppHtmlInjector
    participant WV as WebView (Chromium)
    participant AssetServer as LocalAssetServer
    participant Core as Core Engine (language_server)
    participant Bridge as AndroidBridge (Java)

    Host->>Injector: inject(index.html, bridge, theme)
    Note over Injector: Injects CSP, __APP_CONFIG__, __AG_ENDPOINTS__,<br/>__AG_CSRF__, __AG_NATIVE_BRIDGE_TOKEN__ & startup_ready.js
    Injector-->>Host: Patched HTML
    Host->>WV: loadDataWithBaseURL("https://127.0.0.1:port/", HTML, ...)

    critical Asset & Script Loading
        WV->>AssetServer: GET /generated/patches/web_optimizations.js
        AssetServer-->>WV: 200 OK (local files/web/ asset)
        WV->>AssetServer: GET /generated/main.js
        AssetServer-->>WV: 200 OK (local ~13 MB bundle)
    end

    Note over WV: Executes boot, patches & main.js
    
    opt Core RPC Calls
        WV->>Core: POST /exa.language_server_pb.LanguageServerService/...
        Note over WV,Core: Fetch hook rewrites calls to CoreBase<br/>with x-codeium-csrf-token
        Core-->>WV: ConnectRPC / SSE Stream Response
    end

    opt UI Readiness & Theme Sync
        WV->>Bridge: onUiReady(token)
        Bridge->>Host: dismissSplash()
        WV->>Bridge: setThemeByUser(token, theme)
        Bridge->>Host: Syncs Android status/nav bar colors
    end
```

---

## 2. File & Directory Structure

```text
web/
├── build.sh                      # Fragment bundler + main.js patch orchestrator
├── src.manifest                  # Declarative build manifest for web/generated/**
├── patch_main.py                 # Upstream main.js patcher (Desktop Mode + Eza logo + bridge token)
├── index.html                    # Root HTML shell
├── main.js                       # Pristine upstream React UI bundle (~13 MB)
├── jetbox.css                    # Custom controls & terminal styles
├── compiled_tailwind.css         # Pre-compiled Tailwind CSS bundle
├── prism_bundle.js               # PrismJS syntax highlighter (deferred)
├── diff_worker.js                # Web Worker for diff calculation
├── audio_processor.js            # 16 kHz PCM AudioWorkletProcessor for voice streaming
├── antigravity-icon.png          # App icon asset
├── google_signin.svg             # Google sign-in button vector
├── i18n/                         # Upstream locale message catalogs (en.json, etc.)
├── symbols-icons/                # Local Material Symbols icon cache
├── workers/                      # PDF.js worker integration
│   ├── pdf.min.mjs               # PDF.js core library
│   ├── pdf.worker.mjs            # PDF parsing worker
│   └── pdfjs_loader.mjs          # Closure compiler -> ESM PDF.js bridge
├── generated/                    # Generated output bundles (built by build.sh)
│   ├── main.js                   # Patched production React bundle
│   ├── bridge.core.js            # Bridge core, polyfills, CSRF, and fetch hook
│   ├── boot/                     # Early head init scripts
│   │   ├── custom-elements-guard.js
│   │   └── theme-bootstrap.js
│   └── patches/                  # Mobile patches & bridges
│       ├── web_optimizations.js
│       ├── touch_model_menu.js
│       ├── theme_sync.js
│       ├── agent_notify.js
│       ├── clipboard_image_paste.js
│       ├── back_navigation.js
│       ├── github_device_auth.js
│       ├── project_delete_folder.js
│       ├── mcp_auto_recovery.js
│       └── startup_ready.js
├── src/                          # Modular source fragments
│   ├── boot/                     # Early boot fragments
│   ├── core/                     # Bridge core fragments (namespace, csrf, fetch, ...)
│   └── patches/                  # Patch feature fragments
└── tests/
    └── selftest.sh               # Build verification & integrity selftest
```

---

## 3. Bundling Pipeline

[`build.sh`](build.sh) reads [`src.manifest`](src.manifest) while keeping upstream `main.js` pristine — all patches apply strictly to `web/generated/main.js`.

### `src.manifest` Syntax
- `bundle iife <path>` — wraps fragments in `(function(){ ... })();` (automatically skipped if fragments already self-wrap via `is_already_iife`).
- `bundle <path>` — concatenates fragments directly.
- `src/<path>` — appends source fragment to the active bundle.

### Generated Bundles

| Bundle (`web/generated/...`) | Mode | Size | Purpose |
| :--- | :--- | :--- | :--- |
| **`boot/custom-elements-guard.js`** | IIFE | ~514 B | Guards against duplicate CustomElement registration crashes. |
| **`boot/theme-bootstrap.js`** | IIFE | ~1.3 KB | Applies `light`/`dark` class and `colorScheme` synchronously before first paint. |
| **`bridge.core.js`** | IIFE | ~16 KB | Polyfills `window.process`, config, CSRF, endpoint discovery, and `fetch` retry/stream recovery. |
| **`patches/web_optimizations.js`** | IIFE | ~9.3 KB | Disables 300 ms tap delay, tracks `visualViewport` (`--agy-vvh`), disables expensive mobile `backdrop-filter` blurs (`.surface-glass`, composer card, `.home-greeting-frosted`), strips `[data-testid="autoscroll-viewport"]` scroll `mask-image`, isolates chat turn layout (`contain: layout style`), and applies container-responsive Flexbox & mobile Plugins/Accounts layout fixes. |
| **`patches/touch_model_menu.js`** | IIFE | ~7.5 KB | Adapts hover-only Base UI model reasoning dropdowns to touch tap sequences with mutation-filtered observation (ignoring `[data-markdown-root]`, `[data-step-list]`, `pre`, `code` streaming). |
| **`patches/theme_sync.js`** | IIFE | ~4.8 KB | Observes `<html>`/`<body>` theme classes and forwards token-gated changes to `AndroidBridge`. |
| **`patches/agent_notify.js`** | IIFE | ~6.9 KB | Implements `window.nativeNotifications` (`send`, `onClicked` with cold-start buffering, `openSystemPreferences`), syncs `document.hasFocus()` to host foreground state, and bridges background agent completion/reply/approval alerts (using `[data-testid="conversation-view"]`-scoped observation, mutation-gated polling, and cached text extraction) to clickable Android notifications with conversation deep-linking. |
| **`patches/clipboard_image_paste.js`** | IIFE | ~5.8 KB | Handles clipboard and IME (`commitContent`) image paste into the chat composer. |
| **`patches/back_navigation.js`** | IIFE | ~18 KB | Exposes `window.__agHandleBack()` for step-by-step Android Back across Settings/Customizations overlays (ancestor z-index, Back/Close/Escape), in-layout back controls, renderer-initiated `window.history.back()` (`__TSR_index > 0`), breadcrumb fallback, and clean Home `'exit'` signaling; also intercepts short taps on `[data-testid="mobile-back-to-home"]` on nested sub-routes for 1-step back (long-press >= 450ms or top-level routes jump straight to Home `/`). |
| **`patches/github_device_auth.js`** | IIFE | ~31 KB | Injects 1-tap direct GitHub browser login (OAuth 2.0 Device Flow via `AndroidBridge`) into the `GitHub (Local)` Accounts card for both initial sign-in and multi-account "Add account", preserving manual PAT paste, while gating DOM scans to Accounts views outside chat streaming. |
| **`patches/project_delete_folder.js`** | IIFE | ~22 KB | Injects an optional, unchecked-by-default `"Also delete project folder from storage"` checkbox (with compact path preview and subtle danger styling when checked) into local Delete Project / Remove Workspace confirmation dialogs (scanning only when dialog nodes are added outside chat turns), invoking token-gated `Android.deleteProjectFolder(token, path)` on confirm while skipping remote/cloud and protected-root projects. |
| **`patches/mcp_auto_recovery.js`** | IIFE | ~12 KB | Automatically inspects `GetMcpServerStates` (with 12 s RPC timeouts and queued follow-up runs) on `agy:host-resume`, `agy:network-online`, `agy:stream-recover`, focus/visibility changes, and 45 s visible intervals, merging debounced options, refreshing errored non-interactive MCP servers (`RefreshMcpServers`) with native `AndroidBridge` claim coordination and per-server exponential backoff (`15s`–`120s`, preserved on `PENDING` and ordinary resumes, reset only on real network recovery, cleared on `READY`, and pruned for removed servers). |
| **`patches/startup_ready.js`** | IIFE | ~4.7 KB | Signals first meaningful DOM render (`onUiReady`) and captures fatal JS errors. |
| **`main.js`** | Raw + Patch | ~13 MB | Production React bundle patched by `patch_main.py`. |

`build.sh` verifies every generated script with `node --check` when Node.js is available.

---

## 4. Upstream Bundle Patching (`patch_main.py`)

[`patch_main.py`](patch_main.py) idempotently updates `web/generated/main.js`:
1. **Desktop Mode Toggle:** Injects `useState`/`useCallback` hooks in Appearance settings bound to `window.Android.isDesktopMode()` and token-gated `window.Android.setDesktopMode(token, v)`, inserting Desktop Mode and Interface Scale controls under `{label:"Theme"}` or the `screen:"Appearance"` component (`2.41.1+`). Also upgrades legacy unauthenticated `setDesktopMode(v)` calls in patched bundles to include `window.__AG_NATIVE_BRIDGE_TOKEN__`.
2. **Scroll & Markdown Performance (Phase 2):**
   - Hoists `CustomMarkdown` (`pR`) static CSS blocks once into `document.head` (`style[data-agy="pr-markdown-styles"]`) and mounts `style[data-agy="pr-markdown-divider-styles"]` only when `ja` virtualized divider rules are needed, removing per-message `<style>` elements from `[data-markdown-root]`.
   - Optimizes `IIb()` with a `WeakMap` cache for `[data-turn-content="latest"]` and a distant-scroll fast path (`raw > max(2000, 2 * clientHeight)`), and coalesces `cQ` scroll-to-bottom button checks via `requestAnimationFrame`.
   - Tunes upward pagination batching (`Imb`: `minBatchSize: 8`, `multiplier: 0.35`, `maxBatchSize: 15`, `throttleMs: 150`) and coordinates `cEb` (`$P`) `scrollTop` restoration with `cQ`'s `overflowAnchor` toggle (`_agRestoreAnchor`).
3. **Standalone & Mobile Feature Exposure:**
   - Unlocks `geminiApiKeys` (`Gj.Web` alongside `Gj.Electron`) and wires `window.Android.relaunchApp(token)` for the **Relaunch** button in **Settings > Models & Usage > API Keys**.
   - Enables `holidayFrost` (**Seasonal touches**), `diffComputation`, and `fileTokenization` on `Gj.Web.Mobile`.
   - Enables `settingsSearch` across mobile/web and injects the `PEc` search combobox into the mobile Settings root screen (`text:"Settings"` or `isScreenVisible("Provide Feedback")` anchor).
4. **i18n Catalog Base Path Fix:** Strips trailing `/generated` from the `main.js` script base prefix (`aRe`) so `chrome.i18n.getMessage` catalogs fetch from `/i18n/<locale>.json` instead of `/generated/i18n/<locale>.json`.
5. **AdminControls Recovery (`AdminControlsContext`):** Extends the `fetchAdminControls()` 30 s retry condition to also retry when `accountFetchStatus === "failed"` (transient Doze/offline gRPC error `13`) and attaches `agy:network-online` + `agy:stream-recover` listeners alongside `focus` so plugins recover without restarting the app.

---

## 5. Native Android Bridge (`AndroidBridge`)

`AppHtmlInjector` injects strict CSP headers, `window.__APP_CONFIG__`, `window.__AG_ENDPOINTS__`, `window.__AG_CSRF__`, `window.__AG_HOST_THEME__`, `window.__AG_NATIVE_BRIDGE_TOKEN__`, and `./generated/patches/startup_ready.js`.

| Method | Signature | Purpose |
| :--- | :--- | :--- |
| `onUiReady` | `(token: string) => void` | Dismisses the native splash overlay on first meaningful DOM paint. |
| `onUiError` | `(token: string, message: string) => void` | Reports fatal startup JS errors to native logs and error UI. |
| `setTheme` | `(token: string, mode: string) => boolean` | Applies theme programmatically with token verification. |
| `setThemeByUser` | `(token: string, theme: string) => boolean` | Sends user-selected `light`/`dark` theme to update Android system bars. |
| `onVisualThemeChanged` | `(token: string, theme: string) => void` | Notifies Android of active CSS theme updates. |
| `getTheme` | `() => string` | Returns current host theme. |
| `isDesktopMode` | `() => boolean` | Returns current Desktop Mode state. |
| `setDesktopMode` | `(token: string, enabled: boolean) => void` | Switches WebView User-Agent and viewport layout (token-gated). |
| `relaunchApp` | `(token: string) => void` | Restarts `CoreServerService` in place and reloads the WebView once ready (token-gated). |
| `openDirectoryPicker` | `(token: string) => void` | Opens Android SAF folder picker for project selection (token-gated). |
| `saveBlob` | `(token, base64, filename, mime) => void` | Saves generated Base64 blobs safely via `FileDownloader` into Downloads. |
| `notifyAgentEvent` | `(token, type, title, body) => void` | Fires clickable background agent notifications when backgrounded. |
| `hasClipboardImage` | `(token) => boolean` | Checks clipboard `ClipDescription` MIME types without triggering Android 12+ paste toast. |
| `requestClipboardImagePaste` | `(token) => void` | Asynchronously decodes/downscales clipboard images into `window.__agPasteImage`. |
| `readClipboardImage` | `(token) => string` | Synchronous clipboard image JSON fallback. |
| `startGitHubDeviceAuth` | `(token, reqId, scope) => void` | Starts GitHub Device Flow (`POST https://github.com/login/device/code`) asynchronously and calls `window.__agGitHubDeviceAuthCallback(reqId, json)`. |
| `pollGitHubDeviceAuth` | `(token, reqId, deviceCode) => void` | Polls `https://github.com/login/oauth/access_token` asynchronously and delivers status/token via `window.__agGitHubDeviceAuthCallback(reqId, json)`. |
| `openGitHubDevicePage` | `(token, verificationUri) => boolean` | Opens GitHub's device verification page (locked to `https://github.com/login/device`) in the external browser. |
| `copyGitHubDeviceCode` | `(token, userCode) => boolean` | Copies the 8-character GitHub device code to Android's clipboard on the UI thread. |
| `deleteProjectFolder` | `(token, rawPath) => string` | Validates a local project path against strict allowlist/denylist rules, queues no-follow recursive deletion on a background executor, and returns JSON `{ok, path, error}`. |

---

## 6. Subsystems & Workers

- **Theme Engine:** `theme-bootstrap.js` sets initial colors synchronously before paint; `theme_sync.js` syncs dynamic theme changes via `MutationObserver`, `storage`, and `matchMedia`.
- **Mobile & Touch (`web_optimizations.js`, `touch_model_menu.js`):** Eliminates 300 ms tap delay, keeps `--agy-vvh` synced with `visualViewport` during IME opening, and synthesizes pointer/keyboard events for hover-based model submenus.
- **Core Transport (`bridge.core.js`):** Stubs `window.process`, rewrites ConnectRPC `/exa.*` fetches to `https://127.0.0.1:<enginePort>` with `x-codeium-csrf-token`, retries startup bursts (`fetchWithStartupRetry`), tracks long-lived server-streaming RPCs (`Stream*` and `SubscribeTo*` such as `SubscribeToMcpServerStates`, excluding `StreamAudioTranscription` and `SubscribeToPlugins` whose caller loop does not reconnect) with an internal `AbortController` + pass-through `ReadableStream` handle, and actively force-resets stalled streams on `agy:host-resume` / `agy:network-online` / `visibilitychange` (deferred if hidden) without aborting the caller's signal so `main.js` reconnects and hydrates completed state.
- **Workers & Audio:** Offloads PDF rendering (`pdf.worker.mjs`), Myers diff calculations (`diff_worker.js`), and 16 kHz microphone downsampling (`AudioWorkletProcessor`).

---

## 7. Audit Status & Remaining Hardening Targets

| Issue | Location | Status / Recommendation |
| :--- | :--- | :--- |
| Auto-build `web/` during APK packaging | `modules/builder/05_stage_assets.py` | **[Fixed]** Automatically runs `bash web/build.sh` before staging. |
| `src.manifest` leaked into APK assets | `modules/builder/05_stage_assets.py` | **[Fixed]** Excluded `"src.manifest"` in `web_ignore`. |
| Double IIFE wrapping | `web/build.sh`, `theme-bootstrap.js` | **[Fixed]** Added `is_already_iife` check in `build.sh`. |
| Android `/tmp` dependency | `web/build.sh` | **[Fixed]** Uses portable `${TMPDIR:-${HOME:-.}/.tmp}`. |
| Fragile regex patching on minified `main.js` | `web/patch_main.py` | Consider AST/structured checks on future upstream UI updates. |
| Static `'agy-standalone-token'` fallback | `web/src/core/csrf.js` | Generate random hex fallback when DOM/injected token is absent. |
| HTTP scheme in `?port=` discovery | `web/src/core/endpoints.js` | Normalize `ENDPOINTS.core_http` to `https://127.0.0.1:` to match TLS transport. |
| Fixed 70ms/260ms delays in touch submenu | `web/src/patches/touch_model_menu/` | Consider `MutationObserver` confirmation under heavy CPU load. |

---

## 8. Verification

```bash
bash web/tests/selftest.sh
```

Verifies isolated copy integrity, confirms upstream `web/main.js` SHA-256 stays unmodified, validates all generated bundles (`node --check`), checks there are no double-wrapped IIFEs, and runs Node.js behavioral checks covering `agy:host-resume` stalled-stream recovery (`Stream*` and `SubscribeToMcpServerStates`), `patches/mcp_auto_recovery.js` backoff/network-online recovery, `AdminControlsContext` `agy:network-online` retry injection in `generated/main.js`, `window.__agHandleBack()` + on-screen `mobile-back-to-home` 1-step back/long-press passthrough, `patches/web_optimizations.js` Plugins mobile/Flexbox CSS, `patches/github_device_auth.js` Device Flow, and `patches/agent_notify.js` native notification bridge.
