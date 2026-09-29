/**
 * Locale parity.
 *
 * `en.ts` is typed as `Dictionary`, so a *missing* key is already a compile error.
 * What the type system cannot catch is an array that grew in one locale and not
 * the other (`sections`, `faq`, `valueCards`, …), or a string that was left in the
 * wrong language. Those are checked here.
 */
import { describe, expect, it } from 'vitest';
import { fa } from '../src/i18n/fa';
import { en } from '../src/i18n/en';
import { DICTIONARIES } from '../src/i18n';
import { LOCALES, localizePath, parsePath, otherLocale } from '../src/i18n/locales';
import { ROUTES, headerRoutes, footerRoutes } from '../src/data/routes';
import { PLAN_FEATURES } from '../src/data/pricing';
import { guideBundle } from '../src/data/guides';
import { HOME_KEYWORDS_FA } from '../src/data/seo-keywords';

type Json = unknown;

/** Flattens a dictionary into `path -> value` pairs, with array indices in the path. */
function flatten(value: Json, prefix = ''): Map<string, string> {
  const out = new Map<string, string>();

  if (typeof value === 'string') {
    out.set(prefix, value);
    return out;
  }

  if (Array.isArray(value)) {
    value.forEach((entry, index) => {
      for (const [key, leaf] of flatten(entry, `${prefix}[${index}]`)) out.set(key, leaf);
    });
    return out;
  }

  if (value && typeof value === 'object') {
    for (const [key, entry] of Object.entries(value)) {
      const path = prefix === '' ? key : `${prefix}.${key}`;
      for (const [inner, leaf] of flatten(entry, path)) out.set(inner, leaf);
    }
  }

  return out;
}

const faFlat = flatten(fa);
const enFlat = flatten(en);

describe('dictionary parity', () => {
  it('has the same key paths in both locales', () => {
    expect([...enFlat.keys()].sort()).toEqual([...faFlat.keys()].sort());
  });

  it('has no empty strings', () => {
    for (const [locale, flat] of [
      ['fa', faFlat],
      ['en', enFlat],
    ] as const) {
      for (const [path, value] of flat) {
        expect(value.trim(), `${locale}: ${path} is empty`).not.toBe('');
      }
    }
  });

  it('exposes a dictionary for every locale', () => {
    for (const locale of LOCALES) {
      expect(DICTIONARIES[locale]).toBeDefined();
    }
  });
});

describe('translation coverage', () => {
  /**
   * Keys that are intentionally identical across locales: the brand, an em dash,
   * the language-switch labels (each shows the *other* language's name), and
   * product names that are not translated.
   */
  const SHARED = new Set([
    'meta.titleSuffix',
    'meta.localeName',
    'meta.switchTo',
    'common.brand',
    'common.notAvailable',
    'pricing.plusName',
    'account.planPlus',
  ]);

  /**
   * `docs.sections[n].id` is an anchor fragment, not prose: it must stay identical
   * so `/docs#dns` and `/en/docs#dns` point at the same section. Payment method
   * names are wallet/ticker names (`Bitcoin`, `BNB (BEP20)`), which are written the
   * same way in both locales for several of the methods.
   */
  const SHARED_PATTERNS = [/^docs\.sections\[\d+\]\.id$/, /^buy\.methodNames\./];

  const isShared = (path: string) =>
    SHARED.has(path) || SHARED_PATTERNS.some((pattern) => pattern.test(path));

  it('translates every string that is not deliberately shared', () => {
    const identical = [...faFlat.entries()]
      .filter(([path, value]) => !isShared(path) && enFlat.get(path) === value)
      .map(([path]) => path);

    expect(identical).toEqual([]);
  });

  it('keeps Persian text out of the English dictionary', () => {
    const arabicScript = /[؀-ۿ]/;
    const offenders = [...enFlat.entries()]
      .filter(([path, value]) => path !== 'meta.switchTo' && arabicScript.test(value))
      .map(([path]) => path);

    expect(offenders).toEqual([]);
  });

  it('keeps Persian digits out of the English dictionary', () => {
    const persianDigits = /[۰-۹]/;
    const offenders = [...enFlat.entries()]
      .filter(([, value]) => persianDigits.test(value))
      .map(([path]) => path);

    expect(offenders).toEqual([]);
  });
});

