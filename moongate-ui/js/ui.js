/* Small view toolkit: icons, escaping, DOM helpers, toasts, sheets, form controls. */
(function (global) {
  /* ---------- icons (currentColor, 24px grid) ---------- */
  const P = {
    back: 'M15 18l-6-6 6-6',
    close: 'M18 6L6 18M6 6l12 12',
    check: 'M20 6L9 17l-5-5',
    plus: 'M12 5v14M5 12h14',
    server: 'M4 5h16v6H4zM4 13h16v6H4zM8 8h.01M8 16h.01',
    globe: 'M12 3a9 9 0 100 18 9 9 0 000-18zM3.6 9h16.8M3.6 15h16.8M12 3a15 15 0 010 18M12 3a15 15 0 000 18',
    shield: 'M12 3l7 3v6c0 4.2-2.9 7.6-7 9-4.1-1.4-7-4.8-7-9V6z',
    bolt: 'M13 3L5 14h5l-1 7 8-11h-5z',
    gauge: 'M12 14l4-4M4.9 18a9 9 0 1114.2 0',
    terminal: 'M5 7l4 4-4 4M12 15h7',
    key: 'M14 7a4 4 0 11-3.5 5.9L4 19.4V21h2l1.5-1.5M14 7l.01 0',
    copy: 'M9 9h9v9H9zM6 15H4V4h11v2',
    eye: 'M2 12s3.6-6 10-6 10 6 10 6-3.6 6-10 6-10-6-10-6z M12 9.5a2.5 2.5 0 100 5 2.5 2.5 0 000-5z',
    eyeoff: 'M4 4l16 16M10 6.3A9.7 9.7 0 0112 6c6.4 0 10 6 10 6a17 17 0 01-3 3.5M6.5 8.2A16.6 16.6 0 002 12s3.6 6 10 6c1 0 1.9-.1 2.7-.4',
    info: 'M12 3a9 9 0 100 18 9 9 0 000-18zM12 11v5M12 8h.01',
    warn: 'M12 4l9 15H3zM12 10v4M12 17h.01',
    error: 'M12 3a9 9 0 100 18 9 9 0 000-18zM12 8v5M12 16h.01',
    ok: 'M12 3a9 9 0 100 18 9 9 0 000-18zM8.5 12.5l2.5 2.5 4.5-5',
    trash: 'M4 7h16M9 7V4h6v3M6 7l1 13h10l1-13',
    home: 'M4 11l8-7 8 7v9H4z',
    layers: 'M12 3l9 5-9 5-9-5zM3 13l9 5 9-5',
    dots: 'M6 12h.01M12 12h.01M18 12h.01',
    link: 'M9 15l6-6M8 8H6a4 4 0 000 8h2M16 16h2a4 4 0 000-8h-2',
    external: 'M14 4h6v6M20 4l-8 8M18 14v5H5V6h5',
    relay: 'M12 8a4 4 0 100 8 4 4 0 000-8zM4.5 4.5a10.5 10.5 0 000 15M19.5 4.5a10.5 10.5 0 010 15',
    cpu: 'M8 8h8v8H8zM4 10h2M4 14h2M18 10h2M18 14h2M10 4v2M14 4v2M10 18v2M14 18v2',
    disk: 'M4 6h16v12H4zM8 10h8M8 14h4',
    memory: 'M4 8h16v8H4zM8 8v8M12 8v8M16 8v8',
    docker: 'M4 13h16v2a4 4 0 01-4 4H8a4 4 0 01-4-4zM7 10h2M11 10h2M15 10h2M11 7h2',
    lock: 'M6 11h12v9H6zM9 11V8a3 3 0 016 0v3',
    wallet: 'M4 7h16v11H4zM4 7l2-3h12l2 3M16 12h.01',
    mail: 'M3 6h18v12H3zM3 6l9 7 9-7',
    cart: 'M5 5h2l2 10h9M9 19a1 1 0 100 2 1 1 0 000-2zM17 19a1 1 0 100 2 1 1 0 000-2zM9 9h11l-1.5 6H10',
    dns: 'M12 3v18M5 8l7-5 7 5M5 8v8l7 5 7-5V8',
    speed: 'M12 20a8 8 0 100-16 8 8 0 000 16zM12 12l3.5-3.5',
    send: 'M4 12l16-8-6 16-3-6z',
    refresh: 'M20 11a8 8 0 10-2.3 6.2M20 5v6h-6',
    moon: 'M20 14a8 8 0 11-9.9-9.9A6.5 6.5 0 0020 14z',
    node: 'M12 4a2.5 2.5 0 100 5 2.5 2.5 0 000-5zM5 15a2.5 2.5 0 100 5 2.5 2.5 0 000-5zM19 15a2.5 2.5 0 100 5 2.5 2.5 0 000-5zM12 9v3M12 12L6.5 15M12 12l5.5 3',
    broom: 'M14 4l6 6-4 4-6-6zM10 8L4 14v6h6l6-6',
  };

  function icon(name, size) {
    const d = P[name] || P.info;
    const s = size || 24;
    return `<svg viewBox="0 0 24 24" width="${s}" height="${s}" fill="none" stroke="currentColor"
      stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
      ${d.split(' M').map((seg, i) => `<path d="${i ? 'M' + seg : seg}"/>`).join('')}
    </svg>`;
  }

  const esc = (s) => String(s ?? '').replace(/[&<>"']/g, (c) => (
    { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]
  ));

  /* ---------- toast ---------- */
  function toast(message, kind = 'info') {
    const wrap = document.getElementById('toastWrap');
    const el = document.createElement('div');
    el.className = `toast ${kind}`;
    el.innerHTML = `${icon(kind === 'ok' ? 'ok' : kind === 'bad' ? 'error' : 'info', 16)}<span>${esc(message)}</span>`;
    wrap.appendChild(el);
    setTimeout(() => {
      el.classList.add('out');
      setTimeout(() => el.remove(), 240);
    }, 2400);
  }

  async function copy(text, label) {
    try {
      await navigator.clipboard.writeText(text);
      toast(label ? `${label} — ${t('copied')}` : t('copied'), 'ok');
    } catch {
      toast(t('copied'), 'ok'); // preview: clipboard may be blocked in file:// context
    }
  }

  /* ---------- bottom sheet ---------- */
  let sheetCloser = null;

  function sheet({ title, body, actions = [], dismissible = true }) {
    const root = document.getElementById('sheetRoot');
    root.hidden = false;
    root.innerHTML = `
      <div class="sheet" role="dialog" aria-modal="true" aria-label="${esc(title)}">
        <div class="sheet-grip"></div>
        <h3>${esc(title)}</h3>
        ${body || ''}
        <div class="sheet-actions">
          ${actions.map((a, i) => `<button class="btn ${a.cls || 'btn-soft'}" data-act="${i}"
             ${a.disabled ? 'disabled' : ''}>${a.icon ? icon(a.icon, 17) : ''}<span>${esc(a.label)}</span></button>`).join('')}
        </div>
      </div>`;

    const close = () => { root.hidden = true; root.innerHTML = ''; sheetCloser = null; };
    sheetCloser = close;

    root.onclick = (e) => { if (e.target === root && dismissible) close(); };
    root.querySelectorAll('[data-act]').forEach((btn) => {
      btn.onclick = () => {
        const a = actions[+btn.dataset.act];
        if (a.keepOpen) { a.onClick?.(root, close); return; }
        close();
        a.onClick?.();
      };
    });
    return { close, root };
  }

  function closeSheet() { sheetCloser?.(); }

  /* ---------- form helpers ----------
     Every text field keeps its typed value in a plain object so returning to a
     screen never resurrects an older server's data. */
  const Field = {
    text({ id, label, value = '', ph = '', type = 'text', lead, help, req, mono, dir, inputmode }) {
      return `
        <div class="field" data-field="${id}">
          <label for="f_${id}">${esc(label)}${req ? '<span class="req">*</span>' : `<span class="help"> · ${esc(t('optional'))}</span>`}</label>
          <div class="control">
            ${lead ? `<span class="lead">${icon(lead, 16)}</span>` : ''}
            <input id="f_${id}" name="${id}" type="${type}" value="${esc(value)}"
              placeholder="${esc(ph)}" ${inputmode ? `inputmode="${inputmode}"` : ''}
              ${dir ? `dir="${dir}"` : ''} ${mono ? 'style="font-family:var(--font-mono)"' : ''}
              autocomplete="off" spellcheck="false">
          </div>
          ${help ? `<div class="help">${esc(help)}</div>` : ''}
          <div class="err" hidden></div>
        </div>`;
    },

    password({ id, label, value = '', ph = '', req, help }) {
      return `
        <div class="field" data-field="${id}">
          <label for="f_${id}">${esc(label)}${req ? '<span class="req">*</span>' : ''}</label>
          <div class="control">
            <span class="lead">${icon('lock', 16)}</span>
            <input id="f_${id}" name="${id}" type="password" value="${esc(value)}"
              placeholder="${esc(ph)}" dir="ltr" autocomplete="off" spellcheck="false">
            <button class="peek" type="button" data-peek="${id}" aria-label="${esc(t('help'))}">${icon('eye', 18)}</button>
          </div>
          ${help ? `<div class="help">${esc(help)}</div>` : ''}
          <div class="err" hidden></div>
        </div>`;
    },

    select({ id, label, value, options, help }) {
      return `
        <div class="field" data-field="${id}">
          <label for="f_${id}">${esc(label)}</label>
          <div class="control select">
            <select id="f_${id}" name="${id}">
              ${options.map((o) => `<option value="${esc(o.value)}" ${String(o.value) === String(value) ? 'selected' : ''}>${esc(o.label)}</option>`).join('')}
            </select>
          </div>
          ${help ? `<div class="help">${esc(help)}</div>` : ''}
          <div class="err" hidden></div>
        </div>`;
    },

    /* Wires password reveal + live value capture into `model`. */
    bind(root, model) {
      root.querySelectorAll('[data-peek]').forEach((btn) => {
        btn.onclick = () => {
          const input = root.querySelector(`#f_${btn.dataset.peek}`);
          const shown = input.type === 'text';
          input.type = shown ? 'password' : 'text';
          btn.innerHTML = icon(shown ? 'eye' : 'eyeoff', 18);
        };
      });
      root.querySelectorAll('input,select,textarea').forEach((el) => {
        if (!el.name) return;
        const commit = () => {
          model[el.name] = el.value;
          const field = el.closest('.field');
          if (field) {
            field.classList.remove('invalid');
            const err = field.querySelector('.err');
            if (err) err.hidden = true;
          }
        };
        el.addEventListener('input', commit);
        el.addEventListener('change', commit);
        /* Keep the focused field above the on-screen keyboard. */
        el.addEventListener('focus', () => {
          setTimeout(() => el.scrollIntoView({ block: 'center', behavior: 'smooth' }), 80);
        });
      });
    },

    fail(root, id, message) {
      const field = root.querySelector(`[data-field="${id}"]`);
      if (!field) return;
      field.classList.add('invalid');
      const err = field.querySelector('.err');
      err.hidden = false;
      err.innerHTML = `${icon('warn', 13)}<span>${esc(message)}</span>`;
      field.scrollIntoView({ block: 'center', behavior: 'smooth' });
    },
  };

  const Validate = {
    ip: (v) => /^(25[0-5]|2[0-4]\d|1?\d?\d)(\.(25[0-5]|2[0-4]\d|1?\d?\d)){3}$/.test(String(v).trim()),
    domain: (v) => /^(?=.{4,253}$)([a-z0-9](-?[a-z0-9])*\.)+[a-z]{2,}$/i.test(String(v).trim()),
    port: (v) => { const n = +v; return Number.isInteger(n) && n >= 1 && n <= 65535; },
    email: (v) => /^[^\s@]+@[^\s@]+\.[a-z]{2,}$/i.test(String(v).trim()),
    filled: (v) => String(v ?? '').trim().length > 0,
  };

  /* ---------- timers ----------
     Screens schedule simulated server work here so a route change cancels it
     instead of painting into a viewport that no longer exists. */
  let timers = [];

  function after(ms, fn) {
    const id = setTimeout(fn, ms);
    timers.push(id);
    return id;
  }

  function clearTimers() {
    timers.forEach(clearTimeout);
    timers = [];
  }

  global.UI = { icon, esc, toast, copy, sheet, closeSheet, Field, Validate, after, clearTimers, ICONS: P };
})(window);
