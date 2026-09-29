/**
 * Canonical route table.
 *
 * `slug` is locale-independent; `localizePath()` turns it into `/features` (fa)
 * or `/en/features` (en). Navigation, the footer, the sitemap and the link
 * checker all read from here, so a page cannot be added to one and forgotten in
 * the others.
 */
import type { Dictionary } from '../i18n';

export interface RouteDef {
  slug: string;
  /** Key inside `dictionary.nav`. */
  navKey: keyof Dictionary['nav'];
  /** Shown in the header navigation. */
  inHeader: boolean;
  /** Footer column, or null to keep it out of the footer. */
  footerGroup: 'product' | 'support' | 'legal' | null;
  /** Kept out of the sitemap and marked noindex. Used for the admin panel. */
  noindex?: boolean;
}

export const ROUTES: RouteDef[] = [
  { slug: '', navKey: 'home', inHeader: false, footerGroup: 'product' },
  { slug: 'features', navKey: 'features', inHeader: true, footerGroup: 'product' },
  { slug: 'download', navKey: 'download', inHeader: true, footerGroup: 'product' },
  { slug: 'pricing', navKey: 'pricing', inHeader: true, footerGroup: 'product' },
  { slug: 'buy', navKey: 'buy', inHeader: true, footerGroup: 'product' },
  { slug: 'account', navKey: 'account', inHeader: true, footerGroup: 'product' },
  { slug: 'docs', navKey: 'docs', inHeader: true, footerGroup: 'support' },
  { slug: 'guides', navKey: 'guides', inHeader: true, footerGroup: 'support' },
  { slug: 'status', navKey: 'status', inHeader: false, footerGroup: 'support' },
  { slug: 'contact', navKey: 'contact', inHeader: false, footerGroup: 'support' },
  { slug: 'privacy', navKey: 'privacy', inHeader: false, footerGroup: 'legal' },
  { slug: 'delete-account', navKey: 'deleteAccount', inHeader: false, footerGroup: 'legal' },
  { slug: 'terms', navKey: 'terms', inHeader: false, footerGroup: 'legal' },
  // Reachable by direct link only: the panel is useless without an admin session,
  // so it is kept out of navigation, the footer and the sitemap.
  { slug: 'admin', navKey: 'admin', inHeader: false, footerGroup: null, noindex: true },
];

export const headerRoutes = (): RouteDef[] => ROUTES.filter((route) => route.inHeader);

export const footerRoutes = (group: 'product' | 'support' | 'legal'): RouteDef[] =>
  ROUTES.filter((route) => route.footerGroup === group);
