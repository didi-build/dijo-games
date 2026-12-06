# Operations

How the live site (`https://dijo.didi.build`, one GCP e2-micro behind Cloudflare, D10)
is deployed, rolled back and inspected. Names of secrets only; values never go in git.

## Pipeline at a glance

Every push to `main` (except docs-only pushes) runs `.github/workflows/images.yml`:

1. **build**: `doot`, `relay` and `caddy` (with the launcher) are built for `linux/amd64`
   and pushed to private GHCR as `ghcr.io/didi-build/dijo-games/<service>:<git sha>`.
   Layers are cached per service in the GitHub Actions cache, so doot and relay only
   rebuild when their Dockerfile (and with it the pinned upstream commit) changes.
2. **smoke**: `.github/workflows/smoke.yml` pulls exactly those images and runs the gate
   matrix, one full game and the v0 loop. A failing SHA stays in GHCR but goes no further.
3. **promote**: the smoked images also get the `main` tag (a registry-side retag).
4. **deploy** (only once the `DEPLOY_*` secrets exist; otherwise the job shows as
   skipped): copies `deploy/compose.yaml`, `deploy/compose.prod.yaml`,
   `deploy/remote-deploy.sh` and the ops tooling (`backup-db.sh`, `restore-db.sh`,
   `prune-images.sh`, `ops/`, `systemd/`) to the VM over SSH, runs `remote-deploy.sh <sha>` there, then
   checks `https://dijo.didi.build/api/health` through Cloudflare with full TLS checks.

Pipelines run one at a time in push order; a deploy is never cancelled halfway.

Image naming: `<DIJO_IMAGES>/<service>:<DIJO_TAG>` with
`DIJO_IMAGES=ghcr.io/didi-build/dijo-games`, the same scheme `deploy/compose.yaml` uses
locally (`dijo-games/<service>:local`). Tags: the full commit SHA (immutable, what gets
deployed) and `main` (moving, the latest smoked build).

## VM layout

```
/opt/dijo/
  compose.yaml          copied by CI on every deploy
  compose.prod.yaml     copied by CI on every deploy
  remote-deploy.sh      copied by CI on every deploy
  backup-db.sh          copied by CI: nightly backup (systemd timer), see Backups
  restore-db.sh         copied by CI: restore a backup, see Restore drill
  prune-images.sh       copied by CI: weekly image cleanup (systemd timer)
  ops/                  copied by CI: backup/restore code, run inside the Doot image
  systemd/              copied by CI: timer units, installed once by hand (Backups)
  .env                  written by hand once (mode 600); see below
  tls/                  origin.pem + origin.key when DIJO_TLS=origin (mode 600)
  state/
    good-tag            SHA of the last deploy that passed the health gate
    good/               compose files of that deploy (used for rollback)
    history.log         one line per deploy: time, ok|failed|rollback, tag
    deploy.lock         keeps two deploys from running at once
```

Docker volumes (`dijo_doot-data`: the SQLite database, `dijo_caddy-data`: ACME state) live
under Docker's own directory and survive deploys and rollbacks.

The deploy user (`DEPLOY_USER`) owns `/opt/dijo` and is in the `docker` group. That
group is root-equivalent, so the deploy key is effectively a root key for this VM: keep it
only in GitHub secrets.

## GitHub secrets and variables

Repository secrets (Settings > Secrets and variables > Actions). The deploy job is skipped
while any of the first three is missing; once they exist, `DEPLOY_KNOWN_HOSTS` is required.

| Name | What it is |
|---|---|
| `DEPLOY_HOST` | VM address the runner SSHes to (its static external IP; not the Cloudflare-proxied name). |
| `DEPLOY_USER` | Login user on the VM, owner of `/opt/dijo`, member of `docker`. |
| `DEPLOY_SSH_KEY` | Private key (ed25519, no passphrase) of a key pair used only for deploys; its public key is in the user's `~/.ssh/authorized_keys`. |
| `DEPLOY_KNOWN_HOSTS` | The VM's host key line(s) in `known_hosts` format, e.g. `<ip> ssh-ed25519 AAAA...`. Take it from the VM itself (`/etc/ssh/ssh_host_ed25519_key.pub`), not from an unverified `ssh-keyscan`. Host key checking is never turned off. |

Optional repository variable: `DEPLOY_PATH` (default `/opt/dijo`).

