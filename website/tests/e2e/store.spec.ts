import { test, expect } from '@playwright/test';

/**
 * Email confirmation, the store page and the admin guard.
 *
 * As in `account.spec.ts`, every `/v1/*` call is fulfilled by a route handler:
 * the suite runs against the static build, where no backend is reachable, so the
 * paths that matter (a code step with no session, an eligibility rule that hides
 * a payment method, a non-admin reaching the panel) can be exercised deliberately.
 */

const AUTH = {
  token: 'test-token',
  user_id: 'u-1',
  email: 'someone@example.com',
  username: 'someone',
  plan: 'free',
  expires_at: null,
  permanent: false,
  message: 'ok',
  role: 'user',
  plus_tenure_days: 0,
};

test.describe('email confirmation', () => {
  test('registration moves to the code step and issues no session', async ({ page }) => {
    await page.route('**/v1/auth/register', (route) =>
      route.fulfill({
        status: 200,
        json: {
          status: 'verification_sent',
          email: 'someone@example.com',
          expires_in_minutes: 10,
          message: 'ok',
        },
      }),
    );

    await page.goto('/en/account');
    await page.locator('#tab-register').click();
    await page.locator('#register-email').fill('someone@example.com');
    await page.locator('#register-username').fill('someone');
    await page.locator('#register-password').fill('correct-horse-battery');
    await page.locator('#register-submit').click();

    await expect(page.locator('#panel-verify')).toBeVisible();
    await expect(page.locator('#verify-email-echo')).toHaveText('someone@example.com');
    // No session: the dashboard stays hidden and the forms are replaced, not kept.
    await expect(page.locator('#account-dashboard')).toBeHidden();
    await expect(page.locator('#account-forms')).toBeHidden();
  });

  test('validates the code locally before sending it', async ({ page }) => {
    let calls = 0;
    await page.route('**/v1/auth/register', (route) =>
      route.fulfill({
        status: 200,
        json: { status: 'verification_sent', email: 'a@b.co', expires_in_minutes: 10, message: 'ok' },
      }),
    );
    await page.route('**/v1/auth/verify-email', (route) => {
      calls += 1;
      return route.abort();
    });

    await page.goto('/en/account');
    await page.locator('#tab-register').click();
    await page.locator('#register-email').fill('a@b.co');
    await page.locator('#register-username').fill('someone');
    await page.locator('#register-password').fill('correct-horse-battery');
    await page.locator('#register-submit').click();
    await expect(page.locator('#panel-verify')).toBeVisible();

    await page.locator('#verify-code').fill('123');
    await page.locator('#verify-submit').click();
    await expect(page.locator('#verify-code-error')).toBeVisible();
    expect(calls).toBe(0);
  });

  test('accepts Persian digits and signs in on a correct code', async ({ page }) => {
    await page.route('**/v1/auth/register', (route) =>
      route.fulfill({
        status: 200,
        json: { status: 'verification_sent', email: 'a@b.co', expires_in_minutes: 10, message: 'ok' },
      }),
    );

    let sentCode = '';
    await page.route('**/v1/auth/verify-email', async (route) => {
      sentCode = (route.request().postDataJSON() as { code: string }).code;
      return route.fulfill({ status: 200, json: AUTH });
    });
    await page.route('**/v1/servers', (route) => route.fulfill({ status: 200, json: [] }));

    await page.goto('/en/account');
    await page.locator('#tab-register').click();
    await page.locator('#register-email').fill('a@b.co');
    await page.locator('#register-username').fill('someone');
    await page.locator('#register-password').fill('correct-horse-battery');
    await page.locator('#register-submit').click();

    // A Persian keyboard produces these; the backend compares ASCII.
    await page.locator('#verify-code').fill('۱۲۳۴۵۶');
    await page.locator('#verify-submit').click();

    await expect(page.locator('#account-dashboard')).toBeVisible();
    expect(sentCode).toBe('123456');
  });

  test('sends an unconfirmed sign-in to the code step', async ({ page }) => {
    await page.route('**/v1/auth/login', (route) =>
      route.fulfill({ status: 412, json: { detail: 'confirm first' } }),
    );
    let resent = 0;
    await page.route('**/v1/auth/resend-code', (route) => {
      resent += 1;
      return route.fulfill({
        status: 200,
        json: { status: 'verification_sent', email: 'someone@example.com', expires_in_minutes: 10, message: 'ok' },
      });
    });

    await page.goto('/en/account');
    await page.locator('#login-identifier').fill('someone@example.com');
    await page.locator('#login-password').fill('correct-horse-battery');
    await page.locator('#login-submit').click();

    await expect(page.locator('#panel-verify')).toBeVisible();
    await expect(page.locator('#verify-error')).not.toBeEmpty();
    expect(resent).toBe(1);
  });

  test('asks for the address when an unconfirmed sign-in used a username', async ({ page }) => {
    await page.route('**/v1/auth/login', (route) =>
      route.fulfill({ status: 412, json: { detail: 'confirm first' } }),
    );
    let resent = 0;
    await page.route('**/v1/auth/resend-code', (route) => {
      resent += 1;
      return route.abort();
    });

    await page.goto('/en/account');
    await page.locator('#login-identifier').fill('someone');
    await page.locator('#login-password').fill('correct-horse-battery');
    await page.locator('#login-submit').click();

    // A username gives nothing to mail a code to, and resolving one server-side
    // would turn the form into an account-enumeration oracle.
    await expect(page.locator('#panel-verify')).toBeHidden();
    await expect(page.locator('#login-error')).not.toBeEmpty();
    expect(resent).toBe(0);
  });
});

