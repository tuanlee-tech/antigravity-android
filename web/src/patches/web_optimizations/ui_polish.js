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