GHCR needs nothing extra: the workflow pushes with the built-in `GITHUB_TOKEN`
(`packages: write`). The first push creates the three private packages, linked to this
repository.

## VM env file (`/opt/dijo/.env`)

Start from `deploy/.env.example` and set real values. Compose reads it for every
container; `remote-deploy.sh` reads only the GHCR pair from it, `backup-db.sh` only `BACKUP_PING_URL`.

| Name | What it is |
|---|---|
| `GHCR_USER` | GitHub user that owns `GHCR_TOKEN`. |
| `GHCR_TOKEN` | Classic personal access token with **only** `read:packages`, so the VM can pull the private images and nothing more. |
| `DIJO_KEY_TV`, `DIJO_KEY_ADMIN` | Device keys (D11), `openssl rand -hex 24` each. |
| `DIJO_GATE_TOKEN` | Value of the `dijo_gate` cookie, `openssl rand -hex 24`. |
| `SESSION_PASSWORD` | Seals Doot's session cookies, `openssl rand -hex 24`. |
| `DIJO_TLS` | `origin` (default in `compose.prod.yaml`) or `acme`; see O8 below. |
| `DIJO_TLS_DIR` | Host folder with `origin.pem` and `origin.key`; default `/opt/dijo/tls`. |
| `DOOT_REQUIRE_EXISTING_DB` | Set to `1` once the database exists. |
| `DOOT_ADMIN_EMAILS` | Optional. |
| `SPACES_ENDPOINT`, `SPACES_REGION`, `SPACES_BUCKET`, `SPACES_KEY`, `SPACES_SECRET`, `SPACES_PUBLIC_URL` | Cloudflare R2 (D7), from T6. |
| `BACKUP_ENDPOINT`, `BACKUP_REGION`, `BACKUP_BUCKET`, `BACKUP_ACCESS_KEY_ID`, `BACKUP_SECRET_ACCESS_KEY` | The private backup bucket and its own token (D16); see Backups. Endpoint `https://<account id>.r2.cloudflarestorage.com`, region `auto`. |
| `BACKUP_PING_URL` | Optional healthchecks.io ping URL; see Monitoring. (`BACKUP_PREFIX`, `BACKUP_KEEP` default to `backups/`, `14`.) |

Leave out (or delete) `DIJO_IMAGES`, `DIJO_TAG`, `DIJO_HTTP_PORT` and `BASE_REGISTRY`:
the deploy script sets the image and tag, production publishes 80/443, and nothing is
built on the VM. `DIJO_SITE_ADDRESS`, `PUBLIC_BASE_URL` and `NUXT_PUBLIC_RELAY_URL` are
fixed to `dijo.didi.build` in `compose.prod.yaml`, so values in `.env` are ignored.

**TLS (O8, still open).** `origin`: a Cloudflare origin certificate in `DIJO_TLS_DIR`
with Cloudflare SSL mode "Full (strict)". `acme`: Caddy fetches a public certificate
itself and keeps it in the `caddy-data` volume (needs the ACME challenge to reach the VM
through Cloudflare); `DIJO_TLS_DIR` may then be an empty folder. Either way Caddy serves
443 and redirects 80.

## How a deploy runs on the VM

`./remote-deploy.sh <tag>` in `/opt/dijo`:

1. Takes the lock, logs in to `ghcr.io` with `GHCR_USER`/`GHCR_TOKEN`.
2. `docker compose -f compose.yaml -f compose.prod.yaml pull`, then
   `up -d --no-build --remove-orphans --wait` (up to 300 s for health checks).
3. Health gate: `doot`, `relay` and `caddy` all `running/healthy` in `docker compose ps`,
   and `https://dijo.didi.build/api/health` answered by Caddy on this machine (loopback,
   certificate not verified: it checks routing; CI then checks the public URL).
4. Pass: records the tag in `state/good-tag` and the compose files in `state/good/`.
   Fail: prints the last logs, brings back the previous good tag with its own compose
   files, health-gates that, and exits 1 either way. A failed pull (unknown tag, GHCR
   down) fails before anything is restarted.

Re-running with the tag already live is a no-op that re-checks health.

## Manual deploy and rollback

On the VM:

```sh
cd /opt/dijo
./remote-deploy.sh <full git sha>          # deploy a specific build (must exist in GHCR)
./remote-deploy.sh main                    # the latest smoked build
cat state/good-tag; tail state/history.log # what is live, what happened
```

