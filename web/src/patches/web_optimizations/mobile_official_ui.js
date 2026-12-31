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
