import { defineConfig, devices } from '@playwright/test'

/**
 * These run against a stack that is already up - `docker compose -f
 * infra/compose/compose.yaml up -d` locally, or the one CI builds - rather than
 * starting a dev server. The point of them is the product as it is served,
 * nginx and the API included; a Vite dev server would prove something else.
 */
export default defineConfig({
  testDir: './specs',
  // A test that has to wait out an autosave flush is the slow one here.
  timeout: 60_000,
  expect: { timeout: 10_000 },
  fullyParallel: false,
  forbidOnly: Boolean(process.env.CI),
  // Sign-in is rate limited per caller per minute, and every worker is the same
  // caller. Running these in parallel would spend that allowance on itself.
  workers: 1,
  retries: process.env.CI ? 1 : 0,
  reporter: process.env.CI ? [['github'], ['list']] : [['list']],
  use: {
    baseURL: process.env.E2E_BASE_URL ?? 'http://localhost:8090',
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
    video: 'off',
  },
  projects: [{ name: 'chromium', use: { ...devices['Desktop Chrome'] } }],
})
