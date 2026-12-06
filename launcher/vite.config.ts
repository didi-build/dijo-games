/// <reference types="vitest/config" />
import vue from '@vitejs/plugin-vue'
import { defineConfig } from 'vite'
import { fixturesPlugin } from './dev/fixtures-plugin.ts'

export default defineConfig({
  // Caddy serves the build at https://dijo.didi.build/games/ (D15).
  base: '/games/',
  plugins: [vue(), fixturesPlugin()],
  build: {
    // Conservative target for TV browsers; revisit after R1 reports the TV's engine.
    target: 'es2020',
    assetsInlineLimit: 0,
  },
  server: { port: 5173, strictPort: true },
  preview: { port: 4173, strictPort: true },
  test: {
    include: ['src/**/*.test.ts'],
    environment: 'node',
  },
})
