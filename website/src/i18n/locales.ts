/**
 * Locale plumbing for the MoonGate site.
 *
 * Persian is the default locale and is served from the site root (`/features`).
 * English is prefixed (`/en/features`). Page markup lives once in `src/views`
 * and each locale gets a three-line route wrapper, so no page body is duplicated.
 */
export const LOCALES = ['fa', 'en'] as const;

export type Locale = (typeof LOCALES)[number];

export const DEFAULT_LOCALE: Locale = 'fa';

export const DIRECTION: Record<Locale, 'rtl' | 'ltr'> = {
  fa: 'rtl',
  en: 'ltr',
};

/** BCP-47 tags for `<html lang>`, `hreflang` and the sitemap. */
export const HTML_LANG: Record<Locale, string> = {
  fa: 'fa-IR',
  en: 'en',
};

export function isLocale(value: string): value is Locale {
  return (LOCALES as readonly string[]).includes(value);
}

export function otherLocale(locale: Locale): Locale {
  return locale === 'fa' ? 'en' : 'fa';
}

/**
 * Turns a locale-independent route key into a real path.
 * `''` is the home page; everything else is a bare slug such as `features`.
 */
export function localizePath(locale: Locale, slug: string): string {
  const clean = slug.replace(/^\/+|\/+$/g, '');
  if (locale === DEFAULT_LOCALE) {
    return clean === '' ? '/' : `/${clean}`;
  }
  return clean === '' ? '/en' : `/en/${clean}`;
}

/** Recovers the locale and slug from an Astro `Astro.url.pathname`. */
export function parsePath(pathname: string): { locale: Locale; slug: string } {
  const parts = pathname.replace(/^\/+|\/+$/g, '').split('/').filter(Boolean);
  if (parts[0] === 'en') {
    return { locale: 'en', slug: parts.slice(1).join('/') };
  }
  return { locale: DEFAULT_LOCALE, slug: parts.join('/') };
}
