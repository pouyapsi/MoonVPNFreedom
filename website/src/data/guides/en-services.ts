import type { GuideContent } from './types';

export const enServiceGuides: GuideContent[] = [
  {
    slug: 'vpn-panel-config-beginner-guide',
    title: 'Build a personal VPN panel and configuration from scratch',
    description:
      'A beginner guide to VPS servers, VPN panels, configs and subscription URLs, including real costs, installation steps, and connecting a phone without unexplained jargon.',
    heading: 'Build a personal VPN panel and configuration from scratch',
    lead:
      'If you only want a personal connection but do not know what a server, panel, or config means, start here. Each step explains what you do and what MoonGate does for you.',
    category: 'service',
    sections: [
      {
        heading: 'What is the difference between a server, panel, config, and subscription?',
        body: 'A server or VPS is a rented internet computer. A VPN panel runs on it and manages users, data limits, and expiry dates. A config contains one user connection, while a subscription URL can add and update one or more configs in a VPN app.',
        items: [
          'VPS: where your service runs.',
          'Panel: the screen used to manage users and links.',
          'Config: the details required for one connection.',
          'Subscription URL: a link that delivers and updates configs.',
        ],
      },
      {
        heading: 'What do you need for a first panel?',
        body: 'You need a Linux VPS, its login details, and an Android phone. Some panels or connection methods need a domain while others can work without one. MoonGate shows the requirements for the panel you choose before installation.',
      },
      {
        heading: 'What exactly does MoonGate do?',
        body: 'You enter a server that you own or are authorized to manage and choose a panel. The app checks access, runs the installation steps, keeps interrupted work resumable, and verifies the panel and connection link at the end.',
        items: [
          'Checks login details before changing the server',
          'Installs the selected panel step by step',
          'Creates connection methods supported by that panel',
          'Checks the subscription link and supports backups',
        ],
      },
      {
        heading: 'Is building a panel or config really free?',
        body: 'MoonGate has a Free plan for starting and testing one server, but the VPS normally has a monthly cost and a domain may also cost money. The site does not distribute public free configs; it helps you build a personal service under your control.',
      },
      {
        heading: 'Start in five steps',
        body: 'Get a VPS, save it in MoonGate and check access, choose and install a panel, create a test user, and finally import the subscription URL into the VPN section. Do not treat installation as complete until a real connection succeeds.',
      },
    ],
    faq: [
      {
        question: 'Can I build a VPN panel without Linux experience?',
        answer: 'Yes, the app guides most steps. You still need to own the server, enter valid credentials, and read warnings. The guides explain required terms where they are used.',
      },
      {
        question: 'Does MoonGate give me a ready-made free config?',
        answer: 'No. It does not distribute public configs. The Free app plan helps you test installation on your own server; VPS and domain costs are separate.',
      },
      {
        question: 'Do I need to install a panel if I only want to use the VPN?',
        answer: 'If you already have a valid subscription URL or config, you can import it into the VPN section. Install a panel only when you want to create and manage your own server and users.',
      },
    ],
  },
  {
    slug: 'vpn-sales-panel',
    title: 'Choosing and launching a VPN sales panel',
    description:
      'Evaluate a VPN sales panel or bot: panel integration, user lifecycle, payments, delivery, backups, security and support before buying.',
    heading: 'How to choose and launch a VPN sales panel',
    lead:
      'A sales panel is more than a payment page. Account creation, renewal, quota and expiry, link delivery, support, payment records and backups must work as one traceable system.',
    category: 'service',
    sections: [
      {
        heading: 'What to check before buying',
        body: 'Confirm server ownership, backup export, panel integration and administrator access. Avoid services that lock customer data or management credentials behind an undocumented system.',
        items: [
          'Support for the exact panel and API version you use',
          'Create, renew, suspend and delete operations with clear logs',
          'Consistent quota, expiry and payment records',
          'Off-server backups with a tested restoration path',
        ],
      },
      {
        heading: 'Bot or website?',
        body: 'A bot is convenient for quick orders, while a website is better for accounts, guides, policies and ongoing management. Both should use one source of truth so orders and inventory cannot diverge.',
      },
      {
        heading: 'Secure panel integration',
        body: 'Use a dedicated account or token with the least required access. Do not expose secrets in public pages or source code, log important requests and rate-limit financial and administrative actions.',
      },
      {
        heading: 'Acceptance testing and support',
        body: 'Run a complete test order before launch: payment, user creation, link delivery, connection, renewal, usage display and recovery. Define who maintains the domain, server and payment wallet.',
      },
    ],
    faq: [
      {
        question: 'Can a sales panel work without full server access?',
        answer: 'It can use a restricted panel API, which is safer. Authorized server access is still needed for installation or deeper repairs.',
      },
      {
        question: 'What affects the price of a VPN sales panel?',
        answer: 'Panel type, server count, payment methods, bot integration, domains, backups, migration and support should be itemized separately.',
      },
    ],
  },
  {
    slug: 'vpn-domain-dns',
    title: 'Configure domains for VPN panels, subscriptions and relay',
    description:
      'Set up direct and relay DNS, TLS and SNI, HTTPS certificates, multiple domains and safe post-install panel domain changes.',
    heading: 'Domain and DNS guide for VPN servers',
    lead:
      'A panel-management domain, direct connection domain and relay domain have different roles. Keeping them separate makes routing, certificate renewal and troubleshooting safer.',
    category: 'service',
    sections: [
      {
        heading: 'Three separate domain roles',
        body: 'The panel domain serves administration, a direct domain points to Main, and a relay domain points to the intermediary. Changing one must not rewrite unrelated TLS or SNI settings.',
      },
      {
        heading: 'Safe domain-change order',
        body: 'Create and verify the A or AAAA record, back up current settings, apply the domain, obtain a certificate and test HTTPS and a real link from outside the server.',
        items: [
          'Keep the old domain until the replacement is verified.',
          'Port 80 may be needed for an HTTP challenge and must not conflict with another service.',
          'Coordinate Cloudflare proxy mode with the certificate-validation method.',
        ],
      },
      {
        heading: 'Multiple domains and fallback routes',
        body: 'Multiple domains help only when each has a defined role, destination, host and certificate. Extra names without valid routing make failures harder to diagnose.',
      },
      {
        heading: 'Rollback on verification failure',
        body: 'If the panel, HTTPS endpoint, subscription or inbound does not verify on the new domain, restore the previous settings and report whether DNS, certificate, port or panel configuration failed.',
      },
    ],
    faq: [
      {
        question: 'Can a relay use a different domain from Main?',
        answer: 'Yes. Point the relay domain at the intermediary and keep the direct domain on Main, with tunnel destination and TLS/SNI aligned to the design.',
      },
      {
        question: 'Does a domain change require reinstalling the panel?',
        answer: 'No. It is an independent, transactional operation on the installed panel.',
      },
    ],
  },
  {
    slug: 'vpn-relay-server',
    title: 'Set up a VPN relay for TCP, UDP and direct fallback',
    description:
      'Design a relay between clients and Main, forward TCP and UDP ports, use a separate domain, restrict SSH and compare relay with direct routing.',
    heading: 'VPN relay server guide',
    lead:
      'A relay can help when the route from users to Main is restricted or unstable. It should forward controlled traffic, not reinstall or duplicate the panel.',
    category: 'service',
    sections: [
      {
        heading: 'When a relay helps',
        body: 'A relay is useful when direct access to Main is weak but an intermediary has a better path. It cannot repair an overloaded server or a broken configuration.',
      },
      {
        heading: 'TCP and UDP are different',
        body: 'A normal SSH tunnel carries TCP. UDP transports such as Hysteria2, TUIC and WireGuard need a separate forwarding method. TCP-only verification is incomplete when UDP ports are selected.',
        items: [
          'Discover the real ports from the panel or subscription.',
          'Verify TCP and UDP separately on the relay.',
          'Keep the direct route as a safe fallback.',
        ],
      },
      {
        heading: 'Relay domain and HTTPS',
        body: 'Point the relay domain at the intermediary. Save a relay subscription URL only after forwarding, host routing and a valid certificate are confirmed.',
      },
      {
        heading: 'Measure the result',
        body: 'Compare throughput, latency, jitter, loss, connection time and stability across several samples. Retain direct routing when relay does not provide a stable improvement.',
      },
    ],
    faq: [
      {
        question: 'Does a relay always make a VPN faster?',
        answer: 'No. It adds a network hop and helps only when the intermediary provides a better route than direct access.',
      },
      {
        question: 'Why does TCP work while Hysteria2 fails?',
        answer: 'Hysteria2 uses UDP/QUIC and cannot cross a TCP-only SSH fallback. UDP forwarding or a separate direct path is required.',
      },
    ],
  },
  {
    slug: 'vpn-server-optimization',
    title: 'Improve VPN speed with BBR, FQ, MTU and MUX testing',
    description:
      'Diagnose VPN slowdown and safely test BBR/FQ, MTU, MUX, TCP and UDP using baselines, repeated samples, stability scoring and rollback.',
    heading: 'VPN connection optimization guide',
    lead:
      'A fast server outside the tunnel does not guarantee a fast VPN. Encryption overhead, route quality, transport, MTU, congestion, MUX and the mobile network must be measured separately.',
    category: 'service',
    sections: [
      {
        heading: 'Build a baseline first',
        body: 'Record download, upload, latency, jitter and loss several times with the same server and client network before changing anything. Tests with different destinations or conditions are not comparable.',
      },
      {
        heading: 'BBR and queue discipline',
        body: 'BBR controls congestion and FQ schedules packets. These are server-wide settings, not per-subscription switches. Keep a change only when repeated measurements show a stable improvement; otherwise restore the snapshot.',
      },
      {
        heading: 'MTU and MUX',
        body: 'A larger MTU is not always better. Fragmentation and broken PMTU discovery can reduce throughput. MoonGate can compare MTU 1280, 1320, 1360, 1400, 1420 and 1460 with MUX 2, 4 and 8 on supported paths.',
        items: [
          'Prioritize stability and loss over a single speed spike.',
          'Interactive and bulk traffic may respond differently to MUX.',
          'Evaluate TCP and UDP independently.',
        ],
      },
      {
        heading: 'Server problem or route problem?',
        body: 'Inspect CPU, memory, disk, connection count and server bandwidth, then compare direct and relay paths. A problem affecting every user is more likely server-side; a problem limited to one carrier points to routing.',
      },
    ],
    faq: [
      {
        question: 'Does optimization affect only one subscription?',
        answer: 'BBR/FQ changes affect the whole server. MTU/MUX may be scoped to a configuration or route, so the app must state the impact before applying it.',
      },
      {
        question: 'Why did enabling MUX reduce speed?',
        answer: 'MUX changes queue and connection behavior and may be unsuitable on unstable paths. Compare it with no MUX and roll back a regression.',
      },
    ],
  },
  {
    slug: 'vpn-backup-migration',
    title: 'Back up VPN panels and migrate users with quota and expiry',
    description:
      'Back up users, quota, expiry, panel and bot settings, send sensitive archives safely and verify restoration before migrating a VPN server.',
    heading: 'VPN panel backup and migration guide',
    lead:
      'A reliable backup has known contents, is stored away from the server and has a tested restore path. A partial copy may recover users while losing limits or network configuration.',
    category: 'service',
    sections: [
      {
        heading: 'What a complete backup contains',
        body: 'Capture the user database, quota or remaining traffic, expiry, status, inbounds, hosts, domains and required panel settings. A sales bot with a separate database needs its own backup.',
      },
      {
        heading: 'Send backups to the administrator safely',
        body: 'Backup files are sensitive. Sending to the administrator bot configured during setup must use its token and numeric administrator ID, not the sales bot. Delete temporary archives after delivery.',
      },
      {
        heading: 'Migrate between panels',
        body: 'Panel schemas differ. Migrate only through a supported conversion that recognizes the source, version and field mappings. Do not copy arbitrary databases between different panels.',
      },
      {
        heading: 'Verify after restore',
        body: 'Compare user count, expiry, quota, active status, subscriptions and at least one real connection. Keep the old server and original backup until verification is complete.',
      },
    ],
    faq: [
      {
        question: 'Will remaining quota and time survive a backup?',
        answer: 'A complete panel-database backup normally includes them, but coverage varies by panel and version and must be verified after restoration.',
      },
      {
        question: 'Is an on-server backup enough?',
        answer: 'No. Losing or deleting the server also loses that copy. Keep an encrypted backup outside the server.',
      },
    ],
  },
  {
    slug: 'personal-vpn-android-iphone',
    title: 'Build a personal VPN for Android and iPhone step by step',
    description:
      'Learn how to build a personal VPN for Android and iPhone on your own VPS, install a panel, create a subscription link, and understand the real costs.',
    heading: 'Build a personal VPN for Android and iPhone',
    lead:
      'You do not need to be a network specialist to run a personal VPN. Rent a server, install a management panel, create a user, and import its subscription link on your phone. This guide explains the complete path without assuming prior experience.',
    category: 'service',
    sections: [
      {
        heading: 'What is a personal VPN?',
        body: 'With a personal VPN, you control the server and connection accounts. Unlike a public configuration, you know who can access the panel, how many users exist, and what quota and expiry each account has. A personal server does not guarantee complete anonymity, so consider the hosting provider and applicable rules.',
      },
      {
        heading: 'What do you need?',
        body: 'You need a Linux VPS with a public IP, its SSH credentials, and an Android phone to run MoonGate. A domain is useful or required for some TLS transports and HTTPS links, but requirements vary by panel and connection method.',
        items: [
          'A VPS provider that permits your intended use',
          'The correct SSH username, password or key, and port',
          'A panel suitable for personal or multi-user management',
          'A short-lived test user before normal use',
        ],
      },
      {
        heading: 'Create the personal VPN on Android',
        body: 'Save the server in MoonGate, verify SSH access, select a panel, and complete its installation. Create a test user and import its valid config or subscription URL into the built-in VPN section. Verify browsing and actual traffic before creating more accounts.',
      },
      {
        heading: 'How does it work on iPhone?',
        body: 'MoonGate is currently an Android app, but a subscription created on your server can be imported into a compatible iOS client. The iPhone app must support the selected protocol. Install clients only from trusted sources and never paste a private subscription into an unknown conversion website.',
      },
      {
        heading: 'Final checks before daily use',
        body: 'Test once over mobile data and once over Wi-Fi. Check expiry, quota, subscription updates, and backups. If the direct route is slow, diagnose the route and configuration first and use a relay only when measurements show a real improvement.',
      },
    ],
    faq: [
      {
        question: 'Is building a personal VPN completely free?',
        answer: 'MoonGate has a Free plan, but a VPS normally has a monthly cost and a domain may also cost money. Provider trials are not permanent or guaranteed.',
      },
      {
        question: 'Can one subscription work on Android and iPhone?',
        answer: 'Usually yes when both clients support its format and protocol. You control device and concurrent-connection limits in the panel.',
      },
      {
        question: 'Do I need to buy a domain?',
        answer: 'Not in every setup. The panel, transport, TLS mode, and certificate method determine whether a domain is required.',
      },
    ],
  },
  {
    slug: 'v2ray-config-sales-phone',
    title: 'Create V2Ray configurations and launch a VPN panel from a phone',
    description:
      'Create a V2Ray configuration from a phone, install a VPN panel, test subscriptions, set quota and expiry, prepare backups, and launch responsibly.',
    heading: 'Create V2Ray configs and manage sales from a phone',
    lead:
      'Creating a configuration means installing a panel on your own server and issuing a user account with a defined address, identifier, and transport. This guide follows the path from the server to a tested subscription link.',
    category: 'service',
    sections: [
      {
        heading: 'V2Ray, Xray, a panel, and v2rayNG are different',
        body: 'Xray or V2Ray is the core that processes traffic. A panel manages users, quota, expiry, and inbounds. v2rayNG is an Android client that imports and runs configurations. Installing v2rayNG alone does not create a server or a new config.',
      },
      {
        heading: 'Install a VPN panel from the phone',
        body: 'Prepare the VPS and SSH credentials, verify the connection in MoonGate, and choose a supported panel. After the app completes and verifies installation, create a short-lived user with a small quota for testing.',
        items: [
          'Start with one short-lived, low-quota test user.',
          'Never publish administrator credentials, tokens, or subscriptions.',
          'Test renewal, suspension, deletion, and usage reporting.',
          'Keep off-server backups of users and network settings.',
        ],
      },
      {
        heading: 'Create and test a personal configuration',
        body: 'An inbound defines how traffic enters the server, while each user has an identifier and limits. Import the generated link into a trusted client. Do not rely on ping alone: test several destinations, upload and download, stability, and whether panel usage counters update.',
      },
      {
        heading: 'Selling requires more than a config',
        body: 'Responsible sales require order records, delivery, renewal, support, clear terms, data protection, and recovery. Pricing should account for servers, domains, payments, support, and real capacity. Overcommitting users or promising guaranteed speed harms reliability.',
      },
      {
        heading: 'Common beginner mistakes',
        body: 'Avoid exposing unnecessary ports, weak passwords, placing every user on an untested inbound, skipping backups, or delivering accounts before a real connection test. Make one network change at a time so failures remain diagnosable.',
      },
    ],
    faq: [
      {
        question: 'Can I create V2Ray configs for sale using a phone?',
        answer: 'Yes, the phone can be your management tool, but the configurations are created on your VPS. Server ownership, panel security, backups, and support remain the operator’s responsibility.',
      },
      {
        question: 'Is v2rayNG a sales panel?',
        answer: 'No. v2rayNG is an Android connection client. User management and sales require a server panel and, when needed, a separate order system.',
      },
      {
        question: 'Which protocol should I enable first?',
        answer: 'There is no universal answer. Start with the minimum required transports, test on target networks, and offer only paths you can operate reliably.',
      },
    ],
  },
  {
    slug: 'free-v2ray-server-config-costs',
    title: 'Free V2Ray servers and configs: what is actually free?',
    description:
      'Understand free personal VPN claims, VPS trials, public V2Ray configurations, server and domain costs, safety risks, and a low-cost way to test.',
    heading: 'Free V2Ray servers and configurations: costs and safety',
    lead:
      'Some tools are free, but a continuously available VPN needs an internet-connected server. This guide separates free software and trials from recurring infrastructure costs and explains the risks of unknown public configurations.',
    category: 'service',
    sections: [
      {
        heading: 'Which parts can be free?',
        body: 'MoonGate’s Free plan, some open-source panels, and several connection clients can be used without a software fee. Hosting providers may offer limited VPS credit, but trials often have time, region, payment-card, or capacity restrictions and should not be treated as permanent free servers.',
      },
      {
        heading: 'The real costs of a personal VPN',
        body: 'The VPS is normally the main recurring cost. A domain, off-server backup space, extra IPs, and payment services may add costs. Start with a small test server and upgrade only after measuring real usage.',
        items: [
          'VPS price and bandwidth or traffic limits',
          'Optional domain registration and annual renewal',
          'Backup storage and maintenance time',
          'Payment fees when operating a commercial service',
        ],
      },
      {
        heading: 'Risks of public free configs',
        body: 'An unknown server operator may observe destinations, connection timing, and traffic patterns. Performance and availability are not guaranteed. Do not use unknown public configs for sensitive accounts or install untrusted certificates or apps. MoonGate does not distribute public free configurations.',
      },
      {
        heading: 'How to test a free or trial configuration',
        body: 'Check the source and expiry first, then use a device without sensitive data to test connection, DNS, throughput, jitter, and disconnect behavior. Ping alone proves neither security nor real performance. A config on your own server is more controllable for ongoing use.',
      },
      {
        heading: 'A sensible low-cost starting path',
        body: 'Use the Free app plan with a legitimate VPS trial to learn. Create one panel, one inbound, and one test user. Decide on longer-term hosting only after the connection and backup both work. Do not give payment or account data to sites promising unlimited free VPS access.',
      },
    ],
    faq: [
      {
        question: 'Do you recommend a free config generator site?',
        answer: 'No. Many public services do not clearly disclose ownership or data handling. Creating the configuration on a VPS you control is safer.',
      },
      {
        question: 'What is the best free V2Ray config?',
        answer: 'There is no permanent best public config. Routes differ by carrier and location, and free servers quickly become overloaded or disappear. Trust and stability matter more than a protocol name.',
      },
      {
        question: 'Can I get a free VPS for V2Ray?',
        answer: 'Limited educational plans or trials sometimes exist, but availability and terms change. Review payment-card requirements, usage rules, trial expiry, and renewal pricing before signing up.',
      },
    ],
  },
];
