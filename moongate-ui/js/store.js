/* Local, device-only state for the UI preview.
   Nothing here talks to a real server; it mirrors the shapes the Android app persists. */
(function (global) {
  const KEY = 'moongate.ui.state.v1';

  const DEFAULT = {
    lang: 'fa',
    plan: null,            // null | 'free' | 'plus'
    plusEmail: '',
    servers: [],           // see makeServer()
    activeServerId: null,
    draft: null,           // in-progress install draft
    checkpoint: null,      // { serverId, panel, stepIndex }
  };

  function load() {
    try {
      const raw = localStorage.getItem(KEY);
      if (!raw) return structuredClone(DEFAULT);
      return Object.assign(structuredClone(DEFAULT), JSON.parse(raw));
    } catch {
      return structuredClone(DEFAULT);
    }
  }

  const state = load();

  function save() {
    try { localStorage.setItem(KEY, JSON.stringify(state)); } catch { /* preview only */ }
  }

  const uid = () => 's' + Math.random().toString(36).slice(2, 9);

  function makeServer(partial) {
    return Object.assign({
      id: uid(),
      label: '',
      ip: '',
      sshPort: 22,
      user: 'root',
      password: '',
      domain: '',
      email: '',
      chatId: '',
      botToken: '',
      role: 'main',        // 'main' | 'relay'
      mainId: null,        // set when role === 'relay'
      panel: null,         // null | 'marzban' | 'pasarguard' | '3xui' | 'hiddify'
      panelPath: null,     // 'moon' for free Marzban, 'dashboard' otherwise
      credentials: null,   // { url, user, pass, subLink }
      relayReady: false,
      dnsPointsToRelay: false,
      flag: '🌐',
      country: '',
      ram: 1024,
      swap: 0,
      inbounds: [],        // [{ id, name, protocol, transport, port, ping, status }]
      optimized: false,
      createdAt: Date.now(),
    }, partial || {});
  }

  const Store = {
    state,
    save,
    uid,
    makeServer,

    setLang(l) {
      state.lang = l;
      I18n.set(l);
      save();
    },

    setPlan(p) { state.plan = p; save(); },

    isPlus() { return state.plan === 'plus'; },

    addServer(partial) {
      const s = makeServer(partial);
      state.servers.push(s);
      save();
      return s;
    },

    updateServer(id, patch) {
      const s = state.servers.find((x) => x.id === id);
      if (!s) return null;
      Object.assign(s, patch);
      save();
      return s;
    },

    removeServer(id) {
      state.servers = state.servers.filter((x) => x.id !== id && x.mainId !== id);
      if (state.activeServerId === id) state.activeServerId = null;
      save();
    },

    server(id) { return state.servers.find((x) => x.id === id) || null; },
    active() { return this.server(state.activeServerId); },
    setActive(id) { state.activeServerId = id; save(); },

    mains() { return state.servers.filter((s) => s.role === 'main'); },
    relaysOf(id) { return state.servers.filter((s) => s.role === 'relay' && s.mainId === id); },
    panelless() { return state.servers.filter((s) => s.role === 'main' && !s.panel); },

    counts() {
      return {
        servers: state.servers.length,
        panels: state.servers.filter((s) => s.panel).length,
        relays: state.servers.filter((s) => s.role === 'relay').length,
      };
    },

    setCheckpoint(cp) { state.checkpoint = cp; save(); },
    clearCheckpoint() { state.checkpoint = null; save(); },

    reset() {
      localStorage.removeItem(KEY);
      Object.assign(state, structuredClone(DEFAULT));
      save();
    },

    /* Demo data so the flows can be reviewed without typing everything. */
    seed() {
      state.plan = 'plus';
      state.plusEmail = 'pashaie.pouya@gmail.com';
      state.servers = [];

      const main = this.addServer({
        label: 'Frankfurt Main',
        ip: '91.107.254.216', domain: 'moonvpnmanager.digshop.org',
        email: 'moonvpnmanager@outlook.com', user: 'root', password: 'demo-pass',
        panel: 'marzban', panelPath: 'dashboard', flag: '🇩🇪', country: 'Germany',
        ram: 2048, swap: 2048, relayReady: true, dnsPointsToRelay: true, optimized: true,
        credentials: {
          url: 'https://moonvpnmanager.digshop.org/dashboard',
          user: 'pouya', pass: 'demo-only-not-real',
          subLink: 'https://moonvpnmanager.digshop.org/sub/9fA2xQ/test-user',
        },
        inbounds: [
          { id: 'i1', name: 'VLESS Reality', protocol: 'VLESS', transport: 'Reality', port: 47289, ping: 84, status: 'ok' },
          { id: 'i2', name: 'VLESS XHTTP', protocol: 'VLESS', transport: 'XHTTP/TLS', port: 43733, ping: 121, status: 'ok' },
          { id: 'i3', name: 'Shadowsocks', protocol: 'SS', transport: 'TCP', port: 39114, ping: 240, status: 'warn' },
        ],
      });

      this.addServer({
        label: 'Tehran Relay', ip: '37.32.7.202', user: 'root', password: 'demo-pass',
        role: 'relay', mainId: main.id, flag: '🇮🇷', country: 'Iran',
        ram: 1024, swap: 1024, relayReady: true,
      });

      this.addServer({
        label: 'Amsterdam Spare', ip: '68.183.223.18', user: 'root', password: 'demo-pass',
        flag: '🇳🇱', country: 'Netherlands', ram: 512, swap: 0,
      });

      state.activeServerId = main.id;
      save();
    },
  };

  global.Store = Store;
})(window);
