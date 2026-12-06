/**
 * Tiny S3 client for the backup bucket (Cloudflare R2; any S3-compatible store).
 *
 * Dependency-free on purpose: it runs inside the Doot image, whose Nitro bundle may
 * or may not ship aws4fetch as a resolvable module, and on a plain Node 22 host for
 * tests. AWS Signature V4 is ~30 lines of node:crypto; path-style URLs only
 * (<endpoint>/<bucket>/<key>), which R2 and MinIO both accept.
 *
 * Only what backups need: list (paged), put, get, delete.
 */
import { createHash, createHmac } from 'node:crypto'

const sha256 = (data) => createHash('sha256').update(data).digest('hex')
const hmac = (key, data) => createHmac('sha256', key).update(data).digest()

// RFC 3986 encoding as SigV4 wants it (encodeURIComponent leaves !'()* alone).
const enc = (s) => encodeURIComponent(s).replace(/[!'()*]/g, (c) => `%${c.charCodeAt(0).toString(16).toUpperCase()}`)

/** Read the backup bucket settings from env; throws naming what is missing. */
export function configFromEnv(env = process.env) {
  const cfg = {
    endpoint: (env.BACKUP_ENDPOINT || '').replace(/\/+$/, ''),
    region: env.BACKUP_REGION || 'auto',
    bucket: env.BACKUP_BUCKET || '',
    accessKeyId: env.BACKUP_ACCESS_KEY_ID || '',
    secretAccessKey: env.BACKUP_SECRET_ACCESS_KEY || '',
  }
  const missing = Object.entries({
    BACKUP_ENDPOINT: cfg.endpoint,
    BACKUP_BUCKET: cfg.bucket,
    BACKUP_ACCESS_KEY_ID: cfg.accessKeyId,
    BACKUP_SECRET_ACCESS_KEY: cfg.secretAccessKey,
  }).filter(([, v]) => !v).map(([k]) => k)
  if (missing.length) throw new Error(`missing ${missing.join(', ')} (see docs/ops.md, Backups)`)
  return cfg
}

export function createS3(cfg) {
  /** Signed request; returns the Response, throws on a non-2xx status. */
  async function request(method, key, { query = {}, body } = {}) {
    const url = new URL(`${cfg.endpoint}/${cfg.bucket}${key ? `/${key.split('/').map(enc).join('/')}` : ''}`)
    const canonicalQuery = Object.keys(query).sort().map((k) => `${enc(k)}=${enc(query[k])}`).join('&')
    if (canonicalQuery) url.search = canonicalQuery

    const amzDate = new Date().toISOString().replace(/[-:]/g, '').replace(/\.\d{3}/, '') // 20261207T040000Z
    const day = amzDate.slice(0, 8)
    const payloadHash = sha256(body ?? '')
    const headers = { host: url.host, 'x-amz-content-sha256': payloadHash, 'x-amz-date': amzDate }
    const signed = Object.keys(headers).sort()
    const canonicalRequest = [
      method,
      url.pathname,
      canonicalQuery,
      ...signed.map((h) => `${h}:${headers[h]}`), '',
      signed.join(';'),
      payloadHash,
    ].join('\n')
    const scope = `${day}/${cfg.region}/s3/aws4_request`
    const toSign = ['AWS4-HMAC-SHA256', amzDate, scope, sha256(canonicalRequest)].join('\n')
    let k = hmac(`AWS4${cfg.secretAccessKey}`, day)
    for (const part of [cfg.region, 's3', 'aws4_request']) k = hmac(k, part)
    const signature = createHmac('sha256', k).update(toSign).digest('hex')

    const { host, ...sent } = headers // fetch sets Host itself (same value)
    const res = await fetch(url, {
      method,
      body,
      headers: {
        ...sent,
        authorization: `AWS4-HMAC-SHA256 Credential=${cfg.accessKeyId}/${scope}, SignedHeaders=${signed.join(';')}, Signature=${signature}`,
      },
      signal: AbortSignal.timeout(120_000),
    })
    if (!res.ok) {
      const text = (await res.text()).slice(0, 300)
      throw new Error(`S3 ${method} ${key || cfg.bucket} failed: HTTP ${res.status} ${text}`)
    }
    return res
  }

  const unxml = (s) => s.replace(/&lt;/g, '<').replace(/&gt;/g, '>').replace(/&quot;/g, '"').replace(/&apos;/g, "'").replace(/&amp;/g, '&')

  return {
    /** All objects under prefix as [{ key, size }], following continuation tokens. */
    async list(prefix) {
      const out = []
      let token = ''
      do {
        const query = { 'list-type': '2', prefix, 'max-keys': '1000' }
        if (token) query['continuation-token'] = token
        const xml = await (await request('GET', '', { query })).text()
        for (const [, c] of xml.matchAll(/<Contents>([\s\S]*?)<\/Contents>/g)) {
          const key = unxml(c.match(/<Key>([^<]*)<\/Key>/)?.[1] ?? '')
          out.push({ key, size: Number(c.match(/<Size>(\d+)<\/Size>/)?.[1] ?? 0) })
        }
        token = /<IsTruncated>true<\/IsTruncated>/.test(xml)
          ? unxml(xml.match(/<NextContinuationToken>([^<]*)<\/NextContinuationToken>/)?.[1] ?? '')
          : ''
      } while (token)
      return out
    },
    async put(key, body) {
      await request('PUT', key, { body })
    },
    async get(key) {
      return Buffer.from(await (await request('GET', key)).arrayBuffer())
    },
    async delete(key) {
      await request('DELETE', key)
    },
  }
}
