import { existsSync } from 'node:fs'
import { defineConfig, devices } from '@playwright/test'

// Agent sessions have Chromium preinstalled here; CI installs its own (or sets CHROMIUM_PATH).
const preinstalled = '/opt/pw-browsers/chromium'
const executablePath = process.env.CHROMIUM_PATH || (existsSync(preinstalled) ? preinstalled : undefined)

export default defineConfig({
  testDir: 'e2e',
  outputDir: 'test-results/output',
  fullyParallel: false,
  workers: 1,
  forbidOnly: !!process.env.CI,
  retries: process.env.CI ? 1 : 0,
  reporter: process.env.CI ? [['list'], ['html', { open: 'never' }]] : 'list',
  use: {
    ...devices['Desktop Chrome'],
    baseURL: 'http://localhost:4173',
    viewport: { width: 1920, height: 1080 },
    launchOptions: executablePath ? { executablePath } : {},
    trace: 'retain-on-failure',
  },
  // Serves the built app (run `pnpm build` first) with the fixture catalog and covers.
  webServer: {
    command: 'pnpm exec vite preview --port 4173 --strictPort',
    url: 'http://localhost:4173/games/',
    reuseExistingServer: false,
    timeout: 30_000,
  },
})
