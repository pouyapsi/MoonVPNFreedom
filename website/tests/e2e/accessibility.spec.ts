import { test, expect } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';
import { ROUTES } from '../../src/data/routes';
import { localizePath, LOCALES } from '../../src/i18n/locales';

/**
 * Automated accessibility scan.
 *
 * axe-core cannot prove a page is accessible, but it reliably catches the classes
 * of defect that regress silently: contrast, missing labels, broken landmark and
 * heading structure, and duplicate ids. Both locales are scanned because the RTL
 * layout can break contrast and focus order independently of LTR.
 */

const PAGES = LOCALES.flatMap((locale) =>
  ROUTES.map((route) => localizePath(locale, route.slug)),
);

for (const path of PAGES) {
  test(`${path} has no detectable accessibility violations`, async ({ page }) => {
    await page.goto(path);

    const results = await new AxeBuilder({ page })
      .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'])
      .analyze();

    // Surface the rule ids in the failure message rather than a bare count.
    expect(
      results.violations.map((violation) => ({
        id: violation.id,
        nodes: violation.nodes.map((node) => node.target.join(' ')),
      })),
    ).toEqual([]);
  });
}

test('the mobile navigation toggle is operable and announced', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await page.goto('/');

  const toggle = page.locator('#nav-toggle');
  const nav = page.locator('#site-nav');

  await expect(toggle).toBeVisible();
  await expect(toggle).toHaveAttribute('aria-expanded', 'false');
  await expect(nav).toBeHidden();

  await toggle.click();
  await expect(toggle).toHaveAttribute('aria-expanded', 'true');
  await expect(nav).toBeVisible();

  await page.keyboard.press('Escape');
  await expect(toggle).toHaveAttribute('aria-expanded', 'false');
  await expect(nav).toBeHidden();
  await expect(toggle).toBeFocused();
});

test('the FAQ entries open without JavaScript state', async ({ page }) => {
  await page.goto('/docs');

  const first = page.locator('.faq__item').first();
  await expect(first).not.toHaveAttribute('open', '');

  await first.locator('summary').click();
  await expect(first).toHaveAttribute('open', '');
});
