/* TON/Gram payment for Plus, and the buy-server / buy-domain request forms. */
(function (S) {
  const { icon, esc, Field, Validate, after } = UI;

  const WALLET = 'UQDkEMtTVrL9RjaWEdANbp3cSVqLhKFcGRrUPOOuDa2YYk9u';
  const PLUS_AMOUNT = 4;
  const GRAM_USD = 3.15;          /* placeholder rate; the app pulls this live */
  const OWNER_EMAIL = 'pashaie.pouya@gmail.com';
  const APP_EMAIL = 'moonvpnmanager@outlook.com';

  const newTag = () => 'MOON-' + Math.random().toString(36).slice(2, 8).toUpperCase();

  /* A deterministic block pattern with QR-style finder squares. It is a visual
     placeholder for the wallet code, not a scannable QR. */
  function qrArt(seedText) {
    const N = 21;
    let h = 0;
    for (const ch of seedText) h = (h * 31 + ch.charCodeAt(0)) >>> 0;

    const finder = (x, y) => {
      const inBox = (ox, oy) => x >= ox && x < ox + 7 && y >= oy && y < oy + 7;
      const ring = (ox, oy) => {
        const dx = x - ox, dy = y - oy;
        const edge = dx === 0 || dy === 0 || dx === 6 || dy === 6;
        const core = dx >= 2 && dx <= 4 && dy >= 2 && dy <= 4;
        return edge || core;
      };
      if (inBox(0, 0)) return ring(0, 0);
      if (inBox(N - 7, 0)) return ring(N - 7, 0);
      if (inBox(0, N - 7)) return ring(0, N - 7);
      return null;
    };

    let cells = '';
    for (let y = 0; y < N; y++) {
      for (let x = 0; x < N; x++) {
        h = (h * 1103515245 + 12345) >>> 0;
        const f = finder(x, y);
        const on = f === null ? (h >>> 16) % 100 < 46 : f;
        if (on) cells += `<rect x="${x}" y="${y}" width="1" height="1"/>`;
      }
    }
    return `<svg viewBox="0 0 ${N} ${N}" fill="#0B1220" shape-rendering="crispEdges">${cells}</svg>`;
  }

  /* ---------------- payment ---------------- */
  S.payment = (ctx) => {
    /* The tag has to be stable: a fresh one on every refresh would leave the
       user paying against a comment the app no longer expects. */
    const st = ctx.state;
    if (!st.init) {
      st.init = true;
      st.tag = ctx.params.tag || newTag();
      st.phase = 'idle';           /* idle | pending | ok */
      st.model = { email: Store.state.plusEmail || '' };
    }
    const tag = st.tag;
    const model = st.model;

    const check = () => {
      st.phase = 'pending';
      ctx.refresh();
      after(2600, () => {
        st.phase = 'ok';
        /* The owner's address is permanently Plus; anything else needs the tx. */
        Store.state.plusEmail = model.email.trim() || Store.state.plusEmail;
        Store.setPlan('plus');
        ctx.refresh();
      });
    };

    return {
      title: t('pay_title'), sub: t('pay_sub'), tab: false,
      body: st.phase === 'ok'
        ? `<div class="hero">
             <span class="hero-badge">${icon('check', 12)}<span>${esc(t('plus_active'))}</span></span>
             <h1>${esc(t('plus_active'))}</h1>
             <p>${esc(t('plan_plus_note'))}</p>
           </div>
           <div class="card" style="margin-top:14px">
             <div class="kv">
               <div class="kv-row"><span class="k">${esc(t('pay_tag'))}</span><span class="v mono">${esc(tag)}</span></div>
               <div class="kv-row"><span class="k">${esc(t('more_plus_state'))}</span>
                 <span class="v"><span class="badge plus">${esc(t('plan_plus'))}</span></span></div>
             </div>
           </div>`
        : `
        <div class="pay-amount">
          <div class="n">${I18n.num(PLUS_AMOUNT)}</div>
          <div class="u">${esc(t('plan_plus_unit'))}</div>
          <div class="fiat">${esc(t('pay_amount_fiat'))} $${I18n.num((PLUS_AMOUNT * GRAM_USD).toFixed(2))}</div>
        </div>

        <div class="qr">${qrArt(WALLET + tag)}</div>

        <div class="card">
          <div class="kv">
            <div class="kv-row"><span class="k">${esc(t('pay_wallet'))}</span>
              <span class="v mono">${esc(WALLET)}</span>
              <button class="copybtn" data-cp="${esc(WALLET)}">${icon('copy', 14)}</button></div>
            <div class="kv-row"><span class="k">${esc(t('pay_tag'))}</span>
              <span class="v mono">${esc(tag)}</span>
              <button class="copybtn" data-cp="${esc(tag)}">${icon('copy', 14)}</button></div>
          </div>
        </div>

        <div class="alert warn" style="margin-top:14px">
          <span class="ico">${icon('warn', 20)}</span>
          <div class="body"><b>${esc(t('pay_tag'))}</b><p>${esc(t('pay_tag_warn'))}</p></div>
        </div>

        <div class="section"><h2>${esc(t('buy_email'))}</h2><span class="line"></span></div>
        <div class="card">
          ${Field.text({ id: 'email', label: t('buy_email'), value: model.email, ph: OWNER_EMAIL, lead: 'mail', type: 'email', dir: 'ltr', req: true })}
          <div class="help">${esc(t('pay_fee'))}</div>
        </div>`,
      actions: st.phase === 'ok'
        ? [{ label: t('dl_to_list'), icon: 'server', onClick: () => ctx.resetTo('home') }]
        : st.phase === 'pending'
          ? [{ label: t('pay_pending'), busy: true, disabled: true }]
          : [
              { label: t('pay_open'), cls: 'btn-gold', icon: 'wallet', onClick: () => openWallet(tag) },
              { label: t('pay_check'), cls: 'btn-soft', icon: 'refresh', onClick: () => {
                  const root = document.getElementById('viewport');
                  if (!Validate.email(model.email)) { Field.fail(root, 'email', t('err_email')); return; }
                  check();
                } },
              { hint: t('pay_fee') },
            ],
      onMount(root) {
        Field.bind(root, model);
        root.querySelectorAll('[data-cp]').forEach((b) => {
          b.onclick = () => UI.copy(b.dataset.cp, b.dataset.cp === WALLET ? t('pay_wallet') : t('pay_tag'));
        });
      },
    };
  };

  function openWallet(tag) {
    const url = `ton://transfer/${WALLET}?amount=${PLUS_AMOUNT * 1e9}&text=${encodeURIComponent(tag)}`;
    /* On a phone this hands off to the wallet app; in the browser preview it
       usually cannot resolve, so we fall back to a copyable sheet. */
    const w = window.open(url, '_blank');
    if (!w) {
      UI.sheet({
        title: t('pay_open'),
        body: `<p>${esc(t('pay_tag_warn'))}</p>
          <div class="kv">
            <div class="kv-row"><span class="k">${esc(t('pay_wallet'))}</span>
              <span class="v mono">${esc(WALLET)}</span></div>
            <div class="kv-row"><span class="k">${esc(t('pay_tag'))}</span>
              <span class="v mono">${esc(tag)}</span></div>
          </div>`,
        actions: [
          { label: `${t('copy')}: ${t('pay_wallet')}`, cls: 'btn-soft', icon: 'copy', keepOpen: true, onClick: () => UI.copy(WALLET, t('pay_wallet')) },
          { label: `${t('copy')}: ${t('pay_tag')}`, cls: 'btn-soft', icon: 'copy', keepOpen: true, onClick: () => UI.copy(tag, t('pay_tag')) },
          { label: t('close'), cls: 'btn-ghost' },
        ],
      });
    }
  }

  /* ---------------- buy server / domain ----------------
     Prices shown are provider price + 30%, per the pricing decision. */
  const MARKUP = 1.3;

  const PROVIDERS = [
    { id: 'hetzner', name: 'Hetzner', plans: [
      { name: 'CX22 · 2 vCPU · 4 GB · 40 GB', base: 4.59, loc: 'Germany / Finland' },
      { name: 'CX32 · 4 vCPU · 8 GB · 80 GB', base: 7.59, loc: 'Germany / Finland' },
      { name: 'CPX41 · 8 vCPU · 16 GB · 240 GB', base: 26.40, loc: 'Germany / US' },
    ] },
    { id: 'digitalocean', name: 'DigitalOcean', plans: [
      { name: 'Basic · 1 vCPU · 1 GB · 25 GB', base: 6.00, loc: 'Amsterdam / Frankfurt' },
      { name: 'Basic · 2 vCPU · 2 GB · 60 GB', base: 18.00, loc: 'Amsterdam / London' },
      { name: 'Basic · 4 vCPU · 8 GB · 160 GB', base: 48.00, loc: 'Frankfurt / NYC' },
    ] },
    { id: 'vultr', name: 'Vultr', plans: [
      { name: 'Regular · 1 vCPU · 1 GB · 25 GB', base: 5.00, loc: 'Frankfurt / Paris' },
      { name: 'Regular · 2 vCPU · 4 GB · 80 GB', base: 20.00, loc: 'Amsterdam / Tokyo' },
      { name: 'High Freq · 3 vCPU · 8 GB · 256 GB', base: 48.00, loc: 'Frankfurt / London' },
    ] },
    { id: 'arvan', name: 'ArvanCloud', plans: [
      { name: 'G1 · 2 vCPU · 2 GB · 40 GB', base: 5.20, loc: 'Iran (Tehran)' },
      { name: 'G2 · 4 vCPU · 4 GB · 80 GB', base: 9.80, loc: 'Iran (Tehran)' },
    ] },
  ];

  const TLDS = [
    { tld: '.com', base: 11.00 },
    { tld: '.net', base: 13.00 },
    { tld: '.org', base: 12.00 },
    { tld: '.xyz', base: 3.00 },
    { tld: '.ir', base: 1.20 },
  ];

  const usd = (n) => '$' + I18n.num(n.toFixed(2));
  const gram = (n) => I18n.num((n / GRAM_USD).toFixed(2)) + ' Gram';

  S.buy = (ctx) => {
    const st = ctx.state;
    if (!st.init) {
      st.init = true;
      st.mode = ctx.params.mode || 'vps';
      st.providerId = PROVIDERS[0].id;
      st.planIndex = 0;
      st.tldIndex = 0;
      st.sending = false;
      st.model = { email: Store.state.plusEmail || '', domain: '' };
    }
    const model = st.model;

    const provider = () => PROVIDERS.find((p) => p.id === st.providerId);

    const send = () => {
      const root = document.getElementById('viewport');
      if (!Validate.email(model.email)) { Field.fail(root, 'email', t('err_email')); return; }
      if (st.mode === 'domain' && !Validate.filled(model.domain)) { Field.fail(root, 'domain', t('err_req')); return; }

      st.sending = true;
      ctx.refresh();
      after(1500, () => {
        st.sending = false;
        ctx.refresh();
        UI.toast(t('buy_sent'), 'ok');
      });
    };

    const vpsBody = () => {
      const p = provider();
      const plan = p.plans[st.planIndex];
      const price = plan.base * MARKUP;
      return `
        <div class="section"><h2>${esc(t('buy_provider'))}</h2><span class="line"></span></div>
        ${Field.select({
          id: 'provider', label: t('buy_provider'), value: st.providerId,
          options: PROVIDERS.map((x) => ({ value: x.id, label: x.name })),
        })}

        <div class="section"><h2>${esc(t('buy_plan'))}</h2><span class="line"></span></div>
        ${p.plans.map((pl, i) => `
          <button class="opt" data-plan="${i}" ${st.planIndex === i ? 'aria-pressed="true"' : ''}>
            <span class="mark">${icon('check', 12)}</span>
            <span class="body"><b>${esc(pl.name)}</b><span>${esc(pl.loc)}</span></span>
            <span class="tail">${esc(usd(pl.base * MARKUP))}</span>
          </button>`).join('')}

        <div class="card" style="margin-top:14px">
          <div class="kv">
            <div class="kv-row"><span class="k">${esc(t('buy_plan'))}</span><span class="v">${esc(plan.name)}</span></div>
            <div class="kv-row"><span class="k">${esc(t('pay_amount_fiat'))}</span><span class="v mono">${esc(usd(price))} / ${esc(gram(price))}</span></div>
          </div>
          <div class="help" style="margin-top:10px">${esc(t('buy_price_note'))} ${esc(t('pay_fee'))}</div>
        </div>`;
    };

    const domainBody = () => {
      const d = TLDS[st.tldIndex];
      const price = d.base * MARKUP;
      return `
        <div class="section"><h2>${esc(t('buy_domain'))}</h2><span class="line"></span></div>
        <div class="card">
          ${Field.text({ id: 'domain', label: t('srv_domain'), value: model.domain, ph: 'mypanel', lead: 'dns', dir: 'ltr', mono: true, req: true })}
          <div class="pills">
            ${TLDS.map((x, i) => `<button class="chip" data-tld="${i}" ${st.tldIndex === i ? 'aria-pressed="true"' : ''}>${esc(x.tld)}</button>`).join('')}
          </div>
        </div>

        <div class="card" style="margin-top:12px">
          <div class="kv">
            <div class="kv-row"><span class="k">${esc(t('srv_domain'))}</span>
              <span class="v mono">${esc((model.domain || 'mypanel') + d.tld)}</span></div>
            <div class="kv-row"><span class="k">${esc(t('pay_amount_fiat'))}</span>
              <span class="v mono">${esc(usd(price))} / ${esc(gram(price))}</span></div>
          </div>
        </div>

        <div class="alert info" style="margin-top:14px">
          <span class="ico">${icon('mail', 20)}</span>
          <div class="body"><b>${esc(t('buy_domain'))}</b><p>${esc(t('buy_domain_note'))}</p></div>
        </div>`;
    };

    return {
      title: t('buy_title'), sub: t('buy_sub'), tab: false,
      body: `
        <div class="btn-row">
          <button class="btn ${st.mode === 'vps' ? 'btn-primary' : 'btn-soft'} btn-sm" data-m="vps" style="width:100%">
            ${icon('server', 14)}<span>${esc(t('buy_vps'))}</span></button>
          <button class="btn ${st.mode === 'domain' ? 'btn-primary' : 'btn-soft'} btn-sm" data-m="domain" style="width:100%">
            ${icon('dns', 14)}<span>${esc(t('buy_domain'))}</span></button>
        </div>

        ${st.mode === 'vps' ? vpsBody() : domainBody()}

        <div class="section"><h2>${esc(t('buy_email'))}</h2><span class="line"></span></div>
        <div class="card">
          ${Field.text({ id: 'email', label: t('buy_email'), value: model.email, ph: 'you@example.com', lead: 'mail', type: 'email', dir: 'ltr', req: true })}
          <div class="help">${esc(t('buy_mail_fallback'))}</div>
          <div class="kv" style="margin-top:10px">
            <div class="kv-row"><span class="k">Moon</span>
              <span class="v mono">${esc(APP_EMAIL)}</span>
              <button class="copybtn" data-cp="${esc(APP_EMAIL)}">${icon('copy', 14)}</button></div>
          </div>
        </div>`,
      actions: st.sending
        ? [{ label: t('buy_send'), busy: true, disabled: true }]
        : [{ label: t('buy_send'), icon: 'send', onClick: send }, { hint: t('buy_sub') }],
      onMount(root) {
        Field.bind(root, model);
        root.querySelectorAll('[data-m]').forEach((b) => {
          b.onclick = () => { st.mode = b.dataset.m; ctx.refresh(); };
        });
        root.querySelectorAll('[data-plan]').forEach((b) => {
          b.onclick = () => { st.planIndex = +b.dataset.plan; ctx.refresh(); };
        });
        root.querySelectorAll('[data-tld]').forEach((b) => {
          b.onclick = () => { st.tldIndex = +b.dataset.tld; ctx.refresh(); };
        });
        root.querySelector('#f_provider')?.addEventListener('change', (e) => {
          st.providerId = e.target.value;
          st.planIndex = 0;
          ctx.refresh();
        });
        root.querySelectorAll('[data-cp]').forEach((b) => { b.onclick = () => UI.copy(b.dataset.cp); });
      },
    };
  };
})(window.Screens || (window.Screens = {}));