test.describe('buy', () => {
  test('asks for a sign-in before showing any payment address', async ({ page }) => {
    let methodCalls = 0;
    await page.route('**/v1/store/payment-methods', (route) => {
      methodCalls += 1;
      return route.abort();
    });

    await page.goto('/en/buy');
    await expect(page.locator('#buy-signin')).toBeVisible();
    await expect(page.locator('#buy-main')).toBeHidden();
    // Nothing is fetched without a session: an address is never sent to a guest.
    expect(methodCalls).toBe(0);
  });
});

test.describe('admin', () => {
  test('is absent from the header and the footer', async ({ page }) => {
    await page.goto('/en');
    await expect(page.locator('#site-nav a[href="/en/admin"]')).toHaveCount(0);
    await expect(page.locator('.site-footer a[href="/en/admin"]')).toHaveCount(0);
  });

  test('carries a noindex robots tag', async ({ page }) => {
    await page.goto('/en/admin');
    await expect(page.locator('meta[name="robots"]')).toHaveAttribute(
      'content',
      /noindex/,
    );
  });

  test('refuses a non-admin account and keeps no session', async ({ page }) => {
    await page.route('**/v1/auth/login', (route) => route.fulfill({ status: 200, json: AUTH }));
    let statsCalls = 0;
    await page.route('**/v1/admin/**', (route) => {
      statsCalls += 1;
      return route.fulfill({ status: 403, json: { detail: 'admin only' } });
    });

    await page.goto('/en/admin');
    await page.locator('#admin-identifier').fill('someone@example.com');
    await page.locator('#admin-password').fill('correct-horse-battery');
    await page.locator('#admin-submit').click();

    await expect(page.locator('#admin-error')).not.toBeEmpty();
    await expect(page.locator('#admin-main')).toBeHidden();
    // The role is checked before any admin call is attempted.
    expect(statsCalls).toBe(0);
  });

  test('opens the panel for an admin account', async ({ page }) => {
    await page.route('**/v1/auth/login', (route) =>
      route.fulfill({ status: 200, json: { ...AUTH, role: 'admin', plus_tenure_days: 10000 } }),
    );
    await page.route('**/v1/admin/stats', (route) =>
      route.fulfill({
        status: 200,
        json: {
          users_total: 12,
          users_verified: 10,
          users_disabled: 1,
          plus_active: 4,
          orders_total: 7,
          orders_pending: 1,
          orders_awaiting_review: 2,
          orders_paid: 3,
          revenue_usd: 5.97,
          servers_total: 9,
          release_version: '1.2.0',
        },
      }),
    );

    await page.goto('/en/admin');
    await page.locator('#admin-identifier').fill('owner@example.com');
    await page.locator('#admin-password').fill('correct-horse-battery');
    await page.locator('#admin-submit').click();

    await expect(page.locator('#admin-main')).toBeVisible();
    await expect(page.locator('#admin-auth')).toBeHidden();
    await expect(page.locator('#stat-grid .stat')).toHaveCount(11);
  });

  test('loads a paged user list with account details', async ({ page }) => {
    await page.route('**/v1/auth/login', (route) =>
      route.fulfill({ status: 200, json: { ...AUTH, role: 'admin', plus_tenure_days: 10000 } }),
    );
    await page.route('**/v1/admin/stats', (route) =>
      route.fulfill({
        status: 200,
        json: {
          users_total: 1,
          users_verified: 1,
          users_disabled: 0,
          plus_active: 1,
          orders_total: 2,
          orders_pending: 0,
          orders_awaiting_review: 0,
          orders_paid: 2,
          revenue_usd: 10,
          servers_total: 1,
          release_version: '1.2.0',
        },
      }),
    );
    await page.route('**/v1/admin/users?**', (route) =>
      route.fulfill({
        status: 200,
        json: [{
          id: 'user-1',
          email: 'person@example.com',
          username: 'person',
          role: 'user',
          plan: 'plus',
          verified: true,
          disabled: false,
          created_at: '2026-01-01T00:00:00+00:00',
          last_login_at: '2026-09-01T00:00:00+00:00',
          plus_expires_at: '2026-10-01T00:00:00+00:00',
          plus_tenure_days: 30,
          orders: 2,
          must_change_password: false,
        }],
      }),
    );

    await page.goto('/en/admin');
    await page.locator('#admin-identifier').fill('owner@example.com');
    await page.locator('#admin-password').fill('correct-horse-battery');
    await page.locator('#admin-submit').click();
    await page.locator('#tab-users').click();

    await expect(page.locator('#users-body tr')).toHaveCount(1);
    await expect(page.locator('#users-body')).toContainText('person@example.com');
    await expect(page.locator('#users-body')).toContainText('User');
    await expect(page.locator('#users-range')).toContainText('1');
  });
});

