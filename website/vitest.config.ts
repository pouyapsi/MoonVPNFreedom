import { defineConfig } from 'vitest/config';

/**
 * Unit tests only. `tests/e2e` belongs to Playwright, which has its own runner and
 * would otherwise be picked up here and fail on the missing browser context.
 */
export default defineConfig({
  test: {
    include: ['tests/**/*.test.ts'],
    exclude: ['tests/e2e/**', 'node_modules/**', 'dist/**'],
    globals: true,
  },
});
