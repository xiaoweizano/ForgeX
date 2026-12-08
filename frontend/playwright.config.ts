import { defineConfig } from '@playwright/test'

/**
 * End-to-end tests run against a live stack: the packaged backend jar (default port 8080) and the
 * Vite dev server (default port 5173, proxying /api). Start both before running, e.g. through
 * `scripts/run-e2e.sh`. Tests drive headless Edge; no browser download is needed.
 */
export default defineConfig({
  testDir: './e2e',
  timeout: 60_000,
  expect: { timeout: 10_000 },
  fullyParallel: false,
  workers: 1,
  reporter: [['list']],
  use: {
    baseURL: 'http://127.0.0.1:5173',
    channel: 'msedge',
    headless: true,
    viewport: { width: 1440, height: 900 },
    trace: 'retain-on-failure',
  },
})
