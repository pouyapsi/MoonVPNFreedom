/* Preflight → panel pick → inbound/host → live install → delivery. */
(function (S) {
  const { icon, esc, Field, Validate, after } = UI;

  const PANELS = [
    { id: 'marzban', name: 'Marzban', sub: 'panel_marzban_sub', free: true, ram: 1024, initial: 'M' },
    { id: 'pasarguard', name: 'PasarGuard', sub: 'panel_pasarguard_sub', free: false, ram: 1024, initial: 'PG' },
    { id: '3xui', name: '3x-ui', sub: 'panel_3xui_sub', free: false, ram: 512, initial: '3X' },
    { id: 'hiddify', name: 'Hiddify', sub: 'panel_hiddify_sub', free: false, ram: 2048, initial: 'H' },
  ];
  S.PANELS = PANELS;
  S.panelName = (id) => (PANELS.find((p) => p.id === id) || {}).name || '';

  /* Stable pseudo-facts per server so a re-scan of the same box reads the same. */
  function facts(s) {
    const seed = [...String(s?.ip || '')].reduce((a, c) => a + c.charCodeAt(0), 0);
    const ram = s?.ram || 1024;
    const existing = s?.panel ? S.panelName(s.panel) : (seed % 5 === 0 ? 'X-UI (legacy)' : null);
    return {
      os: 'Ubuntu 24.04.1 LTS',
      arch: 'x86_64',
      root: s?.user === 'root',
      docker: seed % 3 === 0,
      disk: 18 + (seed % 32),
      ram,
      swap: s?.swap || 0,
      existing,
      web: existing ? 'nginx' : (seed % 4 === 0 ? 'apache2' : null),
      lowRam: ram < 1536 && !(s?.swap > 0),
    };
  }
  S.facts = facts;
  /* ---------------- preflight (read-only) ---------------- */
  S.preflight = (ctx) => {
    const s = Store.server(ctx.params.id) || Store.active();
    const f = facts(s);
    /* Per-visit state: ctx.refresh() re-runs this function, so anything the
       user changes has to live outside the call frame. */
    const st = ctx.state;
    if (!st.init) {
      st.init = true;
      st.phase = ctx.params.done ? 'done' : 'scan';
      st.choice = null;   /* existing-panel decision: remove | repair | side */
    }

    const tile = (key, ic, value, kind) => `
      <div class="pf ${kind || ''}">
        <div class="lb">${icon(ic, 13)}<span>${esc(t(key))}</span></div>
        <div class="vl">${esc(value)}</div>
      </div>`;

    const grid = () => `
      <div class="pf-grid">
        ${tile('pf_os', 'cpu', f.os, 'ok')}
        ${tile('pf_arch', 'cpu', f.arch, 'ok')}
        ${tile('pf_root', 'shield', f.root ? t('pf_ok') : t('pf_none'), f.root ? 'ok' : 'bad')}
        ${tile('pf_docker', 'docker', f.docker ? t('pf_ok') : t('pf_will_install'), f.docker ? 'ok' : 'warn')}
        ${tile('pf_disk', 'disk', `${I18n.num(f.disk)} GB`, f.disk > 8 ? 'ok' : 'bad')}
        ${tile('pf_ram', 'memory', `${I18n.num(f.ram)} MB`, f.lowRam ? 'warn' : 'ok')}
        ${tile('pf_swap', 'memory', f.swap ? `${I18n.num(f.swap)} MB` : t('pf_none'), f.swap ? 'ok' : 'warn')}
        ${tile('pf_web', 'globe', f.web || t('pf_none'), f.web ? 'warn' : 'ok')}
        ${f.existing
          ? `<div class="pf warn full"><div class="lb">${icon('layers', 13)}<span>${esc(t('pf_panel'))}</span></div>
             <div class="vl">${esc(f.existing)}</div></div>`
          : tile('pf_panel', 'layers', t('pf_none'), 'ok')}
      </div>`;

    const EXISTING = [
      ['remove', 'pf_ex_remove', 'pf_ex_remove_sub', 'trash'],
      ['repair', 'pf_ex_repair', 'pf_ex_repair_sub', 'refresh'],
      ['side', 'pf_ex_side', 'pf_ex_side_sub', 'layers'],
    ];

    const gate = () => !f.existing || !!st.choice;

    return {
      title: t('pf_title'), sub: t('pf_sub'), tab: false,
      rail: { total: 5, index: 1 },
      body: st.phase === 'scan'
        ? `<div class="card">
             <div class="card-head">
               <span class="ico"><span class="spin"></span></span>
               <div><h3>${esc(t('pf_title'))}</h3><p>${esc(t('pf_sub'))}</p></div>
             </div>
             <div class="steps">
               ${['st_connect', 'pf_os', 'pf_panel', 'pf_web'].map((k, i) => `
                 <div class="step ${i === 0 ? 'active' : ''}"><span class="bullet"></span>
                   <b>${esc(t(k))}</b></div>`).join('')}
             </div>
           </div>`
        : `<div class="card card-glass">
             <div class="card-head">
               <span class="ico" style="background:var(--grad-glass);font-size:18px">${esc(s?.flag || '🌐')}</span>
               <div><h3>${esc(s?.label || s?.ip || '-')}</h3><p>${esc(`${s?.user || 'root'}@${s?.ip || ''}:${s?.sshPort || 22}`)}</p></div>
               <span class="badge ok">${icon('check', 11)}<span>SSH</span></span>
             </div>
             ${grid()}
           </div>

           ${f.web ? `<div class="alert warn"><span class="ico">${icon('info', 20)}</span>
             <div class="body"><b>${esc(t('pf_web'))}: ${esc(f.web)}</b><p>${esc(t('pf_ports_busy'))}</p></div></div>` : ''}

           ${f.lowRam ? `<div class="alert warn"><span class="ico">${icon('memory', 20)}</span>
             <div class="body"><b>${esc(t('pf_swap_btn'))}</b><p>${esc(t('pf_swap_hint'))}</p></div></div>
             <div style="margin-top:12px"><button class="btn btn-soft" id="swapBtn">${icon('memory', 17)}<span>${esc(t('pf_swap_btn'))}</span></button></div>` : ''}

           ${f.existing ? `
             <div class="section"><h2>${esc(t('pf_existing_title'))}</h2><span class="line"></span></div>
             <div class="alert bad"><span class="ico">${icon('warn', 20)}</span>
               <div class="body"><b>${esc(f.existing)}</b><p>${esc(t('pf_existing_body'))}</p></div></div>
             <div style="margin-top:12px">
               ${EXISTING.map(([id, k, sub, ic]) => `
                 <button class="opt" data-ex="${id}" ${st.choice === id ? 'aria-pressed="true"' : ''}
                   ${id === 'side' && f.web ? 'disabled' : ''}>
                   <span class="mark">${icon('check', 12)}</span>
                   <span class="body"><b>${esc(t(k))}</b><span>${esc(t(sub))}</span></span>
                 </button>`).join('')}
             </div>` : ''}`,
      actions: st.phase === 'scan'
        ? [{ label: t('pf_title'), busy: true, disabled: true }]
        : [{
            label: t('next'), icon: 'back', disabled: !gate(),
            onClick: () => ctx.go('panelPick', { id: s?.id, mode: st.choice }),
          },
          { hint: f.existing && !st.choice ? t('pf_existing_body') : t('pf_sub') }],
      onMount(root) {
        if (st.phase === 'scan') {
          const steps = root.querySelectorAll('.step');
          steps.forEach((el, i) => {
            after(320 + i * 380, () => {
              el.classList.remove('active');
              el.classList.add('done');
              el.querySelector('.bullet').innerHTML = icon('check', 9);
              steps[i + 1]?.classList.add('active');
            });
          });
          after(320 + steps.length * 380 + 260, () => { st.phase = 'done'; ctx.refresh(); });
          return;
        }

        root.querySelector('#swapBtn')?.addEventListener('click', () => swapSheet(s, ctx));
        root.querySelectorAll('[data-ex]').forEach((b) => {
          b.onclick = () => {
            st.choice = b.dataset.ex;
            ctx.refresh();
          };
        });
      },
    };
  };

  function swapSheet(s, ctx) {
    UI.sheet({
      title: t('pf_swap_btn'),
      body: `<p>${esc(t('pf_swap_hint'))}</p>
        <div class="kv">
          <div class="kv-row"><span class="k">${esc(t('pf_ram'))}</span><span class="v mono">${I18n.num(s?.ram || 0)} MB</span></div>
          <div class="kv-row"><span class="k">${esc(t('pf_swap'))}</span><span class="v mono">${I18n.num(s?.swap || 0)} MB → 2048 MB</span></div>
        </div>`,
      actions: [
        {
          label: t('confirm'), cls: 'btn-primary', icon: 'check',
          onClick: () => {
            if (s) Store.updateServer(s.id, { swap: 2048 });
            UI.toast(t('pf_swap_btn') + ' ✓', 'ok');
            ctx.refresh();
          },
        },
        { label: t('cancel'), cls: 'btn-ghost' },
      ],
    });
  }
  /* ---------------- panel picker ---------------- */
  S.panelPick = (ctx) => {
    const s = Store.server(ctx.params.id) || Store.active();
    const plus = Store.isPlus();
    const f = facts(s);
    const st = ctx.state;
    if (!st.init) { st.init = true; st.pick = plus ? (s?.panel || 'marzban') : 'marzban'; }

    return {
      title: t('panel_title'), sub: t('panel_sub'), tab: false,
      rail: { total: 5, index: 2 },
      body: `
        ${!plus ? `<div class="alert info"><span class="ico">${icon('lock', 20)}</span>
          <div class="body"><b>${esc(t('panel_free_locked'))}</b><p>${esc(t('plan_free_note'))}</p></div></div>
          <div style="height:14px"></div>` : ''}

        <div class="panels">
          ${PANELS.map((p) => {
            const locked = !plus && !p.free;
            const tight = f.ram < p.ram && !f.swap;
            return `
              <button class="panel-pick" data-p="${p.id}" ${locked ? 'disabled' : ''}
                ${st.pick === p.id ? 'aria-pressed="true"' : ''}>
                <span class="lg">${locked ? icon('lock', 17) : esc(p.initial)}</span>
                <b>${esc(p.name)}</b>
                <span>${esc(t(p.sub))}</span>
                ${tight && !locked ? `<span class="badge warn" style="margin-top:8px">${I18n.num(p.ram)} MB</span>` : ''}
              </button>`;
          }).join('')}
          <div class="panel-locked">${esc(t('panel_soon'))}</div>
        </div>

        ${ctx.params.mode ? `
          <div class="section"><h2>${esc(t('pf_existing_title'))}</h2><span class="line"></span></div>
          <div class="alert info"><span class="ico">${icon('info', 20)}</span>
            <div class="body"><b>${esc(t({ remove: 'pf_ex_remove', repair: 'pf_ex_repair', side: 'pf_ex_side' }[ctx.params.mode]))}</b>
            <p>${esc(t({ remove: 'pf_ex_remove_sub', repair: 'pf_ex_repair_sub', side: 'pf_ex_side_sub' }[ctx.params.mode]))}</p></div></div>` : ''}`,
      actions: [{
        label: t('next'), icon: 'back',
        onClick: () => ctx.go('inbound', { id: s?.id, panel: st.pick, mode: ctx.params.mode }),
      }],
      onMount(root) {
        root.querySelectorAll('[data-p]').forEach((b) => {
          b.onclick = () => {
            st.pick = b.dataset.p;
            root.querySelectorAll('[data-p]').forEach((x) =>
              x.setAttribute('aria-pressed', String(x.dataset.p === st.pick)));
          };
        });
      },
    };
  };

  /* ---------------- inbound + host settings ----------------
     Free plan builds exactly one inbound. Plus may pick up to MAX_INBOUNDS —
     the cap is what keeps a "select all" tap from minting dozens of configs. */
  const MAX_INBOUNDS = 4;

  const COMBOS = [
    { id: 'vless-reality', name: 'VLESS · Reality', sub: 'بهترین پایداری در شبکه ایران', proto: 'VLESS', transport: 'Reality', best: true, panels: ['marzban', 'pasarguard', '3xui', 'hiddify'] },
    { id: 'vless-xhttp', name: 'VLESS · XHTTP/TLS', sub: 'مسیر HTTPS استاندارد روی دامنه', proto: 'VLESS', transport: 'XHTTP/TLS', best: true, panels: ['marzban', 'pasarguard', 'hiddify'] },
    { id: 'vless-ws', name: 'VLESS · WS/TLS', sub: 'سازگار با CDN و Relay', proto: 'VLESS', transport: 'WS/TLS', panels: ['marzban', 'pasarguard', '3xui', 'hiddify'] },
    { id: 'vless-grpc', name: 'VLESS · gRPC', sub: 'مناسب شبکه‌های با بازرسی بالا', proto: 'VLESS', transport: 'gRPC', panels: ['marzban', 'pasarguard', '3xui'] },
    { id: 'vmess-ws', name: 'VMess · WS/TLS', sub: 'برای کلاینت‌های قدیمی‌تر', proto: 'VMess', transport: 'WS/TLS', panels: ['marzban', '3xui', 'hiddify'] },
    { id: 'trojan-tcp', name: 'Trojan · TCP/TLS', sub: 'ساده و کم‌سرعت‌افت', proto: 'Trojan', transport: 'TCP/TLS', panels: ['marzban', 'pasarguard', '3xui'] },
    { id: 'ss-tcp', name: 'Shadowsocks · TCP', sub: 'پشتیبان سبک بدون TLS', proto: 'SS', transport: 'TCP', panels: ['marzban', 'pasarguard', '3xui', 'hiddify'] },
  ];
  S.COMBOS = COMBOS;

  const randPort = () => 20000 + Math.floor(Math.random() * 40000);

  S.inbound = (ctx) => {
    const s = Store.server(ctx.params.id) || Store.active();
    const panel = ctx.params.panel || s?.panel || 'marzban';
    const plus = Store.isPlus();
    const available = COMBOS.filter((c) => c.panels.includes(panel));
    const auto = available.filter((c) => c.best).slice(0, plus ? 2 : 1).map((c) => c.id);

    const st = ctx.state;
    if (!st.init) {
      st.init = true;
      st.mode = 'auto';            /* auto | advanced */
      st.picked = new Set(auto);
      st.portMode = 'random';
      st.model = { port: String(randPort()) };
    }
    const model = st.model;

    const build = () => {
      const root = document.getElementById('viewport');
      if (st.portMode === 'manual' && !Validate.port(model.port)) {
        Field.fail(root, 'port', t('err_port')); return;
      }
      const list = [...st.picked].slice(0, plus ? MAX_INBOUNDS : 1).map((id, i) => {
        const c = COMBOS.find((x) => x.id === id);
        return {
          id: Store.uid(),
          name: c.name,
          protocol: c.proto,
          transport: c.transport,
          port: st.portMode === 'manual' ? +model.port + i : randPort(),
          ping: 0,
          status: 'pending',
        };
      });
      ctx.go('install', { id: s?.id, panel, mode: ctx.params.mode, inbounds: list });
    };

    const comboRow = (c) => `
      <button class="opt check" data-c="${c.id}" ${st.picked.has(c.id) ? 'aria-pressed="true"' : ''}>
        <span class="mark">${icon('check', 12)}</span>
        <span class="body">
          <b>${esc(c.name)}</b>
          <span>${esc(c.sub)}</span>
        </span>
        ${c.best ? `<span class="badge ok">${icon('bolt', 11)}</span>` : ''}
      </button>`;

    return {
      title: t('inb_title'), sub: t('inb_sub'), tab: false,
      rail: { total: 5, index: 3 },
      body: `
        <button class="opt" data-mode="auto" ${st.mode === 'auto' ? 'aria-pressed="true"' : ''}>
          <span class="mark">${icon('check', 12)}</span>
          <span class="body"><b>${esc(t('inb_auto'))}</b><span>${esc(t('inb_auto_sub'))}</span></span>
        </button>
        <button class="opt" data-mode="advanced" ${st.mode === 'advanced' ? 'aria-pressed="true"' : ''} ${plus ? '' : 'disabled'}>
          <span class="mark">${icon(plus ? 'check' : 'lock', 12)}</span>
          <span class="body"><b>${esc(t('inb_advanced'))}</b><span>${esc(plus ? t('inb_advanced_sub') : t('panel_free_locked'))}</span></span>
        </button>

        ${st.mode === 'auto' ? `
          <div class="section"><h2>${esc(t('inb_auto'))}</h2><span class="line"></span></div>
          ${auto.map((id) => {
            const c = COMBOS.find((x) => x.id === id);
            return `<div class="cfg">
              <div class="cfg-top">
                <span class="badge info">${icon('bolt', 11)}<span>${esc(c.proto)}</span></span>
                <span class="nm"><b>${esc(c.name)}</b><span>${esc(c.transport)}</span></span>
              </div>
            </div>`;
          }).join('')}
        ` : `
          <div class="section"><h2>${esc(t('inb_advanced'))}</h2>
            <span class="line"></span>
            <span class="badge ${st.picked.size > MAX_INBOUNDS ? 'bad' : 'info'}">${I18n.num(st.picked.size)} ${esc(t('inb_selected'))}</span>
          </div>
          ${available.map(comboRow).join('')}
          <div class="help" style="margin-top:10px">${esc(t('inb_limit'))}</div>

          <div class="section"><h2>${esc(t('inb_port_mode'))}</h2><span class="line"></span></div>
          <div class="btn-row">
            <button class="btn ${st.portMode === 'random' ? 'btn-primary' : 'btn-soft'} btn-sm" data-pm="random" style="width:100%">${esc(t('inb_port_random'))}</button>
            <button class="btn ${st.portMode === 'manual' ? 'btn-primary' : 'btn-soft'} btn-sm" data-pm="manual" style="width:100%">${esc(t('inb_port_manual'))}</button>
          </div>
          ${st.portMode === 'manual' ? `<div style="margin-top:12px">${Field.text({
            id: 'port', label: t('inb_port_manual_lb'), value: model.port,
            ph: '443', dir: 'ltr', mono: true, inputmode: 'numeric', req: true,
          })}</div>` : ''}
        `}

        <div class="alert info" style="margin-top:16px">
          <span class="ico">${icon('info', 20)}</span>
          <div class="body"><b>${esc(t('inb_wg_hidden'))}</b><p>${esc(t('inb_limit'))}</p></div>
        </div>`,
      actions: [{
        label: t('inb_build'), icon: 'bolt',
        disabled: st.picked.size === 0 || st.picked.size > MAX_INBOUNDS,
        onClick: build,
      }],
      onMount(root) {
        if (st.mode === 'advanced' && st.portMode === 'manual') Field.bind(root, model);

        root.querySelectorAll('[data-mode]').forEach((b) => {
          b.onclick = () => {
            st.mode = b.dataset.mode;
            if (st.mode === 'auto') st.picked = new Set(auto);
            ctx.refresh();
          };
        });
        root.querySelectorAll('[data-c]').forEach((b) => {
          b.onclick = () => {
            const id = b.dataset.c;
            if (st.picked.has(id)) st.picked.delete(id);
            else if (st.picked.size >= MAX_INBOUNDS) { UI.toast(t('inb_limit'), 'bad'); return; }
            else st.picked.add(id);
            ctx.refresh();
          };
        });
        root.querySelectorAll('[data-pm]').forEach((b) => {
          b.onclick = () => { st.portMode = b.dataset.pm; ctx.refresh(); };
        });
      },
    };
  };
  /* ---------------- live install ----------------
     Steps advance one at a time. Once a step starts, every earlier control is
     locked so a flaky connection cannot make the user run a stage twice. */
  const STEPS = [
    { key: 'st_connect', sub: 'st_connect_sub', ms: 1400, log: [
      ['cmd', 'ssh -o ServerAliveInterval=20 root@$HOST'],
      ['', 'kex: curve25519-sha256, cipher: aes256-gcm@openssh.com'],
      ['ok', 'session established · keepalive 20s · pool reuse on'],
    ] },
    { key: 'st_prepare', ms: 2600, log: [
      ['cmd', 'apt-get update -qq && apt-get install -y curl socat'],
      ['warn', 'security.ubuntu.com unreachable — continuing best-effort'],
      ['cmd', 'curl -fsSL https://get.docker.com | sh'],
      ['ok', 'docker 27.1.1 · compose v2.29.2 ready'],
    ] },
    { key: 'st_cert', ms: 2400, log: [
      ['cmd', 'acme.sh --issue -d $DOMAIN --standalone'],
      ['', 'Verifying $DOMAIN · pending → valid'],
      ['ok', 'fullchain.pem + privkey.pem installed'],
    ] },
    { key: 'st_panel', ms: 3200, log: [
      ['cmd', 'docker compose up -d --remove-orphans'],
      ['', 'migrating database · 14 revisions applied'],
      ['ok', 'container running · API 127.0.0.1:8000 → 200'],
    ] },
    { key: 'st_admin', ms: 1800, log: [
      ['cmd', 'docker exec -i $CID panel admin create --sudo'],
      ['ok', 'administrator created · token verified 200'],
    ] },
    { key: 'st_inbound', ms: 2200, log: [
      ['cmd', 'POST /api/inbound · POST /api/host'],
      ['', 'reality sni=www.cloudflare.com security=inbound_default'],
      ['ok', 'inbounds + host settings stored and re-read'],
    ] },
    { key: 'st_firewall', ms: 1300, log: [
      ['cmd', 'ufw allow 443,8000 + saved inbound ports'],
      ['ok', 'all required ports reachable from internet'],
    ] },
    { key: 'st_test', ms: 2800, log: [
      ['cmd', 'GET /sub/<token> · xray probe per inbound'],
      ['ok', 'VLESS Reality 84 ms · VLESS XHTTP 121 ms'],
      ['warn', 'Shadowsacks 240 ms — kept, flagged for review'],
    ] },
    { key: 'st_deliver', ms: 900, log: [
      ['ok', 'credentials sealed into encrypted device storage'],
    ] },
  ];

  S.install = (ctx) => {
    const s = Store.server(ctx.params.id) || Store.active();
    const panel = ctx.params.panel || s?.panel || 'marzban';
    const plus = Store.isPlus();
    const inbounds = ctx.params.inbounds || [];

    /* Resume point survives a route change via the store, as the app does.
       Live progress lives in ctx.state so a refresh mid-install keeps the
       running phase (and the locked chrome) instead of falling back to idle. */
    const cp = Store.state.checkpoint;
    const resumable = cp && cp.serverId === s?.id && cp.panel === panel;
    const st = ctx.state;
    if (!st.init) {
      st.init = true;
      st.index = resumable ? cp.stepIndex : 0;
      st.phase = resumable && cp.broken ? 'broken' : 'idle';   /* idle | running | broken | done */
      st.lines = resumable ? (cp.lines || []) : [];
    }

    const stamp = () => {
      const d = new Date();
      return `${String(d.getHours()).padStart(2, '0')}:${String(d.getMinutes()).padStart(2, '0')}:${String(d.getSeconds()).padStart(2, '0')}`;
    };

    const push = (kind, text) => {
      st.lines.push({ kind, ts: stamp(), text });
      const box = document.querySelector('#insLog');
      if (!box) return;
      box.insertAdjacentHTML('beforeend',
        `<div class="ln ${kind}"><span class="ts">${esc(st.lines[st.lines.length - 1].ts)}</span><span class="tx">${esc(text)}</span></div>`);
      box.scrollTop = box.scrollHeight;
    };

    const paintSteps = () => {
      document.querySelectorAll('#insSteps .step').forEach((el, i) => {
        el.className = 'step' + (i < st.index ? ' done' : i === st.index && st.phase === 'running' ? ' active' : i === st.index && st.phase === 'broken' ? ' failed' : '');
        const b = el.querySelector('.bullet');
        b.innerHTML = i < st.index ? icon('check', 9) : i === st.index && st.phase === 'broken' ? icon('close', 9) : '';
      });
    };

    const persist = (broken) => Store.setCheckpoint({ serverId: s?.id, panel, stepIndex: st.index, lines: st.lines, broken: !!broken });

    const runFrom = (start) => {
      st.phase = 'running';
      ctx.refresh();
      let delay = 220;
      for (let i = start; i < STEPS.length; i++) {
        const step = STEPS[i];
        after(delay, () => {
          st.index = i;
          paintSteps();
          push('cmd', `── ${t(step.key)}`);
        });
        step.log.forEach(([kind, text], j) => {
          after(delay + (j + 1) * (step.ms / (step.log.length + 1)), () => push(kind || '', text));
        });
        delay += step.ms;
        after(delay, () => {
          st.index = i + 1;
          paintSteps();
          persist();
          if (i === STEPS.length - 1) finish();
        });
      }
    };

    const finish = () => {
      st.phase = 'done';
      const built = inbounds.length
        ? inbounds.map((x, i) => ({ ...x, ping: [84, 121, 240, 168][i] ?? 130, status: i === 2 ? 'warn' : 'ok' }))
        : (s?.inbounds || []);
      const path = plus ? 'dashboard' : 'moon';
      if (s) {
        Store.updateServer(s.id, {
          panel, panelPath: path, inbounds: built,
          credentials: {
            url: `https://${s.domain || s.ip}/${path}`,
            user: s.user === 'root' ? 'pouya' : s.user,
            pass: s.password || 'set-at-install',
            subLink: `https://${s.domain || s.ip}/sub/${Math.random().toString(36).slice(2, 8)}/test-user`,
          },
        });
      }
      Store.clearCheckpoint();
      ctx.replace('delivery', { id: s?.id, panel });
    };

    /* One simulated drop, so the resume path is reachable in the preview. */
    const runWithDrop = () => {
      st.phase = 'running';
      ctx.refresh();
      let delay = 220;
      const stopAt = 3;
      for (let i = 0; i < stopAt; i++) {
        const step = STEPS[i];
        after(delay, () => { st.index = i; paintSteps(); push('cmd', `── ${t(step.key)}`); });
        step.log.forEach(([kind, text], j) => {
          after(delay + (j + 1) * (step.ms / (step.log.length + 1)), () => push(kind || '', text));
        });
        delay += step.ms;
        after(delay, () => { st.index = i + 1; paintSteps(); persist(); });
      }
      after(delay + 700, () => {
        st.phase = 'broken';
        push('err', 'session is down — mobile link dropped mid-step');
        persist(true);
        ctx.refresh();
      });
    };

    const locked = st.phase === 'running';

    return {
      title: t('ins_title'), sub: S.panelName(panel), tab: false,
      back: !locked,
      rail: { total: 5, index: 4 },
      body: `
        <div class="alert info">
          <span class="ico">${icon('info', 20)}</span>
          <div class="body"><b>${esc(t('ins_flaky'))}</b></div>
        </div>

        <div class="card" style="margin-top:14px">
          <div class="card-head">
            <span class="ico">${st.phase === 'running' ? '<span class="spin"></span>' : icon(st.phase === 'broken' ? 'warn' : 'server', 18)}</span>
            <div>
              <h3>${esc(S.panelName(panel))}</h3>
              <p>${esc(st.phase === 'running' ? t('ins_running') : st.phase === 'broken' ? t('ins_resume') : `${I18n.num(st.index)} ${t('of')} ${I18n.num(STEPS.length)}`)}</p>
            </div>
            <span class="badge ${st.phase === 'broken' ? 'bad' : st.phase === 'running' ? 'info' : ''}">${I18n.num(Math.round((st.index / STEPS.length) * 100))}%</span>
          </div>
          <div class="meter ${st.phase === 'broken' ? 'bad' : ''}"><i style="width:${(st.index / STEPS.length) * 100}%"></i></div>
        </div>

        <div class="section"><h2>${esc(t('ins_title'))}</h2><span class="line"></span></div>
        <div class="steps" id="insSteps">
          ${STEPS.map((step, i) => `
            <div class="step ${i < st.index ? 'done' : ''}">
              <span class="bullet">${i < st.index ? icon('check', 9) : ''}</span>
              <b>${esc(t(step.key))}</b>
              ${step.sub ? `<span>${esc(t(step.sub))}</span>` : ''}
            </div>`).join('')}
        </div>

        <div class="section"><h2>${esc(t('ins_log'))}</h2><span class="line"></span></div>
        <div class="console-bar">
          <span class="lb">${esc(t('ins_log'))}</span>
          <button class="copybtn" id="cpLog">${icon('copy', 14)}</button>
        </div>
        <div class="console" id="insLog">
          ${st.lines.map((l) => `<div class="ln ${l.kind}"><span class="ts">${esc(l.ts)}</span><span class="tx">${esc(l.text)}</span></div>`).join('')}
        </div>

        ${st.phase === 'broken' ? `
          <div class="alert bad" style="margin-top:14px">
            <span class="ico">${icon('error', 20)}</span>
            <div class="body"><b>${esc(t('ins_resume'))}</b><p>${esc(t('ins_flaky'))}</p></div>
          </div>` : ''}`,
      actions: st.phase === 'running'
        ? [{ label: t('ins_running'), busy: true, disabled: true }, { hint: t('ins_locked_hint') }]
        : st.phase === 'broken'
          ? [{ label: t('ins_resume'), icon: 'refresh', onClick: () => runFrom(st.index) },
             { hint: t('ins_locked_hint') }]
          : [{ label: st.index > 0 ? t('ins_resume') : t('ins_start'), icon: 'bolt',
               onClick: () => (st.index > 0 ? runFrom(st.index) : runWithDrop()) },
             { hint: t('ins_flaky') }],
      onMount(root) {
        root.querySelector('#cpLog').onclick = () =>
          UI.copy(st.lines.map((l) => `${l.ts} ${l.text}`).join('\n'), t('ins_log'));
        const box = root.querySelector('#insLog');
        box.scrollTop = box.scrollHeight;
        paintSteps();
      },
    };
  };
  /* ---------------- delivery ----------------
     Plus sees the credentials. Free sees only that they were stored, per the
     free-tier rule, and is told what unlocks them. */
  S.delivery = (ctx) => {
    const s = Store.server(ctx.params.id) || Store.active();
    const panel = ctx.params.panel || s?.panel;
    const plus = Store.isPlus();
    const c = s?.credentials;
    const relayPending = s && !s.relayReady;

    const row = (k, v) => `
      <div class="kv-row"><span class="k">${esc(k)}</span>
        <span class="v mono">${esc(v)}</span>
        <button class="copybtn" data-cp="${esc(v)}">${icon('copy', 14)}</button></div>`;

    return {
      title: t('dl_title'), sub: t('dl_sub'), tab: false, back: false,
      body: `
        <div class="hero">
          <span class="hero-badge">${icon('check', 12)}<span>${esc(S.panelName(panel))}</span></span>
          <h1>${esc(t('dl_title'))}</h1>
          <p>${esc(plus ? t('dl_sub') : t('dl_free_hidden'))}</p>
        </div>

        ${plus && c ? `
          <div class="section"><h2>${esc(t('act_creds'))}</h2><span class="line"></span></div>
          <div class="card">
            <div class="kv">
              ${row(t('dl_url'), c.url)}
              ${row(t('dl_user'), c.user)}
              ${row(t('dl_pass'), c.pass)}
              ${row(t('dl_sub_link'), c.subLink)}
            </div>
          </div>` : `
          <div class="section"><h2>${esc(t('act_creds'))}</h2><span class="line"></span></div>
          <div class="alert warn">
            <span class="ico">${icon('lock', 20)}</span>
            <div class="body"><b>${esc(t('dl_free_hidden'))}</b><p>${esc(t('plan_plus_note'))}</p></div>
          </div>
          <div style="margin-top:12px">
            <button class="btn btn-gold" id="dlPlus">${icon('wallet', 17)}<span>${esc(t('plan_buy'))}</span></button>
          </div>`}

        ${s?.inbounds?.length ? `
          <div class="section"><h2>${esc(t('opt_configs'))}</h2><span class="line"></span></div>
          ${s.inbounds.map((ib) => `
            <div class="cfg">
              <div class="cfg-top">
                <span class="badge ${ib.status === 'ok' ? 'ok' : 'warn'}">${icon(ib.status === 'ok' ? 'check' : 'warn', 11)}</span>
                <span class="nm"><b>${esc(ib.name)}</b><span>${esc(ib.protocol)} · ${esc(ib.transport)} · :${I18n.num(ib.port)}</span></span>
                <span class="badge ${ib.ping < 150 ? 'ok' : 'warn'}">${I18n.num(ib.ping)} ms</span>
              </div>
            </div>`).join('')}` : ''}

        ${relayPending ? `
          <div class="alert info" style="margin-top:16px">
            <span class="ico">${icon('relay', 20)}</span>
            <div class="body"><b>${esc(t('act_relay'))}</b><p>${esc(t('dl_relay_note'))}</p></div>
          </div>` : ''}`,
      actions: [
        ...(plus && c ? [{ label: t('dl_open'), icon: 'external', onClick: () => window.open(c.url, '_blank', 'noopener') }] : []),
        {
          label: t('dl_to_list'), cls: plus && c ? 'btn-soft' : 'btn-primary', icon: 'server',
          onClick: () => {
            if (relayPending) UI.toast(t('dl_relay_note'), 'info');
            ctx.resetTo('servers');
          },
        },
      ],
      onMount(root) {
        root.querySelectorAll('[data-cp]').forEach((b) => { b.onclick = () => UI.copy(b.dataset.cp); });
        root.querySelector('#dlPlus')?.addEventListener('click', () => ctx.go('payment'));
      },
    };
  };
})(window.Screens || (window.Screens = {}));
