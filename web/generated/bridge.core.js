(function(){
/**
 * core/namespace.js - bridge.core bundle scope.
 *
 * Runs first in the bridge.core.js IIFE. Declares the shared scope every other
 * core fragment attaches to: `global`, `CONFIG`, `VERSION`, `warn`, plus the
 * idempotency guard. Window globals stay compatible with the original
 * (`window.__agBridgeCore` is the public API, `window.__AG_BRIDGE_CORE__` the
 * guard).
 */
'use strict';

var AG = (window.__agCore = window.__agCore || {});

if (window.__AG_BRIDGE_CORE__) return;
window.__AG_BRIDGE_CORE__ = true;

var global = window;
var VERSION = '1.0.0';

// Live config: filled by config.js, then kept in sync by csrf.js/endpoints.js.
var CONFIG = window.__APP_CONFIG__ || {};

function warn(where, err) {
  try {
    console.warn('[AGY bridge.core] ' + where + ':', err && err.message ? err.message : err);
  } catch (e) {}
}

/**
 * core/polyfills-process.js - window.process polyfill.
 *
 * main.js assumes an Electron-ish `process`. Provide a POSIX-shaped stub
 * without clobbering a real one.
 */
try {
  if (!window.process || typeof window.process !== 'object') window.process = {};
  var p = window.process;
  if (!p.platform) p.platform = 'linux';
  if (!p.arch) p.arch = 'arm64';
  if (!p.type) p.type = 'renderer';
  p.browser = p.browser !== undefined ? p.browser : true;
  if (!p.env || typeof p.env !== 'object') p.env = {};
  if (!p.versions || typeof p.versions !== 'object') p.versions = {};
  if (typeof p.cwd !== 'function') p.cwd = function () { return CONFIG.workspaceRoot || '/'; };
  if (typeof p.nextTick !== 'function') {
    p.nextTick = function (cb) {
      var args = Array.prototype.slice.call(arguments, 1);
      if (typeof queueMicrotask === 'function') queueMicrotask(function () { cb.apply(null, args); });
      else Promise.resolve().then(function () { cb.apply(null, args); });
    };
  }
} catch (e) { warn('process polyfill', e); }

/**
 * core/config.js - window.__APP_CONFIG__ fill.
 *
 * Fill only missing keys, then publish the merged object back and rebind
 * CONFIG so later fragments see the resolved values.
 */
var appConfig = {
  productName: 'Antigravity',
  appName: 'AGY',
  appVersion: VERSION,
  version: VERSION,
  isStandalone: true,
  platform: 'android',
  arch: 'arm64',
  enginePort: null,
  engineReady: false,
  apiPrefix: '',
  csrfToken: '',
  workspaceRoot: (CONFIG.workspaceRoot || (window.process && window.process.env && window.process.env.HOME) || '/storage/emulated/0'),
  activeCascadeId: null,
  devMode: false
};

try {
  var injected = window.__APP_CONFIG__ || {};
  for (var k in injected) {
    if (Object.prototype.hasOwnProperty.call(injected, k)) appConfig[k] = injected[k];
  }
  window.__APP_CONFIG__ = appConfig;
  CONFIG = appConfig;
} catch (e) { warn('__APP_CONFIG__', e); }

/**
 * core/csrf.js - CSRF token resolution and cookie sync.
 *
 * Sources (first hit wins): explicit global, meta tag, generated fallback.
 * Publishes `csrfToken`/`csrf_token` cookies that main.js and native read.
 */
function readCsrf() {
  try {
    if (window.__AG_CSRF__) return String(window.__AG_CSRF__);
    var m = document.querySelector('meta[name="csrf-token"], meta[name="csrfToken"]');
    if (m && m.getAttribute('content')) return m.getAttribute('content');
  } catch (e) {}
  return CONFIG.csrfToken || 'agy-standalone-token';
}

function syncCsrf() {
  var token = readCsrf();
  CONFIG.csrfToken = token;
  CONFIG.csrf_token = token;
  try {
    if (document && document.cookie !== undefined) {
      document.cookie = 'csrfToken=' + token + '; path=/; SameSite=Lax';
      document.cookie = 'csrf_token=' + token + '; path=/; SameSite=Lax';
    }
  } catch (e) {}
  return token;
}

syncCsrf();

/**
 * core/endpoints.js - endpoint discovery + core origin resolution.
 *
 * Endpoints come from window.__AG_ENDPOINTS__ or the ?endpoints= query param.
 * `baseOrigin()` prefers a full injected URL, then a bare port mapped to
 * https. Also owns the CSRF header/query helpers shared with fetch-rewrite.
 */
function parseEndpointSpec(raw) {
  var out = {};
  if (!raw) return out;
  if (typeof raw === 'object') {
    for (var k in raw) { if (Object.prototype.hasOwnProperty.call(raw, k)) out[k] = String(raw[k]); }
    return out;
  }
  var s = String(raw).trim();
  if (!s) return out;
  // base64(JSON) or raw JSON
  if (s.charAt(0) === '{') {
    try { return parseEndpointSpec(JSON.parse(s)); } catch (e) {}
  }
  if (/^[A-Za-z0-9+/=]+$/.test(s) && s.length % 4 === 0) {
    try {
      var decoded = global.atob ? global.atob(s) : '';
      if (decoded && decoded.charAt(0) === '{') return parseEndpointSpec(JSON.parse(decoded));
    } catch (e) {}
  }
  // k=v,k2=v2  or k=v&k2=v2
  s.split(/[&,]/).forEach(function (pair) {
    var i = pair.indexOf('=');
    if (i > 0) {
      var k = decodeURIComponent(pair.slice(0, i).trim());
      var v = decodeURIComponent(pair.slice(i + 1).trim());
      if (k) out[k] = v;
    }
  });
  return out;
}

var ENDPOINTS = {};
try {
  ENDPOINTS = parseEndpointSpec(global.__AG_ENDPOINTS__);
  if (global.location && global.location.search) {
    var qp = new URLSearchParams(global.location.search);
    var q = qp.get('endpoints') || qp.get('ag_endpoints');
    if (q) {
      var fromQuery = parseEndpointSpec(q);
      for (var qk in fromQuery) { if (Object.prototype.hasOwnProperty.call(fromQuery, qk)) ENDPOINTS[qk] = fromQuery[qk]; }
    }
    var port = qp.get('port') || qp.get('enginePort');
    if (port) { ENDPOINTS.core_http = 'http://127.0.0.1:' + port; ENDPOINTS.enginePort = port; }
  }
} catch (e) { warn('endpoint parse', e); }
global.__AG_ENDPOINTS__ = ENDPOINTS;

function endpoint(name) {
  if (!name) return null;
  if (ENDPOINTS[name]) return ENDPOINTS[name];
  if (name === 'core' || name === 'core_http' || name === 'engine') return baseOrigin();
  return null;
}

function setEndpoint(name, value) {
  if (!name || value === undefined || value === null) return;
  ENDPOINTS[name] = String(value);
  global.__AG_ENDPOINTS__ = ENDPOINTS;
  return ENDPOINTS[name];
}

// The base origin of the core server. Prefer full injected URLs (the core
// serves ConnectRPC over TLS) over a bare port, which must map to https.
function baseOrigin() {
  if (CONFIG.engineBaseUrl) return String(CONFIG.engineBaseUrl).replace(/\/$/, '');
  if (ENDPOINTS.core) return String(ENDPOINTS.core).replace(/\/$/, '');
  if (ENDPOINTS.core_https) return String(ENDPOINTS.core_https).replace(/\/$/, '');
  if (CONFIG.apiPrefix) return String(CONFIG.apiPrefix).replace(/\/$/, '');
  if (ENDPOINTS.core_http) return String(ENDPOINTS.core_http).replace(/\/$/, '');
  if (CONFIG.enginePort) return 'https://127.0.0.1:' + CONFIG.enginePort;
  if (ENDPOINTS.enginePort) return 'https://127.0.0.1:' + ENDPOINTS.enginePort;
  return '';
}

function coreBase() {
  var p = (CONFIG.enginePort || ENDPOINTS.enginePort || (global.__APP_CONFIG__ && global.__APP_CONFIG__.enginePort) || (global.__AG_ENDPOINTS__ && global.__AG_ENDPOINTS__.enginePort) || 45157);
  return (baseOrigin() || ('https://127.0.0.1:' + p)).replace(/\/$/, '');
}

function ensureCsrf(headers) {
  try {
    if (headers && typeof headers.set === 'function'
        && typeof headers.has === 'function'
        && !headers.has('x-codeium-csrf-token')) {
      headers.set('x-codeium-csrf-token', syncCsrf());
    }
  } catch (e) {}
  return headers;
}

function appendCsrfQuery(url) {
  try {
    if (url.indexOf('csrf_token=') === -1) {
      url += (url.indexOf('?') === -1 ? '?' : '&')
          + 'csrf_token=' + encodeURIComponent(syncCsrf());
    }
  } catch (e) {}
  return url;
}

/**
 * core/fetch-rewrite.js - file:// WebView -> core origin fetch rewrite.
 *
 * The WebView loads from file:///android_asset/web/, so main.js builds its
 * transport from window.location.origin ("file://") and the Connect/grpc-web
 * transport then fetches e.g.
 *   file://exa.language_server_pb.languageserverservice/Method
 * which the WebView rejects: URL scheme "file" is not supported.
 *
 * Rewrite file:// or relative ConnectRPC URLs onto the core origin, preserving
 * method/headers/body and attaching the CSRF token. Idempotent and a no-op for
 * non-RPC / already-absolute http(s) URLs.
 *
 * The original periodic HEAD ping is not ported (it referenced an undefined
 * helper; see docs/DEADCODE.md).
 */
var RPC_MARKERS = ['exa.language_server_pb.', 'exa.host_bridge_pb.', '/exa.'];

// RPC path (no leading slash) when `url` is a file:// or relative ConnectRPC
// URL; null for anything else (http(s), blob, data, static assets).
function rpcPathFrom(url) {
  if (!url) return null;
  var s = String(url);
  if (/^(https?|blob|data|wss?|chrome-extension):/i.test(s)) return null;
  var best = -1;
  for (var i = 0; i < RPC_MARKERS.length; i++) {
    var at = s.indexOf(RPC_MARKERS[i]);
    if (at >= 0 && (best === -1 || at < best)) best = at;
  }
  if (best === -1) return null;
  return s.slice(best).replace(/^\/+/, '') || null;
}

function installFetchRewrite() {
  if (global.__AG_FETCH_REWRITE__ || typeof global.fetch !== 'function') return;
  var origFetch = global.fetch.bind(global);

  function fetchWithStartupRetry(u, opts, retries) {
    return origFetch(u, opts).catch(function (err) {
      if (retries > 0) {
        return new Promise(function (resolve) {
          setTimeout(function () {
            resolve(fetchWithStartupRetry(u, opts, retries - 1));
          }, 120);
        });
      }
      throw err;
    });
  }

  global.fetch = function (resource, init) {
    try {
      // Request object: rebuild against the core origin, keep method/body.
      if (resource && typeof resource === 'object' && typeof resource.url === 'string') {
        var rpath = rpcPathFrom(resource.url);
        if (rpath) {
          try {
            var targetUrl = appendCsrfQuery(coreBase() + '/' + rpath);
            var reqMethod = resource.method || (init && init.method) || 'POST';
            var reqHeaders = new Headers(resource.headers || (init && init.headers) || {});
            ensureCsrf(reqHeaders);

            var bodyPromise;
            if (init && init.body !== undefined) {
              bodyPromise = Promise.resolve(init.body);
            } else {
              try {
                bodyPromise = resource.clone().arrayBuffer().then(function (buf) {
                  return buf.byteLength > 0 ? buf : undefined;
                }).catch(function () { return undefined; });
              } catch (e) {
                bodyPromise = Promise.resolve(undefined);
              }
            }

            return bodyPromise.then(function (bodyData) {
              var nextOpts = {
                method: reqMethod,
                headers: reqHeaders,
                body: bodyData,
                credentials: 'omit'
              };
              return fetchWithStartupRetry(targetUrl, nextOpts, 30);
            });
          } catch (e) { warn('fetch rewrite (Request)', e); }
        }
        return origFetch(resource, init);
      }

      // String URL: the Connect/grpc-web transport's common path.
      if (typeof resource === 'string') {
        var path = rpcPathFrom(resource);
        if (path) {
          var url = appendCsrfQuery(coreBase() + '/' + path);
          var headers = new Headers((init && init.headers) || {});
          ensureCsrf(headers);
          var next = {};
          if (init) {
            for (var k in init) {
              if (Object.prototype.hasOwnProperty.call(init, k)) next[k] = init[k];
            }
          }
          next.headers = headers;

          return fetchWithStartupRetry(url, next, 30);
        }
      }
    } catch (e) { warn('fetch rewrite', e); }
    return origFetch(resource, init);
  };
  global.__AG_FETCH_REWRITE__ = true;
}

installFetchRewrite();

/**
 * core/dialog-bridge.js - bridges window.dialog.showOpenDialog() to Android's
 * native ACTION_OPEN_DOCUMENT_TREE folder picker (AndroidBridge.openDirectoryPicker).
 */
'use strict';

(function installDialogBridge() {
  var pendingResolve = null;

  window.__onDirectoryPicked = function (path) {
    var resolve = pendingResolve;
    pendingResolve = null;
    if (typeof resolve === 'function') {
      resolve(typeof path === 'string' && path.length > 0 ? path : null);
    }
  };

  function showOpenDialog() {
    var bridge = window.Android || window.AndroidBridge;
    if (!bridge || typeof bridge.openDirectoryPicker !== 'function') {
      return Promise.resolve(null);
    }
    if (typeof pendingResolve === 'function') {
      var prev = pendingResolve;
      pendingResolve = null;
      prev(null);
    }
    return new Promise(function (resolve) {
      pendingResolve = resolve;
      try {
        bridge.openDirectoryPicker();
      } catch (e) {
        pendingResolve = null;
        resolve(null);
      }
    });
  }

  var existing = window.dialog && typeof window.dialog === 'object' ? window.dialog : {};
  if (typeof existing.showOpenDialog !== 'function') {
    existing.showOpenDialog = showOpenDialog;
  }
  window.dialog = existing;
})();

/**
 * core/notification-bridge.js - bridges browser window.Notification to native
 * Android notifications (AndroidBridge.notifyAgentEvent) so WebNotificationService
 * works inside Android WebView without an OS-unsupported Web Notification prompt.
 */
(function installNotificationBridge() {
  function AgyNotification(title, options) {
    options = options && typeof options === 'object' ? options : {};
    this.title = title == null ? 'Antigravity' : String(title);
    this.body = options.body == null ? '' : String(options.body);
    this.tag = options.tag == null ? '' : String(options.tag);
    this.silent = !!options.silent;
    this.onclick = null;
    this.onclose = null;
    this.onerror = null;
    this.onshow = null;

    try {
      var bridge = window.Android || window.AndroidBridge;
      var token = window.__AG_NATIVE_BRIDGE_TOKEN__ || '';
      if (bridge && typeof bridge.notifyAgentEvent === 'function' && token) {
        bridge.notifyAgentEvent(token, this.title, this.body, this.tag, this.silent);
      }
    } catch (e) {}
  }

  AgyNotification.prototype.close = function () {};
  AgyNotification.permission = 'granted';
  AgyNotification.maxActions = 0;
  AgyNotification.requestPermission = function (callback) {
    if (typeof callback === 'function') {
      try { callback('granted'); } catch (e) {}
    }
    return Promise.resolve('granted');
  };

  window.Notification = AgyNotification;
})();

/**
 * core/native-os-bridge.js - connects native Android OS features (Quick Settings
 * tiles, dynamic shortcuts, Share Sheet, Ask Antigravity, Notification deep
 * links, Voice Dictation, and Haptic feedback) to the Antigravity Web UI.
 */
(function installNativeOsBridge() {
  var MIC_BTN_CLASS = 'agy-native-mic-btn';
  var MAX_RETRIES = 15;
  var RETRY_DELAY_MS = 200;

  function getBridge() {
    return window.Android || window.AndroidBridge || null;
  }

  function getToken() {
    return window.__AG_NATIVE_BRIDGE_TOKEN__ || '';
  }

  function triggerHaptic(style) {
    try {
      var bridge = getBridge();
      if (bridge && typeof bridge.haptic === 'function') {
        bridge.haptic(style || 'light');
      }
    } catch (e) {}
  }

  function findComposer() {
    var box = document.getElementById('antigravity.agentSidePanelInputBox')
      || document.querySelector('[data-testid="agent-input-box"]');
    if (box) {
      var editable = box.querySelector('[contenteditable="true"]');
      if (editable) return editable;
      var ta = box.querySelector('textarea');
      if (ta) return ta;
    }
    var fallbacks = document.querySelectorAll('[contenteditable="true"], textarea');
    for (var i = fallbacks.length - 1; i >= 0; i--) {
      var el = fallbacks[i];
      var rect = el.getBoundingClientRect ? el.getBoundingClientRect() : null;
      if (rect && rect.width > 40 && rect.height > 16) {
        return el;
      }
    }
    return null;
  }

  function insertTextIntoComposer(text, appendWithSpace) {
    var composer = findComposer();
    if (!composer) return false;
    try {
      composer.focus();
      var value = String(text || '');
      if (composer.tagName === 'TEXTAREA' || composer.tagName === 'INPUT') {
        var existing = composer.value || '';
        var next = appendWithSpace && existing && !/\s$/.test(existing)
          ? existing + ' ' + value
          : (appendWithSpace ? existing + value : value);
        composer.value = next;
        composer.dispatchEvent(new Event('input', { bubbles: true }));
        return true;
      }

      // Lexical / contenteditable composer
      var currentText = (composer.innerText || composer.textContent || '').trim();
      var payload = appendWithSpace && currentText.length > 0 ? ' ' + value : value;
      var sel = window.getSelection ? window.getSelection() : null;
      if (sel) {
        var range = document.createRange();
        range.selectNodeContents(composer);
        range.collapse(false);
        sel.removeAllRanges();
        sel.addRange(range);
      }
      var inserted = false;
      if (document.execCommand) {
        try { inserted = document.execCommand('insertText', false, payload); } catch (e) {}
      }
      if (!inserted) {
        composer.textContent = appendWithSpace && currentText.length > 0
          ? currentText + payload
          : value;
        composer.dispatchEvent(new Event('input', { bubbles: true }));
      }
      return true;
    } catch (e) {
      return false;
    }
  }

  function retry(fn, attemptsLeft) {
    if (fn()) return;
    if (attemptsLeft <= 0) return;
    setTimeout(function () { retry(fn, attemptsLeft - 1); }, RETRY_DELAY_MS);
  }

  function clickNewConversation() {
    var buttons = document.querySelectorAll('button, [role="button"], a');
    for (var i = 0; i < buttons.length; i++) {
      var btn = buttons[i];
      var label = ((btn.getAttribute('aria-label') || '') + ' '
        + (btn.getAttribute('title') || '')).toLowerCase();
      if (label.indexOf('new conversation') !== -1 || label.indexOf('new chat') !== -1) {
        btn.click();
        return true;
      }
    }
    var composer = findComposer();
    if (composer) {
      composer.focus();
      return true;
    }
    return false;
  }

  function openConversationById(cascadeId) {
    if (!cascadeId) return true;
    var escaped = cascadeId.replace(/"/g, '\\"');
    var target = document.querySelector('[data-cascade-id="' + escaped + '"]');
    if (target) {
      target.click();
      return true;
    }
    return false;
  }

  function requestVoiceInput() {
    var bridge = getBridge();
    var token = getToken();
    if (bridge && typeof bridge.startVoiceInput === 'function' && token) {
      triggerHaptic('medium');
      try { bridge.startVoiceInput(token); } catch (e) {}
      return true;
    }
    return false;
  }

  window.__agHandleNativeAction = function (action) {
    if (!action || typeof action !== 'object') return;
    var type = action.type || '';
    if (type === 'prefill_prompt' && action.text) {
      retry(function () {
        return insertTextIntoComposer(action.text, false);
      }, MAX_RETRIES);
    } else if (type === 'new_run') {
      triggerHaptic('light');
      retry(clickNewConversation, MAX_RETRIES);
    } else if (type === 'voice_run') {
      retry(function () {
        var composer = findComposer();
        if (composer) composer.focus();
        return !!composer;
      }, 6);
    } else if (type === 'open_conversation' && action.cascadeId) {
      retry(function () {
        return openConversationById(action.cascadeId);
      }, MAX_RETRIES);
    }
  };

  window.__agOnNativeVoiceResult = function (text, autoSubmit) {
    if (!text) return;
    retry(function () {
      var ok = insertTextIntoComposer(text, true);
      if (ok) {
        triggerHaptic('confirm');
        if (autoSubmit) {
          var box = document.getElementById('antigravity.agentSidePanelInputBox')
            || document.querySelector('[data-testid="agent-input-box"]');
          if (box) {
            var sendBtn = box.querySelector('button[aria-label*="Send" i], button[type="submit"]');
            if (sendBtn && !sendBtn.disabled) sendBtn.click();
          }
        }
      }
      return ok;
    }, MAX_RETRIES);
  };

  function injectMicButton() {
    var bridge = getBridge();
    if (!bridge || typeof bridge.startVoiceInput !== 'function') return;
    if (document.documentElement.classList.contains('ag-desktop-mode')) return;

    var box = document.getElementById('antigravity.agentSidePanelInputBox')
      || document.querySelector('[data-testid="agent-input-box"]');
    if (!box || box.querySelector('.' + MIC_BTN_CLASS)) return;

    var btn = document.createElement('button');
    btn.type = 'button';
    btn.className = MIC_BTN_CLASS;
    btn.setAttribute('aria-label', 'Voice input');
    btn.setAttribute('title', 'Voice input');
    btn.innerHTML =
      '<svg width="16" height="16" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">'
      + '<path d="M12 14c1.66 0 3-1.34 3-3V5c0-1.66-1.34-3-3-3S9 3.34 9 5v6c0 1.66 1.34 3 3 3z"/>'
      + '<path d="M17 11c0 2.76-2.24 5-5 5s-5-2.24-5-5H5c0 3.53 2.61 6.43 6 6.92V21h2v-3.08c3.39-.49 6-3.39 6-6.92h-2z"/>'
      + '</svg>';
    btn.addEventListener('click', function (ev) {
      ev.preventDefault();
      ev.stopPropagation();
      requestVoiceInput();
    });

    var pos = '';
    try { pos = window.getComputedStyle(box).position; } catch (e) {}
    if (pos === 'static' || !pos) {
      box.style.position = 'relative';
    }
    box.appendChild(btn);
  }

  function installHaptics() {
    document.addEventListener('click', function (ev) {
      var target = ev.target && ev.target.closest ? ev.target.closest('button, [role="button"]') : null;
      if (!target) return;
      var text = ((target.textContent || '') + ' ' + (target.getAttribute('aria-label') || '')).toLowerCase();
      if (target.classList.contains('agy-folder-chip')) {
        triggerHaptic('light');
      } else if (/\b(approve|proceed|accept|allow|confirm|send|submit)\b/.test(text)) {
        triggerHaptic('confirm');
      } else if (/\b(deny|reject|decline|cancel|stop)\b/.test(text)) {
        triggerHaptic('reject');
      }
    }, true);
  }

  function signalReady() {
    var bridge = getBridge();
    var token = getToken();
    if (bridge && typeof bridge.onNativeBridgeReady === 'function' && token) {
      try { bridge.onNativeBridgeReady(token); } catch (e) {}
    }
  }

  function boot() {
    installHaptics();
    injectMicButton();
    if (window.MutationObserver && document.body) {
      var scheduled = false;
      var observer = new MutationObserver(function () {
        if (scheduled) return;
        scheduled = true;
        setTimeout(function () {
          scheduled = false;
          injectMicButton();
        }, 120);
      });
      observer.observe(document.body, { childList: true, subtree: true });
    }
    signalReady();
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', boot, { once: true });
  } else {
    boot();
  }
})();

/**
 * core/public-api.js - expose window.__agBridgeCore.
 *
 * Dead entries listed in docs/DEADCODE.md are not ported.
 */
var api = {
  version: VERSION,
  config: CONFIG,
  endpoints: ENDPOINTS,
  endpoint: endpoint,
  setEndpoint: setEndpoint,
  baseOrigin: baseOrigin,
  syncCsrf: syncCsrf,
  parseEndpointSpec: parseEndpointSpec
};

window.__agBridgeCore = api;

try { console.log('[AGY bridge.core] ready (endpoints: ' + Object.keys(ENDPOINTS).length + ')'); } catch (e) {}


})();
