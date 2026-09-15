import { test, expect } from '@playwright/test';
import { ROUTES } from '../../src/data/routes';
import { localizePath } from '../../src/i18n/locales';
import { LOCALES } from '../../src/i18n/locales';

/**
 * Structural checks that must hold on every page in every locale: the document
 * language and direction, a single h1, the canonical link, both hreflang
 * alternates, and a working skip link.
 */

const PAGES = LOCALES.flatMap((locale) =>
  ROUTES.map((route) => ({ locale, slug: route.slug, path: localizePath(locale, route.slug) })),
);

for (const page of PAGES) {
  test(`${page.path} renders a well-formed document`, async ({ page: browser }) => {
    const response = await browser.goto(page.path);
    expect(response?.status()).toBe(200);

    const html = browser.locator('html');
    await expect(html).toHaveAttribute('lang', page.locale === 'fa' ? 'fa-IR' : 'en');
    await expect(html).toHaveAttribute('dir', page.locale === 'fa' ? 'rtl' : 'ltr');

    await expect(browser.locator('h1')).toHaveCount(1);
    await expect(browser.locator('main#main')).toBeVisible();

    // Canonical points at this page; both locales are advertised.
    const canonical = browser.locator('link[rel="canonical"]');
    await expect(canonical).toHaveCount(1);
    await expect(canonical).toHaveAttribute('href', new RegExp(`${page.path}$`));

    await expect(browser.locator('link[rel="alternate"][hreflang="fa-IR"]')).toHaveCount(1);
    await expect(browser.locator('link[rel="alternate"][hreflang="en"]')).toHaveCount(1);

    const title = await browser.title();
    expect(title.length).toBeGreaterThan(0);
    expect(title).toContain('MoonGate');

    const description = browser.locator('meta[name="description"]');
    await expect(description).toHaveCount(1);
    expect((await description.getAttribute('content'))?.length ?? 0).toBeGreaterThan(20);
  });
}

test('the language switch keeps the visitor on the same page', async ({ page }) => {
  await page.goto('/features');
  await page.locator('.lang-switch').click();
  await expect(page).toHaveURL(/\/en\/features$/);

  await page.locator('.lang-switch').click();
  await expect(page).toHaveURL(/\/features$/);
});

test('the skip link moves focus to main', async ({ page }) => {
  await page.goto('/');
  await page.keyboard.press('Tab');

  const skip = page.locator('.skip-link');
  await expect(skip).toBeFocused();

  await skip.press('Enter');
  await expect(page).toHaveURL(/#main$/);
});

test('the current page is marked in the navigation', async ({ page }) => {
  await page.goto('/pricing');
  await expect(page.locator('.site-nav__link[aria-current="page"]')).toHaveCount(1);
  await expect(page.locator('.site-nav__link[aria-current="page"]')).toHaveAttribute(
    'href',
    '/pricing',
  );
});

test('an unknown path serves the 404 page', async ({ page }) => {
  const response = await page.goto('/no-such-page');
  // `astro preview` returns 404 with the built 404 document.
  expect(response?.status()).toBe(404);
  await expect(page.locator('h1')).toBeVisible();
});
