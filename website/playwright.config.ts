import { defineConfig, devices } from '@playwright/test';

/**
 * End-to-end configuration.
 *
 * The suite runs against the real static build, served by `scripts/serve-dist.mjs`
 * with the same `try_files $uri $uri.html` resolution production nginx uses — so
 * what is tested is what ships. `astro preview` is not used here: it daemonises
 * itself, which Playwright reports as "webServer exited early".
 *
 * `reuseExistingServer` keeps local runs fast while CI always gets a fresh build.
 */
const PORT = 4322;

/**
 * Playwright's browser CDN is not reachable from every network, so the suite uses
 * the Chrome already installed on the machine by default. Set
 * `PLAYWRIGHT_CHANNEL=''` to fall back to Playwright's own bundled Chromium.
 */
const channel = process.env.PLAYWRIGHT_CHANNEL ?? 'chrome';
const browser = channel === '' ? {} : { channel };

export default defineConfig({
  testDir: './tests/e2e',
  fullyParallel: true,
  forbidOnly: !!process.env.CI,
  retries: process.env.CI ? 1 : 0,
  reporter: process.env.CI ? [['github'], ['list']] : [['list']],
  use: {
    baseURL: `http://127.0.0.1:${PORT}`,
    trace: 'on-first-retry',
  },
  projects: [
    { name: 'desktop', use: { ...devices['Desktop Chrome'], ...browser } },
    { name: 'mobile', use: { ...devices['Pixel 7'], ...browser } },
  ],
  webServer: {
    command: `node scripts/serve-dist.mjs ${PORT}`,
    url: `http://127.0.0.1:${PORT}/`,
    reuseExistingServer: !process.env.CI,
    timeout: 120_000,
  },
});
