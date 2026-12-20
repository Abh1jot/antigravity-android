(function(){
/**
 * patches/mcp_auto_recovery/install.js - Automatic MCP & plugin connection recovery.
 *
 * When Android Doze, network handoffs, or idle timeouts drop HTTP/SSE MCP sessions
 * or kill local stdio MCP workers, language_server leaves those servers in ERROR
 * until a manual refresh or app restart. This patch periodically and on resume /
 * network recovery inspects GetMcpServerStates and refreshes errored non-interactive
 * servers with per-server exponential backoff and native host coordination.
 */
var global = window;

var RECOVERY_BACKOFF_MS = [15000, 30000, 60000, 120000];
var PERIODIC_CHECK_MS = 45000;
var MIN_CHECK_GAP_MS = 4000;
var RESUME_DEBOUNCE_MS = 600;
var NETWORK_DEBOUNCE_MS = 800;
var RPC_TIMEOUT_MS = 12000;
var MAX_BACKOFF_ENTRIES = 128;
var MAX_BACKOFF_AGE_MS = 600000;

var inFlight = false;
var lastCheckAt = 0;
var debounceTimer = null;
var pendingDebounceOpts = null;
var pendingFollowUpOpts = null;
var periodicTimer = null;
var initialized = false;
var wasBrowserOffline = false;
var serverBackoff = new Map(); // serverName -> { attempts, nextAt, updatedAt }

function isErrorStatus(status) {
  return status === 3 || status === 'MCP_SERVER_STATUS_ERROR' || status === 'ERROR';
}

function isReadyStatus(status) {
  return status === 2 || status === 'MCP_SERVER_STATUS_READY' || status === 'READY';
}

function isPendingStatus(status) {
  return status === 1 || status === 'MCP_SERVER_STATUS_PENDING' || status === 'PENDING';
}

function extractServerName(state) {
  if (!state || typeof state !== 'object') return '';
  if (state.spec && typeof state.spec.serverName === 'string' && state.spec.serverName) {
    return state.spec.serverName;
  }
  if (typeof state.serverName === 'string' && state.serverName) {
    return state.serverName;
  }
  if (typeof state.name === 'string' && state.name) {
    return state.name;
  }
  return '';
}

function needsInteractiveAuth(state) {
  if (!state || typeof state !== 'object') return false;
  if (state.needsPluginSignIn) return true;
  if (state.authUrl && !state.hasAuthToken) return true;
  return false;
}

function nativeBridgeToken() {
  return typeof global.__AG_NATIVE_BRIDGE_TOKEN__ === 'string'
    ? global.__AG_NATIVE_BRIDGE_TOKEN__
    : '';
}

function hasNativeCoordinator() {
  return Boolean(
    global.Android
      && typeof global.Android.tryClaimMcpRefresh === 'function'
      && typeof global.Android.releaseMcpRefresh === 'function'
      && typeof global.Android.markMcpServerReady === 'function'
      && typeof global.Android.resetMcpBackoff === 'function'
  );
}

function clearServerBackoff(serverName) {
  if (!serverName) return;
  serverBackoff.delete(serverName);
  if (hasNativeCoordinator()) {
    try {
      global.Android.markMcpServerReady(nativeBridgeToken(), serverName);
    } catch (ignored) {}
  }
}

function resetAllBackoff() {
  serverBackoff.clear();
  if (hasNativeCoordinator()) {
    try {
      global.Android.resetMcpBackoff(nativeBridgeToken());
    } catch (ignored) {}
  }
}

function pruneBackoff(seenNames, now) {
  serverBackoff.forEach(function (entry, name) {
    var stale = !entry || (now - entry.updatedAt) > MAX_BACKOFF_AGE_MS;
    var removed = seenNames && !seenNames.has(name);
    if (stale || removed) {
      serverBackoff.delete(name);
    }
  });
  while (serverBackoff.size > MAX_BACKOFF_ENTRIES) {
    var oldestKey = serverBackoff.keys().next().value;
    if (oldestKey === undefined) break;
    serverBackoff.delete(oldestKey);
  }
}

function shouldAttemptServer(serverName, now) {
  if (!serverName) return false;
  var entry = serverBackoff.get(serverName);
  if (!entry) return true;
  return now >= entry.nextAt;
}

function recordServerAttempt(serverName, now) {
  var prev = serverBackoff.get(serverName);
  var attempts = prev ? prev.attempts + 1 : 1;
  var idx = Math.min(attempts - 1, RECOVERY_BACKOFF_MS.length - 1);
  // Delete and re-insert so Map iteration order tracks oldest->newest.
  serverBackoff.delete(serverName);
  serverBackoff.set(serverName, {
    attempts: attempts,
    nextAt: now + RECOVERY_BACKOFF_MS[idx],
    updatedAt: now
  });
  while (serverBackoff.size > MAX_BACKOFF_ENTRIES) {
    var oldestKey = serverBackoff.keys().next().value;
    if (oldestKey === undefined) break;
    serverBackoff.delete(oldestKey);
  }
}

function tryClaimRefresh(serverName, now) {
  if (hasNativeCoordinator()) {
    try {
      return Boolean(global.Android.tryClaimMcpRefresh(nativeBridgeToken(), serverName));
    } catch (ignored) {
      // Fall back to local coordination below if bridge call throws.
    }
  }
  if (!shouldAttemptServer(serverName, now)) {
    return false;
  }
  recordServerAttempt(serverName, now);
  return true;
}

function releaseRefresh(serverName) {
  if (hasNativeCoordinator()) {
    try {
      global.Android.releaseMcpRefresh(nativeBridgeToken(), serverName);
    } catch (ignored) {}
  }
}

function mergeOpts(base, extra) {
  var a = base || {};
  var b = extra || {};
  return {
    force: Boolean(a.force || b.force),
    resetBackoff: Boolean(a.resetBackoff || b.resetBackoff),
    allowHidden: Boolean(a.allowHidden || b.allowHidden),
    allowOffline: Boolean(a.allowOffline || b.allowOffline)
  };
}

function rpcPost(method, body) {
  if (typeof global.fetch !== 'function') {
    return Promise.reject(new Error('fetch unavailable'));
  }
  var AbortCtrl = typeof global.AbortController === 'function' ? global.AbortController : null;
  var controller = AbortCtrl ? new AbortCtrl() : null;
  var timerId = null;
  var timedOut = false;

  var timeoutPromise = new Promise(function (_, reject) {
    if (typeof setTimeout !== 'function') return;
    timerId = setTimeout(function () {
      timedOut = true;
      if (controller) {
        try { controller.abort(); } catch (ignored) {}
      }
      reject(new Error(method + ' timed out'));
    }, RPC_TIMEOUT_MS);
  });

  var fetchOpts = {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      'Connect-Protocol-Version': '1'
    },
    body: JSON.stringify(body || {})
  };
  if (controller) {
    fetchOpts.signal = controller.signal;
  }

  var workPromise = Promise.resolve().then(function () {
    return global.fetch('/exa.language_server_pb.LanguageServerService/' + method, fetchOpts);
  }).then(function (resp) {
    if (timedOut) throw new Error(method + ' timed out');
    if (!resp || !resp.ok) {
      var code = resp ? resp.status : 0;
      throw new Error(method + ' HTTP ' + code);
    }
    return resp.json().catch(function () { return {}; });
  });

  return Promise.race([workPromise, timeoutPromise]).then(function (data) {
    if (timerId !== null && typeof clearTimeout === 'function') {
      clearTimeout(timerId);
    }
    return data;
  }, function (err) {
    if (timerId !== null && typeof clearTimeout === 'function') {
      clearTimeout(timerId);
    }
    throw err;
  });
}

function isOnline() {
  if (typeof global.navigator === 'object' && global.navigator && global.navigator.onLine === false) {
    return false;
  }
  return true;
}

function isDocumentHidden() {
  return typeof document === 'object' && document && document.visibilityState === 'hidden';
}

function runCheckOnce(opts) {
  return rpcPost('GetMcpServerStates', {}).then(function (data) {
    var states = Array.isArray(data && data.states) ? data.states : [];
    var nowAfter = Date.now();
    var seenNames = new Set();
    var toRefresh = [];

    for (var i = 0; i < states.length; i++) {
      var st = states[i];
      var name = extractServerName(st);
      if (!name) continue;
      seenNames.add(name);
      if (isReadyStatus(st.status)) {
        clearServerBackoff(name);
        continue;
      }
      if (isPendingStatus(st.status)) {
        // Keep existing backoff while pending so PENDING -> ERROR retains cooldown.
        continue;
      }
      if (!isErrorStatus(st.status)) continue;
      if (needsInteractiveAuth(st)) continue;
      if (shouldAttemptServer(name, nowAfter)) {
        toRefresh.push(name);
      }
    }

    pruneBackoff(seenNames, nowAfter);

    if (toRefresh.length === 0) {
      return { checked: states.length, refreshed: [] };
    }

    var chain = Promise.resolve();
    var refreshed = [];
    toRefresh.forEach(function (name) {
      chain = chain.then(function () {
        if (!tryClaimRefresh(name, Date.now())) {
          return;
        }
        return rpcPost('RefreshMcpServers', { shallow: false, serverName: name })
          .then(function () {
            refreshed.push(name);
          })
          .catch(function () {
            // Leave backoff recorded; next cycle or network recovery retries cleanly.
          })
          .then(function () {
            releaseRefresh(name);
          });
      });
    });

    return chain.then(function () {
      return { checked: states.length, refreshed: refreshed };
    });
  }).catch(function (err) {
    return { error: err ? String(err.message || err) : 'unknown' };
  });
}

function checkAndRecover(opts) {
  opts = opts || {};
  if (inFlight) {
    pendingFollowUpOpts = mergeOpts(pendingFollowUpOpts, opts);
    return Promise.resolve({ skipped: 'in-flight', queued: true });
  }
  if (!opts.allowHidden && isDocumentHidden()) {
    return Promise.resolve({ skipped: 'hidden' });
  }
  if (!opts.allowOffline && !isOnline()) {
    return Promise.resolve({ skipped: 'offline' });
  }
  var now = Date.now();
  if (!opts.force && now - lastCheckAt < MIN_CHECK_GAP_MS) {
    return Promise.resolve({ skipped: 'throttled' });
  }
  if (opts.resetBackoff) {
    resetAllBackoff();
  }

  inFlight = true;
  lastCheckAt = now;

  return runCheckOnce(opts).then(function (result) {
    inFlight = false;
    if (pendingFollowUpOpts) {
      var nextOpts = pendingFollowUpOpts;
      pendingFollowUpOpts = null;
      return checkAndRecover(nextOpts).then(function () {
        return result;
      });
    }
    return result;
  });
}

function scheduleCheck(delayMs, opts) {
  pendingDebounceOpts = mergeOpts(pendingDebounceOpts, opts);
  if (debounceTimer) {
    clearTimeout(debounceTimer);
    debounceTimer = null;
  }
  debounceTimer = setTimeout(function () {
    debounceTimer = null;
    var nextOpts = pendingDebounceOpts || {};
    pendingDebounceOpts = null;
    checkAndRecover(nextOpts);
  }, typeof delayMs === 'number' ? delayMs : 0);
}

function install() {
  if (initialized) return;
  initialized = true;
  wasBrowserOffline = !isOnline();

  if (typeof global.addEventListener === 'function') {
    global.addEventListener('offline', function () {
      wasBrowserOffline = true;
    });
    global.addEventListener('agy:network-online', function () {
      wasBrowserOffline = false;
      scheduleCheck(NETWORK_DEBOUNCE_MS, { force: true, resetBackoff: true, allowHidden: true });
    });
    global.addEventListener('agy:host-resume', function () {
      scheduleCheck(RESUME_DEBOUNCE_MS, { force: true });
    });
    global.addEventListener('agy:stream-recover', function () {
      scheduleCheck(RESUME_DEBOUNCE_MS, { force: true });
    });
    global.addEventListener('focus', function () {
      scheduleCheck(RESUME_DEBOUNCE_MS, {});
    });
    global.addEventListener('online', function () {
      var reset = wasBrowserOffline;
      wasBrowserOffline = false;
      scheduleCheck(NETWORK_DEBOUNCE_MS, { force: true, resetBackoff: reset, allowHidden: reset });
    });
  }

  if (typeof document === 'object' && document && typeof document.addEventListener === 'function') {
    document.addEventListener('visibilitychange', function () {
      if (document.visibilityState === 'visible') {
        scheduleCheck(RESUME_DEBOUNCE_MS, {});
      }
    });
  }

  if (typeof setInterval === 'function') {
    periodicTimer = setInterval(function () {
      if (!isDocumentHidden()) {
        checkAndRecover({});
      }
    }, PERIODIC_CHECK_MS);
  }
}

install();

global.__AG_MCP_RECOVERY__ = {
  checkAndRecover: checkAndRecover,
  resetBackoff: resetAllBackoff,
  getBackoffSize: function () { return serverBackoff.size; }
};


})();
