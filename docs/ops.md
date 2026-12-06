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
   skipped): copies `deploy/compose.yaml`, `deploy/compose.prod.yaml` and
   `deploy/remote-deploy.sh` to the VM over SSH, runs `remote-deploy.sh <sha>` there, then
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
container; `remote-deploy.sh` reads only the GHCR pair from it.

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

## Backups (T7)

_To be written in T7: nightly SQLite backup to R2, retention, restore drill._

## Rotating the gate token and revoking a device key (T7)

_To be written in T7._

## Disk, image pruning and monitoring (T7)

_To be written in T7: weekly prune of old images, uptime check on `/api/health`._

## Bumping the Doot or relay commit (T7)

_To be written in T7: change the pinned commit, run `pnpm catalog:check` and the smoke
tests, push; CI rebuilds that image._
