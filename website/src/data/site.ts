/**
 * Site-wide constants.
 *
 * Only facts that were verified against the repository or the running backend
 * belong in this file. Nothing here may be invented.
 */

/** Production origin. Confirmed in backend/README.md and the Android client. */
export const SITE_ORIGIN = 'https://moongate.digshop.org';

/**
 * Support address. Matches the default in
 * backend/moonvpn_backend/moongate_site.py (MOONGATE_SUPPORT_EMAIL).
 */
export const SUPPORT_EMAIL = 'moonvpnmanager@outlook.com';

/**
 * Panels the Android application can install and verify.
 * Transcribed from PanelType in
 * app/src/main/java/com/moonvpn/freedom/data/model/ServerConfig.kt.
 */
export const SUPPORTED_PANELS = [
  { id: 'marzban', label: 'Marzban', labelFa: 'مرزبان' },
  { id: 'marzneshin', label: 'Marzneshin', labelFa: 'Marzneshin' },
  { id: 'pasarguard', label: 'PasarGuard', labelFa: 'PasarGuard' },
  { id: 'three-x-ui', label: '3x-ui', labelFa: '3x-ui' },
  { id: 'hiddify', label: 'Hiddify Manager', labelFa: 'Hiddify Manager' },
  { id: 'remnawave', label: 'Remnawave', labelFa: 'Remnawave' },
  { id: 'alireza-x-ui', label: 'Alireza X-UI', labelFa: 'Alireza X-UI' },
] as const;

/**
 * Inbound models the application can provision.
 * Transcribed from InboundProtocol in the same Kotlin file.
 */
export const INBOUND_MODELS = [
  'VLESS + Reality',
  'VLESS + gRPC',
  'VLESS + WebSocket',
  'VMess + gRPC',
  'VMess + WebSocket',
  'Trojan + TLS',
  'Shadowsocks 2022',
  'WireGuard',
  'OpenVPN',
  'Hysteria 2',
  'TUIC v5',
] as const;

/** Account rules enforced by the backend (moonvpn_backend/main.py). */
export const ACCOUNT_RULES = {
  passwordMinLength: 10,
  passwordMaxLength: 128,
  usernameMinLength: 3,
  usernameMaxLength: 32,
  /** normalize_username(): starts alphanumeric, then letters/digits/._- */
  usernamePattern: '^[a-z0-9][a-z0-9_.-]{2,31}$',
} as const;