Roll back = deploy an older SHA that once passed: pick one from `state/history.log` (lines
with `ok`) or from the commit list on GitHub, and run `./remote-deploy.sh <that sha>`.

From GitHub: re-run the `images` workflow (Actions > images > Run workflow on `main`) to
rebuild and redeploy the head of `main`.

## Logs and status

```sh
cd /opt/dijo
alias dc='DIJO_TAG=$(cat state/good-tag) docker compose -f compose.yaml -f compose.prod.yaml'
dc ps                        # state and health of the three containers
dc logs --tail 200 caddy     # or doot / relay; add -f to follow
docker stats --no-stream     # memory and CPU (1 GB VM)
```

Container logs use Docker's `json-file` driver capped at 3 x 10 MB per container
(`compose.prod.yaml`). The deploy job's own output is in the GitHub Actions run.

## Backups

**What:** Doot's SQLite database (`doot.sqlite` in the `dijo_doot-data` volume: accounts,
password hashes, saved games). Nothing else on the VM needs backing up: images are in
GHCR, config is in git, `.env` lives in my password manager (keep a copy there).

**How (D16):** `backup-db.sh` starts a one-off container of the **live Doot image**
(compose service `backup`, profile `ops`) with the volume mounted **read-only**. Inside,
`ops/backup.mjs`:
1. `VACUUM INTO` a temp file through Doot's own libSQL (online and consistent while Doot
   runs; upstream's method, never a raw copy);
2. `PRAGMA integrity_check` on the copy, plus user/game counts;
3. gzip, upload to `backups/doot-<UTC stamp>.sqlite.gz`, download it again and compare;
4. delete all but the **newest 14** `backups/doot-*.sqlite.gz` (nothing else is touched;
   nothing is deleted unless the new backup verified).

**When:** nightly at about 04:00 VM time (`dijo-backup@<user>.timer`, ±10 min,
`Persistent=true` so a night missed while the VM was off runs at boot). GCP images run on
UTC; for local time: `sudo systemctl edit dijo-backup@.timer` and add
`[Timer]`, `OnCalendar=`, `OnCalendar=*-*-* 04:00:00 Europe/Berlin` (your zone).

**Where:** a separate **private** R2 bucket (e.g. `dijo-backups`), never Doot's
`SPACES_BUCKET`: that one can serve editor images publicly, R2 has no per-object privacy,
and backups hold password hashes. The script refuses to use Doot's bucket. Doot's own
hourly backup (which would write there with no retention) is off:
`DOOT_BACKUP_DISABLED=1` in `compose.yaml`.

**One-time setup (T6):**
1. Cloudflare > R2 > Create bucket `dijo-backups`. Leave public access **off** (no r2.dev
   URL, no custom domain). Don't add a lifecycle rule: if backups ever stopped, it would
   delete the last good ones.
2. R2 > Manage API tokens > Create API token: permission **Object Read & Write**, "Apply to
   specific buckets only" > `dijo-backups`. Copy the access key ID and secret.
3. On the VM, add to `/opt/dijo/.env`: `BACKUP_ENDPOINT=https://<account id>.r2.cloudflarestorage.com`,
   `BACKUP_BUCKET=dijo-backups`, `BACKUP_ACCESS_KEY_ID=...`, `BACKUP_SECRET_ACCESS_KEY=...`
   (and `BACKUP_PING_URL`, see Monitoring).
4. Install the timers (after the first deploy has copied `systemd/`; again whenever a unit
   file changes):
   ```sh
   sudo cp /opt/dijo/systemd/dijo-*@.service /opt/dijo/systemd/dijo-*@.timer /etc/systemd/system/
   sudo systemctl daemon-reload
   sudo systemctl enable --now "dijo-backup@$USER.timer" "dijo-prune@$USER.timer"   # $USER = DEPLOY_USER
   ```
   (Units assume `/opt/dijo`; edit them if `DEPLOY_PATH` differs.)
5. First backup by hand: `cd /opt/dijo && ./backup-db.sh`. Expect
   `uploaded and verified backups/doot-...` and `dijo-backup: ok`.

**Check:**
```sh
systemctl list-timers 'dijo-*'                    # next and last run
journalctl -u 'dijo-backup@*' --since -2d         # last runs' output
./restore-db.sh list                              # what is in the bucket, newest first
```

Backups and restores take `state/deploy.lock`, so they never overlap a deploy (a deploy
started during a backup fails with "another deploy is running"; re-run it).

