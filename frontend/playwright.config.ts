import { defineConfig } from '@playwright/test';

/**
 * Screen tests (docs/core/SCREEN-TESTS.md): a robot signs in as several demo people and opens every page of
 * their menu, on a computer and on a phone, against the real server with the « HYDRA Démo » company.
 * GitHub runs them on every pull request; the pictures are kept with the run.
 */
export default defineConfig({
  testDir: './e2e',
  outputDir: './e2e-results/trace',
  timeout: 10 * 60_000,
  expect: { timeout: 15_000 },
  workers: 1,
  retries: 0,
  reporter: [['list'], ['html', { outputFolder: './e2e-results/report', open: 'never' }]],
  use: {
    baseURL: process.env['E2E_BASE_URL'] ?? 'http://localhost:3000',
    // On a PC: the Edge already installed (PW_CHANNEL=msedge). On GitHub: the Chromium of Playwright.
    channel: process.env['PW_CHANNEL'] || undefined,
    locale: 'fr-FR',
    timezoneId: 'Africa/Tunis',
    trace: 'retain-on-failure',
  },
});
