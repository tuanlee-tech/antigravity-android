(function(){
/**
 * patches/web_optimizations/taps.js - kill 300ms tap delay, enlarge mobile touch
 * targets, and apply persisted UI Scale (default 115% on mobile, 100% on Desktop Mode).
 */
'use strict';

function isDesktopModeActive() {
  try {
    if (window.Android && typeof window.Android.isDesktopMode === 'function') {
      return !!window.Android.isDesktopMode();
    }
    return localStorage.getItem('ag_desktop_mode') === 'true';
  } catch (_) {
    return false;
  }
}

function getSavedUiScale() {
  try {
    var raw = localStorage.getItem('ag_ui_scale');
    if (raw !== null) {
      var parsed = parseInt(raw, 10);
      if (parsed >= 100 && parsed <= 150) return parsed;
    }
  } catch (_) {}
  return 115;
}

function applyUiScale(explicitScale) {
  try {
    var desktop = isDesktopModeActive();
    var root = document.documentElement;
    if (!root) return;
    if (desktop) {
      root.classList.add('ag-desktop-mode');
    } else {
      root.classList.remove('ag-desktop-mode');
    }
    var scale;
    if (typeof explicitScale === 'number' && explicitScale >= 100 && explicitScale <= 150) {
      scale = explicitScale;
      try { localStorage.setItem('ag_ui_scale', String(scale)); } catch (_) {}
    } else {
      scale = desktop ? 100 : getSavedUiScale();
    }
    root.style.fontSize = (16 * scale / 100) + 'px';
  } catch (_) {}
}

window.__agApplyUiScale = applyUiScale;
window.__agGetUiScale = getSavedUiScale;

function installTaps(doc) {
  try {
    applyUiScale();
    var style = doc.createElement('style');
    style.setAttribute('data-agy', 'web-optimizations');
    style.textContent =
      'button,a,[role="button"],input,select,textarea{touch-action:manipulation;}' +
      'html:not(.ag-desktop-mode) button,' +
      'html:not(.ag-desktop-mode) [role="button"],' +
      'html:not(.ag-desktop-mode) [role="menuitem"],' +
      'html:not(.ag-desktop-mode) [role="option"]{' +
      'min-height:36px;' +
      '}' +
      'html:not(.ag-desktop-mode) [data-testid="model-selector-trigger"]{' +
      'min-height:38px;padding-left:10px;padding-right:10px;' +
      '}' +
      'html:not(.ag-desktop-mode) [data-testid="model-selector-panel"] [role="menuitem"],' +
      'html:not(.ag-desktop-mode) [data-testid="model-selector-item"]{' +
      'min-height:42px;padding-top:8px;padding-bottom:8px;' +
      '}';
    (doc.head || doc.documentElement).appendChild(style);
  } catch (e) {}
}

/**
 * patches/web_optimizations/viewport.js - keep --agy-vvh honest while the
 * soft keyboard opens.
 */
function installViewport(global, doc) {
  try {
    if (global.visualViewport) {
      global.visualViewport.addEventListener('resize', function () {
        var vv = global.visualViewport;
        if (vv && vv.height && doc.documentElement) {
          doc.documentElement.style.setProperty(
            '--agy-vvh', Math.round(vv.height) + 'px');
        }
      }, { passive: true });
    }
  } catch (e) {}
}

/**
 * patches/web_optimizations/gpu.js - GPU-accelerate scroll/animation surfaces
 * and isolate layout for lists.
 */
function installGpu(doc) {
  try {
    if (!doc.querySelector('style[data-agy="gpu-acceleration"]')) {
      var gpu = doc.createElement('style');
      gpu.setAttribute('data-agy', 'gpu-acceleration');
      // Promote ONLY the real scroll containers. Never inline <code>/<pre>:
      // per-element layers explode on Mali and saturate RenderThread.
      gpu.textContent =
        'main, [data-testid="chat-container"], .scrollable {' +
        ' transform: translateZ(0);' +
        ' -webkit-overflow-scrolling: touch; }' +
        '[role="listitem"], .message-row, .artifact-viewer {' +
        ' contain: layout style; }' +
        '*{ -webkit-tap-highlight-color: transparent; }';
      (doc.head || doc.documentElement).appendChild(gpu);
    }
  } catch (e) {}
}

/**
 * patches/web_optimizations/ui_polish.js - Antigravity v2.33.0-inspired visual
 * polish for mobile WebView: refined Dark/Light surface tokens, sharp hairline
 * borders, folder picker quick-jump pills, and elevated mobile modals/sheets.
 */
'use strict';

function installUiPolish(doc) {
  try {
    if (doc.querySelector('style[data-agy="ui-polish"]')) return;
    var style = doc.createElement('style');
    style.setAttribute('data-agy', 'ui-polish');
    style.textContent =
      /* ---- Scoped Dark palette (#0e1014 cool charcoal) ---- */
      'body.theme-dark{' +
        '--background:#0e1014;' +
        '--foreground:#e6e9f0;' +
        '--primary:#3b82f6;' +
        '--primary-foreground:#ffffff;' +
        '--secondary:#212634;' +
        '--secondary-foreground:#a5afc0;' +
        '--muted:#161a23;' +
        '--muted-foreground:#7a8599;' +
        '--placeholder:#525d73;' +
        '--border:rgba(255,255,255,0.08);' +
        '--card:#151922;' +
        '--card-border:rgba(255,255,255,0.09);' +
        '--sidebar:#13161d;' +
        '--sidebar-secondary:#1b202b;' +
        '--sidebar-muted:#141821;' +
        '--link:#60a5fa;' +
        '--color-background:var(--background);' +
        '--color-foreground:var(--foreground);' +
        '--color-primary:var(--primary);' +
        '--color-primary-foreground:var(--primary-foreground);' +
        '--color-secondary:var(--secondary);' +
        '--color-secondary-foreground:var(--secondary-foreground);' +
        '--color-muted:var(--muted);' +
        '--color-muted-foreground:var(--muted-foreground);' +
        '--color-border:var(--border);' +
        '--color-card:var(--card);' +
        '--color-card-border:var(--card-border);' +
        '--color-sidebar:var(--sidebar);' +
        '--color-sidebar-secondary:var(--sidebar-secondary);' +
        '--color-sidebar-muted:var(--sidebar-muted);' +
        '--color-link:var(--link);' +
        'background-color:var(--background);' +
        'color:var(--foreground);' +
      '}' +

      /* ---- Scoped Light palette (clean cool white) ---- */
      'body.theme-light{' +
        '--background:#ffffff;' +
        '--foreground:#111318;' +
        '--primary:#2563eb;' +
        '--primary-foreground:#ffffff;' +
        '--secondary:#eef1f6;' +
        '--secondary-foreground:#475569;' +
        '--muted:#f4f6fa;' +
        '--muted-foreground:#64748b;' +
        '--placeholder:#94a3b8;' +
        '--border:rgba(15,23,42,0.08);' +
        '--card:#ffffff;' +
        '--card-border:rgba(15,23,42,0.10);' +
        '--sidebar:#f7f8fb;' +
        '--sidebar-secondary:#edf0f6;' +
        '--sidebar-muted:#f3f5f9;' +
        '--link:#2563eb;' +
        '--color-background:var(--background);' +
        '--color-foreground:var(--foreground);' +
        '--color-primary:var(--primary);' +
        '--color-primary-foreground:var(--primary-foreground);' +
        '--color-secondary:var(--secondary);' +
        '--color-secondary-foreground:var(--secondary-foreground);' +
        '--color-muted:var(--muted);' +
        '--color-muted-foreground:var(--muted-foreground);' +
        '--color-border:var(--border);' +
        '--color-card:var(--card);' +
        '--color-card-border:var(--card-border);' +
        '--color-sidebar:var(--sidebar);' +
        '--color-sidebar-secondary:var(--sidebar-secondary);' +
        '--color-sidebar-muted:var(--sidebar-muted);' +
        '--color-link:var(--link);' +
        'background-color:var(--background);' +
        'color:var(--foreground);' +
      '}' +

      /* ---- Folder Picker quick-jump bar & mobile modal placement ---- */
      'html:not(.ag-desktop-mode) .items-start[class*="z-[5100]"],' +
      'html:not(.ag-desktop-mode) .items-start[class*="z-[4800]"]{' +
        'padding-top:max(6vh,calc(env(safe-area-inset-top,0px) + 20px)) !important;' +
        'background:rgba(0,0,0,0.42);' +
      '}' +
      'div:has(> .agy-folder-shortcuts){' +
        'opacity:1 !important;' +
        'padding:6px 8px !important;' +
        'border-radius:12px !important;' +
        'background:var(--card) !important;' +
        'border-color:var(--card-border) !important;' +
      '}' +
      '.agy-folder-shortcuts{' +
        'display:flex;' +
        'flex-wrap:wrap;' +
        'align-items:center;' +
        'gap:6px;' +
        'width:100%;' +
      '}' +
      '.agy-folder-chip{' +
        'display:inline-flex;' +
        'align-items:center;' +
        'justify-content:center;' +
        'min-height:30px !important;' +
        'padding:4px 10px;' +
        'border-radius:8px;' +
        'font-size:12px;' +
        'font-weight:500;' +
        'line-height:1.2;' +
        'cursor:pointer;' +
        'border:1px solid var(--border);' +
        'background:var(--secondary);' +
        'color:var(--secondary-foreground);' +
        'transition:transform 120ms ease,background-color 140ms ease,color 140ms ease,border-color 140ms ease;' +
      '}' +
      '.agy-folder-chip:active{transform:scale(0.96);}' +
      '.agy-folder-chip.is-active{' +
        'background:rgba(59,130,246,0.16);' +
        'border-color:rgba(59,130,246,0.45);' +
        'color:var(--link);' +
      '}' +
      '.agy-folder-chip.is-system{' +
        'margin-left:auto;' +
        'background:var(--primary);' +
        'border-color:transparent;' +
        'color:var(--primary-foreground);' +
      '}' +

      /* ---- Compact mobile login / onboarding / picker card sizing ---- */
      'html:not(.ag-desktop-mode) .entrance-auth-panel{' +
        'width:100%;' +
        'max-width:100%;' +
        'padding-left:20px;' +
        'padding-right:20px;' +
        'margin-top:1.25rem !important;' +
        'box-sizing:border-box;' +
      '}' +
      'html:not(.ag-desktop-mode) .entrance-title{' +
        'font-size:1.25rem !important;' +
        'line-height:1.35 !important;' +
        'padding-left:20px;' +
        'padding-right:20px;' +
      '}' +
      'html:not(.ag-desktop-mode) [class~="w-[480px]"]{' +
        'width:calc(100vw - 40px) !important;' +
        'max-width:340px !important;' +
        'padding:16px !important;' +
        'scrollbar-gutter:auto !important;' +
        'border-radius:16px !important;' +
        'box-sizing:border-box !important;' +
      '}' +
      'html:not(.ag-desktop-mode) #advanced-sso-panel{' +
        'margin-left:-16px !important;' +
        'margin-right:-16px !important;' +
        'padding-left:16px !important;' +
        'padding-right:16px !important;' +
      '}' +

      /* ---- Native mobile voice dictation mic button ---- */
      '.agy-native-mic-btn{' +
        'position:absolute;' +
        'top:8px;' +
        'right:8px;' +
        'z-index:20;' +
        'display:inline-flex;' +
        'align-items:center;' +
        'justify-content:center;' +
        'width:36px;' +
        'height:36px;' +
        'min-height:36px !important;' +
        'padding:0;' +
        'border-radius:999px;' +
        'border:1px solid var(--border);' +
        'background:var(--secondary);' +
        'color:var(--secondary-foreground);' +
        'cursor:pointer;' +
        'transition:transform 120ms ease,background-color 140ms ease,color 140ms ease;' +
      '}' +
      '.agy-native-mic-btn:active{transform:scale(0.92);background:var(--primary);color:var(--primary-foreground);}' +
      'html.ag-desktop-mode .agy-native-mic-btn{display:none !important;}' +
      'html:not(.ag-desktop-mode) #antigravity\\.agentSidePanelInputBox [contenteditable="true"],' +
      'html:not(.ag-desktop-mode) [data-testid="agent-input-box"] [contenteditable="true"]{padding-right:48px !important;}' +

      /* ---- Official Mobile Material 3 Mission Bar & Status Sheet ---- */
      '.agy-mobile-dock{' +
        'position:fixed;' +
        'top:calc(env(safe-area-inset-top,0px) + 6px);' +
        'right:10px;' +
        'z-index:4500;' +
        'display:inline-flex;' +
        'align-items:center;' +
        'gap:4px;' +
        'padding:4px;' +
        'border-radius:999px;' +
        'background:var(--card);' +
        'border:1px solid var(--card-border);' +
        'box-shadow:0 8px 24px rgba(0,0,0,0.22);' +
        'backdrop-filter:blur(12px);' +
        '-webkit-backdrop-filter:blur(12px);' +
      '}' +
      'html.ag-desktop-mode .agy-mobile-dock,html.ag-desktop-mode .agy-status-backdrop{display:none !important;}' +
      '.agy-mobile-dock.is-collapsed .agy-dock-switch,' +
      '.agy-mobile-dock.is-collapsed .agy-pill-needs,' +
      '.agy-mobile-dock.is-collapsed .agy-pill-running{display:none !important;}' +
      '.agy-dock-switch{display:inline-flex;align-items:center;gap:2px;}' +
      '.agy-dock-pill{' +
        'display:inline-flex;' +
        'align-items:center;' +
        'justify-content:center;' +
        'gap:5px;' +
        'height:30px;' +
        'min-height:30px !important;' +
        'padding:0 10px;' +
        'border-radius:999px;' +
        'border:1px solid transparent;' +
        'background:transparent;' +
        'color:var(--secondary-foreground);' +
        'font-size:12px;' +
        'font-weight:600;' +
        'line-height:1;' +
        'cursor:pointer;' +
        'white-space:nowrap;' +
      '}' +
      '.agy-dock-pill.is-active{background:var(--secondary);color:var(--foreground);border-color:var(--border);}' +
      '.agy-dock-toggle{width:28px;padding:0;color:var(--muted-foreground);}' +
      '.agy-pill-needs{background:rgba(245,158,11,0.18);color:#f59e0b;border-color:rgba(245,158,11,0.35);}' +
      '.agy-pill-running{background:rgba(59,130,246,0.16);color:var(--link);border-color:rgba(59,130,246,0.32);}' +
      '@keyframes agyPulse{0%,100%{opacity:1;transform:scale(1);}50%{opacity:0.45;transform:scale(0.8);}}' +
      '.agy-dot-live{width:7px;height:7px;border-radius:999px;background:var(--link);animation:agyPulse 1.4s ease-in-out infinite;}' +
      '.agy-status-backdrop{' +
        'position:fixed;inset:0;z-index:5200;' +
        'background:rgba(0,0,0,0.48);' +
        'display:flex;align-items:flex-end;justify-content:center;' +
        'padding:12px;' +
      '}' +
      '.agy-status-sheet{' +
        'width:100%;max-width:520px;max-height:74vh;' +
        'display:flex;flex-direction:column;gap:10px;' +
        'padding:14px;' +
        'border-radius:20px;' +
        'background:var(--card);' +
        'border:1px solid var(--card-border);' +
        'box-shadow:0 24px 54px rgba(0,0,0,0.42);' +
      '}' +
      '.agy-status-header{display:flex;align-items:center;justify-content:space-between;}' +
      '.agy-status-title{font-size:15px;font-weight:700;color:var(--foreground);}' +
      '.agy-status-filters{display:flex;gap:6px;flex-wrap:wrap;}' +
      '.agy-filter-chip{' +
        'min-height:32px !important;padding:4px 12px;border-radius:999px;' +
        'border:1px solid var(--border);background:var(--secondary);color:var(--secondary-foreground);' +
        'font-size:12px;font-weight:600;cursor:pointer;' +
      '}' +
      '.agy-filter-chip.is-active{background:var(--primary);color:var(--primary-foreground);border-color:transparent;}' +
      '.agy-status-body{overflow-y:auto;display:flex;flex-direction:column;gap:6px;max-height:46vh;padding-right:2px;}' +
      '.agy-status-group{font-size:11px;font-weight:700;letter-spacing:0.04em;text-transform:uppercase;color:var(--muted-foreground);margin-top:6px;}' +
      '.agy-status-row{' +
        'display:flex;align-items:center;gap:10px;width:100%;text-align:left;' +
        'min-height:42px !important;padding:8px 12px;border-radius:12px;' +
        'border:1px solid var(--border);background:var(--muted);color:var(--foreground);' +
        'font-size:13px;cursor:pointer;' +
      '}' +
      '.agy-status-row:active{transform:scale(0.98);}' +
      '.agy-status-dot{width:8px;height:8px;border-radius:999px;flex-shrink:0;}' +
      '.agy-status-dot.is-needs{background:#f59e0b;}' +
      '.agy-status-dot.is-running{background:#3b82f6;}' +
      '.agy-status-dot.is-idle{background:#64748b;}' +
      '.agy-status-label{overflow:hidden;text-overflow:ellipsis;white-space:nowrap;}' +
      '.agy-status-empty{padding:20px 8px;text-align:center;color:var(--muted-foreground);font-size:13px;}' +
      '.agy-status-footer{display:flex;}' +
      '.agy-dock-pill.is-remote-cta{width:100%;height:40px;min-height:40px !important;background:var(--primary);color:var(--primary-foreground);border-radius:12px;}' +

      /* ---- Adaptive foldable / tablet layout (600dp+) ---- */
      '@media (min-width:600px){' +
        'html:not(.ag-desktop-mode) .agy-status-backdrop{align-items:center;}' +
        'html:not(.ag-desktop-mode) .agy-status-sheet{max-width:460px;}' +
      '}' +

      /* ---- Elevated FastPick / Dialog / Code / Scrollbar polish ---- */
      '[data-testid="fastpick"]{' +
        'border-radius:14px !important;' +
        'background:var(--card) !important;' +
        'border-color:var(--card-border) !important;' +
      '}' +
      'body.theme-dark [data-testid="fastpick"]{' +
        'box-shadow:0 20px 48px rgba(0,0,0,0.52),0 0 0 1px rgba(255,255,255,0.06) !important;' +
      '}' +
      'body.theme-light [data-testid="fastpick"]{' +
        'box-shadow:0 16px 40px rgba(15,23,42,0.14),0 0 0 1px rgba(15,23,42,0.06) !important;' +
      '}' +
      'pre{border-radius:10px;}' +
      '::-webkit-scrollbar{width:5px;height:5px;}' +
      '::-webkit-scrollbar-track{background:transparent;}' +
      '::-webkit-scrollbar-thumb{background:rgba(128,128,128,0.28);border-radius:999px;}';

    (doc.head || doc.documentElement).appendChild(style);
  } catch (e) {}
}

/**
 * patches/web_optimizations/mobile_official_ui.js - Material 3 Official Mobile
 * Mission Bar (Devices Switcher: Phone <-> Cloud/PC + live Needs you / Running
 * status pills) and a collapsible inline Status Sheet.
 *
 * Scoped strictly to mobile (html:not(.ag-desktop-mode)). Safe to run before
 * sign-in or when the core is temporarily unreachable.
 */
'use strict';

function installMobileOfficialUi(doc) {
  try {
    if (doc.getElementById('agy-mobile-dock')) return;

    var POLL_MS = 4000;
    var RPC_PATH = '/exa.language_server_pb.LanguageServerService/GetAllCascadeTrajectories';
    var state = {
      needsYou: [],
      running: [],
      idle: [],
      sheetOpen: false,
      filter: 'all'
    };

    function getBridge() {
      return window.Android || window.AndroidBridge || null;
    }

    function getToken() {
      return window.__AG_NATIVE_BRIDGE_TOKEN__ || '';
    }

    function haptic(style) {
      try {
        var b = getBridge();
        if (b && typeof b.haptic === 'function') b.haptic(style || 'light');
      } catch (e) {}
    }

    function openRemoteConsole() {
      haptic('medium');
      var b = getBridge();
      var tok = getToken();
      if (b && typeof b.openRemoteConsole === 'function' && tok) {
        try {
          b.openRemoteConsole(tok, '');
          return;
        } catch (e) {}
      }
      try {
        window.open('https://antigravity.google.com', '_blank', 'noopener');
      } catch (e) {}
    }

    function openConversation(cascadeId) {
      haptic('light');
      closeSheet();
      if (!cascadeId) return;
      var escaped = cascadeId.replace(/"/g, '\\"');
      var target = doc.querySelector('[data-cascade-id="' + escaped + '"]');
      if (target && typeof target.click === 'function') {
        target.click();
        return;
      }
      if (typeof window.__agHandleNativeAction === 'function') {
        window.__agHandleNativeAction({ type: 'open_conversation', cascadeId: cascadeId });
      }
    }

    function el(tag, className, text) {
      var node = doc.createElement(tag);
      if (className) node.className = className;
      if (text !== undefined && text !== null) node.textContent = String(text);
      return node;
    }

    // ---- Build compact floating Mission Bar ----
    var dock = el('div', 'agy-mobile-dock');
    dock.id = 'agy-mobile-dock';
    dock.setAttribute('role', 'region');
    dock.setAttribute('aria-label', 'Antigravity Mobile Controls');

    var switchGroup = el('div', 'agy-dock-switch');
    var phoneBtn = el('button', 'agy-dock-pill is-active', 'Phone');
    phoneBtn.type = 'button';
    phoneBtn.addEventListener('click', function () {
      haptic('light');
      openSheet('all');
    });

    var remoteBtn = el('button', 'agy-dock-pill', 'Cloud / PC');
    remoteBtn.type = 'button';
    remoteBtn.addEventListener('click', openRemoteConsole);

    switchGroup.appendChild(phoneBtn);
    switchGroup.appendChild(remoteBtn);

    var needsBtn = el('button', 'agy-dock-pill agy-pill-needs', 'Needs you 0');
    needsBtn.type = 'button';
    needsBtn.style.display = 'none';
    needsBtn.addEventListener('click', function () {
      haptic('light');
      openSheet('needs');
    });

    var runningBtn = el('button', 'agy-dock-pill agy-pill-running', '');
    runningBtn.type = 'button';
    runningBtn.style.display = 'none';
    var pulseDot = el('span', 'agy-dot-live');
    var runningText = el('span', '', '0');
    runningBtn.appendChild(pulseDot);
    runningBtn.appendChild(runningText);
    runningBtn.addEventListener('click', function () {
      haptic('light');
      openSheet('running');
    });

    var collapseBtn = el('button', 'agy-dock-pill agy-dock-toggle', '\u25BE');
    collapseBtn.type = 'button';
    collapseBtn.setAttribute('aria-label', 'Toggle mobile bar');
    var collapsed = false;
    collapseBtn.addEventListener('click', function () {
      haptic('light');
      collapsed = !collapsed;
      if (collapsed) {
        dock.classList.add('is-collapsed');
        collapseBtn.textContent = '\u25B4';
      } else {
        dock.classList.remove('is-collapsed');
        collapseBtn.textContent = '\u25BE';
      }
    });

    dock.appendChild(switchGroup);
    dock.appendChild(needsBtn);
    dock.appendChild(runningBtn);
    dock.appendChild(collapseBtn);

    // ---- Build Status Sheet Overlay ----
    var backdrop = el('div', 'agy-status-backdrop');
    backdrop.style.display = 'none';
    backdrop.addEventListener('click', function (ev) {
      if (ev.target === backdrop) closeSheet();
    });

    var sheet = el('div', 'agy-status-sheet');
    var sheetHeader = el('div', 'agy-status-header');
    var sheetTitle = el('div', 'agy-status-title', 'Agent Dashboard');
    var sheetClose = el('button', 'agy-dock-pill', 'Close');
    sheetClose.type = 'button';
    sheetClose.addEventListener('click', closeSheet);
    sheetHeader.appendChild(sheetTitle);
    sheetHeader.appendChild(sheetClose);

    var filterBar = el('div', 'agy-status-filters');
    var filterDefs = [
      ['all', 'All'],
      ['needs', 'Needs you'],
      ['running', 'Running'],
      ['idle', 'Idle']
    ];
    var filterBtns = {};
    filterDefs.forEach(function (pair) {
      var b = el('button', 'agy-filter-chip', pair[1]);
      b.type = 'button';
      b.addEventListener('click', function () {
        haptic('light');
        state.filter = pair[0];
        renderSheet();
      });
      filterBtns[pair[0]] = b;
      filterBar.appendChild(b);
    });

    var sheetBody = el('div', 'agy-status-body');

    var sheetFooter = el('div', 'agy-status-footer');
    var remoteFooterBtn = el('button', 'agy-dock-pill is-remote-cta', 'Open Cloud Agents & PC Remote Control');
    remoteFooterBtn.type = 'button';
    remoteFooterBtn.addEventListener('click', function () {
      closeSheet();
      openRemoteConsole();
    });
    sheetFooter.appendChild(remoteFooterBtn);

    sheet.appendChild(sheetHeader);
    sheet.appendChild(filterBar);
    sheet.appendChild(sheetBody);
    sheet.appendChild(sheetFooter);
    backdrop.appendChild(sheet);

    function openSheet(filter) {
      state.filter = filter || 'all';
      state.sheetOpen = true;
      backdrop.style.display = 'flex';
      renderSheet();
    }

    function closeSheet() {
      state.sheetOpen = false;
      backdrop.style.display = 'none';
    }

    function updateDockCounts() {
      var n = state.needsYou.length;
      var r = state.running.length;
      if (n > 0) {
        needsBtn.textContent = 'Needs you ' + n;
        needsBtn.style.display = 'inline-flex';
      } else {
        needsBtn.style.display = 'none';
      }
      if (r > 0) {
        runningText.textContent = ' ' + r;
        runningBtn.style.display = 'inline-flex';
      } else {
        runningBtn.style.display = 'none';
      }
      if (state.sheetOpen) renderSheet();
    }

    function appendGroup(title, items, badgeClass) {
      if (!items.length) return;
      sheetBody.appendChild(el('div', 'agy-status-group', title + ' (' + items.length + ')'));
      items.forEach(function (item) {
        var row = el('button', 'agy-status-row');
        row.type = 'button';
        var dot = el('span', 'agy-status-dot ' + badgeClass);
        var label = el('span', 'agy-status-label', item.title);
        row.appendChild(dot);
        row.appendChild(label);
        row.addEventListener('click', function () {
          openConversation(item.id);
        });
        sheetBody.appendChild(row);
      });
    }

    function renderSheet() {
      Object.keys(filterBtns).forEach(function (key) {
        if (key === state.filter) filterBtns[key].classList.add('is-active');
        else filterBtns[key].classList.remove('is-active');
      });
      sheetBody.innerHTML = '';

      var f = state.filter;
      var total = 0;
      if (f === 'all' || f === 'needs') {
        appendGroup('Needs you', state.needsYou, 'is-needs');
        total += state.needsYou.length;
      }
      if (f === 'all' || f === 'running') {
        appendGroup('Running', state.running, 'is-running');
        total += state.running.length;
      }
      if (f === 'all' || f === 'idle') {
        appendGroup('Idle', state.idle.slice(0, 12), 'is-idle');
        total += state.idle.length;
      }

      if (total === 0) {
        sheetBody.appendChild(el('div', 'agy-status-empty', 'No runs in this view yet.'));
      }
    }

    function pollTrajectories() {
      if (doc.visibilityState !== 'visible') return;
      if (doc.documentElement.classList.contains('ag-desktop-mode')) return;
      var csrf = window.__AG_CSRF__ || '';
      if (!csrf || typeof window.fetch !== 'function') return;

      window.fetch(RPC_PATH, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          'Connect-Protocol-Version': '1',
          'x-codeium-csrf-token': csrf
        },
        body: '{}'
      }).then(function (resp) {
        if (!resp || !resp.ok) return null;
        return resp.json();
      }).then(function (data) {
        if (!data || !data.trajectorySummaries) return;
        var summaries = data.trajectorySummaries;
        var needs = [];
        var running = [];
        var idle = [];

        Object.keys(summaries).forEach(function (cid) {
          var entry = summaries[cid];
          if (!entry) return;
          var meta = entry.trajectoryMetadata;
          if (meta && meta.parentConversationId) return;
          if (meta && meta.sourceMetadata && meta.sourceMetadata.hideFromConversationList) return;

          var title = (entry.summary || '').trim() || 'Untitled run';
          var status = entry.status || '';
          var isRun = status === 'CASCADE_RUN_STATUS_RUNNING'
            || status === 'CASCADE_RUN_STATUS_BUSY'
            || status === 'CASCADE_RUN_STATUS_CANCELING'
            || (entry.fullyIdle === false);
          var hasWaiting = Array.isArray(entry.waitingSteps) && entry.waitingSteps.length > 0;

          var item = { id: cid, title: title };
          if (isRun && hasWaiting) needs.push(item);
          else if (isRun) running.push(item);
          else idle.push(item);
        });

        state.needsYou = needs;
        state.running = running;
        state.idle = idle;
        updateDockCounts();
      }).catch(function () {});
    }

    function mount() {
      if (!doc.body || doc.getElementById('agy-mobile-dock')) return;
      doc.body.appendChild(dock);
      doc.body.appendChild(backdrop);
      setTimeout(pollTrajectories, 2500);
      setInterval(pollTrajectories, POLL_MS);
    }

    if (doc.readyState === 'loading') {
      doc.addEventListener('DOMContentLoaded', mount, { once: true });
    } else {
      mount();
    }
  } catch (e) {}
}

/**
 * patches/web_optimizations/public-api.js - install and expose.
 */
var global = window;

if (global.__AG_WEB_OPTIMIZATIONS__) return;
global.__AG_WEB_OPTIMIZATIONS__ = true;

var doc = global.document;
if (!doc) return;

installTaps(doc);
installViewport(global, doc);
installGpu(doc);
installUiPolish(doc);
installMobileOfficialUi(doc);

global.__agWebOptimizations = { installed: true };


})();
