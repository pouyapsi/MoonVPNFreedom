import { test, expect } from '@playwright/test';

/**
 * Account and status behaviour, with the backend stubbed at the network layer.
 *
 * The suite runs against the static build, where no backend is reachable, so every
 * `/v1/*` and `/health` call is fulfilled by a route handler. That keeps the test
 * hermetic and lets the failure paths be exercised deliberately.
 */

test.describe('account', () => {
  test('rejects invalid input before sending a request', async ({ page }) => {
    let requests = 0;
    await page.route('**/v1/auth/**', (route) => {
      requests += 1;
      return route.abort();
    });

    await page.goto('/en/account');
    await page.locator('#login-submit').click();

    await expect(page.locator('#login-identifier-error')).toBeVisible();
    await expect(page.locator('#login-password-error')).toBeVisible();
    expect(requests).toBe(0);
  });

  test('enforces the minimum password length on registration', async ({ page }) => {
    await page.goto('/en/account');
    await page.locator('#tab-register').click();

    await page.locator('#register-email').fill('someone@example.com');
    await page.locator('#register-username').fill('someone');
    await page.locator('#register-password').fill('short');
    await page.locator('#register-submit').click();

    await expect(page.locator('#register-password-error')).toBeVisible();
    await expect(page.locator('#register-email-error')).toBeHidden();
  });

  test('shows a translated message when credentials are rejected', async ({ page }) => {
    await page.route('**/v1/auth/login', (route) =>
      route.fulfill({ status: 401, json: { detail: 'nope' } }),
    );

    await page.goto('/en/account');
    await page.locator('#login-identifier').fill('someone@example.com');
    await page.locator('#login-password').fill('correct-horse-battery');
    await page.locator('#login-submit').click();

    const error = page.locator('#login-error');
    await expect(error).toBeVisible();
    await expect(error).not.toBeEmpty();
    // The dashboard must not appear on a failed sign-in.
    await expect(page.locator('#account-dashboard')).toBeHidden();
  });

  test('renders the dashboard and the server table on success', async ({ page }) => {
    await page.route('**/v1/auth/login', (route) =>
      route.fulfill({
        status: 200,
        json: {
          token: 'test-token',
          user_id: 'u-1',
          email: 'someone@example.com',
          username: 'someone',
          plan: 'plus',
          expires_at: Date.UTC(2027, 0, 15),
          permanent: false,
          message: 'ok',
          role: 'user',
          plus_tenure_days: 0,
        },
      }),
    );

    await page.route('**/v1/servers', (route) => {
      expect(route.request().headers()['authorization']).toBe('Bearer test-token');
      return route.fulfill({
        status: 200,
        json: [
          {
            id: 's-1',
            display_name: 'Frankfurt main',
            host: '198.51.100.10',
            panel_type: 'marzban',
            created_at: '2026-08-01T10:00:00+00:00',
            updated_at: '2026-08-20T12:00:00+00:00',
          },
        ],
      });
    });

    await page.goto('/en/account');
    await page.locator('#login-identifier').fill('someone@example.com');
    await page.locator('#login-password').fill('correct-horse-battery');
    await page.locator('#login-submit').click();

    await expect(page.locator('#account-dashboard')).toBeVisible();
    await expect(page.locator('#account-auth')).toBeHidden();
    await expect(page.locator('#dash-username')).toHaveText('someone');
    await expect(page.locator('#dash-email')).toHaveText('someone@example.com');

    const rows = page.locator('#servers-body tr');
    await expect(rows).toHaveCount(1);
    await expect(rows.first()).toContainText('Frankfurt main');
    await expect(rows.first()).toContainText('198.51.100.10');

    // Signing out returns to the forms and clears the table.
    await page.locator('#logout').click();
    await expect(page.locator('#account-auth')).toBeVisible();
    await expect(page.locator('#servers-body tr')).toHaveCount(0);
  });

  test('reports an empty account without an error', async ({ page }) => {
    await page.route('**/v1/auth/login', (route) =>
      route.fulfill({
        status: 200,
        json: {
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
        },
      }),
    );
    await page.route('**/v1/servers', (route) => route.fulfill({ status: 200, json: [] }));

    await page.goto('/en/account');
    await page.locator('#login-identifier').fill('someone@example.com');
    await page.locator('#login-password').fill('correct-horse-battery');
    await page.locator('#login-submit').click();

    await expect(page.locator('#servers-empty')).toBeVisible();
    await expect(page.locator('#servers-error')).toBeHidden();
    await expect(page.locator('#servers-wrap')).toBeHidden();
  });

  test('does not persist the session across a reload', async ({ page }) => {
    await page.route('**/v1/auth/login', (route) =>
      route.fulfill({
        status: 200,
        json: {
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
        },
      }),
    );
    await page.route('**/v1/servers', (route) => route.fulfill({ status: 200, json: [] }));

    await page.goto('/en/account');
    await page.locator('#login-identifier').fill('someone@example.com');
    await page.locator('#login-password').fill('correct-horse-battery');
    await page.locator('#login-submit').click();
    await expect(page.locator('#account-dashboard')).toBeVisible();

    const stored = await page.evaluate(() => ({
      local: JSON.stringify(window.localStorage),
      session: JSON.stringify(window.sessionStorage),
      cookie: document.cookie,
    }));
    expect(stored.local).not.toContain('test-token');
    expect(stored.session).not.toContain('test-token');
    expect(stored.cookie).not.toContain('test-token');

    await page.reload();
    await expect(page.locator('#account-auth')).toBeVisible();
    await expect(page.locator('#account-dashboard')).toBeHidden();
  });
});

test.describe('status', () => {
  test('reports the service as available', async ({ page }) => {
    await page.route('**/health', (route) =>
      route.fulfill({
        status: 200,
        json: { status: 'ok', version: '1.4.2', time: '2026-08-28T12:00:00+00:00' },
      }),
    );

    await page.goto('/en/status');
    await expect(page.locator('#status-dot')).toHaveAttribute('data-state', 'online');
    await expect(page.locator('#status-version')).toHaveText('1.4.2');
    await expect(page.locator('#status-help')).toBeHidden();
  });

  test('reports the service as unavailable and offers a retry', async ({ page }) => {
    let calls = 0;
    await page.route('**/health', (route) => {
      calls += 1;
      return calls === 1 ? route.fulfill({ status: 503, body: '' }) : route.fulfill({
        status: 200,
        json: { status: 'ok', version: '1.4.2', time: '2026-08-28T12:00:00+00:00' },
      });
    });

    await page.goto('/en/status');
    await expect(page.locator('#status-dot')).toHaveAttribute('data-state', 'offline');
    await expect(page.locator('#status-help')).toBeVisible();

    await page.locator('#status-retry').click();
    await expect(page.locator('#status-dot')).toHaveAttribute('data-state', 'online');
    await expect(page.locator('#status-help')).toBeHidden();
  });
});
