/**
 * Free / Plus comparison data.
 *
 * Every figure below is transcribed from the backend so the site cannot drift
 * from what is actually enforced (backend/moonvpn_backend/main.py):
 *   FREE_VALIDITY_DAYS = 7
 *   PLUS_VALIDITY_DAYS = 30
 *   PLUS_PRICE_NANO_TON = 4_000_000_000  (= 4 GRAM / Toncoin)
 *   create_server(): free plan -> one server, Marzban only
 *   server_credentials(): stored details are released only to a Plus entitlement
 *
 * There is no fiat price for Plus in the backend, so no fiat amount is shown.
 * If a fiat price is introduced later, add it here and to the locale
 * dictionaries; do not hardcode it in a page.
 */
export interface PlanFeature {
  key: string;
  /** null renders as an em dash; string renders verbatim. */
  free: string | null;
  plus: string | null;
}

export const PLUS_PRICE = {
  /** Exact on-chain amount the backend verifies, in nanotons. */
  amountNanoTon: 4_000_000_000,
  amountTon: 4,
  currency: 'GRAM (Toncoin)',
  periodDays: 30,
  /** Fiat price is not defined by the backend. */
  fiat: null,
} as const;

export const FREE_TRIAL_DAYS = 7;

/**
 * Feature keys resolve through the locale dictionaries (`pricing.rows.*`), so
 * this table holds no translated prose.
 */
export const PLAN_FEATURES: PlanFeature[] = [
  { key: 'servers', free: '1', plus: 'unlimited' },
  { key: 'panels', free: 'marzbanOnly', plus: 'allPanels' },
  { key: 'validity', free: 'freeDays', plus: 'plusDays' },
  { key: 'credentials', free: null, plus: 'included' },
  { key: 'guidedInstall', free: 'included', plus: 'included' },
  { key: 'resume', free: 'included', plus: 'included' },
  { key: 'backups', free: 'included', plus: 'included' },
  { key: 'swap', free: 'included', plus: 'included' },
  { key: 'configChecks', free: 'included', plus: 'included' },
  // Plus-only in the Android client (DashboardScreen.kt gates both on isPlusUser).
  { key: 'inboundSelector', free: null, plus: 'included' },
  { key: 'relay', free: null, plus: 'included' },
];