## Restore drill

`./restore-db.sh latest` (or an object key from `list`) does, in order: download and
verify the backup into the volume while the site stays up (a corrupt backup stops here,
nothing changed) > confirm > stop `doot` > move `doot.sqlite` (and any `-journal`/`-wal`)
to `*.pre-restore-<stamp>` > move the backup in > start `doot`, wait for healthy, check
`/api/health` and `/api/ready` through Caddy. Downtime is about 30 s; games in progress end.

**Drill** (once after T6, then after any change to backups; pick a quiet time):
```sh
cd /opt/dijo
./backup-db.sh                       # 1. fresh backup, so the drill loses nothing
./restore-db.sh list                 # 2. it is the newest entry
./restore-db.sh latest               # 3. answer y; ends with ".../api/ready: ok"
```
4. Open `https://dijo.didi.build/games/` from an entered device: launcher loads, a game
   starts; sign in as admin and see saved games (if any).
5. Note the date and backup key in the drill log below.

Non-destructive check only (download + verify, live DB untouched):
```sh
dc --profile ops run --rm --no-deps restore fetch latest restore/drill.sqlite
dc --profile ops run --rm --no-deps --entrypoint sh restore -c 'rm -r /app/.data/restore'
```

**Undo a restore** (the old file is still in the volume):
```sh
dc stop doot
dc --profile ops run --rm --no-deps --entrypoint sh restore -c \
  'cd /app/.data && mv doot.sqlite doot.sqlite.undone && mv doot.sqlite.pre-restore-<stamp> doot.sqlite'
dc up -d --no-deps --wait doot
```
**Clean up** old `*.pre-restore-*` files once happy:
`dc --profile ops run --rm --no-deps --entrypoint sh restore -c 'ls -la /app/.data; rm -f /app/.data/*.pre-restore-*'`.

(`dc` is the alias from Logs and status.) Drill log:

| Date | Backup key | Result |
|---|---|---|
| _not yet run_ | | |

## Rotating the gate token

The gate token is the value of every device's `dijo_gate` cookie. Rotating it signs out
**all** devices at once (players on `/play` are unaffected: that path is public).
```sh
cd /opt/dijo
sed -i "s/^DIJO_GATE_TOKEN=.*/DIJO_GATE_TOKEN=$(openssl rand -hex 24)/" .env
dc up -d --no-deps --wait caddy      # recreates Caddy with the new value (~2 s)
```
Each device gets back in by opening its `/enter/<device key>` link again. The TV app does
that when it starts, so restart the TV app.

## Revoking or rotating a device key

A device key is the secret in `/enter/<key>` (`DIJO_KEY_TV`, `DIJO_KEY_ADMIN`). Replacing it
kills the old link, but devices that already hold the cookie stay in, so **rotate the gate
token in the same step** to really revoke:
```sh
cd /opt/dijo
sed -i "s/^DIJO_KEY_TV=.*/DIJO_KEY_TV=$(openssl rand -hex 24)/" .env      # or DIJO_KEY_ADMIN
sed -i "s/^DIJO_GATE_TOKEN=.*/DIJO_GATE_TOKEN=$(openssl rand -hex 24)/" .env
dc up -d --no-deps --wait caddy
grep '^DIJO_KEY_TV=' .env            # the new link is https://dijo.didi.build/enter/<value>
```
**TV-app impact:** the TV app has the TV key built into its start URL. After a new
`DIJO_KEY_TV` the TV shows the `/join` page until the TV track updates the app's URL to
`/enter/<new key>`. Coordinate first. Revoking only `DIJO_KEY_ADMIN` needs nothing from the
TV track; re-open the new admin link on my own devices (and the TV restarts its app once
because of the new gate token).

## Rotating R2 keys

Create the new token first, switch, then delete the old one (Cloudflare > R2 > Manage API
tokens).
- **Doot's key** (`SPACES_KEY`/`SPACES_SECRET`, Object Read & Write on Doot's bucket):
  update both in `.env`, then `dc up -d --no-deps --wait doot` (Doot restarts: do it when
  no game is running). Check an editor image upload if custom games are in use.
- **Backup key** (`BACKUP_ACCESS_KEY_ID`/`BACKUP_SECRET_ACCESS_KEY`): update in `.env`; read
  on every run, nothing to restart. Run `./backup-db.sh` to prove it works.

