# Runbook T6: bring the server up (spike 2)

Written 2026-12-06 for Diadem. One step at a time: every step says **why**, what to **do**
and how you know you're **done**. Run the commands exactly as written. Replace only
`<THINGS_IN_ANGLE_BRACKETS>`.

## Summary

- **Path:** one Google Cloud `e2-micro` VM (Debian 12) with a static public IPv4 address.
  Cloudflare proxies `dijo.didi.build` to it (orange cloud). The VM's web ports accept only
  Cloudflare. TLS between Cloudflare and the VM uses a **Cloudflare origin certificate** with
  mode **Full (strict)** (proposal P5). Blobs go to **Cloudflare R2**.
- **Cost:** about **$3.65/month**, for the IPv4 address only. Google now bills external IPv4
  at $0.005/hour, and its free tier covers just 1 hour a month (see [Research](#research-notes-as-of-2026-12-06)).
  The $300 free-trial credit pays this for the first 90 days, so you pay **$0 until about
  early March 2027**. Everything else stays at $0. A fully $0 setup is possible later
  (proposal P6, "Path B"), but it changes the deploy pipeline. Don't attempt that before
  Christmas.
- **Time:** about **2.5 hours** in two sittings. Sitting 1 is phases 1 to 3 (about 60 min).
  Sitting 2 is phases 4 to 7 (about 90 min, including a real game on phones).
- **You do:** every click in Google Cloud, Cloudflare and GitHub, and paste the commands.
  Real phones on cellular, too.
- **Claude/an agent does:** answers questions while you go, reads any output you paste
  (never paste secrets), fixes config in a PR if a check fails, writes the results to
  `docs/spikes/03-live.md`, and turns P5/P6 into decisions once you approve them.

**Have ready:** a credit card (Google asks for one; nothing is charged without upgrading),
your Cloudflare login (`didi.build`), your GitHub login (admin on `didi-build/dijo-games`),
a password manager entry called **"dijo secrets"**, and two phones with mobile data.

**Never paste a secret into a chat, an issue or this repo.** Secrets go only into the
password manager, the VM's `/opt/dijo/.env` and GitHub secrets.

Related: [`docs/ops.md`](ops.md) (how deploys, rollbacks and logs work, VM layout, every
variable), [`docs/decisions.md`](decisions.md) (D10, D11, P5, P6).

---

## Phase 1. Google Cloud account, billing and a budget alert (about 20 min)

### Step 1.1: Create the account and a project
**Why:** everything lives in one project, so it's easy to see and to delete.

**Do:**
1. Go to <https://console.cloud.google.com/> and sign in with the Google account you want to
   own this. Accept the terms. If it offers the **free trial ($300 credit)**, start it and add
   your card.
2. At the top left, click the project picker, then **New project**.
   - **Project name:** `dijo-games`
   - **Location:** leave as is.
   - Click **Create**, then select the new project in the picker.

**Done when:** the top bar shows `dijo-games`, and **Billing** (left menu) shows a billing
account linked to it.

### Step 1.2: Upgrade the billing account to "paid" (keeps the site alive after 90 days)
**Why:** a free-trial billing account **closes by itself after 90 days** and its VMs stop. If
you upgrade, your unused credit still applies until day 90, and the free tier keeps working
after that. ([Google Cloud Free Trial FAQ](https://cloud.google.com/signup-faqs))

**Do:** **Billing** > **Overview**. Click **Activate full account** (or **Upgrade**) in the
banner and confirm.

**Done when:** the Billing overview no longer shows a trial countdown, and still shows your
remaining credit.

> Prefer to wait? Then put a reminder in your calendar for 80 days after signup. If the
> trial lapses, the site goes down until you upgrade, and there's a 30-day grace period.

### Step 1.3: Create a budget alert
**Why:** an email if anything costs more than expected. A normal month here is about $3.65
(the IPv4 address). An alert at $4.50 catches anything extra.

**Do:** **Billing** > **Budgets & alerts** > **Create budget**.
1. **Name:** `dijo guard`. **Time range:** Monthly. **Projects:** `dijo-games`.
   **Services:** all.
2. **Credits:** **untick** "Promotions and others" (that's the trial credit; leaving it ticked
   would hide real spend until the credit runs out). Leave "Discounts" ticked. Click **Next**.
3. **Budget type:** Specified amount. **Target amount:** `5` (USD). Click **Next**.
4. **Thresholds:**
   - 90 % of budget, trigger on **Actual** ($4.50)
   - 100 %, **Actual**
   - 100 %, **Forecasted** (warns early if the month is heading over)
5. Tick **Email alerts to billing admins and users**. Click **Finish**.

**Done when:** **Budgets & alerts** lists `dijo guard` at $5.00.

> If P6 Path B is ever adopted (no IPv4), lower this budget to $1.

### Step 1.4: Open Cloud Shell and turn on Compute Engine
**Why:** Cloud Shell is a free terminal in your browser with `gcloud` already signed in.
Most of phase 2 is copy-paste there.

**Do:** click the **`>_`** icon (Activate Cloud Shell) at the top right. Wait for the prompt,
then paste:

```sh
gcloud config set project dijo-games
gcloud services enable compute.googleapis.com
```

If `dijo-games` was taken, Google gave the project a longer ID (shown in the project picker).
Use that ID instead.

**Done when:** the second command returns without an error. It can take a minute.

---

## Phase 2. Create the VM (about 15 min)

Region: **`us-central1` (Iowa)**. The free tier covers only `us-west1`, `us-central1` and
`us-east1`. If you're on the US East Coast, `us-east1` / `us-east1-b` is fine too; use it
everywhere below.

### Step 2.1: Reserve the static IPv4 address
**Why:** GitHub Actions connects to this address to deploy, so it must never change. A
static address costs the same as an ephemeral one while a VM uses it ($0.005/hour). An
address reserved but **not attached** costs double, so never leave one lying around.

**Do (Cloud Shell):**

```sh
gcloud compute addresses create dijo-ip --region=us-central1 --network-tier=PREMIUM
gcloud compute addresses describe dijo-ip --region=us-central1 --format='value(address)'
```

**Done when:** the second command prints an address like `34.x.x.x`. Save it in "dijo
secrets" as **VM_IP**. (It isn't a secret, but you'll need it often.)

### Step 2.2: Create the VM
**Why:** these exact settings stay inside the free tier: `e2-micro`, a 30 GB **standard**
disk (the console's default "balanced" disk is *not* free), and no Ops Agent (it costs
RAM). The `dijo-web` tag is what the firewall rule in the next step matches.

**Do (Cloud Shell):**

```sh
gcloud compute instances create dijo \
  --zone=us-central1-a \
  --machine-type=e2-micro \
  --image-family=debian-12 --image-project=debian-cloud \
  --boot-disk-size=30GB --boot-disk-type=pd-standard \
  --address=dijo-ip --network-tier=PREMIUM \
  --tags=dijo-web \
  --shielded-secure-boot --shielded-vtpm --shielded-integrity-monitoring
```

If it says the zone has no capacity, run it again with `--zone=us-central1-b` (or `-c`, or
`-f`), and use that zone from then on.

**Done when:** the output lists `dijo` with `STATUS: RUNNING` and `EXTERNAL_IP` = your
VM_IP. In the console, **Compute Engine > VM instances** shows it. Click it and check:
machine type `e2-micro`, boot disk "Standard persistent disk", 30 GB.

### Step 2.3: Firewall: web ports only from Cloudflare
**Why:** nobody should reach the VM's web server except through Cloudflare. That's what
makes the gate, the cache and Cloudflare's DDoS protection meaningful. Google's firewall
sits outside the VM, so Docker can't bypass it. (Docker *does* bypass `ufw` on the VM, so
don't rely on `ufw`.)

**Do (Cloud Shell):**

```sh
gcloud compute firewall-rules create dijo-allow-cloudflare \
  --network=default --direction=INGRESS --action=ALLOW --rules=tcp:80,tcp:443 \
  --target-tags=dijo-web \
  --source-ranges="$(curl -fsS https://www.cloudflare.com/ips-v4 | paste -sd, -)" \
  --description="HTTP/HTTPS only from Cloudflare, list from https://www.cloudflare.com/ips/"

gcloud compute firewall-rules list \
  --format="table(name,sourceRanges.list():label=FROM,allowed[].map().firewall_rule().list():label=PORTS)"
```

**Done when:** the list shows:
- `dijo-allow-cloudflare`: 15 Cloudflare ranges (`173.245.48.0/20,...`), ports `tcp:80,tcp:443`
- `default-allow-ssh`: `0.0.0.0/0`, `tcp:22`. Keep it: GitHub's deploy runners use many
  changing addresses. SSH is key-only.
- **no** rule that opens 80 or 443 to `0.0.0.0/0`. If you see `default-allow-http` or
  `default-allow-https`, delete them:
  `gcloud compute firewall-rules delete default-allow-http default-allow-https`.

Optional tidy-up (nothing uses RDP): `gcloud compute firewall-rules delete default-allow-rdp`.

> Cloudflare's ranges rarely change, and new ones are announced before use
> ([Cloudflare IP addresses](https://developers.cloudflare.com/fundamentals/concepts/cloudflare-ip-addresses/)).
> To refresh later: `gcloud compute firewall-rules update dijo-allow-cloudflare --source-ranges="$(curl -fsS https://www.cloudflare.com/ips-v4 | paste -sd, -)"`.

### Step 2.4: Check that nothing paid is switched on
**Why:** the usual surprise bills are an unattached static IP, a snapshot schedule, Cloud
NAT, a load balancer, or a disk that isn't "standard".

**Do (Cloud Shell):**

```sh
gcloud compute addresses list          # exactly one: dijo-ip, STATUS IN_USE
gcloud compute disks list              # one: dijo, 30 GB, pd-standard
gcloud compute resource-policies list  # empty (no snapshot schedule)
gcloud compute routers list            # empty (no Cloud NAT)
gcloud compute forwarding-rules list   # empty (no load balancer)
```

**Done when:** all five match the comments. In 1 to 2 days, check **Billing > Reports**
(group by SKU). The only real cost line should be the external IPv4 address, about $0.12
a day. The e2-micro and its disk show up offset by free-tier credits.

---

## Phase 3. Set up the VM (about 25 min)

Open an SSH window: **Compute Engine > VM instances**, then click **SSH** on the `dijo` row.
Click **Authorize** if asked. A terminal opens in a new window. Paste each block, wait for
it to finish, then check the "Done when".

### Step 3.1: Updates, basic tools and Docker Engine
**Why:** Docker runs the three containers. We install it from Docker's own apt repository
(Debian's version is too old for the compose features we use). `flock` and `curl` are
used by `remote-deploy.sh`. `unattended-upgrades` installs security updates by itself.

**Do (VM):**

```sh
sudo apt-get update
sudo apt-get install -y ca-certificates curl util-linux unattended-upgrades
sudo install -m 0755 -d /etc/apt/keyrings
sudo curl -fsSL https://download.docker.com/linux/debian/gpg -o /etc/apt/keyrings/docker.asc
sudo chmod a+r /etc/apt/keyrings/docker.asc
sudo tee /etc/apt/sources.list.d/docker.sources >/dev/null <<EOF
Types: deb
URIs: https://download.docker.com/linux/debian
Suites: $(. /etc/os-release && echo "$VERSION_CODENAME")
Components: stable
Signed-By: /etc/apt/keyrings/docker.asc
EOF
sudo apt-get update
sudo apt-get install -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin
```

**Done when:** `sudo docker run --rm hello-world` prints "Hello from Docker!", and
`docker compose version` prints v2.24 or newer.

### Step 3.2: Add 1 GB of swap
**Why:** a safety net for the 1 GB machine. A short memory spike (for example, pulling
images during a deploy) slows down instead of crashing.

**Do (VM):**

```sh
if ! swapon --show | grep -q /swapfile; then
  sudo fallocate -l 1G /swapfile
  sudo chmod 600 /swapfile
  sudo mkswap /swapfile
  sudo swapon /swapfile
  echo '/swapfile none swap sw 0 0' | sudo tee -a /etc/fstab
fi
echo 'vm.swappiness=10' | sudo tee /etc/sysctl.d/99-swappiness.conf
sudo sysctl --system >/dev/null
```

**Done when:** `free -h` shows a `Swap:` line with about `1.0Gi` total.

### Step 3.3: Create the `deploy` user and `/opt/dijo`
**Why:** GitHub Actions logs in as `deploy`, which owns `/opt/dijo` and may run Docker (the
layout is in [ops.md, "VM layout"](ops.md#vm-layout)). Being in the `docker` group is
effectively root on this VM, so its key lives only in GitHub secrets.

**Do (VM):**

```sh
id deploy >/dev/null 2>&1 || sudo adduser --disabled-password --gecos "" deploy
sudo usermod -aG docker deploy
sudo install -d -m 755 -o deploy -g deploy /opt/dijo
sudo install -d -m 700 -o deploy -g deploy /opt/dijo/tls /opt/dijo/state
```

**Done when:** `id deploy` lists `docker`, and `ls -la /opt/dijo` shows `tls` and `state`,
both owned by `deploy`.

### Step 3.4: Create the deploy SSH key
**Why:** GitHub Actions needs its own key to log in as `deploy`. We make it on the VM, copy
the private half into GitHub, then delete it here. The `restrict` prefix blocks port
forwarding and the like; the deploy only needs `scp` and one command.

**Do (VM):**

```sh
sudo -iu deploy bash -c '
  install -d -m 700 ~/.ssh
  ssh-keygen -t ed25519 -N "" -C "github-actions-deploy" -f ~/deploy_key -q
  { printf "restrict "; cat ~/deploy_key.pub; } >> ~/.ssh/authorized_keys
  chmod 600 ~/.ssh/authorized_keys'
sudo cat /home/deploy/deploy_key
```

Keep this window open. In **step 5.4** you'll copy the printed key, every line from
`-----BEGIN OPENSSH PRIVATE KEY-----` to `-----END OPENSSH PRIVATE KEY-----`, into
GitHub. Then you'll delete the file (that's in step 5.4 too).

**Done when:** `sudo cat /home/deploy/.ssh/authorized_keys` shows one line starting with
`restrict ssh-ed25519`.

### Step 3.5: Note the VM's host key (for `DEPLOY_KNOWN_HOSTS`)
**Why:** GitHub Actions refuses to connect unless it already knows the VM's identity. This
is what stops someone from pretending to be your server. We read it from the VM itself,
over this trusted console window, then cross-check it from outside.

**Do (VM):**

```sh
IP=$(curl -fsS -H 'Metadata-Flavor: Google' \
  http://metadata.google.internal/computeMetadata/v1/instance/network-interfaces/0/access-configs/0/external-ip)
echo "$IP $(cut -d' ' -f1,2 /etc/ssh/ssh_host_ed25519_key.pub)"
ssh-keygen -lf /etc/ssh/ssh_host_ed25519_key.pub
```

The first line printed (`<VM_IP> ssh-ed25519 AAAA...`) is **DEPLOY_KNOWN_HOSTS**. Save it
in "dijo secrets". The second line is the fingerprint (`256 SHA256:...`).

Cross-check from **Cloud Shell** (outside the VM):

```sh
ssh-keyscan -t ed25519 <VM_IP> 2>/dev/null | ssh-keygen -lf -
```

**Done when:** the `SHA256:...` fingerprint from Cloud Shell is **identical** to the one
printed on the VM. If they differ, stop and ask: something is in between.

---

## Phase 4. Cloudflare (about 30 min)

Log in at <https://dash.cloudflare.com/> and open the `didi.build` zone.

### Step 4.1: DNS record, proxied
**Why:** visitors reach Cloudflare, and Cloudflare reaches the VM. The orange cloud hides
the VM's address and turns on caching and the TLS settings below.

**Do:** **DNS > Records > Add record**.
- **Type:** `A` · **Name:** `dijo` · **IPv4 address:** `<VM_IP>`
- **Proxy status:** **Proxied** (orange cloud) · **TTL:** Auto
- Click **Save**.

**Done when:** in Cloud Shell, `getent hosts dijo.didi.build` prints a Cloudflare address
(it starts with `104.`, `172.6`, `188.114.` and so on), **not** your VM_IP.

### Step 4.2: Origin certificate (for Full (strict))
**Why:** encrypts the Cloudflare-to-VM hop with a certificate Cloudflare trusts. It's free,
valid for 15 years, and needs no renewal job (P5). Caddy already knows how to use it
(`DIJO_TLS=origin`, the default in `deploy/compose.prod.yaml`).

**Do:** **SSL/TLS > Origin Server > Create Certificate**.
1. **Generate private key and CSR with Cloudflare**, key type **RSA (2048)**.
2. **Hostnames:** remove the defaults (`*.didi.build`, `didi.build`) and enter only
   `dijo.didi.build`.
3. **Certificate Validity:** 15 years. **Create**.
4. Leave **Key format** on **PEM**. Keep this page open. **The private key is shown only
   once.**

Paste both halves into the VM (SSH window). For each file: paste, then **Ctrl+O**, **Enter**,
**Ctrl+X**.

```sh
sudo -u deploy nano /opt/dijo/tls/origin.pem    # paste "Origin Certificate"
sudo -u deploy nano /opt/dijo/tls/origin.key    # paste "Private Key"
sudo chmod 600 /opt/dijo/tls/origin.pem /opt/dijo/tls/origin.key
sudo openssl x509 -in /opt/dijo/tls/origin.pem -noout -subject -enddate -ext subjectAltName
sudo openssl x509 -in /opt/dijo/tls/origin.pem -noout -pubkey | sha256sum
sudo openssl pkey -in /opt/dijo/tls/origin.key -pubout | sha256sum
```

Then click **OK** on the Cloudflare page.

**Done when:** the `openssl x509` output shows `DNS:dijo.didi.build` and an end date around
2041. The two `sha256sum` lines are **identical**, which means the key matches the
certificate.

### Step 4.3: One configuration rule for `dijo.didi.build`
**Why:** sets **Full (strict)** for this host only, so your other `didi.build` sites keep
their own SSL mode. It also turns off features that can block a TV, a WebSocket or a
GitHub health check (Browser Integrity Check), or that rewrite pages (Rocket Loader,
Email Obfuscation).

**Do:** **Rules > Configuration Rules > Create rule** (in the newer dashboard: **Rules >
Overview > Create rule > Configuration Rule**).
- **Rule name:** `dijo settings`
- **If incoming requests match:** Custom filter expression · **Field** `Hostname` ·
  **Operator** `equals` · **Value** `dijo.didi.build`
- **Then the settings are:** click **+ Add** for each:
  - **SSL:** `Strict`
  - **Browser Integrity Check:** Off
  - **Rocket Loader:** Off
  - **Email Obfuscation:** Off
- Click **Deploy**.

**Done when:** the rule is listed as active. (The site itself won't answer until the first
deploy in phase 6.)

### Step 4.4: WebSockets on, Bot Fight Mode off
**Why:** the TV and phones talk to the relay over a WebSocket (`wss://dijo.didi.build/relay`).
Bot Fight Mode can challenge non-browser traffic, such as the deploy's health check, and
it **cannot** be exempted with rules on the free plan
([Bot Fight Mode](https://developers.cloudflare.com/bots/get-started/bot-fight-mode/)).

**Do:**
1. **Network:** **WebSockets** = On.
2. **Security > Settings** (filter **Bot traffic**): **Bot fight mode** = Off. Leave
   **I'm Under Attack** off too. "Block AI bots" may stay as it is (it targets AI crawlers).

**Done when:** both toggles show the stated state.

### Step 4.5: Cache rules: cache `/_nuxt/*` and `/covers/*`, bypass everything else
**Why:** Doot's hashed assets and cover images are the bulk of the bytes. Caching them at
Cloudflare keeps the VM's outbound traffic tiny. Nothing else may be cached: pages, APIs,
the relay, `/enter`, and above all **the launcher under `/games`**, which is gated and sent
as `Cache-Control: private` (D10, D11).

**Do:** **Caching > Cache Rules > Create rule** (twice). In each, choose **Custom filter
expression**, click **Edit expression**, and paste the expression.

Rule 1:
- **Name:** `dijo static`
- **Expression:**
  ```
  (http.host eq "dijo.didi.build" and (starts_with(http.request.uri.path, "/_nuxt/") or starts_with(http.request.uri.path, "/covers/")))
  ```
- **Cache eligibility:** Eligible for cache · **Edge TTL:** "Use cache-control header if
  present, use default Cloudflare caching behavior if not" · **Browser TTL:** "Respect
  origin" (the default) · **Deploy**.

Rule 2:
- **Name:** `dijo bypass everything else`
- **Expression:**
  ```
  (http.host eq "dijo.didi.build" and not starts_with(http.request.uri.path, "/_nuxt/") and not starts_with(http.request.uri.path, "/covers/"))
  ```
- **Cache eligibility:** Bypass cache · **Deploy**.

If the expression editor rejects `starts_with`, build the same rule with the form instead:
Field `URI Path`, Operator `starts with`, Value `/_nuxt/`, **Or**, `URI Path` `starts with`
`/covers/`, **And** `Hostname` `equals` `dijo.didi.build`.

**Done when:** both rules are listed and enabled (the free plan allows 10). You'll check
the actual cache headers in step 7.2.

> Belt and braces: even without rule 2, Cloudflare never caches a response marked
> `private`, `no-store` or `no-cache`, or one that sets a cookie, and it doesn't cache HTML
> by default ([default cache behavior](https://developers.cloudflare.com/cache/concepts/default-cache-behavior/)).

### Step 4.6: R2 bucket, expiry rule and a bucket-scoped key
**Why:** Doot moves big game values (drawings, photo galleries) through object storage
(D7). It needs its own key that can touch **only** this bucket.

**Do:**
1. **R2 Object Storage**. If asked, enable R2 and add a payment method. The free tier
   (10 GB, 1M writes, 10M reads a month, free egress) still applies
   ([R2 pricing](https://developers.cloudflare.com/r2/pricing/)).
2. **Create bucket**:
   - **Name:** `dijo-games`
   - **Location:** Automatic
   - **Jurisdiction:** none / default. **Not** EU: that would change the endpoint.
   - **Default storage class:** **Standard**. Infrequent Access is *not* in the free tier.
   - **Create bucket**. Leave **Public access** off (no r2.dev URL, no custom domain).
3. In the bucket: **Settings > Object lifecycle rules > Add rule**:
   - **Name:** `ephemeral 1 day` · **Prefix:** `ephemeral/` · **Delete objects** after
     **1 day** · **Save**.

   (Doot tries to add this rule itself, but its key below isn't allowed to change bucket
   settings, so we add it by hand. Expect a harmless log line "could not ensure ephemeral
   lifecycle rule".)
4. Back on **R2 Object Storage > Overview**, under **Account Details**, click
   **API Tokens: Manage** > **Create Account API token**:
   - **Token name:** `dijo-doot`
   - **Permissions:** **Object Read & Write**
   - **Specify bucket(s):** Apply to specific buckets only, then `dijo-games`
   - **TTL:** Forever · **Create API Token**
5. Copy into "dijo secrets" right away (the secret is shown **once**):
   - **Access Key ID**, saved as **SPACES_KEY**
   - **Secret Access Key**, saved as **SPACES_SECRET**
   - the **S3 endpoint** shown for **Default** jurisdiction,
     `https://<ACCOUNT_ID>.r2.cloudflarestorage.com`, saved as **SPACES_ENDPOINT**

6. **Second bucket, for backups only** (P7/D16: database backups must never share Doot's
   bucket). **Create bucket** again:
   - **Name:** `dijo-backups` · Location Automatic · default jurisdiction · Standard class.
   - **Public access** off. **No** lifecycle rule (the backup job keeps the newest 14 itself).
7. **Create Account API token** again, for the backup job only:
   - **Token name:** `dijo-backup` · **Permissions:** Object Read & Write
   - **Specify bucket(s):** only `dijo-backups` · **TTL:** Forever · **Create API Token**
   - Save **Access Key ID** as **BACKUP_ACCESS_KEY_ID** and **Secret Access Key** as
     **BACKUP_SECRET_ACCESS_KEY** in "dijo secrets". The endpoint is the same as above.

**Done when:** `dijo-games` (with its lifecycle rule) and `dijo-backups` (no rule) both
exist, and "dijo secrets" holds the five values above. You'll test them in step 5.3.

---

## Phase 5. Secrets (about 20 min)

### Step 5.1: GHCR read-only token (lets the VM pull our private images)
**Why:** the images live in private GitHub Container Registry. The VM needs a token that
can **only read packages**.

**Do:** GitHub > your avatar > **Settings > Developer settings > Personal access tokens >
Tokens (classic) > Generate new token > Generate new token (classic)**.
- **Note:** `dijo VM pulls images`
- **Expiration:** Custom, **one year from today**. Add a calendar reminder to renew it.
- **Scopes:** tick **only** `read:packages`. Nothing else.
- **Generate token**. Copy it into "dijo secrets" as **GHCR_TOKEN**, and your GitHub
  username as **GHCR_USER**.

If the `didi-build` organization asks you to authorize the token (SSO), click **Configure
SSO > Authorize** next to the token.

**Done when:** the token list shows `dijo VM pulls images` with scope `read:packages`
only.

### Step 5.2: Write `/opt/dijo/.env` on the VM
**Why:** this one file holds every runtime secret ([ops.md, "VM env
file"](ops.md#vm-env-file-optdijoenv)). The four gate and session secrets are **generated
on the VM** with `openssl rand -hex 24`, so they never travel anywhere. The block asks you
to paste the seven values from "dijo secrets"; typing is hidden.

**Do (VM SSH window):** paste the whole block, then answer the seven prompts.

```sh
sudo -u deploy bash <<'SCRIPT'
set -eu
umask 077
f=/opt/dijo/.env
if [ -e "$f" ]; then echo "$f already exists: not overwriting"; exit 1; fi
read -rp  'GHCR_USER (your GitHub username): ' GHCR_USER </dev/tty
read -rsp 'GHCR_TOKEN (hidden): ' GHCR_TOKEN </dev/tty; echo
read -rp  'SPACES_ENDPOINT (https://<account>.r2.cloudflarestorage.com): ' SPACES_ENDPOINT </dev/tty
read -rsp 'SPACES_KEY (hidden): ' SPACES_KEY </dev/tty; echo
read -rsp 'SPACES_SECRET (hidden): ' SPACES_SECRET </dev/tty; echo
read -rsp 'BACKUP_ACCESS_KEY_ID (hidden): ' BACKUP_ACCESS_KEY_ID </dev/tty; echo
read -rsp 'BACKUP_SECRET_ACCESS_KEY (hidden): ' BACKUP_SECRET_ACCESS_KEY </dev/tty; echo
cat > "$f" <<EOF
# dijo-games production env. See docs/ops.md. Mode 600, owner deploy.
GHCR_USER=$GHCR_USER
GHCR_TOKEN=$GHCR_TOKEN

DIJO_KEY_TV=$(openssl rand -hex 24)
DIJO_KEY_ADMIN=$(openssl rand -hex 24)
DIJO_GATE_TOKEN=$(openssl rand -hex 24)
SESSION_PASSWORD=$(openssl rand -hex 24)

DIJO_TLS=origin
DIJO_TLS_DIR=/opt/dijo/tls

DOOT_REQUIRE_EXISTING_DB=
DOOT_ADMIN_EMAILS=

SPACES_ENDPOINT=${SPACES_ENDPOINT%/}
SPACES_REGION=auto
SPACES_BUCKET=dijo-games
SPACES_KEY=$SPACES_KEY
SPACES_SECRET=$SPACES_SECRET
SPACES_PUBLIC_URL=

BACKUP_ENDPOINT=${SPACES_ENDPOINT%/}
BACKUP_REGION=auto
BACKUP_BUCKET=dijo-backups
BACKUP_ACCESS_KEY_ID=$BACKUP_ACCESS_KEY_ID
BACKUP_SECRET_ACCESS_KEY=$BACKUP_SECRET_ACCESS_KEY
BACKUP_PING_URL=
EOF
echo "wrote $f"
SCRIPT
sudo ls -l /opt/dijo/.env
sudo grep -E '^DIJO_KEY_(TV|ADMIN)=' /opt/dijo/.env
```

The last command prints the two device keys. Save both in "dijo secrets":
- **DIJO_KEY_TV:** the TV app opens `https://dijo.didi.build/enter/<DIJO_KEY_TV>`. Hand
  this URL to the TV track later (T8), never in a chat.
- **DIJO_KEY_ADMIN:** your own phone and laptop open
  `https://dijo.didi.build/enter/<DIJO_KEY_ADMIN>`.

**Done when:** `ls -l` shows `-rw------- 1 deploy deploy ... /opt/dijo/.env`, and both keys
are in "dijo secrets". (Typo in a pasted value? Fix it with
`sudo -u deploy nano /opt/dijo/.env`.)

### Step 5.3: Check that the R2 key and the GHCR token work
**Why:** catches a wrong paste now, not halfway through the first deploy.

**Do (VM):**

```sh
sudo -u deploy bash -c 'set -a; . /opt/dijo/.env
  printf "R2 list:  "; curl -sS -o /dev/null -w "%{http_code}\n" --aws-sigv4 "aws:amz:auto:s3" \
    --user "$SPACES_KEY:$SPACES_SECRET" "$SPACES_ENDPOINT/$SPACES_BUCKET?list-type=2"
  printf "R2 backup list: "; curl -sS -o /dev/null -w "%{http_code}\n" --aws-sigv4 "aws:amz:auto:s3" \
    --user "$BACKUP_ACCESS_KEY_ID:$BACKUP_SECRET_ACCESS_KEY" "$BACKUP_ENDPOINT/$BACKUP_BUCKET?list-type=2"
  printf "GHCR:     "; printf "%s" "$GHCR_TOKEN" | docker login ghcr.io -u "$GHCR_USER" --password-stdin'
```

**Done when:** `R2 list: 200`, `R2 backup list: 200` and `GHCR: Login Succeeded`. (A `403` from R2 means a wrong
key or secret, or a token not scoped to `dijo-games`. A GHCR "denied" means a wrong token,
a missing `read:packages` scope, or SSO not authorized.)

### Step 5.4: GitHub repository secrets for the deploy job
**Why:** the deploy job runs only once these exist ([ops.md, "GitHub secrets and
variables"](ops.md#github-secrets-and-variables)).

**Do:** <https://github.com/didi-build/dijo-games> > **Settings > Secrets and variables >
Actions > New repository secret**, four times:

| Name | Value |
|---|---|
| `DEPLOY_HOST` | `<VM_IP>` (the bare IP, not the domain) |
| `DEPLOY_USER` | `deploy` |
| `DEPLOY_SSH_KEY` | the private key printed in step 3.4, including the `-----BEGIN…` and `-----END…` lines |
| `DEPLOY_KNOWN_HOSTS` | the line from step 3.5: `<VM_IP> ssh-ed25519 AAAA...` |

Then delete the private key from the VM. GitHub now has the only copy, and you can make a
new one any time:

```sh
sudo shred -u /home/deploy/deploy_key /home/deploy/deploy_key.pub
```

**Done when:** the Actions secrets page lists exactly those four names (values are hidden),
and `sudo ls /home/deploy` on the VM no longer shows `deploy_key`.

---

## Phase 6. First deploy (about 15 min)

### Step 6.1: Run the pipeline
**Why:** this builds (or reuses) the images, smoke-tests them, tags them `main` and deploys
them to the VM over SSH ([ops.md, "Pipeline at a glance"](ops.md#pipeline-at-a-glance)).
Docs-only pushes, like this runbook, don't trigger it, so start it by hand.

**Do:** GitHub > **Actions > images > Run workflow** > Branch `main` > **Run workflow**.
Click the new run to watch it. Order: `build` (3 jobs), then `smoke`, `promote`,
`deploy-config` and **`deploy`**. If the doot image is cached it takes about 15 min;
otherwise longer.

At the same time, in the VM window, you can follow along:

```sh
watch -n 5 'docker ps --format "table {{.Names}}\t{{.Status}}"'
```

(Ctrl+C to stop watching.)

**Done when:**
- the `deploy` job is green, including its last step "Check the public health endpoint";
- <https://dijo.didi.build/api/health> opens in your browser and answers OK;
- on the VM, `cat /opt/dijo/state/good-tag` prints the commit SHA, and
  `tail -n 3 /opt/dijo/state/history.log` ends with `ok <sha>`.

If anything fails, see [Troubleshooting](#troubleshooting).

### Step 6.2: First backup, and the nightly timers
**Why:** Doot's own hourly backup is switched off (`DOOT_BACKUP_DISABLED=1`, P7), because
it would write guessable files into Doot's bucket and never delete them. Our backup job
writes to the private `dijo-backups` bucket instead. Running it once proves the VM can write
to R2 and that the job works inside the real Doot image (the one thing T7 couldn't test
off the VM).

**Do (VM, as `deploy`):** follow [ops.md, "Backups"](ops.md) to install the two systemd
timers once (`dijo-backup@deploy.timer` nightly, `dijo-prune@deploy.timer` weekly), then
run one backup by hand:

```sh
sudo -iu deploy bash -c 'cd /opt/dijo && ./backup-db.sh'
systemctl list-timers 'dijo-*'
```

**Done when:** the backup prints success, **Cloudflare > R2 > dijo-backups > Objects** shows
one `backups/doot-<timestamp>.sqlite.gz`, and `list-timers` shows both timers with a next
run. If the backup fails, paste its output (it contains no secrets) to Claude. Doot's own
bucket is proven later by the drawing game in phase 7 (an `ephemeral/` object appears).

### Step 6.3: Protect the database from a blank start
**Why:** from now on, Doot should refuse to start on an empty database (for example,
because of a lost volume) instead of silently creating a new one.

**Do (VM):**

```sh
sudo -u deploy sed -i 's/^DOOT_REQUIRE_EXISTING_DB=.*/DOOT_REQUIRE_EXISTING_DB=1/' /opt/dijo/.env
cd /opt/dijo && sudo -u deploy ./remote-deploy.sh "$(cat state/good-tag)"
```

**Done when:** the script ends with `deployed <sha>`.

---

## Phase 7. Spike-2 verification (about 45 min)

Note each result as you go (pass/fail plus anything odd). Claude turns your notes into
`docs/spikes/03-live.md` ([template below](#what-goes-into-docsspikes03-livemd)).

### Step 7.1: The VM can't be reached directly
**Why:** proves the firewall: only Cloudflare gets in.

**Do (Cloud Shell):**

```sh
curl -skm 8 -o /dev/null -w '%{http_code}\n' https://<VM_IP>/api/health || echo blocked
curl -sm 8 -o /dev/null -w '%{http_code}\n' https://dijo.didi.build/api/health
```

**Done when:** the first prints `000` and `blocked` (a timeout), and the second prints `200`.

### Step 7.2: Gate smoke test and cache headers against the live site
**Why:** the full curl matrix from spike 02, now through Cloudflare over HTTPS. It also
checks that `/enter` sets a `Secure` cookie and that `/relay` upgrades to a WebSocket.

**Do (Cloud Shell):** clone the repo (it's private, so sign in to GitHub first) and copy
the three gate secrets from the VM into the clone's git-ignored `deploy/.env`, where the
scripts read them. Nothing gets copied by hand.

```sh
gh auth status >/dev/null 2>&1 || gh auth login --hostname github.com --git-protocol https --web
gh repo clone didi-build/dijo-games && cd dijo-games
gcloud compute ssh dijo --zone=us-central1-a --command \
  'sudo grep -E "^(DIJO_KEY_TV|DIJO_KEY_ADMIN|DIJO_GATE_TOKEN)=" /opt/dijo/.env' > deploy/.env
chmod 600 deploy/.env
scripts/smoke-gate.sh https://dijo.didi.build
```

(`gh` not found? Run `sudo apt-get install -y gh` first. The first `gcloud compute ssh` may
ask to create an SSH key for Cloud Shell: press Enter for each prompt.)

Then check the cache headers:

```sh
asset=$(curl -s https://dijo.didi.build/play/ABCD | grep -o '/_nuxt/[^"]*\.js' | head -n1)
for p in "$asset" "$asset" /covers/backronym.jpg /play/ABCD /api/health /games/; do
  printf '%-40s ' "$p"; curl -sI "https://dijo.didi.build$p" | tr -d '\r' | grep -i '^cf-cache-status' || echo '(no cf-cache-status)'
done
```

**Done when:**
- `smoke-gate.sh` ends with `== N passed, 0 failed`;
- the cache check shows `HIT` for the second `/_nuxt/...` line (the first may be `MISS`)
  and `HIT` or `MISS` for the cover;
- it shows `BYPASS`, `DYNAMIC` or no header for `/play/ABCD`, `/api/health` and `/games/`,
  and **never** `HIT` for those.

### Step 7.3: The v0 loop (Playwright) against the live site
**Why:** a real browser does the TV's whole path (enter, launcher, host a game, two phones
play to results, back to the launcher) over `https`/`wss` through Cloudflare.

**Do (Cloud Shell, still in `dijo-games`):**

```sh
corepack enable
pnpm install
pnpm exec playwright install --with-deps chromium
node scripts/smoke-v0.mjs https://dijo.didi.build
```

`DIJO_KEY_TV` comes from `deploy/.env` (step 7.2). The script also accepts `BASE_URL` instead
of the argument, and `SMOKE_OUT=<dir>` for screenshots (default `test-results/smoke-v0`).

**Done when:** it finishes without an error and lists relay sockets that all end in
`wss://dijo.didi.build/relay`. Afterwards, remove the copied secrets:
`shred -u deploy/.env`.

### Step 7.4: Two real phones on cellular, one drawing game
**Why:** the real thing: mobile networks, real browsers, and Sketch & Spot's drawings
travelling through R2.

**Do:**
1. On your laptop (standing in for the TV), open
   `https://dijo.didi.build/enter/<DIJO_KEY_ADMIN>`. You land on the launcher.
2. In the VM window, start: `docker stats`
3. **Both phones: turn Wi-Fi off.** Host a quick text game (for example Over / Under) and
   join from both phones by scanning the QR code. Play to the end.
4. Back in the launcher, host **Sketch & Spot** (Draw shelf). Join from both phones, draw
   properly (big filled shapes help), and play to the **results** screen.
5. While playing, glance at `docker stats`: note the highest **MEM USAGE** and **CPU %** for
   `doot`, `relay` and `caddy`.
6. After the game, open **Cloudflare > R2 > dijo-games > Objects** and look for an
   `ephemeral/` folder.

**Done when:** both games reach results on the laptop and both phones, the drawings show in
the results, and you've noted peak memory and CPU.
- **If `ephemeral/` has objects:** the R2 blob path is proven.
- **If it's empty:** the drawings were small enough to go straight through the relay. Doot
  only offloads values over about 58 KB. Play again with 3 phones, or Doodle Chain with
  denser drawings, until `ephemeral/` appears, or note "not triggered" for Claude to follow
  up on.

### Step 7.5: Record the results
**Why:** the spike's evidence, for O6 and the decisions.

**Do:** send Claude your notes (no secrets). Claude writes `docs/spikes/03-live.md` in a PR.

**Done when:** `docs/spikes/03-live.md` is merged, and O6 is closed in `docs/decisions.md`.

#### What goes into `docs/spikes/03-live.md`
- Date, region/zone, Debian and Docker versions (`docker version --format '{{.Server.Version}}'`).
- 7.1 direct-IP result. 7.2 gate smoke summary line and the cache statuses. 7.3 smoke-v0
  result.
- 7.4: carriers/phones used, games played, any lag or reconnects, whether `ephemeral/`
  appeared, peak `docker stats` memory and CPU per container, plus `free -h` after the game.
- First deploy duration, and anything that needed fixing (with the fix).
- Billing check after 2 days: what **Billing > Reports** shows by SKU.

---

## Troubleshooting

**`deploy` job shows as skipped.** One of `DEPLOY_HOST`, `DEPLOY_USER` or `DEPLOY_SSH_KEY`
is missing or misspelled (they're case-sensitive). Open the `deploy-config` job's log: it
says which. If `deploy-config` failed with "DEPLOY_KNOWN_HOSTS is required", add that
secret. Also note the pipeline runs only on `main`, and pushes that change only docs don't
trigger it. Use **Run workflow**.

**Deploy fails at SSH: "Host key verification failed".** `DEPLOY_KNOWN_HOSTS` doesn't
match the VM. Redo step 3.5 and update the secret. Never turn host key checking off.
"Permission denied (publickey)": `DEPLOY_SSH_KEY` is missing a line, or step 3.4's public
key isn't in `/home/deploy/.ssh/authorized_keys`. Make a new key (repeat 3.4) and update
the secret. Connection timed out: check that `default-allow-ssh` still exists (step 2.3).

**GHCR pull denied** ("denied", "unauthorized" or "manifest unknown" in the deploy log).
Run the GHCR line of step 5.3 on the VM. If login fails, make a new token (step 5.1,
`read:packages` only, SSO authorized) and fix `GHCR_TOKEN` in `/opt/dijo/.env`. If login
works but the pull is denied, the account behind `GHCR_USER` needs read access to the
`didi-build/dijo-games` repository (the packages inherit its access), or the organization
blocks classic tokens (org **Settings > Personal access tokens**). "manifest unknown"
means that SHA was never pushed: deploy `main` or a SHA from a green `images` run.

**Cloudflare error 521** (web server down): the containers aren't running or 443 isn't
open to Cloudflare. On the VM, run `sudo docker ps -a` and check step
2.3. **522** (timed out): firewall or VM stopped. Check the VM is running and the
`dijo-allow-cloudflare` rule exists. **525** (TLS handshake failed): Caddy isn't serving
the origin certificate. Check `DIJO_TLS=origin` in `.env`, that both files exist in
`/opt/dijo/tls`, and `sudo docker logs --tail 100 dijo-caddy-1`. **526** (invalid certificate): SSL
is Strict but the certificate doesn't match. Check step 4.2's hostname
(`dijo.didi.build`) and that you pasted the *origin* certificate, not something else.
**502/504:** Caddy is up but Doot or the relay isn't. Run
`sudo docker logs --tail 100 dijo-doot-1`.

**WebSocket to `/relay` fails** (the game never starts, phones stuck "connecting").
Check step 4.4 (WebSockets on). Run step 7.2's smoke test: its last line tests the
upgrade (`101`). If it returns 403 or a challenge page, a Cloudflare security feature is
interfering. Check step 4.3's rule (Browser Integrity Check off) and that Bot Fight Mode
and "I'm Under Attack" are off. Cloudflare also drops idle WebSockets and restarts its
servers now and then; Doot reconnects, but note any drops in 03-live.

**Gate cookie not set, or `/enter/...` loops back to `/join`.** The cookie is marked
`Secure` only when Caddy itself serves HTTPS, which it does with Full (strict). If SSL
mode for this host is **Flexible**, Cloudflare talks plain HTTP to the VM and Caddy
redirects it to HTTPS, which ends in a redirect loop or a missing `Secure` flag. Fix: step
4.3 (SSL **Strict** for `dijo.didi.build`). Also check you used the exact key from `.env`.
A wrong key goes to `/join` by design.

**Deploy's health check fails, or a phone sees a challenge page.** A Cloudflare security
feature is challenging the request (common for GitHub's datacenter addresses). Bot Fight
Mode can't be exempted on the free plan, so keep it **off** (step 4.4). Make sure the
configuration rule (step 4.3) is deployed and **Security > Events** shows no blocks for
`dijo.didi.build`. If Events shows a managed challenge from another feature, tell Claude
which one.

**Doot logs "could not ensure ephemeral lifecycle rule".** Expected: the R2 key may only
read and write objects. The rule from step 4.6.3 does the job instead.

**The VM is slow or a container restarted with "OOM".** Run `free -h` and
`docker stats --no-stream`. Swap (step 3.2) should absorb short spikes. Note it in
03-live, since D4's memory budget is what this spike checks.

**Rollback, logs, manual deploys:** see [ops.md](ops.md#manual-deploy-and-rollback).

---

## Research notes (as of 2026-12-06)

What these choices rest on, with sources. Free tiers change: check the billing report
after the first days.

### Google Cloud: is the free e2-micro really $0?
- **Free tier (Compute Engine):** 1 non-preemptible `e2-micro` a month in `us-west1`,
  `us-central1` or `us-east1`; 30 GB-months of **standard** persistent disk; 1 GB/month
  outbound from North America to all destinations except China and Australia. Other disk
  types (balanced, SSD) are billed. Sources: Google's
  [free tier overview](https://cloud.google.com/free) ("1 e2-micro instance per month"),
  and recent third-party summaries of the official
  [free features page](https://docs.cloud.google.com/free/docs/free-cloud-features)
  ([fastero](https://fastero.com/blog/google-cloud-free-tier),
  [yangworks](https://yangworks.dev/guides/google-cloud-free-tier-e2-micro),
  [agentdeals](https://agentdeals.dev/gcp-free-tier-2026)). *I couldn't open the
  official free-features page from my session (its host was blocked), so the region, disk
  and egress figures come from those summaries and match D10. The console shows the free
  e2-micro terms when you create the VM.*
- **External IPv4 is billed, and the free tier doesn't cover it.** Google's
  [VPC network pricing](https://cloud.google.com/vpc/network-pricing) page (fetched
  2026-12-06), "External IP address pricing": "Static and ephemeral IP addresses in use on
  standard VM instances: $0.005 / 1 hour", and "Free Tier: Both static and ephemeral IP
  addresses assigned to standard VM instances are offered with a free tier. This free usage
  is limited to one hour per month per account." A static address that's reserved but
  unattached costs $0.01/hour. There's no exception for the free e2-micro, and recent
  guides confirm the resulting **≈ $3.65/month** (730 h × $0.005, minus 1 free hour).
  Static and ephemeral cost the same while in use.
- **External IPv6 is free:** "You are not charged for … external IPv6 addresses that are
  assigned to VM instances" (same page).
- **Cloud NAT** (to give a VM without a public IP internet access) costs **more** than the
  IPv4 address: $0.0014/hour per VM, plus $0.005/hour per NAT IP, plus $0.045 per GiB
  processed ([Cloud NAT pricing](https://cloud.google.com/nat/pricing)). Rejected.
- **Free trial:** $300 credit for 90 days. It never auto-charges. The trial billing
  account closes at day 90 (or when the credit is used up) unless you upgrade. Upgrading
  keeps the unused credit until day 90 and keeps the free tier
  ([Free Trial FAQ](https://cloud.google.com/signup-faqs)).

### Why not Cloudflare Tunnel, IPv6-only, or "no public IP" right now?
A VM without IPv4 still needs to reach the internet: GHCR to pull images, Debian and
Docker for packages, R2, and GitHub's runners need to SSH in. Without an IPv4 address the
only free way out is **IPv6**. But:
- **`ghcr.io` doesn't answer over IPv6** (only its blob host does), per independent tests
  ([miyuru.lk, 2025](https://blog.miyuru.lk/ipv6-docker-registries-2025/),
  [maplibre/martin#1705](https://github.com/maplibre/martin/issues/1705)). *Third-party
  sources; not re-tested from a GCP VM.*
- **GitHub-hosted runners have no IPv6**, so the T5 deploy (SSH from the runner) can't
  reach an IPv6-only VM. *Widely reported; not re-tested here.*
- **Cloudflare Tunnel** (outbound-only, free) removes the need for open web ports, but
  `cloudflared` itself needs outbound internet. So it saves nothing unless the VM is
  IPv6-only, and then the two problems above remain. It would also need compose changes
  (a `cloudflared` service, with Caddy behind it).

A real $0 setup is therefore a small project: dual-stack VM with external IPv6 only,
Cloudflare proxying an `AAAA` record, images moved to Google Artifact Registry in the same
region (0.5 GB storage free, same-region transfer free, reachable without public IPv4 via
Private Google Access; [Artifact Registry pricing](https://cloud.google.com/artifact-registry/pricing)),
and deploy SSH through IAP TCP forwarding ("at no charge",
[IAP pricing](https://cloud.google.com/iap/pricing)) with GitHub's Workload Identity
Federation. That rewrites T5's pipeline, so it's **proposal P6 "Path B"**, for after
Christmas. Everything in this runbook (origin certificate, firewall to Cloudflare, R2)
carries over unchanged.

### O8: TLS between Cloudflare and the VM
- **Origin CA certificate + Full (strict) (recommended, P5).** It's free on all plans and
  recommended when "your origin only receives traffic from proxied records". It's only
  trusted by Cloudflare, so visitors would see errors if the record were ever un-proxied.
  Cloudflare sends no expiry reminders (15-year validity makes that moot)
  ([Origin CA](https://developers.cloudflare.com/ssl/origin-configuration/origin-ca/)).
  Full (strict) needs an unexpired certificate from a public CA *or* Origin CA, with a
  matching hostname; otherwise visitors get 526
  ([Full (strict)](https://developers.cloudflare.com/ssl/origin-configuration/ssl-modes/full-strict/)).
  Set it **per host** with a Configuration Rule (free plan: 10 rules; settings include SSL,
  Browser Integrity Check, Rocket Loader, Email Obfuscation;
  [Configuration Rules](https://developers.cloudflare.com/rules/configuration-rules/),
  [settings](https://developers.cloudflare.com/rules/configuration-rules/settings/)).
  It's already built: `DIJO_TLS=origin` is the default in `deploy/compose.prod.yaml`.
- **Caddy ACME behind the proxy:** works only through the HTTP-01 challenge passing
  through Cloudflare (TLS-ALPN can't pass the proxy). It adds a renewal that can break
  silently, and the firewall must let the challenge in. No benefit here.
- **Tunnel, no public origin:** the strongest isolation, but see above. Revisit with P6.

### Cloudflare free plan details used above
- **WebSockets:** supported on all plans. Cloudflare closes idle sockets and may restart
  servers, which drops sockets, so clients must reconnect
  ([WebSockets](https://developers.cloudflare.com/network/websockets/)). The page doesn't
  say whether the toggle starts on, hence step 4.4.
- **Cache:** Cache Rules, 10 on the free plan
  ([Cache Rules](https://developers.cloudflare.com/cache/how-to/cache-rules/)). Cloudflare
  never caches `private`/`no-store`/`no-cache`/`max-age=0` responses or responses that set
  a cookie, and doesn't cache HTML or JSON by default. "Origin Cache Control" is on by
  default on the free plan
  ([default cache behavior](https://developers.cloudflare.com/cache/concepts/default-cache-behavior/)).
- **Bot Fight Mode:** "You cannot bypass or skip Bot Fight Mode using WAF custom rules or
  Page Rules", and it "may challenge API or mobile app traffic"
  ([Bot Fight Mode](https://developers.cloudflare.com/bots/get-started/bot-fight-mode/)).
- **IP ranges:** <https://www.cloudflare.com/ips/> (15 IPv4 ranges on 2026-12-06).
- **R2:** free tier of 10 GB-month Standard storage, 1M Class A and 10M Class B operations,
  free egress; Infrequent Access not included
  ([R2 pricing](https://developers.cloudflare.com/r2/pricing/)). Endpoint
  `https://<ACCOUNT_ID>.r2.cloudflarestorage.com`, region `auto`. Lifecycle configuration
  is supported. Per-object ACLs aren't implemented; `x-amz-acl: private` is accepted, and
  `public-read` stopped being rejected in 2022
  ([S3 compatibility](https://developers.cloudflare.com/r2/api/s3/api/),
  [rclone forum](https://forum.rclone.org/t/not-implemented-headers/30744),
  [R2 release notes](https://developers.cloudflare.com/r2/platform/release-notes/)).
  An "Object Read & Write" token reads, writes and lists objects in chosen buckets only;
  bucket settings need an Admin token
  ([R2 API tokens](https://developers.cloudflare.com/r2/api/tokens/)).
- **Doot and R2 (read at the pinned commit `120cc83`):** game blobs ("ephemeral",
  `apps/web/server/utils/storage.ts`) are stored and read **by the server** with signed
  PUT/GET, are private, need no CORS and no public bucket, and expire through a lifecycle
  rule on `ephemeral/`. Doot also has an hourly database backup to `backups/db/…`
  (`server/plugins/backup.ts`); we switch it off with `DOOT_BACKUP_DISABLED=1` (P7). Editor image uploads (custom
  games, v1) use browser-direct presigned PUTs with `public-read`, so they would need bucket
  CORS plus a public bucket URL (`SPACES_PUBLIC_URL`). That's out of scope for v0.

### Not confirmed from official pages in this session
- Google's free-features page (region, disk, egress wording) and its budgets how-to: the
  host was blocked from my session. Facts above come from Google's pricing pages plus
  dated third-party summaries; the budget steps follow the console as I know it.
- Docker's Debian install page (blocked): the commands are Docker's standard apt-repo
  procedure. I checked that `download.docker.com` serves `bookworm` and `trixie`.
- Whether R2 asks for a payment method before the first bucket. Whether the Cloudflare
  WebSockets toggle starts on. The exact Origin CA validity options (15 years is the long
  option as I know it).
- ghcr.io and GitHub runners being IPv4-only: third-party reports, which only matter for P6.
