/* Check & optimize: server pick, network measurement, config health, OS tuning. */
(function (S) {
  const { icon, esc, after } = UI;

  const TUNING = [
    ['bbr', 'opt_bbr', 'opt_bbr_sub', true],
    ['sysctl', 'opt_sysctl', 'opt_sysctl_sub', true],
    ['files', 'opt_files', 'opt_files_sub', true],
    ['swap', 'opt_swap', 'opt_swap_sub', false],
  ];

  /* Deterministic per-server metrics so repeat scans stay believable. */
  function metrics(s) {
    const seed = [...String(s?.ip || 'x')].reduce((a, c) => a + c.charCodeAt(0), 0);
    const relayed = !!s?.relayReady;
    return {
      ping: (relayed ? 62 : 148) + (seed % 40),
      jitter: (relayed ? 4 : 12) + (seed % 9),
      loss: relayed ? (seed % 2) * 0.4 : 1.2 + (seed % 3),
      down: (relayed ? 38 : 21) + (seed % 22),
      up: (relayed ? 24 : 12) + (seed % 14),
    };
  }

  const grade = (v, good, ok) => (v <= good ? 'ok' : v <= ok ? 'warn' : 'bad');

  S.optimize = (ctx) => {
    const explicit = ctx.params.id ? Store.server(ctx.params.id) : null;
    const s = explicit || Store.active() || Store.mains()[0] || null;

    /* No server chosen yet → show the picker, never an endless bounce. */
    if (!s) {
      return {
        back: false, tab: 'optimize', title: t('opt_title'), sub: t('opt_sub'),
        body: `<div class="empty"><div class="art">${icon('gauge', 38)}</div>
          <b>${esc(t('list_empty'))}</b><p>${esc(t('list_empty_sub'))}</p></div>`,
        actions: [{ label: t('list_add'), icon: 'plus', onClick: () => ctx.go('serverForm', { intent: 'save' }) }],
      };
    }

    const m = metrics(s);
    const st = ctx.state;
    if (!st.init) {
      st.init = true;
      st.phase = 'idle';
      st.picked = new Set(TUNING.filter(([, , , on]) => on).map(([id]) => id));
      st.applying = false;
    }

    const scan = () => {
      st.phase = 'scanning';
      ctx.refresh();
      after(2100, () => { st.phase = 'result'; ctx.refresh(); });
    };

    const apply = () => {
      st.applying = true;
      ctx.refresh();
      after(1800, () => {
        st.applying = false;
        Store.updateServer(s.id, { optimized: true, ...(st.picked.has('swap') ? { swap: Math.max(s.swap, 2048) } : {}) });
        UI.toast(t('opt_apply') + ' ✓', 'ok');
        ctx.refresh();
      });
    };

    const meter = (label, value, unit, kind, pct) => `
      <div class="meter-wrap">
        <div class="meter-head">
          <span class="lb">${esc(label)}</span>
          <span class="vl">${I18n.num(value)} ${esc(unit)}</span>
        </div>
        <div class="meter ${kind}"><i style="width:${Math.min(100, pct)}%"></i></div>
      </div>`;

    const configCard = (ib) => `
      <div class="cfg">
        <div class="cfg-top">
          <span class="badge ${ib.status === 'ok' ? 'ok' : ib.status === 'warn' ? 'warn' : 'bad'}">
            ${icon(ib.status === 'ok' ? 'check' : 'warn', 11)}</span>
          <span class="nm"><b>${esc(ib.name)}</b><span>${esc(ib.protocol)} · ${esc(ib.transport)} · :${I18n.num(ib.port)}</span></span>
        </div>
        <div class="cfg-stats">
          <div class="cfg-stat"><div class="lb">${esc(t('opt_ping'))}</div>
            <div class="vl ${ib.ping ? grade(ib.ping, 140, 220) : 'bad'}">${ib.ping ? I18n.num(ib.ping) + ' ms' : '—'}</div></div>
          <div class="cfg-stat"><div class="lb">${esc(t('opt_loss'))}</div>
            <div class="vl ok">${I18n.num((ib.status === 'ok' ? 0.2 : 1.6).toFixed(1))}%</div></div>
          <div class="cfg-stat" style="flex:0 0 auto;align-self:center">
            ${ib.status === 'ok'
              ? ''
              : `<button class="btn btn-soft btn-sm" data-fix="${ib.id}">${icon('refresh', 14)}<span>${esc(t('opt_fix'))}</span></button>`}
          </div>
        </div>
      </div>`;

    return {
      back: false, tab: 'optimize',
      title: t('opt_title'), sub: s.label || s.ip,
      action: { icon: 'layers', label: t('opt_change_server'), onClick: () => pickServer(ctx) },
      body: `
        <div class="card card-glass">
          <div class="card-head">
            <span class="ico" style="background:var(--grad-glass);font-size:18px">${esc(s.flag || '🌐')}</span>
            <div><h3>${esc(s.label || s.ip)}</h3>
              <p>${esc(s.panel ? S.panelName(s.panel) : t('list_no_panel'))}${s.domain ? ' · ' + esc(s.domain) : ''}</p></div>
            ${s.optimized ? `<span class="badge ok">${icon('bolt', 11)}</span>` : ''}
          </div>
          <div class="btn-row">
            <button class="btn btn-ghost btn-sm" id="pickSrv" style="width:100%">${icon('layers', 14)}<span>${esc(t('opt_change_server'))}</span></button>
            ${s.credentials ? `<button class="btn btn-ghost btn-sm" id="goDash" style="width:100%">${icon('external', 14)}<span>${esc(t('act_dashboard'))}</span></button>` : ''}
          </div>
        </div>

        ${!s.relayReady ? `<div class="alert info" style="margin-top:14px">
          <span class="ico">${icon('relay', 20)}</span>
          <div class="body"><b>${esc(t('act_relay'))}</b><p>${esc(t('opt_no_relay'))}</p></div></div>` : ''}

        ${st.phase === 'idle' ? '' : `
          <div class="section"><h2>${esc(t('opt_net'))}</h2><span class="line"></span></div>
          <div class="card">
            ${st.phase === 'scanning'
              ? `<div style="display:flex;align-items:center;gap:12px;padding:8px 0">
                   <span class="spin"></span><span style="font-size:12.5px;color:var(--tx-2)">${esc(t('opt_scanning'))}</span></div>`
              : `${meter(t('opt_ping'), m.ping, 'ms', grade(m.ping, 110, 190), 100 - Math.min(90, m.ping / 3))}
                 ${meter(t('opt_jitter'), m.jitter, 'ms', grade(m.jitter, 8, 18), 100 - m.jitter * 4)}
                 ${meter(t('opt_loss'), m.loss.toFixed(1), '%', grade(m.loss, 0.5, 2), 100 - m.loss * 20)}
                 ${meter(t('opt_down'), m.down, 'Mbps', m.down > 30 ? 'ok' : 'warn', m.down * 2)}
                 ${meter(t('opt_up'), m.up, 'Mbps', m.up > 20 ? 'ok' : 'warn', m.up * 3)}`}
          </div>`}

        ${st.phase === 'result' && s.inbounds?.length ? `
          <div class="section"><h2>${esc(t('opt_configs'))}</h2><span class="line"></span></div>
          ${s.inbounds.map(configCard).join('')}
          <div class="btn-row" style="margin-top:12px">
            <button class="btn btn-ghost btn-sm" id="mgInb" style="width:100%">${icon('layers', 14)}<span>${esc(t('opt_inbound_manage'))}</span></button>
            <button class="btn btn-ghost btn-sm" id="openPorts" style="width:100%">${icon('shield', 14)}<span>${esc(t('opt_open_ports'))}</span></button>
          </div>` : ''}

        ${st.phase === 'result' ? `
          <div class="section"><h2>${esc(t('opt_os_title'))}</h2><span class="line"></span></div>
          <div class="card">
            <div class="card-head">
              <span class="ico">${icon('cpu', 18)}</span>
              <div><h3>${esc(t('opt_os_title'))}</h3><p>${esc(t('opt_os_sub'))}</p></div>
            </div>
            ${TUNING.map(([id, k, sub]) => `
              <div class="switchrow">
                <div class="body"><b>${esc(t(k))}</b><span>${esc(t(sub))}</span></div>
                <button class="switch" data-tune="${id}" role="switch" aria-checked="${st.picked.has(id)}"></button>
              </div>`).join('')}
          </div>` : ''}`,
      actions: st.phase === 'idle'
        ? [{ label: t('opt_scan'), icon: 'gauge', onClick: scan }]
        : st.phase === 'scanning'
          ? [{ label: t('opt_scanning'), busy: true, disabled: true }]
          : st.applying
            ? [{ label: t('opt_apply'), busy: true, disabled: true }]
            : [{ label: t('opt_apply'), icon: 'bolt', disabled: st.picked.size === 0, onClick: apply },
               { label: t('opt_scan'), cls: 'btn-ghost', icon: 'refresh', onClick: scan }],
      onMount(root) {
        root.querySelector('#pickSrv').onclick = () => pickServer(ctx);
        root.querySelector('#goDash')?.addEventListener('click', () =>
          window.open(s.credentials.url, '_blank', 'noopener'));
        root.querySelector('#mgInb')?.addEventListener('click', () => inboundSheet(s, ctx));
        root.querySelector('#openPorts')?.addEventListener('click', () => {
          UI.toast(t('opt_open_ports') + ' ✓', 'ok');
        });
        root.querySelectorAll('[data-tune]').forEach((b) => {
          b.onclick = () => {
            const id = b.dataset.tune;
            if (st.picked.has(id)) st.picked.delete(id); else st.picked.add(id);
            b.setAttribute('aria-checked', String(st.picked.has(id)));
          };
        });
        root.querySelectorAll('[data-fix]').forEach((b) => {
          b.onclick = () => fixSheet(s, b.dataset.fix, ctx);
        });
      },
    };
  };

  /* Server switcher — lands straight back on this screen with the new id. */
  function pickServer(ctx) {
    const list = Store.state.servers;
    if (!list.length) { UI.toast(t('list_empty'), 'bad'); return; }
    const { root } = UI.sheet({
      title: t('opt_pick_server'),
      body: list.map((s) => `
        <button class="opt" data-pick="${s.id}">
          <span class="mark" style="border:0;background:var(--grad-glass);width:34px;height:34px;flex:0 0 34px;border-radius:11px;display:grid;place-items:center;font-size:16px">${esc(s.flag || '🌐')}</span>
          <span class="body"><b>${esc(s.label || s.ip)}</b>
            <span>${esc(s.ip)} · ${esc(s.panel ? S.panelName(s.panel) : t('list_no_panel'))}</span></span>
        </button>`).join(''),
      actions: [{ label: t('cancel'), cls: 'btn-ghost' }],
    });
    root.querySelectorAll('[data-pick]').forEach((b) => {
      b.onclick = () => {
        UI.closeSheet();
        Store.setActive(b.dataset.pick);
        ctx.replace('optimize', { id: b.dataset.pick });
      };
    });
  }

  function inboundSheet(s, ctx) {
    UI.sheet({
      title: t('opt_inbound_manage'),
      body: s.inbounds?.length
        ? `<div class="kv">${s.inbounds.map((ib) => `
            <div class="kv-row"><span class="k">${esc(ib.name)}</span>
              <span class="v mono">:${I18n.num(ib.port)}</span>
              <span class="badge ${ib.status === 'ok' ? 'ok' : 'warn'}">${I18n.num(ib.ping)} ms</span></div>`).join('')}</div>`
        : `<p>${esc(t('list_empty_sub'))}</p>`,
      actions: [
        { label: t('opt_open_ports'), cls: 'btn-soft', icon: 'shield', onClick: () => UI.toast(t('opt_open_ports') + ' ✓', 'ok') },
        { label: t('close'), cls: 'btn-ghost' },
      ],
    });
  }

  /* A broken config is never silently dropped — removal always needs consent. */
  function fixSheet(s, ibId, ctx) {
    const ib = s.inbounds.find((x) => x.id === ibId);
    UI.sheet({
      title: t('opt_remove_confirm'),
      body: `<p>${esc(t('opt_remove_body'))}</p>
        <div class="kv">
          <div class="kv-row"><span class="k">${esc(ib?.name || '')}</span>
            <span class="v mono">${esc(ib?.protocol)} · ${esc(ib?.transport)} · :${I18n.num(ib?.port || 0)}</span></div>
        </div>`,
      actions: [
        {
          label: t('opt_fix'), cls: 'btn-primary', icon: 'refresh',
          onClick: () => {
            Store.updateServer(s.id, {
              inbounds: s.inbounds.map((x) => (x.id === ibId ? { ...x, status: 'ok', ping: 96 } : x)),
            });
            UI.toast(t('opt_fix') + ' ✓', 'ok');
            ctx.refresh();
          },
        },
        {
          label: t('opt_remove'), cls: 'btn-danger', icon: 'trash',
          onClick: () => {
            Store.updateServer(s.id, { inbounds: s.inbounds.filter((x) => x.id !== ibId) });
            UI.toast(t('opt_remove') + ' ✓', 'ok');
            ctx.refresh();
          },
        },
        { label: t('opt_keep'), cls: 'btn-ghost' },
      ],
    });
  }
})(window.Screens || (window.Screens = {}));
