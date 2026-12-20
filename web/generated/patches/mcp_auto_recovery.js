(function(){
/**
 * patches/mcp_auto_recovery/install.js - Automatic MCP & plugin connection recovery.
 *
 * When Android Doze, network handoffs, or idle timeouts drop HTTP/SSE MCP sessions
 * or kill local stdio MCP workers, language_server leaves those servers in ERROR
 * until a manual refresh or app restart. This patch periodically and on resume /
 * network recovery inspects GetMcpServerStates and refreshes errored non-interactive
 * servers with per-server exponential backoff.
 */
var global = window;

var RECOVERY_BACKOFF_MS = [15000, 30000, 60000, 120000];
var PERIODIC_CHECK_MS = 45000;
var MIN_CHECK_GAP_MS = 4000;
var RESUME_DEBOUNCE_MS = 600;
var NETWORK_DEBOUNCE_MS = 800;

var inFlight = false;
var lastCheckAt = 0;
var debounceTimer = null;
var periodicTimer = null;
var initialized = false;
var serverBackoff = new Map(); // serverName -> { attempts, nextAt }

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

function clearServerBackoff(serverName) {
  if (serverName) serverBackoff.delete(serverName);
}

function resetAllBackoff() {
  serverBackoff.clear();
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
  serverBackoff.set(serverName, {
    attempts: attempts,
    nextAt: now + RECOVERY_BACKOFF_MS[idx]
  });
}

function rpcPost(method, body) {
  if (typeof global.fetch !== 'function') {
    return Promise.reject(new Error('fetch unavailable'));
  }
  return global.fetch('/exa.language_server_pb.LanguageServerService/' + method, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      'Connect-Protocol-Version': '1'
    },
    body: JSON.stringify(body || {})
  }).then(function (resp) {
    if (!resp || !resp.ok) {
      var code = resp ? resp.status : 0;
      throw new Error(method + ' HTTP ' + code);
    }
    return resp.json().catch(function () { return {}; });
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

function checkAndRecover(opts) {
  opts = opts || {};
  if (inFlight) return Promise.resolve({ skipped: 'in-flight' });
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

  return rpcPost('GetMcpServerStates', {}).then(function (data) {
    var states = Array.isArray(data && data.states) ? data.states : [];
    var nowAfter = Date.now();
    var toRefresh = [];

    for (var i = 0; i < states.length; i++) {
      var st = states[i];
      var name = extractServerName(st);
      if (!name) continue;
      if (isReadyStatus(st.status) || isPendingStatus(st.status)) {
        clearServerBackoff(name);
        continue;
      }
      if (!isErrorStatus(st.status)) continue;
      if (needsInteractiveAuth(st)) continue;
      if (shouldAttemptServer(name, nowAfter)) {
        toRefresh.push(name);
      }
    }

    if (toRefresh.length === 0) {
      return { checked: states.length, refreshed: [] };
    }

    var chain = Promise.resolve();
    var refreshed = [];
    toRefresh.forEach(function (name) {
      chain = chain.then(function () {
        recordServerAttempt(name, Date.now());
        return rpcPost('RefreshMcpServers', { shallow: false, serverName: name })
          .then(function () {
            refreshed.push(name);
          })
          .catch(function () {
            // Leave backoff recorded; next cycle or network recovery retries cleanly.
          });
      });
    });

    return chain.then(function () {
      return { checked: states.length, refreshed: refreshed };
    });
  }).catch(function (err) {
    return { error: err ? String(err.message || err) : 'unknown' };
  }).then(function (result) {
    inFlight = false;
    return result;
  });
}

function scheduleCheck(delayMs, opts) {
  if (debounceTimer) {
    clearTimeout(debounceTimer);
    debounceTimer = null;
  }
  debounceTimer = setTimeout(function () {
    debounceTimer = null;
    checkAndRecover(opts);
  }, typeof delayMs === 'number' ? delayMs : 0);
}

function install() {
  if (initialized) return;
  initialized = true;

  if (typeof global.addEventListener === 'function') {
    global.addEventListener('agy:network-online', function () {
      scheduleCheck(NETWORK_DEBOUNCE_MS, { force: true, resetBackoff: true, allowHidden: true });
    });
    global.addEventListener('agy:host-resume', function () {
      scheduleCheck(RESUME_DEBOUNCE_MS, { force: true, resetBackoff: true });
    });
    global.addEventListener('agy:stream-recover', function () {
      scheduleCheck(RESUME_DEBOUNCE_MS, { force: true });
    });
    global.addEventListener('focus', function () {
      scheduleCheck(RESUME_DEBOUNCE_MS, {});
    });
    global.addEventListener('online', function () {
      scheduleCheck(NETWORK_DEBOUNCE_MS, { force: true, resetBackoff: true, allowHidden: true });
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
