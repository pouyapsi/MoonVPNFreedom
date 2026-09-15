/* Relay setup: pick a relay box, build the tunnel, then the DNS cut-over guide. */
(function (S) {
  const { icon, esc, Field, Validate, after } = UI;

  const TUNNEL_STEPS = [
    ['relay_step_keys', 'ساخت کلید محدود و نصب روی هر دو سرور'],
    ['relay_step_tunnel', 'برپایی تونل رمزگذاری‌شده SSH/TCP'],
    ['relay_step_ports', 'انتقال پورت پنل و Inboundها'],
    ['relay_step_service', 'ثبت سرویس systemd با restart خودکار'],
    ['relay_step_probe', 'probe واقعی مسیر Relay → سرور اصلی'],
  ];

  S.relay = (ctx) => {
    const main = Store.server(ctx.params.id) || Store.active() || Store.mains()[0];
    if (!main) {
      return {
        title: t('relay_title'), tab: false,
        body: `<div class="empty"><div class="art">${icon('relay', 38)}</div>
          <b>${esc(t('list_empty'))}</b><p>${esc(t('list_empty_sub'))}</p></div>`,
        actions: [{ label: t('list_add'), icon: 'plus', onClick: () => ctx.go('serverForm', { intent: 'save' }) }],
      };
    }

    const existing = Store.relaysOf(main.id);
    const candidates = Store.state.servers.filter((x) =>
      x.id !== main.id && x.role === 'main' && !x.panel && !existing.some((r) => r.ip === x.ip));

    /* Phase is derived from stored state so reopening the screen resumes correctly,
       then kept in ctx.state so a refresh mid-build does not rewind it. */
    const ready = existing.find((r) => r.relayReady);
    const st = ctx.state;
    if (!st.init) {
      st.init = true;
      st.phase = ready ? (main.dnsPointsToRelay ? 'done' : 'dns') : 'pick';
      st.relay = ready || null;
      st.selectedId = candidates[0]?.id || null;
      st.useNew = candidates.length === 0;
      st.stepIndex = 0;
      st.checking = false;
      st.model = { label: '', ip: '', sshPort: '22', user: 'root', password: '' };
    }
    const model = st.model;

    const startTunnel = () => {
      const root = document.getElementById('viewport');
      if (st.useNew) {
        const checks = [
          ['ip', Validate.ip(model.ip), t('err_ip')],
          ['sshPort', Validate.port(model.sshPort), t('err_port')],
          ['user', Validate.filled(model.user), t('err_req')],
          ['password', Validate.filled(model.password), t('err_req')],
        ];
        const bad = checks.find(([, ok]) => !ok);
        if (bad) { Field.fail(root, bad[0], bad[2]); return; }
        st.relay = Store.addServer({
          label: model.label.trim() || model.ip.trim(),
          ip: model.ip.trim(), sshPort: +model.sshPort,
          user: model.user.trim(), password: model.password,
          role: 'relay', mainId: main.id, flag: '🛰️',
        });
      } else {
        st.relay = Store.updateServer(st.selectedId, { role: 'relay', mainId: main.id, flag: '🛰️' });
      }

      st.phase = 'building';
      st.stepIndex = 0;
      ctx.refresh();

      let delay = 500;
      TUNNEL_STEPS.forEach((_, i) => {
        after(delay, () => {
          st.stepIndex = i;
          document.querySelectorAll('#relaySteps .step').forEach((el, j) => {
            el.className = 'step' + (j < i ? ' done' : j === i ? ' active' : '');
            el.querySelector('.bullet').innerHTML = j < i ? icon('check', 9) : '';
          });
        });
        delay += 1100 + i * 260;
      });
      after(delay, () => {
        Store.updateServer(st.relay.id, { relayReady: true });
        Store.updateServer(main.id, { relayReady: true });
        st.phase = 'dns';
        ctx.refresh();
      });
    };

    const checkDns = () => {
      st.checking = true;
      ctx.refresh();
      after(1900, () => {
        st.checking = false;
        Store.updateServer(main.id, { dnsPointsToRelay: true });
        st.phase = 'done';
        ctx.refresh();
        UI.toast(t('relay_dns_ok'), 'ok');
      });
    };

    /* ---- bodies per phase ---- */
    const pickBody = () => `
      <div class="card card-glass">
        <div class="card-head">
          <span class="ico">${icon('relay', 18)}</span>
          <div><h3>${esc(t('relay_title'))}</h3><p>${esc(t('relay_sub'))}</p></div>
        </div>
        <div class="kv">
          <div class="kv-row"><span class="k">${esc(t('role_main'))}</span>
            <span class="v">${esc(main.label || main.ip)}</span></div>
          <div class="kv-row"><span class="k">${esc(t('srv_domain'))}</span>
            <span class="v mono">${esc(main.domain || '—')}</span></div>
        </div>
      </div>

      ${main.role === 'relay' ? `<div class="alert bad" style="margin-top:14px">
        <span class="ico">${icon('warn', 20)}</span>
        <div class="body"><b>${esc(t('relay_no_relay_on_relay'))}</b></div></div>` : ''}

      <div class="section"><h2>${esc(t('relay_pick'))}</h2><span class="line"></span></div>
      ${candidates.map((c) => `
        <button class="opt" data-cand="${c.id}" ${!st.useNew && st.selectedId === c.id ? 'aria-pressed="true"' : ''}>
          <span class="mark">${icon('check', 12)}</span>
          <span class="body"><b>${esc(c.label || c.ip)}</b><span>${esc(c.ip)}${c.country ? ' · ' + esc(c.country) : ''}</span></span>
        </button>`).join('')}
      <button class="opt" data-cand="new" ${st.useNew ? 'aria-pressed="true"' : ''}>
        <span class="mark">${icon('plus', 12)}</span>
        <span class="body"><b>${esc(t('list_add'))}</b><span>${esc(t('relay_pick_sub'))}</span></span>
      </button>

      ${st.useNew ? `
        <div class="section"><h2>${esc(t('srv_title'))}</h2><span class="line"></span></div>
        <div class="card">
          ${Field.text({ id: 'label', label: t('srv_name'), value: model.label, ph: 'Tehran Relay', lead: 'relay' })}
          ${Field.text({ id: 'ip', label: t('srv_ip'), value: model.ip, ph: '37.32.7.202', lead: 'globe', dir: 'ltr', mono: true, inputmode: 'decimal', req: true })}
          <div class="field-row">
            ${Field.text({ id: 'sshPort', label: t('srv_port'), value: model.sshPort, ph: '22', dir: 'ltr', mono: true, inputmode: 'numeric', req: true })}
            ${Field.text({ id: 'user', label: t('srv_user'), value: model.user, ph: 'root', dir: 'ltr', mono: true, req: true })}
          </div>
          ${Field.password({ id: 'password', label: t('srv_pass'), value: model.password, req: true })}
        </div>` : ''}

      <div class="alert info" style="margin-top:16px">
        <span class="ico">${icon('info', 20)}</span>
        <div class="body"><b>${esc(t('relay_health'))}</b><p>${esc(t('relay_health_sub'))}</p></div>
      </div>`;

    const buildBody = () => `
      <div class="card">
        <div class="card-head">
          <span class="ico"><span class="spin"></span></span>
          <div><h3>${esc(t('relay_build'))}</h3><p>${esc(st.relay ? (st.relay.label || st.relay.ip) : '')}</p></div>
        </div>
        <div class="steps" id="relaySteps">
          ${TUNNEL_STEPS.map((step, i) => `
            <div class="step ${i < st.stepIndex ? 'done' : i === st.stepIndex ? 'active' : ''}">
              <span class="bullet">${i < st.stepIndex ? icon('check', 9) : ''}</span>
              <b>${esc(step[1])}</b>
            </div>`).join('')}
        </div>
      </div>
      <div class="alert warn" style="margin-top:14px">
        <span class="ico">${icon('info', 20)}</span>
        <div class="body"><b>WireGuard</b><p>${esc(t('inb_wg_hidden'))}</p></div>
      </div>`;

    const dnsBody = () => `
      <div class="alert warn">
        <span class="ico">${icon('dns', 20)}</span>
        <div class="body"><b>${esc(t('relay_dns_title'))}</b><p>${esc(t('relay_dns_body'))}</p></div>
      </div>

      <div class="section"><h2>DNS</h2><span class="line"></span></div>
      <div class="dns-table">
        <div class="dns-row head">
          <span>${esc(t('dns_type'))}</span>
          <span>${esc(t('dns_from'))}</span>
          <span>${esc(t('dns_to'))}</span>
        </div>
        <div class="dns-row">
          <span class="cell">A</span>
          <span class="cell old">${esc(main.ip)}</span>
          <span class="cell new">${esc(st.relay?.ip || '')}</span>
        </div>
      </div>

      <div class="card" style="margin-top:14px">
        <div class="kv">
          <div class="kv-row"><span class="k">${esc(t('srv_domain'))}</span>
            <span class="v mono">${esc(main.domain || '—')}</span>
            <button class="copybtn" data-cp="${esc(main.domain || '')}">${icon('copy', 14)}</button></div>
          <div class="kv-row"><span class="k">${esc(t('role_relay'))}</span>
            <span class="v mono">${esc(st.relay?.ip || '')}</span>
            <button class="copybtn" data-cp="${esc(st.relay?.ip || '')}">${icon('copy', 14)}</button></div>
        </div>
      </div>`;

    const doneBody = () => `
      <div class="hero">
        <span class="hero-badge">${icon('check', 12)}<span>Relay</span></span>
        <h1>${esc(t('relay_dns_ok'))}</h1>
        <p>${esc(t('relay_health_sub'))}</p>
      </div>

      <div class="section"><h2>${esc(t('relay_title'))}</h2><span class="line"></span></div>
      <div class="card">
        <div class="kv">
          <div class="kv-row"><span class="k">${esc(t('role_main'))}</span><span class="v">${esc(main.label || main.ip)}</span></div>
          <div class="kv-row"><span class="k">${esc(t('role_relay'))}</span><span class="v">${esc(st.relay?.label || st.relay?.ip || '')}</span></div>
          <div class="kv-row"><span class="k">${esc(t('srv_domain'))}</span><span class="v mono">${esc(main.domain || '—')}</span></div>
          <div class="kv-row"><span class="k">${esc(t('relay_health'))}</span>
            <span class="v"><span class="badge ok">${icon('check', 11)}<span>systemd</span></span></span></div>
        </div>
      </div>`;

    const bodies = { pick: pickBody, building: buildBody, dns: dnsBody, done: doneBody };

    const actions = () => {
      if (st.phase === 'pick') {
        return [{ label: t('relay_build'), icon: 'relay', disabled: main.role === 'relay', onClick: startTunnel }];
      }
      if (st.phase === 'building') return [{ label: t('ins_running'), busy: true, disabled: true }];
      if (st.phase === 'dns') {
        return st.checking
          ? [{ label: t('opt_scanning'), busy: true, disabled: true }]
          : [{ label: t('relay_dns_check'), icon: 'refresh', onClick: checkDns }, { hint: t('relay_dns_body') }];
      }
      return [{ row: [
        { label: t('relay_done_open'), cls: 'btn-primary', icon: 'external',
          onClick: () => main.domain && window.open(`https://${main.domain}`, '_blank', 'noopener') },
        { label: t('dl_to_list'), cls: 'btn-soft', icon: 'server', onClick: () => ctx.resetTo('servers') },
      ] }];
    };

    return {
      title: t('relay_title'),
      sub: { pick: t('relay_sub'), building: t('relay_build'), dns: t('relay_dns_title'), done: t('relay_dns_ok') }[st.phase],
      tab: false,
      back: st.phase !== 'building',
      body: bodies[st.phase](),
      actions: actions(),
      onMount(root) {
        root.querySelectorAll('[data-cp]').forEach((b) => { b.onclick = () => UI.copy(b.dataset.cp); });
        if (st.phase === 'pick') {
          if (st.useNew) Field.bind(root, model);
          root.querySelectorAll('[data-cand]').forEach((b) => {
            b.onclick = () => {
              if (b.dataset.cand === 'new') { st.useNew = true; st.selectedId = null; }
              else { st.useNew = false; st.selectedId = b.dataset.cand; }
              ctx.refresh();
            };
          });
        }
      },
    };
  };
})(window.Screens || (window.Screens = {}));
