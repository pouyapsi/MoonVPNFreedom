import type { GuideContent } from './types';

export const enPanelGuides: GuideContent[] = [
  {
    slug: 'install-3x-ui',
    title: 'Install 3x-ui on a VPS: prerequisites and delivery checks',
    description:
      'A practical 3x-ui installation guide covering SSH, domains, inbounds, subscription verification, backups and safe resume with MoonGate.',
    heading: 'How to install and set up 3x-ui',
    lead:
      '3x-ui can manage several Xray protocols. A dependable installation checks the existing server, ports, domain, service and subscription output instead of stopping when a script exits successfully.',
    category: 'panel',
    sections: [
      {
        heading: 'Before installing 3x-ui',
        body: 'Prepare a supported Linux VPS with root access, working SSH and enough resources. If another panel is active, back up its data and inspect existing services before considering a fresh installation.',
        items: [
          'Test the IP address, SSH port, username and credentials first.',
          'For an HTTPS panel, point the domain at the server and keep the required port available.',
          'Resume a partial installation instead of manually deleting files that may still be healthy.',
        ],
      },
      {
        heading: 'Choose inbounds and domains',
        body: 'MoonGate can manage compatible options such as VLESS Reality, XHTTP, gRPC, VMess WebSocket, Trojan TLS and Shadowsocks 2022. Enable only paths that match the panel and network.',
        items: [
          'Reality needs a valid destination and key pair.',
          'TLS transports need a correct hostname, certificate and server clock.',
          'Every generated port must be free, allowed by the firewall and listening after apply.',
        ],
      },
      {
        heading: 'Verify delivery and subscriptions',
        body: 'After installation, MoonGate checks panel API access, selected inbounds, hosts and a real subscription. If verification fails, the previous healthy settings are restored rather than reporting an incomplete success.',
      },
      {
        heading: 'Backups and later changes',
        body: 'Back up the 3x-ui database and settings before changing domains, removing inbounds or migrating. Domain and inbound management are post-install operations and should not reinstall the panel.',
      },
    ],
    faq: [
      {
        question: 'Why does the subscription fail after 3x-ui installs?',
        answer: 'Common causes are DNS pointing elsewhere, certificate failure, a blocked inbound port or a missing subscription host. Delivery verification checks these separately.',
      },
      {
        question: 'Must I reinstall 3x-ui to change its domain?',
        answer: 'No. A domain change is a separate, backup-protected operation on the existing panel.',
      },
    ],
  },
  {
    slug: 'install-marzban',
    title: 'Install Marzban on a VPS and create subscriptions',
    description:
      'Install Marzban with MoonGate: prepare SSH and DNS, choose inbounds, verify the API, create a test user and subscription, and keep restorable backups.',
    heading: 'How to install and deliver Marzban',
    lead:
      'Marzban manages Xray users and subscriptions. A usable deployment must deliver a working API, hosts and subscription—not just a running service.',
    category: 'panel',
    sections: [
      {
        heading: 'Prepare the Marzban server',
        body: 'Check SSH, disk, memory and port conflicts first. DNS must propagate before certificate issuance, and CDN proxy settings must match the chosen validation method.',
        items: [
          'Use an up-to-date supported Linux distribution.',
          'Prepare swap first on a low-memory server.',
          'Use unique, long administrator credentials.',
        ],
      },
      {
        heading: 'Run a resumable installation',
        body: 'MoonGate records each stage. If mobile connectivity or SSH drops, the operation resumes from the saved checkpoint without repeating healthy stages unnecessarily.',
      },
      {
        heading: 'Create inbounds and hosts',
        body: 'Selected inbounds need compatible Marzban hosts. TLS transports require a valid hostname and certificate; Reality requires valid destination and keys. A temporary test user and real subscription then confirm delivery.',
      },
      {
        heading: 'Back up and migrate',
        body: 'Marzban’s database holds users, quotas and expiry dates. Back it up before migration or schema changes, keep an off-server copy and verify user counts and links after restoration.',
      },
    ],
    faq: [
      {
        question: 'Does a successful Marzban install mean it is ready for sales?',
        answer: 'No. The API, hosts, inbounds, user creation and subscription delivery must work before connecting a sales panel or bot.',
      },
      {
        question: 'Does a Marzban backup preserve quota and expiry?',
        answer: 'A complete database and configuration backup normally preserves account limits, but the restored result must be verified against real users.',
      },
    ],
  },
  {
    slug: 'install-marzneshin',
    title: 'Install Marzneshin and prepare a VPN management panel',
    description:
      'Prepare and install Marzneshin, configure DNS and TLS, create an inbound and test user, verify subscriptions and maintain safe backups.',
    heading: 'How to install Marzneshin',
    lead:
      'Marzneshin needs a prepared domain, an orderly installation and real output checks. Its workflow is kept separate from Marzban so one panel’s repair does not affect the other.',
    category: 'panel',
    sections: [
      {
        heading: 'Prerequisites and existing-state detection',
        body: 'Confirm administrative access, resources and DNS. Detect existing panels and services before installation so a fresh workflow cannot overwrite live data.',
      },
      {
        heading: 'Domain, TLS and panel access',
        body: 'Point the domain to the intended Main or Relay route. Certificate issuance requires externally reachable DNS and ports, a correct server clock and secure administrator credentials.',
      },
      {
        heading: 'Inbound and delivery testing',
        body: 'After installation, selected inbounds are matched to real panel capabilities. Service reload, user creation and subscription retrieval are separate checks with separate failure reports.',
      },
      {
        heading: 'Maintenance and backups',
        body: 'Before an update or migration, record the panel version and back up its database and configuration. Recheck data integrity and a real link after restoration.',
      },
    ],
    faq: [
      {
        question: 'Can I restore a Marzban database directly into Marzneshin?',
        answer: 'Only through a specifically supported and verified migration path. Direct database copying between different panels can corrupt data.',
      },
      {
        question: 'Why does the panel open while the subscription fails?',
        answer: 'The web panel proves only web and TLS reachability. Hosts, inbounds, ports and subscription output need separate checks.',
      },
    ],
  },
  {
    slug: 'install-pasarguard',
    title: 'Install PasarGuard with an isolated optimization workflow',
    description:
      'Install PasarGuard, choose supported protocols, verify inbounds and subscriptions, and tune the route without changing the healthy 3x-ui workflow.',
    heading: 'How to install and tune PasarGuard',
    lead:
      'PasarGuard has its own installation and optimization path. Keeping it separate from 3x-ui prevents a repair for one panel from damaging the other.',
    category: 'panel',
    sections: [
      {
        heading: 'Pre-install inspection',
        body: 'Inspect the OS, SSH access, resources, ports and any existing panel. If a partial install exists, manage only artifacts owned by that workflow rather than applying broad cleanup.',
      },
      {
        heading: 'Supported protocol paths',
        body: 'PasarGuard can manage Xray and additional transport families. Choose based on panel capability, client network and TCP or UDP reachability; enabling everything does not guarantee better service.',
      },
      {
        heading: 'Optimization after delivery',
        body: 'MTU, MUX and network tuning run only after a healthy delivery. Results are compared with a baseline and only stable improvements remain; otherwise prior settings are retained.',
      },
      {
        heading: 'Verification and rollback',
        body: 'Check the service, selected ports, API and subscription. Create a restorable snapshot before domain or inbound changes.',
      },
    ],
    faq: [
      {
        question: 'Why not reuse the 3x-ui script for PasarGuard?',
        answer: 'Service structure, file paths and verification rules differ. A shared script could misidentify or modify a healthy installation.',
      },
      {
        question: 'Does MUX always improve speed?',
        answer: 'No. It can increase latency or instability on some paths, so it must be tested against a no-MUX baseline.',
      },
    ],
  },
  {
    slug: 'install-hiddify-manager',
    title: 'Hiddify Manager — coming soon to MoonGate',
    description: 'Hiddify Manager support is coming soon to MoonGate after compatibility and stability testing is complete.',
    heading: 'Coming soon for Hiddify',
    lead: 'Hiddify Manager 13 is enabled in a local testing build, but it is not yet part of the public website release.',
    category: 'panel',
    sections: [
      {
        heading: 'Coming soon',
        body: 'The Hiddify guide will be published here after compatibility and stability testing is complete.',
      },
      {
        heading: 'Testing in progress',
        body: 'The testing build is intended only for a controlled installation on a clean Ubuntu 22.04 server; no public build has been released.',
      },
      {
        heading: 'Enabled only in the testing build',
        body: 'Hiddify appears at the top of the testing build’s panel list with a TEST label. It is not offered by the public website build yet.',
      },
      {
        heading: 'Stable release notice',
        body: 'This page and the official guide will be updated when the stable integration is ready.',
      },
    ],
    faq: [
      {
        question: 'Is Hiddify currently enabled in the app?',
        answer: 'It is enabled in the local testing build. Public Hiddify support has not been released yet.',
      },
      {
        question: 'When will the installation guide be published?',
        answer: 'It will appear on this page after compatibility and stability testing is complete.',
      },
    ],
  },
  {
    slug: 'install-remnawave',
    title: 'Install Remnawave and verify nodes and subscriptions',
    description:
      'Prepare and install Remnawave, verify domains and services, build a user route, test subscriptions and maintain restorable backups.',
    heading: 'How to install and deliver Remnawave',
    lead:
      'Remnawave’s management components and user paths must be healthy together. Delivery is complete only when the panel, service, node and a test link agree.',
    category: 'panel',
    sections: [
      {
        heading: 'Required infrastructure',
        body: 'Prepare server resources, DNS, SSH and ports. For multi-server deployments, record each server’s role and the allowed paths between components.',
      },
      {
        heading: 'Installation and state detection',
        body: 'MoonGate inspects the existing installation before changing it. Each stage records what ran, what was skipped and what checkpoint is available to resume.',
      },
      {
        heading: 'Nodes, inbounds and subscriptions',
        body: 'Check node health and selected inbounds after the panel is ready. Create a short-lived test user and retrieve and use the subscription from outside the server.',
      },
      {
        heading: 'Restorable backups',
        body: 'Record the panel version, configuration and database with each backup, and periodically test restoration in a safe environment.',
      },
    ],
    faq: [
      {
        question: 'Why is a node offline while the panel is up?',
        answer: 'Check routing, credentials, time, firewall and the node service. Web-panel health does not prove node connectivity.',
      },
      {
        question: 'Is ping enough for delivery verification?',
        answer: 'No. Ping may be blocked and only proves IP reachability. Check the service, port, API and a real user connection.',
      },
    ],
  },
  {
    slug: 'install-alireza-x-ui',
    title: 'Install Alireza X-UI and verify the x-ui service',
    description:
      'Install Alireza X-UI, verify its service and file paths, create compatible inbounds, test a subscription and keep secure backups.',
    heading: 'How to install Alireza X-UI',
    lead:
      'Alireza X-UI belongs to the x-ui family, but its installer and file paths are detected separately from 3x-ui to avoid unsafe cleanup or false verification.',
    category: 'panel',
    sections: [
      {
        heading: 'Detect version and existing state',
        body: 'Check the x-ui command, installation directories and system service before execution. Back up an active instance rather than installing over its live data.',
      },
      {
        heading: 'Install and secure administration',
        body: 'Verify the service, files and management port after installation. Replace default credentials and limit administrative exposure where possible.',
      },
      {
        heading: 'Create a user route',
        body: 'Choose an Xray transport that matches the domain and client network. Reality requires valid destination and keys; TLS transports require a certificate and correct host.',
      },
      {
        heading: 'Maintain the panel',
        body: 'Back up settings and the database before updates or path changes. Test the service and a real user link from outside the server afterward.',
      },
    ],
    faq: [
      {
        question: 'Are Alireza X-UI and 3x-ui the same panel?',
        answer: 'No. They share x-ui roots, but their repositories and installation details are managed as separate panels.',
      },
      {
        question: 'Does an active service prove the inbound works?',
        answer: 'No. A listening port, valid inbound configuration and a real connection must also be verified.',
      },
    ],
  },
];
