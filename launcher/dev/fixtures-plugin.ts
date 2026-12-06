/**
 * Dev/preview-only stand-ins for what production gets from elsewhere:
 * - `<base>catalog.json`: the fixture catalog (in production T4 copies the real one in);
 * - `/covers/*`: the fixture covers (in production Doot serves them on the same origin);
 * - `/host/*`: a stub page, so pressing Host locally lands somewhere instead of a 404.
 *
 * It only adds middleware to `vite dev` and `vite preview`; nothing here reaches the build
 * output, so production keeps the catalog's root-relative URLs untouched.
 */
import { existsSync, readFileSync } from 'node:fs'
import { join, resolve } from 'node:path'
import type { Connect, Plugin } from 'vite'

const fixtures = resolve(import.meta.dirname, '../src/fixtures')

function middleware(base: string, outDir: string | null): Connect.NextHandleFunction {
  return (req, res, next) => {
    const path = decodeURIComponent((req.url ?? '').split('?')[0] ?? '')

    if (path === `${base}catalog.json`) {
      // A real catalog copied into the build wins, so preview can test it too.
      if (outDir && existsSync(join(outDir, 'catalog.json'))) return next()
      res.setHeader('Content-Type', 'application/json')
      res.end(readFileSync(join(fixtures, 'catalog.sample.json')))
      return
    }

    const cover = /^\/covers\/([a-z0-9-]+\.jpg)$/.exec(path)
    if (cover) {
      const file = join(fixtures, 'covers', cover[1]!)
      if (!existsSync(file)) {
        res.statusCode = 404
        res.end()
        return
      }
      res.setHeader('Content-Type', 'image/jpeg')
      res.end(readFileSync(file))
      return
    }

    if (path.startsWith('/host/')) {
      res.setHeader('Content-Type', 'text/html; charset=utf-8')
      const id = path.slice('/host/'.length).replace(/[^a-z0-9:/-]/gi, '')
      res.end(`<!doctype html><title>Host ${id}</title><body style="background:#121016;color:#f4efe9;font:32px system-ui;padding:5vw">
<p>Local stub: Doot would host <b>${id}</b> here.</p><p><a style="color:#ffc93c" href="${base}">Back to the launcher</a></p></body>`)
      return
    }

    next()
  }
}

export function fixturesPlugin(): Plugin {
  let base = '/'
  let outDir = ''
  return {
    name: 'dijo-launcher-fixtures',
    configResolved(config) {
      base = config.base
      outDir = resolve(config.root, config.build.outDir)
    },
    configureServer(server) {
      server.middlewares.use(middleware(base, null))
    },
    configurePreviewServer(server) {
      server.middlewares.use(middleware(base, outDir))
    },
  }
}