describe('routes', () => {
  it('has a nav label for every route in both locales', () => {
    for (const route of ROUTES) {
      expect(fa.nav[route.navKey]).toBeTruthy();
      expect(en.nav[route.navKey]).toBeTruthy();
    }
  });

  it('has unique slugs', () => {
    const slugs = ROUTES.map((route) => route.slug);
    expect(new Set(slugs).size).toBe(slugs.length);
  });

  it('puts every route in the header, the footer, or both', () => {
    for (const route of ROUTES) {
      // A noindex route (the admin panel) is deliberately unlinked: it is reached
      // by direct URL only, so it belongs in neither the header nor the footer.
      if (route.noindex) {
        expect(route.inHeader).toBe(false);
        expect(route.footerGroup).toBeNull();
        continue;
      }
      expect(route.inHeader || route.footerGroup !== null).toBe(true);
    }
  });

  it('partitions the footer groups without loss', () => {
    const grouped = [
      ...footerRoutes('product'),
      ...footerRoutes('support'),
      ...footerRoutes('legal'),
    ];
    expect(grouped).toHaveLength(ROUTES.filter((route) => route.footerGroup !== null).length);
  });

  it('exposes the header subset', () => {
    expect(headerRoutes().every((route) => route.inHeader)).toBe(true);
  });
});

describe('localizePath / parsePath', () => {
  it('serves the default locale from the root', () => {
    expect(localizePath('fa', '')).toBe('/');
    expect(localizePath('fa', 'features')).toBe('/features');
  });

  it('prefixes the non-default locale', () => {
    expect(localizePath('en', '')).toBe('/en');
    expect(localizePath('en', 'features')).toBe('/en/features');
  });

  it('round-trips every route in every locale', () => {
    for (const locale of LOCALES) {
      for (const route of ROUTES) {
        expect(parsePath(localizePath(locale, route.slug))).toEqual({
          locale,
          slug: route.slug,
        });
      }
    }
  });

  it('never emits a trailing slash except for the root', () => {
    for (const locale of LOCALES) {
      for (const route of ROUTES) {
        const path = localizePath(locale, route.slug);
        if (path !== '/') expect(path.endsWith('/')).toBe(false);
      }
    }
  });

  it('pairs the locales', () => {
    expect(otherLocale('fa')).toBe('en');
    expect(otherLocale('en')).toBe('fa');
  });
});

describe('pricing table', () => {
  it('has a row label for every feature in both locales', () => {
    for (const feature of PLAN_FEATURES) {
      expect(fa.pricing.rows[feature.key as keyof typeof fa.pricing.rows]).toBeTruthy();
      expect(en.pricing.rows[feature.key as keyof typeof en.pricing.rows]).toBeTruthy();
    }
  });

  it('resolves every non-numeric cell through pricing.values', () => {
    for (const feature of PLAN_FEATURES) {
      for (const cell of [feature.free, feature.plus]) {
        if (cell === null || Number.isFinite(Number(cell))) continue;
        expect(
          fa.pricing.values[cell as keyof typeof fa.pricing.values],
          `fa: missing pricing.values.${cell}`,
        ).toBeTruthy();
        expect(
          en.pricing.values[cell as keyof typeof en.pricing.values],
          `en: missing pricing.values.${cell}`,
        ).toBeTruthy();
      }
    }
  });
});

describe('search guides', () => {
  it('keeps the same guide slugs in both locales', () => {
    const faSlugs = guideBundle('fa').guides.map((guide) => guide.slug).sort();
    const enSlugs = guideBundle('en').guides.map((guide) => guide.slug).sort();
    expect(enSlugs).toEqual(faSlugs);
    expect(new Set(faSlugs).size).toBe(faSlugs.length);
  });

  it('keeps every guide substantive', () => {
    for (const locale of LOCALES) {
      for (const guide of guideBundle(locale).guides) {
        expect(guide.title.length).toBeGreaterThan(20);
        expect(guide.description.length).toBeGreaterThan(60);
        expect(guide.sections.length).toBeGreaterThanOrEqual(4);
        expect(guide.faq.length).toBeGreaterThanOrEqual(2);
      }
    }
  });
});

describe('supplemental home-page discovery phrases', () => {
  it('contains at least one hundred unique, non-empty phrases', () => {
    expect(HOME_KEYWORDS_FA.length).toBeGreaterThanOrEqual(100);
    expect(new Set(HOME_KEYWORDS_FA).size).toBe(HOME_KEYWORDS_FA.length);
    for (const phrase of HOME_KEYWORDS_FA) expect(phrase.trim().length).toBeGreaterThan(4);
  });
});
