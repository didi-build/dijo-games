// S1 stand-in for the TV app's embedded web server (the real one will be Kotlin).
// Serves Doot's static build, falls back to 200.html for unknown routes (SPA),
// and rewrites the relay placeholder in HTML to ws://<Host header hostname>:7330
// so phones get the TV's LAN IP. Usage: node tv-server.mjs <siteDir> <port>
import { createServer } from 'node:http'
import { readFile, stat } from 'node:fs/promises'
import { join, extname, normalize } from 'node:path'
import { randomUUID } from 'node:crypto'

const [siteDir, port = '8090'] = process.argv.slice(2)
const PLACEHOLDER = 'ws://dijo-relay-placeholder.invalid:7330'
const TYPES = { '.html': 'text/html; charset=utf-8', '.js': 'text/javascript', '.mjs': 'text/javascript', '.css': 'text/css', '.json': 'application/json', '.svg': 'image/svg+xml', '.png': 'image/png', '.jpg': 'image/jpeg', '.jpeg': 'image/jpeg', '.webp': 'image/webp', '.woff2': 'font/woff2', '.mp3': 'audio/mpeg', '.ogg': 'audio/ogg', '.wav': 'audio/wav', '.ico': 'image/x-icon', '.txt': 'text/plain' }
const log = []
// Replacement for Doot's /api/rooms/<code>/blobs (its static build has no server).
// Same contract: POST raw bytes (allowed types, <= 5 MB) -> { url }, GET url -> bytes.
// Kept in memory here; the TV app keeps them in its cache dir and clears them per room/day.
const BLOB_TYPES = { 'application/json': 'json', 'image/png': 'png', 'image/jpeg': 'jpg', 'image/webp': 'webp' }
const BLOB_MAX = 5 * 1024 * 1024
const blobs = new Map()
async function handleApi(req, res) {
  const url = req.url.split('?')[0]
  if (url === '/api/auth/get-session') { res.writeHead(200, { 'content-type': 'application/json' }).end('null'); return true }
  let m = url.match(/^\/api\/rooms\/([A-Za-z0-9]{4})\/blobs$/)
  if (m && req.method === 'POST') {
    const ct = (req.headers['content-type'] || '').split(';')[0].trim()
    if (!BLOB_TYPES[ct]) { res.writeHead(400).end('Unsupported blob type.'); return true }
    const chunks = []; let total = 0
    for await (const c of req) { total += c.length; if (total > BLOB_MAX) { res.writeHead(413).end('Blob is too large.'); return true } chunks.push(c) }
    if (!total) { res.writeHead(400).end('Empty blob.'); return true }
    const id = `${randomUUID()}.${BLOB_TYPES[ct]}`
    blobs.set(`${m[1]}/${id}`, { ct, body: Buffer.concat(chunks) })
    res.writeHead(200, { 'content-type': 'application/json' }).end(JSON.stringify({ url: `/api/rooms/${m[1]}/blobs/${id}` }))
    return true
  }
  m = url.match(/^\/api\/rooms\/([A-Za-z0-9]{4})\/blobs\/([0-9a-f-]{36}\.(?:json|png|jpg|webp))$/)
  if (m && req.method === 'GET') {
    const b = blobs.get(`${m[1]}/${m[2]}`)
    if (!b) { res.writeHead(404).end('Blob not found or expired.'); return true }
    res.writeHead(200, { 'content-type': b.ct, 'cache-control': 'private, max-age=300' }).end(b.body)
    return true
  }
  if (url.startsWith('/api/')) { res.writeHead(404).end('not found'); return true }
  return false
}

async function resolveFile(urlPath) {
  const clean = normalize(decodeURIComponent(urlPath.split('?')[0])).replace(/^(\.\.[/\\])+/, '')
  for (const cand of [clean, join(clean, 'index.html'), clean + '.html']) {
    const p = join(siteDir, cand)
    try { if ((await stat(p)).isFile()) return { path: p, fallback: false } } catch {}
  }
  return { path: join(siteDir, '200.html'), fallback: true }
}

createServer(async (req, res) => {
  if (await handleApi(req, res)) return
  const { path, fallback } = await resolveFile(req.url)
  // A missing asset (has an extension) is a real 404, not the SPA shell.
  if (fallback && extname(req.url.split('?')[0])) { res.writeHead(404).end('not found'); log.push(`404 ${req.url}`); return }
  let body = await readFile(path)
  const type = TYPES[extname(path)] || 'application/octet-stream'
  if (type.startsWith('text/html')) {
    const host = (req.headers.host || '127.0.0.1').replace(/:\d+$/, '')
    body = Buffer.from(body.toString('utf8').split(PLACEHOLDER).join(`ws://${host}:7330`))
  }
  res.writeHead(200, { 'content-type': type, 'cache-control': fallback ? 'no-cache' : 'public, max-age=60' })
  res.end(body)
  if (fallback) log.push(`fallback ${req.url}`)
}).listen(Number(port), '0.0.0.0', () => console.log(`tv-server on 0.0.0.0:${port} serving ${siteDir}`))

process.on('SIGTERM', () => { console.log(log.slice(-40).join('\n')); process.exit(0) })
