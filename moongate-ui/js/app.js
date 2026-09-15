/* Router + chrome. Screens live in js/screens/* and register into window.Screens.
   Each screen returns { title, sub, back, body, actions, tab, rail, onMount }. */
(function (global) {
  const Screens = global.Screens || (global.Screens = {});

  const els = {};
  const history = [];
  let current = null;

  const TABS = [
    { id: 'home', route: 'home', icon: 'home', label: 'tab_home' },
    { id: 'servers', route: 'servers', icon: 'server', label: 'tab_servers' },
    { id: 'optimize', route: 'optimize', icon: 'gauge', label: 'tab_optimize' },
    { id: 'more', route: 'more', icon: 'dots', label: 'tab_more' },
  ];

  function go(route, params = {}, opts = {}) {
    UI.clearTimers();
    if (current && !opts.replace && !opts.noHistory) history.push(current);
    current = { route, params };
    render();
    els.viewport.scrollTop = 0;
  }

  function replace(route, params = {}) { go(route, params, { replace: true }); }

  function back() {
    UI.clearTimers();
    const prev = history.pop();
    if (!prev) { go('home', {}, { replace: true }); return; }
    current = prev;
    render();
    els.viewport.scrollTop = 0;
  }

  function resetTo(route, params = {}) {
    UI.clearTimers();
    history.length = 0;
    current = { route, params };
    render();
    els.viewport.scrollTop = 0;
  }

  function render() {
    const screen = Screens[current.route];
    if (!screen) { els.viewport.innerHTML = `<div class="empty"><b>404</b><p>${UI.esc(current.route)}</p></div>`; return; }

    /* Per-visit scratch state. It survives ctx.refresh() (same `current` object)
       and resets on navigation, since go/replace/resetTo build a new one. */
    current.state = current.state || {};

    const ctx = {
      params: current.params, state: current.state,
      go, replace, back, resetTo, refresh: render, route: current.route,
    };
    const view = screen(ctx) || {};
    /* ---- app bar ---- */
    const canBack = view.back !== false && (history.length > 0 || view.back === true);
    els.appbar.innerHTML = `
      <button class="iconbtn back" ${canBack ? '' : 'hidden'} aria-label="${UI.esc(t('back'))}">${UI.icon('back', 19)}</button>
      <div class="appbar-title">
        <b>${UI.esc(view.title ?? t('app'))}</b>
        ${view.sub ? `<span>${UI.esc(view.sub)}</span>` : ''}
      </div>
      ${view.action
        ? `<button class="iconbtn" id="abAction" aria-label="${UI.esc(view.action.label)}">${UI.icon(view.action.icon, 19)}</button>`
        : '<span class="iconbtn" hidden></span>'}`;
    els.appbar.hidden = view.chrome === false;
    els.appbar.querySelector('.back').onclick = back;
    const abAction = els.appbar.querySelector('#abAction');
    if (abAction) abAction.onclick = view.action.onClick;

    /* ---- progress rail (wizard position) ---- */
    if (view.rail) {
      const { total, index } = view.rail;
      els.appbar.insertAdjacentHTML('afterend',
        `<div class="rail">${Array.from({ length: total }, (_, i) =>
          `<i class="${i < index ? 'done' : i === index ? 'active' : ''}"></i>`).join('')}</div>`);
    } else {
      els.phone.querySelectorAll('.rail').forEach((r) => r.remove());
    }

    /* ---- body ---- */
    els.viewport.className = 'viewport';
    els.viewport.innerHTML = `<div class="view">${view.body || ''}</div>`;

    /* ---- sticky actions ---- */
    els.actionbar.innerHTML = (view.actions || []).map((a, i) => {
      if (a.hint) return `<div class="hint">${UI.esc(a.hint)}</div>`;
      if (a.row) {
        return `<div class="btn-row">${a.row.map((b, j) =>
          `<button class="btn ${b.cls || 'btn-soft'}" data-ab="${i}-${j}" ${b.disabled ? 'disabled' : ''}>
            ${b.icon ? UI.icon(b.icon, 17) : ''}<span>${UI.esc(b.label)}</span></button>`).join('')}</div>`;
      }
      return `<button class="btn ${a.cls || 'btn-primary'}" data-ab="${i}" ${a.disabled ? 'disabled' : ''}>
        ${a.busy ? '<span class="spin"></span>' : a.icon ? UI.icon(a.icon, 17) : ''}<span>${UI.esc(a.label)}</span></button>`;
    }).join('');

    els.actionbar.querySelectorAll('[data-ab]').forEach((btn) => {
      const [i, j] = btn.dataset.ab.split('-').map(Number);
      const a = view.actions[i];
      const target = j === undefined ? a : a.row[j];
      btn.onclick = () => target.onClick?.();
    });

    /* ---- tab bar ---- */
    const showTabs = view.tab !== undefined && view.tab !== false;
    els.tabbar.innerHTML = showTabs ? TABS.map((tb) => `
      <button class="tab" data-tab="${tb.route}" ${tb.route === view.tab ? 'aria-current="true"' : ''}>
        ${UI.icon(tb.icon, 20)}<span>${UI.esc(t(tb.label))}</span>
      </button>`).join('') : '';
    els.tabbar.querySelectorAll('[data-tab]').forEach((b) => {
      b.onclick = () => resetTo(b.dataset.tab);
    });

    view.onMount?.(els.viewport);
    paintSideLinks();
  }

  /* ---------- desktop side shortcuts ---------- */
  const SIDE = [
    ['splash', 'اسپلش'], ['plan', 'انتخاب پلن'], ['plusFeatures', 'امکانات Plus'],
    ['home', 'خانه'], ['servers', 'لیست سرورها'], ['serverForm', 'فرم سرور'],
    ['preflight', 'بررسی سرور'], ['panelPick', 'انتخاب پنل'], ['inbound', 'Inbound و Host'],
    ['install', 'نصب و لاگ زنده'], ['delivery', 'تحویل پنل'], ['relay', 'Relay'],
    ['optimize', 'بهینه‌سازی'], ['terminal', 'ترمینال'], ['payment', 'پرداخت Plus'],
    ['buy', 'خرید سرور/دامنه'], ['more', 'بیشتر'],
  ];

  function paintSideLinks() {
    els.sideLinks.innerHTML = SIDE.map(([route, label]) =>
      `<button class="side-link" data-route="${route}" ${route === current.route ? 'aria-current="true"' : ''}>
        <i></i><span>${UI.esc(label)}</span></button>`).join('');
    els.sideLinks.querySelectorAll('[data-route]').forEach((b) => {
      b.onclick = () => resetTo(b.dataset.route);
    });
  }

  function clock() {
    const d = new Date();
    els.sbClock.textContent = I18n.num(String(d.getHours()).padStart(2, '0') + ':' + String(d.getMinutes()).padStart(2, '0'));
  }

  function boot() {
    ['phone', 'appbar', 'viewport', 'actionbar', 'tabbar', 'sideLinks', 'sbClock'].forEach((id) => {
      els[id] = document.getElementById(id);
    });

    I18n.set(Store.state.lang || 'fa');

    /* Scoped to the sidebar chips on purpose: I18n.set() also writes data-lang
       onto <body>, so an unscoped query would bind this to body and re-render
       the whole screen on every bubbled click. */
    const langChips = document.querySelectorAll('.side-tools [data-lang]');
    langChips.forEach((btn) => {
      btn.onclick = () => {
        Store.setLang(btn.dataset.lang);
        langChips.forEach((b) =>
          b.setAttribute('aria-pressed', String(b.dataset.lang === Store.state.lang)));
        render();
      };
      btn.setAttribute('aria-pressed', String(btn.dataset.lang === Store.state.lang));
    });

    document.getElementById('btnSeed').onclick = () => {
      Store.seed();
      UI.toast('داده نمونه بارگذاری شد', 'ok');
      resetTo('servers');
    };
    document.getElementById('btnReset').onclick = () => {
      Store.reset();
      I18n.set(Store.state.lang);
      UI.toast('حافظه پاک شد', 'ok');
      resetTo('splash');
    };

    document.addEventListener('keydown', (e) => {
      if (e.key === 'Escape') UI.closeSheet();
    });

    clock();
    setInterval(clock, 20000);

    current = { route: 'splash', params: {} };
    render();
  }

  global.Router = { go, replace, back, resetTo, render };
  document.addEventListener('DOMContentLoaded', boot);
})(window);