test.describe('download', () => {
  test('shows the published build the backend reports', async ({ page }) => {
    await page.route('**/v1/releases/current', (route) =>
      route.fulfill({
        status: 200,
        json: {
          version_name: '1.2.0',
          version_code: 42,
          file_name: 'MoonGate-1.2.0.apk',
          size_bytes: 31_457_280,
          sha256: 'a'.repeat(64),
          release_notes_fa: 'یک\nدو',
          release_notes_en: 'First line\nSecond line',
          published_at: '2026-09-01T10:00:00+00:00',
          download_url: '/v1/releases/rel-1/download',
        },
      }),
    );

    await page.goto('/en/download');

    await expect(page.locator('#rel-version')).toHaveText('1.2.0');
    await expect(page.locator('#rel-sha')).toHaveText('a'.repeat(64));
    await expect(page.locator('#rel-download')).toBeVisible();
    await expect(page.locator('#rel-download')).toHaveAttribute(
      'href',
      '/v1/releases/rel-1/download',
    );
    await expect(page.locator('#rel-unavailable')).toBeHidden();
    await expect(page.locator('#rel-notes li')).toHaveCount(2);
    await expect(page.locator('#rel-file-nix')).toHaveText('MoonGate-1.2.0.apk');
  });

  test('keeps the placeholder when nothing is published', async ({ page }) => {
    await page.route('**/v1/releases/current', (route) =>
      route.fulfill({ status: 404, json: { detail: 'none yet' } }),
    );

    await page.goto('/en/download');

    await expect(page.locator('#rel-unavailable')).toBeVisible();
    await expect(page.locator('#rel-download')).toBeHidden();
    // 404 is the normal answer before the first upload, not a failure.
    await expect(page.locator('#rel-error')).toBeHidden();
    await expect(page.locator('#rel-loading')).toBeHidden();
  });
});
