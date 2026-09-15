/* Splash, plan selection, Plus feature page, home, more. */
(function (S) {
  const { icon, esc } = UI;

  S.splash = (ctx) => {
    setTimeout(() => {
      if (ctx.route !== 'splash') return;
      ctx.replace(Store.state.plan ? 'home' : 'plan');
    }, 1500);

    return {
      chrome: false, back: false, tab: false,
      body: `
        <div class="splash">
          <div class="splash-mark">
            <svg viewBox="0 0 48 48" fill="none">
              <defs><linearGradient id="sm" x1="0" y1="0" x2="1" y2="1">
                <stop offset="0" stop-color="#22D3EE"/><stop offset="1" stop-color="#818CF8"/></linearGradient></defs>
              <path fill="url(#sm)" d="M30 4a20 20 0 1 0 14 24 16 16 0 1 1-14-24z"/>
            </svg>
          </div>
          <h1>${esc(t('app'))}</h1>
          <p class="slogan">${esc(t('slogan')).replace(/\n/g, '<br>')}</p>
          <span class="dots"><i></i><i></i><i></i></span>
          <p class="ver">${esc(t('splash_ver'))}</p>
        </div>`,
    };
  };

  /* ---------------- plan selection ---------------- */
  const FREE_FEATS = ['f_one_panel', 'f_one_inbound', 'f_seven_days', 'f_relay_free'];
  const FREE_NO = ['f_creds_hidden'];
  const PLUS_FEATS = ['f_four_panels', 'f_multi_server', 'f_creds_given', 'f_advanced', 'f_optimize', 'f_terminal', 'f_relay_node', 'f_cleanup'];

  const featLine = (key, yes) =>
    `<li class="${yes ? 'yes' : 'no'}">${icon(yes ? 'check' : 'close', 15)}<span>${esc(t(key))}</span></li>`;

  S.plan = (ctx) => ({
    back: false, tab: false,
    title: t('plan_title'), sub: t('plan_sub'),
    body: `
      <div class="hero">
        <span class="hero-badge">${icon('moon', 12)}<span>${esc(t('app'))}</span></span>
        <h1>${esc(t('plan_hero'))}</h1>
        <p>${esc(t('plan_hero_sub'))}</p>
      </div>

      <div class="section"><h2>${esc(t('plan_title'))}</h2><span class="line"></span></div>

      <button class="plan free" data-pick="free">
        <div class="plan-head">
          <b>${esc(t('plan_free'))}</b>
          <span class="badge free">${icon('bolt', 11)}<span>${esc(t('plan_free_note'))}</span></span>
        </div>
        <div class="plan-price"><span class="n">${esc(t('plan_free_price'))}</span></div>
        <ul class="plan-feats">
          ${FREE_FEATS.map((k) => featLine(k, true)).join('')}
          ${FREE_NO.map((k) => featLine(k, false)).join('')}
        </ul>
      </button>

      <button class="plan plus" data-pick="plus">
        <span class="ribbon">${esc(t('plan_plus'))}</span>
        <div class="plan-head"><b>${esc(t('plan_plus'))}</b></div>
        <div class="plan-price">
          <span class="n">${I18n.num(t('plan_plus_price'))}</span>
          <span class="u">${esc(t('plan_plus_unit'))}</span>
        </div>
        <ul class="plan-feats">${PLUS_FEATS.slice(0, 5).map((k) => featLine(k, true)).join('')}</ul>
        <div class="pills" style="margin-top:14px">
          <span class="badge">${esc(t('f_terminal'))}</span>
          <span class="badge">${esc(t('f_relay_node'))}</span>
          <span class="badge">${esc(t('f_cleanup'))}</span>
        </div>
      </button>`,
    actions: [
      { label: t('plan_see_plus'), cls: 'btn-ghost', icon: 'info', onClick: () => ctx.go('plusFeatures') },
      { label: t('plan_have_plus'), cls: 'btn-soft', icon: 'key', onClick: () => restorePlus(ctx) },
    ],
    onMount(root) {
      root.querySelectorAll('[data-pick]').forEach((b) => {
        b.onclick = () => {
          const pick = b.dataset.pick;
          if (pick === 'free') {
            Store.setPlan('free');
            UI.toast(t('plan_free') + ' ✓', 'ok');
            ctx.resetTo('home');
          } else {
            ctx.go('payment');
          }
        };
      });
    },
  });

  function restorePlus(ctx) {
    const model = { email: Store.state.plusEmail || '' };
    const { root } = UI.sheet({
      title: t('plan_have_plus'),
      body: `<p>${esc(t('pay_sub'))}</p>
        ${UI.Field.text({ id: 'email', label: t('buy_email'), value: model.email, ph: 'name@example.com', lead: 'mail', type: 'email', dir: 'ltr', req: true })}`,
      actions: [
        {
          label: t('confirm'), cls: 'btn-gold', icon: 'check', keepOpen: true,
          onClick: (sheetRoot, close) => {
            if (!UI.Validate.email(model.email)) { UI.Field.fail(sheetRoot, 'email', t('err_email')); return; }
            Store.state.plusEmail = model.email.trim();
            Store.setPlan('plus');
            close();
            UI.toast(t('plus_active'), 'ok');
            ctx.resetTo('home');
          },
        },
        { label: t('cancel'), cls: 'btn-ghost' },
      ],
    });
    UI.Field.bind(root, model);
  }

  /* ---------------- Plus features page ---------------- */
  const CMP = [
    ['f_four_panels', '1', '4'],
    ['f_multi_server', false, true],
    ['f_creds_given', false, true],
    ['f_advanced', false, true],
    ['f_optimize', false, true],
    ['f_terminal', false, true],
    ['f_relay_node', 'part', true],
    ['f_cleanup', false, true],
    ['f_seven_days', '7', '∞'],
  ];

  const cell = (v) => {
    if (v === true) return `<span class="c y">${icon('check', 15)}</span>`;
    if (v === false) return `<span class="c n">${icon('close', 15)}</span>`;
    if (v === 'part') return `<span class="c n"><small>${esc(t('optional'))}</small></span>`;
    return `<span class="c"><small>${I18n.num(v)}</small></span>`;
  };

  S.plusFeatures = (ctx) => ({
    title: t('plan_cmp_title'), sub: t('plan_plus'), tab: false,
    body: `
      <div class="hero">
        <span class="hero-badge">${icon('shield', 12)}<span>${esc(t('plan_plus'))}</span></span>
        <h1>${esc(t('plan_hero'))}</h1>
        <p>${esc(t('plan_plus_note'))}</p>
      </div>

      <div class="section"><h2>${esc(t('plan_cmp_title'))}</h2><span class="line"></span></div>
      <div class="cmp">
        <div class="cmp-row head">
          <span class="ft">&nbsp;</span>
          <span class="c">${esc(t('plan_free'))}</span>
          <span class="c">${esc(t('plan_plus'))}</span>
        </div>
        ${CMP.map(([k, f, p]) => `
          <div class="cmp-row">
            <span class="ft">${esc(t(k))}</span>
            ${cell(f)}${cell(p)}
          </div>`).join('')}
      </div>

      <div class="section"><h2>${esc(t('more_plus_state'))}</h2><span class="line"></span></div>
      <div class="alert info">
        <span class="ico">${icon('info', 20)}</span>
        <div class="body"><b>${esc(t('plan_plus_unit'))}</b><p>${esc(t('pay_fee'))}</p></div>
      </div>`,
    actions: [{ label: t('plan_buy'), cls: 'btn-gold', icon: 'wallet', onClick: () => ctx.go('payment') }],
  });

  /* ---------------- home ---------------- */
  const QUICK = [
    ['home_install', 'home_install_sub', 'server', (ctx) => ctx.go('serverForm', { intent: 'install' })],
    ['home_check', 'home_check_sub', 'gauge', (ctx) => ctx.go('optimize')],
    ['home_relay', 'home_relay_sub', 'relay', (ctx) => ctx.go('relay', {})],
    ['home_terminal', 'home_terminal_sub', 'terminal', (ctx) => ctx.go('terminal', {})],
  ];

  S.home = (ctx) => {
    const c = Store.counts();
    const plus = Store.isPlus();
    const quick = plus ? QUICK : QUICK.slice(0, 1);

    return {
      back: false, tab: 'home',
      title: t('app'),
      sub: plus ? t('plus_active') : t('free_active'),
      action: { icon: 'plus', label: t('list_add'), onClick: () => ctx.go('serverForm', { intent: 'save' }) },
      body: `
        <div class="hero">
          <span class="hero-badge">
            ${icon(plus ? 'shield' : 'bolt', 12)}<span>${esc(plus ? t('plus_active') : t('free_active'))}</span>
          </span>
          <h1>${esc(t('home_welcome'))}</h1>
          <p>${esc(t('plan_hero_sub'))}</p>
          <div class="pills" style="margin-top:16px">
            <span class="badge info">${I18n.num(c.servers)} ${esc(t('home_stat_servers'))}</span>
            <span class="badge ok">${I18n.num(c.panels)} ${esc(t('home_stat_panels'))}</span>
            <span class="badge">${I18n.num(c.relays)} ${esc(t('home_stat_relays'))}</span>
          </div>
        </div>

        <div class="section"><h2>${esc(t('home_quick'))}</h2><span class="line"></span></div>
        ${quick.map(([k, sub, ic], i) => `
          <button class="opt" data-q="${i}">
            <span class="mark" style="border:0;background:var(--cyan-soft);color:var(--cyan);width:34px;height:34px;flex:0 0 34px;border-radius:11px">${icon(ic, 17)}</span>
            <span class="body"><b>${esc(t(k))}</b><span>${esc(t(sub))}</span></span>
          </button>`).join('')}

        ${!plus ? `
          <div class="section"><h2>${esc(t('plan_plus'))}</h2><span class="line"></span></div>
          <div class="alert warn">
            <span class="ico">${icon('shield', 20)}</span>
            <div class="body"><b>${esc(t('plan_plus_note'))}</b><p>${esc(t('dl_free_hidden'))}</p></div>
          </div>
          <div style="margin-top:12px"><button class="btn btn-gold" id="goPlus">${icon('wallet', 17)}<span>${esc(t('plan_buy'))}</span></button></div>` : ''}

        ${c.servers ? `
          <div class="section"><h2>${esc(t('list_title'))}</h2><span class="line"></span></div>
          ${Screens.serverCard(Store.mains()[0], ctx, { compact: true })}` : ''}`,
      onMount(root) {
        root.querySelectorAll('[data-q]').forEach((b) => {
          b.onclick = () => quick[+b.dataset.q][3](ctx);
        });
        root.querySelector('#goPlus')?.addEventListener('click', () => ctx.go('payment'));
      },
    };
  };

  /* ---------------- more ---------------- */
  S.more = (ctx) => {
    const plus = Store.isPlus();
    const rows = [
      ['more_buy', 'cart', () => ctx.go('buy')],
      ['act_cleanup', 'broom', () => (Store.mains()[0] ? ctx.go('cleanup', { id: Store.mains()[0].id }) : UI.toast(t('list_empty'), 'bad'))],
      ['more_about', 'info', () => aboutSheet()],
    ];
    if (!plus) rows.unshift(['plan_buy', 'wallet', () => ctx.go('payment')]);

    return {
      back: false, tab: 'more', title: t('more_title'),
      body: `
        <div class="card">
          <div class="card-head">
            <span class="ico">${icon(plus ? 'shield' : 'bolt', 18)}</span>
            <div><h3>${esc(t('more_plus_state'))}</h3><p>${esc(plus ? t('plus_active') : t('free_active'))}</p></div>
          </div>
          ${plus && Store.state.plusEmail ? `
            <div class="kv"><div class="kv-row"><span class="k">${esc(t('buy_email'))}</span>
              <span class="v mono">${esc(Store.state.plusEmail)}</span></div></div>` : ''}
        </div>

        <div class="section"><h2>${esc(t('more_lang'))}</h2><span class="line"></span></div>
        <div class="pills">
          <button class="chip" data-l="fa" ${I18n.lang === 'fa' ? 'aria-pressed="true"' : ''}>فارسی</button>
          <button class="chip" data-l="en" ${I18n.lang === 'en' ? 'aria-pressed="true"' : ''}>English</button>
        </div>
        <div class="help" style="margin-top:8px">${esc('روسی و چینی فعلاً غیرفعال هستند.')}</div>

        <div class="section"><h2>${esc(t('more_title'))}</h2><span class="line"></span></div>
        ${rows.map(([k, ic], i) => `
          <button class="opt" data-r="${i}">
            <span class="mark" style="border:0;background:var(--cyan-soft);color:var(--cyan);width:34px;height:34px;flex:0 0 34px;border-radius:11px">${icon(ic, 17)}</span>
            <span class="body"><b>${esc(t(k))}</b></span>
          </button>`).join('')}`,
      onMount(root) {
        root.querySelectorAll('[data-l]').forEach((b) => {
          b.onclick = () => { Store.setLang(b.dataset.l); ctx.refresh(); };
        });
        root.querySelectorAll('[data-r]').forEach((b) => { b.onclick = rows[+b.dataset.r][2]; });
      },
    };
  };

  function aboutSheet() {
    UI.sheet({
      title: t('more_about'),
      body: `<p>${esc(t('slogan')).replace(/\n/g, '<br>')}</p>
        <div class="kv">
          <div class="kv-row"><span class="k">${esc(t('app'))}</span><span class="v">${esc(t('splash_ver'))}</span></div>
          <div class="kv-row"><span class="k">${esc(t('buy_email'))}</span><span class="v mono">moonvpnmanager@outlook.com</span></div>
        </div>`,
      actions: [{ label: t('close'), cls: 'btn-soft' }],
    });
  }
})(window.Screens || (window.Screens = {}));
