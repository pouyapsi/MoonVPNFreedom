/* Server list, server card, server detail sheet, server form, credentials, cleanup, terminal. */
(function (S) {
  const { icon, esc, Field, Validate } = UI;

  const PANEL_LABEL = { marzban: 'Marzban', pasarguard: 'PasarGuard', '3xui': '3x-ui', hiddify: 'Hiddify' };

  /* Shared card renderer — the list stays sparse; management lives inside the detail screen. */
  S.serverCard = (s, ctx, opts = {}) => {
    if (!s) return '';
    const relays = Store.relaysOf(s.id);
    const isRelay = s.role === 'relay';
    const main = isRelay ? Store.server(s.mainId) : null;

    return `
      <div class="srv" data-srv="${s.id}" role="button" tabindex="0">
        <div class="srv-top">
          <span class="srv-flag">${esc(s.flag || '🌐')}</span>
          <span class="srv-id">
            <b>${esc(s.label || s.ip)}</b>
            <span class="sub">
              <span class="ip">${esc(s.ip)}</span>
              ${s.domain ? `<span>·</span><span>${esc(s.domain)}</span>` : ''}
            </span>
          </span>
          ${icon('back', 18)}
        </div>
        <div class="srv-meta">
          <span class="badge ${isRelay ? 'info' : ''}">${icon(isRelay ? 'relay' : 'server', 11)}<span>${esc(t(isRelay ? 'role_relay' : 'role_main'))}</span></span>
          ${s.panel
            ? `<span class="badge ok">${icon('check', 11)}<span>${esc(PANEL_LABEL[s.panel])}</span></span>`
            : isRelay ? '' : `<span class="badge warn">${esc(t('list_no_panel'))}</span>`}
          ${s.relayReady && !isRelay ? `<span class="badge info">${icon('relay', 11)}<span>Relay</span></span>` : ''}
          ${s.optimized ? `<span class="badge ok">${icon('bolt', 11)}<span>${esc(t('opt_title'))}</span></span>` : ''}
          ${isRelay && main ? `<span class="badge">${esc(t('relay_of'))}: ${esc(main.label || main.ip)}</span>` : ''}
        </div>
        ${!opts.compact && relays.length ? `
          <div class="srv-relays">
            <div class="lb">${esc(t('list_relays'))}</div>
            ${relays.map((r) => `
              <div class="relay-mini" data-relay="${r.id}">
                ${icon('relay', 14)}
                <span style="flex:1">${esc(r.label || r.ip)}</span>
                <span class="ip">${esc(r.ip)}</span>
              </div>`).join('')}
          </div>` : ''}
      </div>`;
  };

  function wireCards(root, ctx) {
    root.querySelectorAll('[data-srv]').forEach((el) => {
      const open = (e) => {
        const relay = e.target.closest('[data-relay]');
        const id = relay ? relay.dataset.relay : el.dataset.srv;
        Store.setActive(id);
        ctx.go('serverDetail', { id });
      };
      el.onclick = open;
      el.onkeydown = (e) => { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); open(e); } };
    });
  }

  /* ---------------- list ---------------- */
  S.servers = (ctx) => {
    const list = Store.state.servers;

    return {
      back: false, tab: 'servers',
      title: t('list_title'), sub: list.length ? t('list_sub') : undefined,
      action: { icon: 'plus', label: t('list_add'), onClick: () => ctx.go('serverForm', { intent: 'save' }) },
      body: list.length
        ? `${Store.mains().map((s) => S.serverCard(s, ctx)).join('')}
           ${Store.state.servers.filter((s) => s.role === 'relay' && !Store.server(s.mainId)).map((s) => S.serverCard(s, ctx)).join('')}`
        : `<div class="empty">
             <div class="art">${icon('server', 38)}</div>
             <b>${esc(t('list_empty'))}</b>
             <p>${esc(t('list_empty_sub'))}</p>
           </div>`,
      actions: [{ label: t('list_add'), icon: 'plus', onClick: () => ctx.go('serverForm', { intent: 'save' }) }],
      onMount(root) { wireCards(root, ctx); },
    };
  };

  /* ---------------- detail ---------------- */
  S.serverDetail = (ctx) => {
    const s = Store.server(ctx.params.id);
    if (!s) return { title: t('list_title'), body: `<div class="empty"><b>${esc(t('list_empty'))}</b></div>` };

    const isRelay = s.role === 'relay';
    const plus = Store.isPlus();
    const relays = Store.relaysOf(s.id);

    const actions = [];
    if (s.panel && s.credentials) actions.push(['act_dashboard', 'external', () => openPanel(s)]);
    if (!s.panel && !isRelay) actions.push(['home_install', 'server', () => ctx.go('preflight', { id: s.id })]);
    if (s.panel && plus) actions.push(['act_creds', 'key', () => credentialsSheet(s)]);
    if (s.panel) actions.push(['act_configs', 'gauge', () => ctx.go('optimize', { id: s.id })]);
    if (!isRelay && plus) actions.push(['act_relay', 'relay', () => ctx.go('relay', { id: s.id })]);
    if (!isRelay && plus && s.panel) actions.push(['act_node', 'node', () => nodeSheet(s)]);
    if (plus) actions.push(['act_terminal', 'terminal', () => ctx.go('terminal', { id: s.id })]);
    actions.push(['act_settings', 'cpu', () => ctx.go('serverForm', { intent: 'edit', id: s.id })]);
    if (plus) actions.push(['act_cleanup', 'broom', () => ctx.go('cleanup', { id: s.id })]);
    actions.push(['act_forget', 'trash', () => forgetSheet(s, ctx)]);

    return {
      title: s.label || s.ip, sub: t('srv_detail_sub'), tab: 'servers',
      body: `
        <div class="card card-glass">
          <div class="card-head">
            <span class="ico" style="background:var(--grad-glass);font-size:19px">${esc(s.flag || '🌐')}</span>
            <div>
              <h3>${esc(s.label || s.ip)}</h3>
              <p>${esc(t(isRelay ? 'role_relay' : 'role_main'))}${s.country ? ' · ' + esc(s.country) : ''}</p>
            </div>
            ${s.panel ? `<span class="badge ok">${esc(PANEL_LABEL[s.panel])}</span>` : ''}
          </div>
          <div class="kv">
            <div class="kv-row"><span class="k">${esc(t('srv_ip'))}</span><span class="v mono">${esc(s.ip)}</span>
              <button class="copybtn" data-cp="${esc(s.ip)}">${icon('copy', 14)}</button></div>
            <div class="kv-row"><span class="k">${esc(t('srv_port'))}</span><span class="v mono">${esc(s.sshPort)}</span></div>
            <div class="kv-row"><span class="k">${esc(t('srv_user'))}</span><span class="v mono">${esc(s.user)}</span></div>
            ${s.domain ? `<div class="kv-row"><span class="k">${esc(t('srv_domain'))}</span>
              <span class="v mono">${esc(s.domain)}</span>
              <button class="copybtn" data-cp="${esc(s.domain)}">${icon('copy', 14)}</button></div>` : ''}
            <div class="kv-row"><span class="k">${esc(t('pf_ram'))}</span>
              <span class="v mono">${I18n.num(s.ram)} MB${s.swap ? ` + ${I18n.num(s.swap)} MB swap` : ''}</span></div>
            ${isRelay && Store.server(s.mainId) ? `<div class="kv-row"><span class="k">${esc(t('main_of'))}</span>
              <span class="v">${esc(Store.server(s.mainId).label || Store.server(s.mainId).ip)}</span></div>` : ''}
          </div>
        </div>

        ${!isRelay && relays.length ? `
          <div class="section"><h2>${esc(t('list_relays'))}</h2><span class="line"></span></div>
          ${relays.map((r) => `
            <button class="opt" data-openrelay="${r.id}">
              <span class="mark" style="border:0;background:var(--cyan-soft);color:var(--cyan);width:34px;height:34px;flex:0 0 34px;border-radius:11px">${icon('relay', 17)}</span>
              <span class="body"><b>${esc(r.label || r.ip)}</b><span>${esc(r.ip)}</span></span>
              ${r.relayReady ? `<span class="badge ok">${icon('check', 11)}</span>` : `<span class="badge warn">${esc(t('next'))}</span>`}
            </button>`).join('')}` : ''}

        ${!plus ? `
          <div class="section"><h2>${esc(t('plan_plus'))}</h2><span class="line"></span></div>
          <div class="alert warn"><span class="ico">${icon('lock', 20)}</span>
            <div class="body"><b>${esc(t('plan_plus_note'))}</b><p>${esc(t('dl_free_hidden'))}</p></div></div>` : ''}

        <div class="section"><h2>${esc(t('srv_detail_sub'))}</h2><span class="line"></span></div>
        ${actions.map(([k, ic], i) => `
          <button class="opt" data-a="${i}">
            <span class="mark" style="border:0;background:${k === 'act_forget' || k === 'act_cleanup' ? 'var(--red-soft);color:var(--red)' : 'var(--cyan-soft);color:var(--cyan)'};width:34px;height:34px;flex:0 0 34px;border-radius:11px">${icon(ic, 17)}</span>
            <span class="body"><b>${esc(t(k))}</b></span>
          </button>`).join('')}`,
      onMount(root) {
        root.querySelectorAll('[data-a]').forEach((b) => { b.onclick = actions[+b.dataset.a][2]; });
        root.querySelectorAll('[data-cp]').forEach((b) => { b.onclick = () => UI.copy(b.dataset.cp); });
        root.querySelectorAll('[data-openrelay]').forEach((b) => {
          b.onclick = () => ctx.go('serverDetail', { id: b.dataset.openrelay });
        });
      },
    };
  };

  function openPanel(s) {
    const url = s.credentials?.url;
    if (!url) return;
    window.open(url, '_blank', 'noopener');
  }

  function credentialsSheet(s) {
    const c = s.credentials;
    if (!c) { UI.toast(t('dl_free_hidden'), 'bad'); return; }
    const { root } = UI.sheet({
      title: t('act_creds'),
      body: `<p>${esc(t('dl_sub'))}</p>
        <div class="kv">
          ${row(t('dl_url'), c.url, true)}
          ${row(t('dl_user'), c.user, true)}
          ${row(t('dl_pass'), c.pass, true)}
          ${row(t('dl_sub_link'), c.subLink, true)}
        </div>`,
      actions: [
        { label: t('dl_open'), cls: 'btn-primary', icon: 'external', onClick: () => openPanel(s) },
        { label: t('close'), cls: 'btn-ghost' },
      ],
    });
    root.querySelectorAll('[data-cp]').forEach((b) => { b.onclick = () => UI.copy(b.dataset.cp); });
  }

  const row = (k, v, mono) => `
    <div class="kv-row"><span class="k">${esc(k)}</span>
      <span class="v ${mono ? 'mono' : ''}">${esc(v)}</span>
      <button class="copybtn" data-cp="${esc(v)}">${icon('copy', 14)}</button></div>`;

  S.kvRow = row;

  function nodeSheet(s) {
    const others = Store.state.servers.filter((x) => x.id !== s.id && x.role !== 'relay');
    UI.sheet({
      title: t('act_node'),
      body: others.length
        ? `<p>${esc(t('act_node'))} — ${esc(PANEL_LABEL[s.panel] || '')}</p>
           ${others.map((o) => `<button class="opt"><span class="mark">${icon('check', 12)}</span>
             <span class="body"><b>${esc(o.label || o.ip)}</b><span>${esc(o.ip)}</span></span></button>`).join('')}`
        : `<p>${esc(t('list_empty_sub'))}</p>`,
      actions: [{ label: t('close'), cls: 'btn-soft' }],
    });
  }

  function forgetSheet(s, ctx) {
    UI.sheet({
      title: t('act_forget'),
      body: `<p>${esc(s.label || s.ip)} — ${esc(t('cl_body'))}</p>`,
      actions: [
        {
          label: t('act_forget'), cls: 'btn-danger', icon: 'trash',
          onClick: () => { Store.removeServer(s.id); UI.toast(t('act_forget'), 'ok'); ctx.resetTo('servers'); },
        },
        { label: t('cancel'), cls: 'btn-ghost' },
      ],
    });
  }

  /* ---------------- server form ---------------- */
  S.serverForm = (ctx) => {
    const editing = ctx.params.intent === 'edit' ? Store.server(ctx.params.id) : null;
    /* Fresh model each visit — never pre-fill from a previously entered server.
       It lives in ctx.state so the "testing connection" refresh keeps what was typed. */
    const st = ctx.state;
    if (!st.init) {
      st.init = true;
      st.busy = false;
      st.model = editing
        ? { ...editing }
        : { label: '', ip: '', sshPort: '22', user: 'root', password: '', domain: '', email: '', chatId: '', botToken: '' };
    }
    const model = st.model;

    const saved = Store.panelless();

    const submit = () => {
      const root = document.getElementById('viewport');
      const checks = [
        ['ip', Validate.ip(model.ip), t('err_ip')],
        ['sshPort', Validate.port(model.sshPort), t('err_port')],
        ['user', Validate.filled(model.user), t('err_req')],
        ['password', Validate.filled(model.password), t('err_req')],
      ];
      if (ctx.params.intent === 'install') {
        checks.push(['domain', Validate.domain(model.domain), t('err_domain')]);
        checks.push(['email', Validate.email(model.email), t('err_email')]);
      } else if (Validate.filled(model.domain)) {
        checks.push(['domain', Validate.domain(model.domain), t('err_domain')]);
      }
      const bad = checks.find(([, ok]) => !ok);
      if (bad) { Field.fail(root, bad[0], bad[2]); return; }

      const patch = {
        label: model.label.trim() || model.ip.trim(),
        ip: model.ip.trim(), sshPort: +model.sshPort, user: model.user.trim(),
        password: model.password, domain: model.domain.trim(), email: model.email.trim(),
        chatId: model.chatId.trim(), botToken: model.botToken.trim(),
      };

      if (ctx.params.intent === 'save') {
        const s = editing ? Store.updateServer(editing.id, patch) : Store.addServer(patch);
        UI.toast(t('save') + ' ✓', 'ok');
        ctx.resetTo('serverDetail', { id: s.id });
        return;
      }
      if (ctx.params.intent === 'edit') {
        Store.updateServer(editing.id, patch);
        UI.toast(t('save') + ' ✓', 'ok');
        ctx.back();
        return;
      }

      /* install intent → run the read-only connection check first */
      st.busy = true;
      ctx.refresh();
      setTimeout(() => {
        st.busy = false;
        const s = editing ? Store.updateServer(editing.id, patch) : Store.addServer(patch);
        Store.setActive(s.id);
        ctx.replace('preflight', { id: s.id });
      }, 1300);
    };

    return {
      title: t('srv_title'), sub: t('srv_sub'), tab: false,
      rail: ctx.params.intent === 'install' ? { total: 5, index: 0 } : undefined,
      body: `
        ${saved.length && ctx.params.intent === 'install' ? `
          <button class="opt" id="pickSaved">
            <span class="mark" style="border:0;background:var(--cyan-soft);color:var(--cyan);width:34px;height:34px;flex:0 0 34px;border-radius:11px">${icon('layers', 17)}</span>
            <span class="body"><b>${esc(t('srv_pick_saved'))}</b><span>${esc(t('srv_pick_saved_sub'))}</span></span>
            <span class="tail">${I18n.num(saved.length)}</span>
          </button>
          <div class="section"><h2>${esc(t('srv_title'))}</h2><span class="line"></span></div>` : ''}

        <div class="card">
          ${Field.text({ id: 'label', label: t('srv_name'), value: model.label, ph: 'Frankfurt Main', lead: 'server' })}
          ${Field.text({ id: 'ip', label: t('srv_ip'), value: model.ip, ph: '203.0.113.10', lead: 'globe', dir: 'ltr', mono: true, inputmode: 'decimal', req: true })}
          <div class="field-row">
            ${Field.text({ id: 'sshPort', label: t('srv_port'), value: model.sshPort, ph: '22', dir: 'ltr', mono: true, inputmode: 'numeric', req: true })}
            ${Field.text({ id: 'user', label: t('srv_user'), value: model.user, ph: 'root', dir: 'ltr', mono: true, req: true })}
          </div>
          ${Field.password({ id: 'password', label: t('srv_pass'), value: model.password, req: true })}
        </div>

        <div class="section"><h2>${esc(t('srv_domain'))}</h2><span class="line"></span></div>
        <div class="card">
          ${Field.text({ id: 'domain', label: t('srv_domain'), value: model.domain, ph: 'panel.example.com', lead: 'dns', dir: 'ltr', mono: true, help: t('srv_domain_help'), req: ctx.params.intent === 'install' })}
          ${Field.text({ id: 'email', label: t('srv_email'), value: model.email, ph: 'you@example.com', lead: 'mail', type: 'email', dir: 'ltr', req: ctx.params.intent === 'install' })}
        </div>

        <div class="section"><h2>${esc(t('srv_tg_title'))}</h2><span class="line"></span></div>
        <div class="card">
          <div class="card-head">
            <span class="ico">${icon('send', 18)}</span>
            <div><h3>${esc(t('srv_tg_title'))}</h3><p>${esc(t('srv_tg_sub'))}</p></div>
          </div>
          ${Field.text({ id: 'chatId', label: t('srv_chat'), value: model.chatId, ph: '123456789', dir: 'ltr', mono: true, inputmode: 'numeric' })}
          ${Field.text({ id: 'botToken', label: t('srv_token'), value: model.botToken, ph: '0000000000:AA…', dir: 'ltr', mono: true })}
        </div>`,
      actions: st.busy
        ? [{ label: t('srv_testing'), busy: true, disabled: true }]
        : ctx.params.intent === 'install'
          ? [{ label: t('srv_test'), icon: 'shield', onClick: submit },
             { hint: t('srv_sub') }]
          : [{ label: t('save'), icon: 'check', onClick: submit }],
      onMount(root) {
        Field.bind(root, model);
        root.querySelector('#pickSaved')?.addEventListener('click', () => {
          UI.sheet({
            title: t('srv_pick_saved'),
            body: saved.map((s) => `
              <button class="opt" data-pick="${s.id}">
                <span class="mark" style="border:0;background:var(--grad-glass);width:34px;height:34px;flex:0 0 34px;border-radius:11px;display:grid;place-items:center;font-size:16px">${esc(s.flag || '🌐')}</span>
                <span class="body"><b>${esc(s.label || s.ip)}</b><span>${esc(s.ip)}</span></span>
              </button>`).join(''),
            actions: [{ label: t('cancel'), cls: 'btn-ghost' }],
          }).root.querySelectorAll('[data-pick]').forEach((b) => {
            b.onclick = () => {
              UI.closeSheet();
              Store.setActive(b.dataset.pick);
              ctx.replace('serverFormPrefilled', { intent: 'install', id: b.dataset.pick });
            };
          });
        });
      },
    };
  };

  /* Prefilled variant: same form, values sourced from the saved server. */
  S.serverFormPrefilled = (ctx) => {
    const s = Store.server(ctx.params.id);
    if (!s) return S.serverForm(ctx);
    const view = S.serverForm({ ...ctx, params: { intent: 'edit', id: s.id } });
    view.sub = t('srv_pick_saved_sub');
    view.rail = { total: 5, index: 0 };
    view.actions = [{
      label: t('srv_test'), icon: 'shield',
      onClick: () => { Store.setActive(s.id); ctx.replace('preflight', { id: s.id }); },
    }, { hint: t('srv_sub') }];
    return view;
  };

  /* ---------------- cleanup ---------------- */
  S.cleanup = (ctx) => {
    const s = Store.server(ctx.params.id);
    const st = ctx.state;
    if (!st.init) { st.init = true; st.raw = false; st.model = { phrase: '' }; }
    const model = st.model;

    return {
      title: t('cl_title'), sub: t('cl_sub'), tab: false,
      body: `
        <div class="alert bad">
          <span class="ico">${icon('warn', 20)}</span>
          <div class="body"><b>${esc(t('cl_sub'))}</b><p>${esc(t('cl_body'))}</p></div>
        </div>

        <div class="card">
          <div class="kv">
            ${row(t('srv_name'), s?.label || s?.ip || '-')}
            ${row(t('srv_ip'), s?.ip || '-', true)}
          </div>
        </div>

        <div class="card">
          <div class="switchrow">
            <div class="body"><b>${esc(t('cl_raw'))}</b><span>${esc(t('cl_raw_sub'))}</span></div>
            <button class="switch" id="rawSw" role="switch" aria-checked="${st.raw}"></button>
          </div>
        </div>

        <div class="section"><h2>${esc(t('cl_type'))}</h2><span class="line"></span></div>
        <div class="card">
          <div class="alert warn" style="margin-bottom:14px">
            <span class="ico">${icon('copy', 20)}</span>
            <div class="body"><b>${esc(t('cl_phrase'))}</b><p>${esc(t('cl_type'))}</p></div>
          </div>
          <button class="btn btn-soft btn-sm" id="cpPhrase" style="width:100%;margin-bottom:12px">
            ${icon('copy', 15)}<span>${esc(t('copy'))}: ${esc(t('cl_phrase'))}</span></button>
          ${Field.text({ id: 'phrase', label: t('cl_type'), ph: t('cl_phrase'), req: true })}
        </div>`,
      actions: [{
        label: t('cl_go'), cls: 'btn-danger', icon: 'broom',
        onClick: () => {
          const root = document.getElementById('viewport');
          if (model.phrase.trim() !== t('cl_phrase')) { Field.fail(root, 'phrase', t('cl_mismatch')); return; }
          UI.sheet({
            title: t('cl_go'),
            body: `<p>${esc(st.raw ? t('cl_raw_sub') : t('cl_body'))}</p>`,
            actions: [
              {
                label: t('confirm'), cls: 'btn-danger', icon: 'check',
                onClick: () => {
                  if (s) Store.updateServer(s.id, { panel: null, credentials: null, inbounds: [], relayReady: false });
                  UI.toast(t('cl_go') + ' ✓', 'ok');
                  ctx.resetTo('servers');
                },
              },
              { label: t('cancel'), cls: 'btn-ghost' },
            ],
          });
        },
      }],
      onMount(root) {
        Field.bind(root, model);
        root.querySelector('#cpPhrase').onclick = () => UI.copy(t('cl_phrase'), t('cl_phrase'));
        const sw = root.querySelector('#rawSw');
        sw.onclick = () => { st.raw = !st.raw; sw.setAttribute('aria-checked', String(st.raw)); };
      },
    };
  };

  /* ---------------- terminal ---------------- */
  const TKEYS = ['Tab', 'Ctrl+C', '|', '~', '/', '-', '&&', 'sudo', 'systemctl', 'docker', '↑', '↓'];

  S.terminal = (ctx) => {
    const s = Store.server(ctx.params.id) || Store.active() || Store.mains()[0];
    /* Scrollback survives a refresh; `send` is re-bound on every mount. */
    const st = ctx.state;
    if (!st.init) {
      st.init = true;
      st.model = { cmd: '' };
      st.lines = [
        { p: '', o: `Welcome to Ubuntu 24.04.1 LTS (GNU/Linux 6.8.0-45-generic x86_64)` },
        { p: '', o: `Last login: ${new Date().toUTCString()}` },
      ];
    }
    const model = st.model;
    const lines = st.lines;
    let send = () => {};

    const DEMO = {
      'uname -a': 'Linux moon 6.8.0-45-generic #45-Ubuntu SMP x86_64 GNU/Linux',
      'free -m': '               total        used        free      shared  buff/cache   available\nMem:            1966         842         204          12         920         958\nSwap:           2047           0        2047',
      'df -h /': 'Filesystem      Size  Used Avail Use% Mounted on\n/dev/vda1        50G   9.4G   38G  20% /',
      'docker ps': 'CONTAINER ID   IMAGE                    STATUS         PORTS\n7c1a9e0b2f31   gozargah/marzban:latest  Up 6 hours     127.0.0.1:8000->8000/tcp',
      'sysctl net.ipv4.tcp_congestion_control': 'net.ipv4.tcp_congestion_control = bbr',
    };

    const paint = (root) => {
      const out = root.querySelector('.term-out');
      out.innerHTML = lines.map((l) =>
        (l.p ? `<span class="p">${esc(l.p)}</span>\n` : '') + `<span class="o">${esc(l.o)}</span>`).join('\n');
      out.scrollTop = out.scrollHeight;
    };

    return {
      title: t('term_title'), sub: t('term_sub'), tab: false,
      body: `
        <div class="card" style="padding:12px 14px;margin-bottom:12px">
          <div class="kv"><div class="kv-row" style="padding:4px 0;border:0">
            <span class="k">${esc(s ? (s.label || s.ip) : '-')}</span>
            <span class="v mono">${esc(s ? `${s.user}@${s.ip}:${s.sshPort}` : '')}</span>
            <span class="badge ok">${icon('check', 11)}<span>SSH</span></span>
          </div></div>
        </div>

        <div class="term">
          <div class="term-out"></div>
          <div class="term-keys">${TKEYS.map((k) => `<button class="tkey" data-k="${esc(k)}">${esc(k)}</button>`).join('')}</div>
          <div class="field" style="margin:0">
            <div class="control">
              <textarea id="f_cmd" name="cmd" placeholder="${esc(t('term_ph'))}" dir="ltr"></textarea>
            </div>
          </div>
        </div>`,
      actions: [
        { row: [
          { label: t('term_send'), cls: 'btn-primary', icon: 'send', onClick: () => send() },
          { label: t('term_copy'), cls: 'btn-soft', icon: 'copy', onClick: () => UI.copy(lines.map((l) => (l.p ? l.p + '\n' : '') + l.o).join('\n')) },
        ] },
        { label: t('term_clear'), cls: 'btn-ghost', icon: 'trash', onClick: () => { lines.length = 0; paint(document.getElementById('viewport')); } },
      ],
      onMount(root) {
        Field.bind(root, model);
        paint(root);
        root.querySelectorAll('[data-k]').forEach((b) => {
          b.onclick = () => {
            const ta = root.querySelector('#f_cmd');
            ta.value += (b.dataset.k === 'Tab' ? '\t' : b.dataset.k);
            model.cmd = ta.value;
            ta.focus();
          };
        });
        send = () => {
          const cmds = model.cmd.split('\n').map((c) => c.trim()).filter(Boolean);
          if (!cmds.length) return;
          cmds.forEach((c) => {
            lines.push({
              p: `${s ? s.user : 'root'}@${s ? (s.label || s.ip) : 'server'}:~# ${c}`,
              o: DEMO[c] ?? `${c.split(' ')[0]}: output is not simulated in this preview`,
            });
          });
          model.cmd = '';
          root.querySelector('#f_cmd').value = '';
          paint(root);
        };
      },
    };
  };
})(window.Screens || (window.Screens = {}));
