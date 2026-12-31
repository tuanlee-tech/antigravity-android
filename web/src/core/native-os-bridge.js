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