## Bumping the Doot or relay commit

Invariant 6: only deliberately, then the catalog check and the smoke tests.

**Doot**, on a branch:
1. Set the new SHA in **both** `deploy/doot/Dockerfile` (`DOOT_COMMIT`) and
   `catalog/src/doot.ts` (`DOOT_COMMIT`), and in `docs/build-plan.md` (shared context).
2. Diff upstream between the two commits: `docker/Dockerfile` (carry changes into
   `deploy/doot/Dockerfile`), `docker/entrypoint.sh`, env vars in `docs/deploy.md`, and
   anything touching `DOOT_BACKUP_DISABLED` or where `@libsql/client` lands in
   `.output/server/node_modules` (`deploy/ops/sqlite.mjs` imports it from there).
3. `pnpm catalog:extract --clone` > `pnpm catalog:check` > `pnpm catalog:test`; fix
   `catalog/games.yaml` for added/removed games; commit the new snapshot.
4. Open a PR: `smoke.yml` builds the images and runs the gate matrix, a full game and the
   v0 loop. Locally (with Docker): `docker compose -f deploy/compose.yaml up -d --build --wait`,
   then `scripts/smoke-gate.sh`, `node scripts/smoke-game.mjs`, `node scripts/smoke-v0.mjs`.
5. Merge; CI deploys (and rolls back if unhealthy). Then on the VM run `./backup-db.sh`
   once to prove backups still work with the new image.

**Relay:** `CLASP_COMMIT` in `deploy/relay/Dockerfile` (+ `deploy/relay/Cargo.lock` from that
commit) and `docs/build-plan.md`; then step 4 and 5.

## Disk and logs

- **Container logs:** `json-file`, 3 x 10 MB per container (`compose.prod.yaml`, also for
  the ops one-offs), so at most ~150 MB.
- **Images:** every deploy pulls ~3 images. `dijo-prune@<user>.timer` (Sunday ~04:30 VM
  time) runs `prune-images.sh`: removes our images except the live tag and the previous
  good one (from `state/`), so a rollback never needs a pull; then dangling layers. By hand:
  `./prune-images.sh`; log: `journalctl -u 'dijo-prune@*'`.
- **Look:** `df -h /`, `docker system df`, `journalctl --disk-usage`. If the journal grows
  large: `sudo journalctl --vacuum-size=200M` (or set `SystemMaxUse=200M` in
  `/etc/systemd/journald.conf`).
- **Volume leftovers:** `*.pre-restore-*` files after a restore (see Restore drill).

## Monitoring

All free; nothing to install on the VM.

1. **Uptime of `https://dijo.didi.build/api/health`** (public, cheap, no DB), pick one:
   - **UptimeRobot** (free: 50 monitors, 5-minute checks, email alerts): sign up >
     **+ New monitor** > type **HTTP(s)** (or **Keyword**, keyword `ok`) > URL
     `https://dijo.didi.build/api/health` > interval 5 min > alert contact: my email > Create.
   - **Better Stack Uptime** (free: 10 monitors, 3-minute checks, email): **Monitors** >
     **Create monitor** > "Alert us when the URL becomes unavailable" > the URL above >
     on-call: email > Create.
   If Cloudflare's Bot Fight Mode is on and the monitor reports 403, add a WAF skip rule
   for path `/api/health` (or turn Bot Fight Mode off).
2. **Missed backups (dead man's switch): healthchecks.io** (free: 20 checks): New check >
   name `dijo backup` > Schedule **Cron** `0 4 * * *`, the VM's time zone, grace 2 h >
   copy the ping URL (`https://hc-ping.com/<uuid>`) into `.env` as `BACKUP_PING_URL`.
   `backup-db.sh` pings it after each success and `<url>/fail` on failure, so I get an
   email when a backup fails or doesn't run at all.
3. **GCP billing budget at $5** (Path A, P6: a normal month is about $3.65 for the IPv4
   address; use $1 only if Path B ever removes it). Console > Billing > **Budgets & alerts** >
   Create budget > scope: all projects and services > amount: specified, **$5** > alert
   thresholds 50 %, 90 %, 100 % (actual) and 100 % (forecasted) > email alerts to billing
   admins > Finish. A budget only alerts; it does not stop spending. Typical causes of a
   charge: egress over 1 GB/month (check Cloudflare caching of `/_nuxt/*`), a non-free
   region, or a static IP left unattached.
