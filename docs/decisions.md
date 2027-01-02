# Decision log

Newest decisions win over the PRD (v2, dated 2026-11-09). Each entry: decision, why,
evidence.

## Settled

### D1. Delivery: a TV app, not a USB stick (2026-12)
The TV opens the games from a TV app or shortcut (separate track). This repo is testable
on its own from a laptop browser plus phones.

### D2. Own CLASP relay, no external relay (2026-12-05)
Run `clasp-relay` (from `lumencanvas/clasp/deploy/relay`) on the same VM.
Flags: `--param-ttl 28800 --signal-ttl 28800` (Doot expects an 8 h TTL; the default is
1 h), no `--auth-port`.
**Evidence:** spike 01, a full VoteBox game (TV plus two phones) on a self-built relay,
with zero traffic to the public relay. **Consequence:** no fallback to the public relay
is needed.

### D3. Point Doot at the relay with `NUXT_PUBLIC_RELAY_URL` at runtime (2026-12-05)
`CLASP_RELAY_URL` is only read at build time. Verified on a production build.

### D4. One small VM (2026-12-05; host chosen in D10)
Doot, relay and Caddy on one 1 GB VM. Measured RAM: relay about 10 MB, Doot about 105 MB.

### D5. Domain: `dijo.didi.build`, Doot at the root (2026-12-05)
- Doot owns its root paths (`/play`, `/host`, `/api`, `/_nuxt`, and so on). It hard-codes
  about 70 root-absolute paths and has no base-path setting, so moving it under `/games`
  would mean patching Doot.
- `/relay` goes to the CLASP relay (Caddy strips the prefix and proxies the WebSocket).
  One host, one certificate.
- `/games` is our launcher.
- `/api` is Doot's. Any launcher API lives under `/games/api`.

### D6. Players land straight in the game lobby (2026-12-05, updated 2026-12-06)
The QR code opens `/play/<CODE>` (Doot already does this). **No Doot edit is needed for
the typed path:** "Join at dijo.didi.build and enter the code" sends players to `/`, which
the gate redirects to our public `/join` box when there's no cookie (spike 02).

### D7. Object storage: Cloudflare R2 (2026-12-06, replaces "MinIO on the VM")
_Superseded by D16._
Needed only for relay values over about 58 KB (drawing/photo galleries, big results) and
for editor image uploads. Text-only games don't need it. Doot talks to storage through the
S3 interface (`SPACES_*` env vars, aws4fetch), which R2 supports, so this is
configuration, not code. It keeps the free VM lean and puts blobs and backups off its disk.

### D8. Database: Doot's SQLite file on the VM (2026-12-05)
_Superseded by D16._
Zero setup; Doot supports it natively. Cloudflare D1 is not a drop-in replacement (Doot
speaks SQLite/libSQL). Back it up.
"Signed-in account" means one admin login on *my own* Doot instance (stored in the same
SQLite file), needed only to save custom games. Players never sign in.

### D9. v0 can ship without custom games (2026-12-05)
The built-in games need nothing saved. Custom games are a v1 goal before launch if time
allows.

### D10. Hosting: Google Cloud free tier, with Cloudflare in front (2026-12-06)
_Superseded by D16._
- **Goal:** $0/month. The $6/mo VM was the cost to avoid.
- **Server:** one Google Cloud `e2-micro` in a free-tier US region (1 GB RAM, 30 GB disk,
  1 GB/month outbound). It runs Doot, the relay and Caddy, the exact stack proven in spike
  01. Needs a billing account with a card; stays $0 within the limits.
- **Cloudflare (free plan):** DNS for `didi.build`, proxy in front of `dijo.didi.build`
  (it carries WebSockets), CDN caching of Doot's hashed static assets (`/_nuxt/*`) to keep
  outbound traffic well under 1 GB/month, and R2 (D7). Never cache HTML or anything gated.
- **Rejected:**
  - Cloudflare Workers for Doot/relay: the relay is a long-lived Rust WebSocket server, and
    Doot needs native SQLite and argon2. That would be a rewrite and a deep fork.
  - My k8s cluster: reserved for Foreman-managed projects, and Foreman isn't ready.
  - Oracle Always Free: idle-VM reclaim and capacity problems.
  - Render-style free tiers: they sleep and have no persistent disk.
  - Fly.io: no free tier.
- **To verify at signup:** current e2-micro free-tier terms (eligible regions, outbound
  traffic allowance). Free tiers change.
- **Consequence:** Foreman isn't on the critical path (closes O5).

### D11. Gate: device-key link to a gate cookie, enforced in Caddy (2026-12-06, was P1)
_Superseded by D16._
Evidence: spike 02 (curl matrix plus a full game through the gate).
- **Entry:** the TV app opens `https://dijo.didi.build/enter/<device key>`. Caddy sets
  `dijo_gate=<gate token>` (HttpOnly, Secure, SameSite=Lax, 1 year) and redirects to
  `/games/`.
- **Two secrets, so rotation needs no TV visit:**
  - The **gate token** (cookie) can be rotated server-side at any time. The TV opens its
    `/enter` link on every launch, so it picks up the new cookie by itself.
  - **Device keys** are long-lived, one per device (TV, my phone, my laptop), so one can be
    revoked without touching the others. Changing the TV's key is a TV-app config change
    (TV track).
- **Public allow-list:** `/play/*`, `/api/rooms/*`, `/_nuxt/*`, `/covers/*`, `/audio/*`,
  `/favicon.svg`, health endpoints, `/relay`, `/join`.
- **No cookie:**
  - pages redirect to `/join`;
  - other `/api/*` returns 403;
  - `/api/auth/get-session` gets `null` from Caddy (Doot asks on every page).
- **With the cookie:** Doot's `/` and `/explore` redirect to the launcher. Everything else
  passes through to Doot.
- **Secrets live in VM env vars**, never in this repo.
- **Why Caddy and not a Cloudflare Worker:** one place to test, and it runs the same
  locally and in production. Cloudflare stays a dumb proxy and cache.

### D12. Wrap Doot, don't fork it (2026-12-06, was P2)
- Build Doot **from upstream at a pinned commit** with its own Dockerfile, configured only
  by env vars (`NUXT_PUBLIC_RELAY_URL`, `SPACES_*` → R2, `DATABASE_URL`, `SESSION_PASSWORD`,
  `PUBLIC_BASE_URL`).
- All UX adjustments go in Caddy (redirects) and our launcher. Spike 02 showed that every
  change needed so far (join text, "Home", "Pick another game", hiding Explore/Create)
  works without touching Doot.
- **Escape hatch:** if something truly needs Doot code, keep it as a small `patches/*.patch`
  applied at build time on top of the pinned commit. No long-lived fork branch.
- **Why:** no merge burden, upstream fixes are a one-line pin bump, and our code stays in
  our repo.

### D13. Launcher catalog: Doot's data plus our overlay file (2026-12-06, was P3)
- **From Doot, at the pinned commit:** `id`, name, description, `minPlayers`, `maxPlayers`,
  cover `/covers/<id>.jpg`, host link `/host/<id>`.
- **From us, `catalog/games.yaml`:** category, tags, featured order, hidden, optional blurb
  or player override. Custom games point at a saved Doot game (`/host/g/<savedId>`) and are
  featured first.
- **Sync guard (build/CI):** fail if a visible Doot game has no overlay entry, or an
  overlay entry names an unknown id.
- **Hidden:** `retro-arcade`, `pit-party` and the building-block types. That leaves 28
  games, none hidden by choice.
- **One shelf per game** (no game in two rows).
- **Categories (chosen on the review page, then refined):**

| Category | Games |
|---|---|
| Laughs | quip-clash, mad-libs, backronym, open-mic, circuit-cypher, story-chain |
| Quiz | what-you-didnt-know, type-the-answer, survey, quiz-or-die, categories |
| Guess & bet | ballpark, over-under, wager |
| Bluff & deduce | fib-finder, faker, wavelength |
| Draw | sketch-spot, doodle-chain |
| Read the room | split-room, hivemind, most-likely, would-you-rather, spectrum, tier-list, truth-or-share |
| Host-led | bingo, call-it |

Locked 2026-12-06. Trivia is split into Quiz and Guess & bet (was O9). Spectrum moved from
Bluff & deduce to Read the room: it's a crowd-consensus dial with no hidden information.
Wavelength (secret target plus a clue) stays in Bluff & deduce.

### D14. Player-count filter in the launcher (2026-12-06)
Alongside the categories, the launcher can filter to games that fit the number of people
playing.
- **Data:** every game has `minPlayers` from Doot. Only `quiz-or-die` sets a maximum (10).
  Doot has no hard room cap (built for 100+ phones; the host can set an optional soft cap).
- **Rule:** with N players, show games where `minPlayers <= N <= maxPlayers` (no max means
  no limit).
- **Overlay may override** `minPlayers`, and may add a "best with" range, where Doot's
  technical minimum isn't the fun minimum (for example a bluffing game that technically
  starts at 3).
- **UI (was O10):** a row of chips that works with a TV remote: Any · 2 · 3 · 4 · 5–8 · 9+.

### D15. Launcher stack: Vite + Vue 3 + TypeScript, static build (2026-12-06, was P4)
_Superseded by D17._
- Built to static files that Caddy serves at `/games/` behind the gate.
- **Why:** same stack as Doot, no server needed, and Vitest plus Playwright for logic and
  remote-navigation tests.
- **Rejected:** a framework with a server; vanilla TS.

### D16. The TV is the host; the cloud stack is removed (2026-12-07)
- The Android TV app serves Doot's static build, runs the CLASP relay, and stores play blobs
  itself; phones join over the home Wi-Fi. No VM, domain, Cloudflare, Caddy gate or object
  storage. Spikes 03 and 04; the app installs, updates and shows the launcher on the TV
  (2026-12-07). A full game played on the TV is still to be confirmed.
- **Why:** $0/month with nothing to keep running, no public surface (the Wi-Fi is the gate), and
  one app to update.
- **Supersedes:** D7 (R2), D8 (SQLite on a VM), D10 (Google Cloud hosting), D11 (Caddy gate),
  and the routing parts of D6. Their code (`deploy/`, `scripts/smoke-*`, `docs/ops.md`, the
  image and smoke workflows) is removed; it remains in git history. Doot is still wrapped,
  never forked (D12), and the relay pin (D2) holds.

### D17. Native launcher; the web launcher is removed (2026-12-07)
- The launcher is native Kotlin (Compose for TV, `tvapp/app/.../launcher/`), the app's only
  home-screen tile. Game screens stay Doot's web pages in a WebView.
- **Why:** compared on the TV, the native launcher feels far better with the remote. Google TV
  also shows one tile per app, so there is room for one launcher only.
- **Supersedes:** D15 (Vite + Vue launcher; `launcher/` is removed). D13's catalog and D14's
  player chips carry over unchanged: the native launcher reads the same `catalog.json`
  (`games/catalog.json` in the APK's site) and applies the same rules.

### D18. Self-update from GitHub Releases, released on every push (2026-12-07)
- The app reads `update.json` from this repo's latest release, downloads quietly, verifies its
  SHA-256, and offers Install ("Update ready" on the launcher; "Check for updates" checks now).
  Every app change pushed to `main` is built, checked, signed with the release key and
  published as the latest release, as in dijo-tv. Details: `docs/self-update.md`,
  `docs/releasing.md`.

### D19. Phones run the game; the remote only picks it (2026-12-08)
- On every host page the TV app ticks Doot's own "Let the first to join drive" (MC mode), so
  the first player to join gets Start, Open voting, Lock, Reveal, Next round and Final results
  on their phone; the TV shows the game and "<name> is driving from their phone" (Take back
  stays available). Done by `theme/phones-drive.js`, linked into host pages by the TV server;
  Doot is unchanged (D12).
- **Why:** Doot's host screen is built for a mouse and is hard to drive with a D-pad. Phones
  are what everyone is already holding, as in Jackbox-style games.
- **Next if needed:** a D-pad layer (spatial navigation, big focus ring) for whatever still
  needs the remote on the TV pages.

### D20. Quiet music on the launcher (2026-12-08)
- One looping track plays while the app is on screen, launcher and games alike (games
  added after the TV test, 2026-12-10): "Jump" by ThePixel (CC0, from
  OpenGameArt), cut to an exact 8-bar, 26.5 s loop and bundled as OGG (`res/raw`, ~480 KB;
  OGG loops gaplessly with MediaPlayer, MP3 does not).
- It plays at 15% of full level (about -16 dB) on the launcher and 10% (about -20 dB) during
  games, gliding between them over 1 s, fades in over 1.5 s when the launcher shows,
  and fades out over 0.4 s and pauses when the app leaves the screen. On by default; the
  launcher's music toggle mutes it.
- Fade and play/pause logic: `core/music/LauncherMusic.kt` (unit-tested on virtual time);
  the MediaPlayer wrapper is `app/music/MediaPlayerMusic.kt`.

### D21. A native Kotlin port replaces Doot; Doot's Markdown game format stays (2026-12-10)
- The TV app no longer serves Doot. Games are `.md` files in Doot's Markdown format
  (`docs/markdown-games.md` in Doot), read by a Kotlin port of Doot's parser and played by
  native code: each block kind (`guess`, `poll`, ...) is one Kotlin block with its rules,
  a native TV screen and a phone controller page. Any `.md` that uses only supported
  blocks plays unchanged; unsupported blocks are reported, never guessed at.
- Live state runs in the app (Kotlin) and reaches phones over a WebSocket served by the
  app; the CLASP relay and the Doot build are removed. Phones still need no app: their
  controller pages are small web pages served by the TV.
- Kept: repo, package name, signing key, self-update, release workflow, launcher music.
- **Why:** full control over layout and D-pad behaviour, and no dependency on Doot's
  screens or game list. **Supersedes:** D12 (wrap Doot), D13 (Doot catalog overlay), D19's
  mechanism (the injected script); D19's intent (phones drive) carries into D22.
  Doot is MIT; the format and ported logic are credited.
- Plan and test seams: `docs/native-port.md`. Screen designs: the "dijo game screens"
  design canvas (placeholders for game-specific screens; each game gets its own design
  round).

### D22. The night: join once, opt in to each game (2026-12-10)
- Phones join the TV once per night (QR or address), any time, and make a character once.
- Each game's lobby asks everyone "in or watch?". In = player; watch = watcher.
- Arriving during a game makes you a watcher for it; arriving while a game's lobby is
  open asks you straight away.
- When a game reaches its maximum players, everyone else becomes a watcher automatically.
- The first player to opt in drives that game (Start, Next, End on their phone).
- Watchers can send reactions (6 emoji) that float up the TV with their character. (D39: players too.)
- Rejoining with the same name restores you (identity is the name, as in Doot).

### D23. Player characters: colour × shape × face (2026-12-10)
6 colours, 5 shapes, 11 faces (330 characters), picked on the phone (tap a colour, swipe
vertically for shapes, horizontally for faces). A player's colour is also their phone's
button colour for the night.

### D24. Launcher layout: immersive preview + list dock (2026-12-10)
The focused game fills the screen (its colour, title, description, play prompt); a list dock
on the right holds the player-count filter (left/right changes it, so it has its row to
itself), the games (ones that don't fit are dimmed), and at the bottom the music toggle and
updates (moved there after the TV test: beside the filter it could never get focus). Top-left shows who is here tonight and a
small join QR. App icon, TV banner and the loading screen share one picture (night
background, wordmark, three characters) so start-up is seamless. (D40: now in the sunny style.)

### D25. Blocks first, then a few built-in games, then the game builder (2026-12-10)
- Build the social blocks before writing more games: a small set of strong games beats many
  weak ones. We port Doot's own blocks (`## <kind>` in the `.md`), so files stay in Doot's
  format. Doot "games" are just rounds of these blocks.
- Waves, grouped by the mechanic each one adds (from reading Doot's source):
  1. **Pick a player:** `mostlikely` (options are the players in the game). Done (D27).
  2. **Type, then the room judges** (revised 2026-12-10: in Doot's Markdown one heading
     already covers writing *and* the vote that follows, so Waves 2 and 3 merge):
     - `## hivemind`: type an answer; matching the crowd scores.
     - `## quip`: write, then vote for the best (Quip Clash); with `truth:`, write a
       believable lie and spot the truth (Fib Finder).
     - `## fill`: fill the blanks, then vote for the funniest (Mad Libs); with
       `split: true`, finish a dilemma and the room votes yes/no (Split the Room).
     Designed in two rounds: 2a typing + Hivemind + Quip Clash, 2b Fib Finder, Mad Libs,
     Split the Room. Would You Rather is Doot's `poll`, which already works.
- Later (backlog): `spectrum`, `wavelength`, `faker`/`accuse`, drawing.
- Each wave: research Doot's rules and fields, design the phone and TV screens, then build
  with rule tests, screen tests and a whole game on simulated phones.
- **Every block describes its own fields** (Doot does this already: each field has a
  description and default) so the builder's forms come from the blocks (D26).
- A few built-in games prove the blocks work; then the game builder.

### D26. Game builder: a hand-holding form on the phone (2026-12-10)
- Anyone at the TV (Kojo, his friends) can make and edit games from their phone: forms
  only, no Markdown or code visible. Very guided, step by step. Screens get a design round.
- The builder writes a normal `.md` game; the parser checks it.
- It only works while the TV is on its dedicated Create / Edit screen.
- Custom games are stored in the app's own storage on the TV (survives updates). Built-in
  games stay read-only.
- Later, not now: export to the phone and import back, which needs game ids and a rule for
  which copy wins.

### D27. Most Likely To: rules (Wave 1, 2026-12-10)
Doot's `mostlikely` block, with these choices (design "Wave 1", approved):
- The options are the players in the game (not its watchers); picking yourself is allowed.
- Votes stay secret until the reveal; the reveal shows who picked whom.
- A tie crowns everyone tied (Doot picks one alphabetically).
- No points: votes are tallied apart as "most called out", so a mixed game's scores stay fair.
  A game of only these rounds ends on "the verdicts" (each round's pick) instead of scores.
- Game file: `## mostlikely` (or `## most-likely`), `prompt:`, optional `timer:` (default 20 s).
- Built-in game: `games/most-likely-to.md`.

### D28. Hivemind and Quip Clash: rules (Wave 2a, 2026-12-10)
Design "Wave 2a", approved:
- **Typing:** answers stay hidden until the reveal and can be edited until time runs out.
- **Hivemind** (`## hivemind`): 1 point for each other player who typed the same thing; a
  lone answer scores nothing (Doot scores 0–1000 by share; we keep small numbers). Matching
  ignores capitals, accents, punctuation, spacing and a leading the/a/an.
- **Quip Clash** (`## quip`): one round, two steps: write, then the vote opens by itself.
  The vote is anonymous, never for your own answer; 1 point per vote. No answer, no entry
  (Doot adds a canned answer worth half). Shown as one round ("Round 1 of 6 · vote").
- **Watchers don't vote** in v1. Revisit later: Jackbox lets the audience vote.
- `## quip` with `truth:` (Fib Finder) is reported as not supported until Wave 2b.
- Built-in games: `games/hivemind.md`, `games/quip-clash.md`.

### D29. Fib Finder, Mad Libs and Split the Room: rules (Wave 2b, 2026-12-10)
Design "Wave 2b", approved:
- **Fib Finder** (`## quip` with `truth:`): write a believable fake answer, then pick the real
  one among everyone's fakes (not your own). 2 points for finding the truth, 1 for each player
  your fake fools. Typing the real answer is refused with "That's the real answer! Write a
  fake one" (as Fibbage; Doot silently drops it).
- **Mad Libs** (`## fill`): fill labelled blanks without seeing the story; then vote for the
  funniest story, filled-in words highlighted (Quip Clash's vote: not your own, 1 per vote).
- **Split the Room** (`## fill` with `split: true`): finish the dilemma, seeing it; then yes or
  no on every dilemma but your own. Up to 3 points, the closer to 50/50 (Doot's closeness,
  scaled). Authors don't vote on their own, so an odd number of votes can't split exactly.
- Built-in games: `games/fib-finder.md`, `games/mad-libs.md`, `games/split-the-room.md`.

### D30. Our own round types; Waves 3 and 4 before the builder (2026-12-10)
- The app will never run on Doot, so game files may use our own round types alongside
  Doot's. Doot's round types keep Doot's syntax and rules; ours get distinct names
  (`## headsup`, `## pictionary`). Invariant 1 updated.
- The builder waits until these round types exist (its forms come from each block's fields):
  - **Wave 3, turns and secrets:** Imposter (Doot `faker`), Heads Up (ours: the word is on
    everyone's phone except the hot-seat player's, never on the TV), Wavelength (one
    clue-giver per round sees the target; a dial on the phone).
  - **Wave 4, drawing:** Telestrations (Doot `doodle-chain`: drawings and guesses passed
    along), then Pictionary (ours: live drawing on the TV, guesses racing in).

### D31. The locked catalog: 8 games, perfected rather than added to (2026-12-11)
- **Shipped games:** Most Likely To, Quip Clash, Mad Libs; then Imposter, Heads Up,
  Wavelength (Wave 3); Telestrations, then Pictionary (Wave 4). No more games after these;
  the game builder (D26) comes last.
- **Removed from what ships:** Trivia Night, Hivemind, Fib Finder, Split the Room. Their
  round types stay in the engine, and their files move to `tvapp/fixtures/games/` so the
  screen and phone tests keep playing them. Fixtures are never packaged.
- **Input round (ours):** at the start everyone writes prompts, anonymously. Later rounds use
  the players' prompts first, shuffled with the file's own, and fall back to the file's.
  Most Likely To: 2 each, then 8 vote rounds, then verdicts. Quip Clash: 1 each, then 5
  write-and-vote rounds, then scores. Mad Libs has none.
  As built: `## input` (`prompt:`, `count:` 1–3, `placeholder:`, `maxlength:`, `timer:` 90).
  It isn't counted as a round. Each round after it that can take a prompt takes the next
  player's prompt (written order hidden); rounds left over keep their own; extra prompts go
  unused; the same prompt written twice (capitals, punctuation aside) is played once. In Most
  Likely To, "cry at adverts" becomes "Most likely to cry at adverts".
- **Imposter (ours, `## imposter`: `category:`, `word:`, `hint:`, `turns:`):** 3 cases a game,
  each with its own word and a random imposter. The category is on the TV and every phone;
  others see the word, the imposter sees the hint (first turn only). Turns go round one
  player at a time (the imposter never first), each clue appearing on the TV; the driver moves
  on after the talk. 3 turns, a vote, the reveal. Caught: the imposter gets one forgiving
  guess at the word; right steals the case (+2, catchers 0), wrong gives each catcher +1.
  Escaped: imposter +1, plus 1 per player fooled. (D41: everyone now writes at once, in 2 rounds.)
- **Heads Up (ours, `## headsup`: `category:`, `timer:` 60, `- word` lines):** 2 categories;
  in each, everyone takes one 60-second hot-seat turn in opt-in order. The hot-seat player
  taps "Start my turn" and then "Got it"/"Pass" on their own phone; the word is on everyone
  else's phone, never the TV. 1 point per word got.
- **Wavelength (`## wavelength`: `left:`, `right:`, `timer:` 45, `guesstimer:` 30):** 6 rounds;
  the clue-giver rotates, sees the target, writes a clue; others drag a dial. Bullseye 3,
  close 2, nearby 1; the clue-giver gets the average, rounded.
- **Wave 3 as built (2026-12-11):**
  - Imposter: 3–12 players. Clue timer 30 s each (confirmed; replaced by D41); out of time = skipped, shown
    as "·". Vote 45 s, steal 20 s (confirmed). A clue that says the word is refused, except
    from the imposter (refusing it would tell them the word). A tie at the top counts as
    caught. The talk after each turn is the step's reveal: the driver moves on.
  - Heads Up: words are shared out from one shuffled deck (reshuffled when it runs out; an
    unfinished word goes back). Anyone may skip a hot-seat player who hasn't started (the
    driver's phone shows "Skip"), for someone who left or isn't ready.
  - Wavelength: the dial runs 0–100; bullseye within 5, close within 12, nearby within 20.
    The clue-giver's average is over those who guessed. The target is never on the TV or a
    guesser's phone before the reveal.
  - Engine: plays get a `PlayContext` (players, previous step, random, clock, turn); a phone
    may get its own question (`questionViewFor`, for the word, hint and target); a round can
    run its own timer (`turnDeadline`, `tick`); a step can show itself when answers close
    (`revealsWhenLocked`).
- **Wave 4 as built (2026-12-11):**
  - Pictionary (revised with the owner): starts with an Input round (2 words each). Each
    drawer picks 1 of 3 words (up to 2 written by other players, the rest the round's own,
    never their own, never one already used; 15 s to pick, else the first). Several players can
    get it: 3 for the first right guess, 2 for the second, 1 after that; the drawer gets 1 per
    player who got it. The turn ends when time runs out or everyone has it. A right guesser's
    phone shows the word; the TV names who got it, never the word. Guessers watch the drawing
    on the TV, not on their phones. The driver can skip a drawer who hasn't picked.
  - Telestrations: "Stuck? Tap one" offers 3 of the round's own suggestions (↻ for more);
    words from earlier games tonight are not remembered (owner agreed). Write 45 s, draw 60 s,
    guess 20 s, vote 30 s. Words not written in time come from the suggestions; drawings are
    passed on as they stand; a missing guess becomes "(no guess)". The driver steps through each
    chain; everyone votes for its funniest moment (not their own), 1 point per vote.
  - Drawing: 400 × 300 page, 5 colours, thin or thick, undo, clear. Phones send strokes
    (Pictionary while drawing, Telestrations when the finger lifts); the TV draws them. Phones
    aren't re-sent an unchanged view, so strokes don't redraw every phone.
  - Turn-taking plays replace whole values instead of changing them in place, because the TV
    reads the live play on its own thread.
- **Two players (2026-12-11):** Wavelength, Heads Up and Pictionary are 2–16. With two, you
  take turns: one gives the clue, describes or draws; the other guesses. The other five stay at
  3+ (a 2-player vote is always "the other one", and Imposter needs someone to hide among).
- **Telestrations:** 4 to 10 players. Everyone writes their own starting word ("Give me one"
  helps). Even groups draw their own word first; odd groups pass it on first. Draw 60s, guess
  20s, alternating; each chain passes everyone and ends on a guess. The TV plays each chain;
  a vote for the funniest moment, 1 point per vote.
- **Pictionary (ours):** one round, everyone draws once for 60s, live on the TV. Others type
  guesses; wrong ones pop up on the TV. First right guess ends the turn: guesser 2, drawer 1.
  3 to 16 players.

### D32. Trivia returns, with categories and a question bank (2026-12-11)
- Changes D31's catalog: Trivia comes back (Kojo enjoyed it; replays repeated questions). 9 games.
- **Question bank:** `games/trivia.md`, 8 categories × 40 multiple-choice questions (General
  knowledge, Geography, Science & nature, History, Film & TV, Music, Sport, Food & drink),
  written to stick to stable facts. Edit the bank in `tvapp/scripts/make-trivia.py` and rerun it;
  it shuffles answer positions with a fixed seed.
- **The driver picks categories in the lobby** (all on to start, at least one stays on), on
  their phone only: the TV and the other phones don't show them (owner, 2026-12-11).
- **Each game plays 10 questions** picked at random from the chosen categories, taking turns
  between them. Our header field `rounds: N` means "play N rounds picked from the file"; a
  round's category is its `subject:`.
- **No repeats across nights:** the TV keeps when each question was last asked (a file in the
  app's storage); unasked questions come first, then the ones asked longest ago.
- 1–16 players; questions play as before (4 options, 20 s, 1 point for a right answer).
- **Mad Libs leaves the catalog** (owner, 2026-12-11): 8 games. Its file moves to
  `tvapp/fixtures/games/`; the `fill` round type stays in the engine and its tests.

### D33. Launcher previews and lobby tutorials (2026-12-11)
- **Launcher:** a game left selected for 4 seconds plays its preview silently as the launcher's
  background, looping while it stays selected. The game list, title and description stay in front,
  with a slim "How to play" caption line above the title. Any button stops it. No voice here.
- **Lobby:** a "How to play" button (focused by default on the TV) plays the same scenes full screen
  with large captions and a voice reading them. Back skips; at the end it returns to the lobby.
- **Drawn, not recorded:** scripted scenes acted out by dijo's own characters (a fixed cast of four),
  played by a small scene player in the app. No video files. About 4 s a beat, 5 or 6 beats, so
  20 to 25 s a game (owner asked for 15 to 30).
- **Phones:** described in a caption line only (no drawn phone) for v1.
- **Voice:** recorded once with a cloud text-to-speech voice and shipped as audio (a few cents in
  total); generating it needs an API key the owner adds as a secret. The launcher music dips while
  it speaks; the music toggle mutes both.
- The scripts are in `docs/previews.md` (prototype: the "Launcher previews and lobby tutorial" artifact).
- **As built (2026-12-11):**
  - The scripts are data in the core (`core/tutorial/Tutorials.kt`): beats of caption, phone line and a
    scene made of a small set of parts (cards, bubbles, badges, a scale, a bowl, sketches…). A test
    keeps every caption and phone line identical to `docs/previews.md`, and checks every catalog game
    has one (test-only games don't) and runs 15 to 30 s.
  - The app draws a scene on a 1600 x 900 stage in one Canvas, as a pure function of the beat and the
    time, so a beat always looks the same (`ui/preview/`). A beat lasts 4 s, longer for a long caption.
  - **Launcher:** while the preview plays, the description and the "OK to play" row step aside so the
    scene has room above the title (the caption line explains the game meanwhile); they come back with
    any button.
  - **Narration (2026-12-14):** the voice doesn't read the caption. Each beat has its own narration,
    in fuller sentences (owner's request): the caption stays short on screen. With a voice, scene
    moments can wait for a word of the narration (a cue), timed from the recorded clip's word
    timings, or estimated for the TV's own voice; silent, they keep their even stagger. Imposter's
    narration is first; with it a tutorial runs about 45 s, longer than the 15 to 30 s first asked,
    accepted because it only plays when asked for and Back skips it.
  - **Recorded voice:** ElevenLabs, voice "Jessica" (owner's pick), recorded with
    `tvapp/scripts/make-voice.py`; the key is a network secret of the cloud environment, never in
    the repo. A test fails if a clip no longer says what the script says.
  - **Launcher tour (2026-12-14, owner's request):** a preview plays once, then the selection moves
    on to the next game that fits the player filter and plays its preview after a short pause,
    wrapping round, so a room left on the launcher sees every game. Any button ends the tour.
  - **Lobby:** the tutorial lies over the lobby instead of replacing it, so Back returns to the lobby
    exactly as it was (it looked like the game reloading when the lobby was rebuilt).
  - **Tooling (2026-12-14):** changing or adding a tutorial follows `docs/tutorials.md`: words in
    `docs/previews.md` first, scenes in `Tutorials.kt`, `make-voice.py --plan` then record (only
    changed lines), `tutorial-video.sh <game>` to watch the real screens with voice and music
    before shipping (silent but timed before recording). Tests hold every line to the house
    style's lengths (caption 18 words, phone 12, narration 30).
  - **Voice:** until recorded clips are added (`assets/voice/<game>-<beat>.mp3`, beats from 1), the TV's
    own text-to-speech reads the captions. Each beat waits for its line to finish. The music dips to
    about -30 dB while a tutorial is open; with the music toggled off the tutorial is silent.

### D34. "Sunshine arcade" redesign of the launcher and game page (2026-12-22)
- **Why:** the night look felt dark; the owner wanted bright, playful and high energy, and the games'
  vibe readable at a glance.
- **Theme:** cream ground, sunshine yellow, ink outlines, pink pop shadows, violet and lime accents,
  confetti (Candy arcade's energy in Sunshine's colours). Each game has its own colour.
- **Game names (display only):** Imposter → **Fake Out**, Pictionary → **Doodle Dash**,
  Telestrations → **Mixed Signals**, so every name is one word or reads well stacked. Ids, files,
  voice clips and the role word "imposter" are unchanged.
- **Sticker logos:** one per game, with a die-cut white edge; stacked on the launcher, one line in
  the hero and game page. Vibe words are one word each (Most Likely To's "About us" → "Callouts").
- **Launcher:** a scattered sticker wall on static blobs; left/right walk every game in order,
  down follows a column then continues in the other, up follows a column and from the top row
  reaches the top bar (music, updates; Down returns to the wall); the selected sticker grows and springs
  (Jelly: pop, one swing, an endless slow sway), the rest shrink and fade. The hero shows the
  game's one-line logo, hook, vibe chips, player count and a "moment of play" vignette in a blob;
  no OK button. A mute button sits by the wordmark; the join pill carries a QR. UI sounds: a
  bubblegum "bloop" per move, chimes for OK, Back and the pop-up. This replaces D33's launcher
  background preview and the player filter; the tour stays (left alone 12 s, the selection moves on
  every 8 s).
- **Game page:** big left-aligned logo, #hashtag vibes, hook, players, then Back and How to play on
  the stage's base line. The stage shows only players who are in; watchers peek in from its sides;
  undecided players aren't drawn ("Don't see yourself? Check your phone" is implied by the QR card).
  A vertical "Not in yet? Scan to join" card peeks from behind the stage; a slanted "N READY TO
  PLAY" banner sits over a full-width ticker "*Name* starts it from their phone". How to play opens
  as a pop-up over the live lobby.
- **As built (2026-12-22):** logos, previews and each game's stage scene are images rendered from
  `docs/design` (`scripts/render-stickers.mjs`); the UI sounds are rendered from the prototype's synth
  (`scripts/render-sounds.mjs`); the wall's moves and the sticker spring are pure and tested in core.
  The game page puts each character on a soft light so none disappears into a stage of its colour.
  How to play grows out of its button into a card over the live lobby and shrinks back on Back.
- **Living previews (2026-12-22, owner's request):** the launcher's "moment of play" moves instead of
  being a flat picture: characters bob, cards wobble, bubbles pop, and each game has its own touch
  (Fake Out's spotlights sway and the magnifier searches; Heads Up's timer ticks; votes march along
  Most Likely To's lines; Doodle Dash's pencil scribbles the drawing in; Quip Clash's hearts beat;
  the message travels Mixed Signals' path; Trivia's right answer glows; Wavelength's needles swing).
  It's designed in `docs/design/prototype.html` and rendered by `scripts/render-preview-loops.mjs`
  as a 4.8 s seamless loop (animated WebP, about 1.2 MB a game), with the still picture as the
  fallback when animations are off. The tutorial does not play on the launcher (tried, and
  dropped: the owner wants it only behind How to play).
- **Not yet restyled:** game screens (the next design round), tutorials' look and phone pages.
  Recorded narration never says an old game name (only the role "imposter"), so no re-recording. Design files: `docs/design/`; plan: `docs/redesign-plan.md`.

### D35. Game screens: "Breakout" in the sunny look (2026-12-23)
- **Why:** the game screens were the last ones still in the night look (D34). The owner compared a
  shared card frame, a sticker scene and a spotlight, then three mixes of the last two, and chose
  the **Breakout** mix.
- **Playing screens (locked):** each game's colour fills the screen with its soft stripes (no
  sunburst: tried, too busy). The prompt rides a **black slanted banner** at the top. Whatever
  players must read (the drawing, the Wavelength dial, answers, clues, the chain) stays **whole on
  screen**; one giant character or prop **breaks in from the edge** for drama (Fake Out's magnifier,
  the Heads Up player with the "?" card, a crown, the drawer with the pencil, a pulsing VS, the last
  guesser, a lightbulb, the clue giver). Only words players type appear as speech bubbles (Heads Up
  is spoken, so none there). Every screen keeps the logo sticker top left, the timer sticker top
  right and the strip of players along the bottom (tick when in, dots while thinking, a role tag).
  No hashtag or round chip. Design: `docs/design/game-screens/playing.html`.
- **Characters are always alive (locked):** every character sways and breathes on every screen, and
  its face moves to suit its expression (blink, grin, wink, "oh", a glint sweeping the sunglasses,
  z's and a yawn, a wobbly head, a waggling tongue, a pucker with a heart). Off when the TV's
  animations are off. Design: `docs/design/game-screens/living-characters.html`.
- **Expressions:** Tired is removed (too close to Sleepy, which takes its mouth and yawn). Pleading
  is redrawn as 🥺 (big glossy eyes, brows tilted up, a slow side-to-side lean; brows lift and the
  frown quivers with it). Weary is replaced by 🤨 "Suspicious" (one brow arched, eyes glancing
  sideways, a skewed mouth). Pleading's eye shines barely change size and tremble slightly. All
  ten expressions are locked: Happy, Wink, Wow, Cool, Sleepy, Woozy, Silly, Kiss, Suspicious,
  Pleading. Players who chose Tired become Sleepy, Weary becomes Suspicious, and the phones'
  picker keeps in step.
- **As built (C1a to C1e):** characters now have the designs' ink outline everywhere on the TV, so none
  vanishes into a stage of its own colour. The game screens are moved over game by game; a round is
  drawn in one look from start to reveal (Trivia, Most Likely To and Quip Clash first, then the
  turn and drawing games). The old "Round 1 of 6 · game · step" label is gone: the banner says
  what's happening. Trivia's badge keeps D32's wording ("★ 10 of 10 right"). Most Likely To's
  per-round verdict list is replaced by the Drop in, ranked by votes; each round's verdict was
  already shown at its reveal. Doot's other round types (poll, Hivemind, Fib Finder, Mad Libs,
  Split the Room) use the same pieces, so a game written in Markdown looks like the rest; the night
  look is gone from every game screen and from the leave and update cards. The tutorials (C2) play
  on the game's own stage too: its colour, stripes and logo sticker, the props as ink-edged stickers,
  the cast outlined and alive, the caption in a cream panel, "Back to skip" on its own line at the
  card's bottom left. Their words, scenes and voice are unchanged. Behind the cast the tutorial's stage moves gently:
  its stripes slide slowly and a few faint motifs of the game drift up its sides (question marks,
  arrows, crowns, squiggles, speech bubbles, paper slips, stars, dial arcs). The game page's stage moves as
  the design's scenes do (Fake Out's magnifier, Heads Up's arrows, the Most Likely To crown hopping
  over the players, Doodle Dash's scribble and timer, the Mixed Signals slip, Wavelength's needle),
  plus a slow pulse round Quip Clash's VS and chase lights on Trivia's marquee; still when the TV's
  animations are off.
  The phone pages (C3) wear the same look: cream outside a game, the game's own colour and stripes
  inside one (its colour kept in step with the TV's by a test), white cards with an ink edge and a
  drop, pill buttons in the player's colour, the driver's controls on a sun-yellow card, points on a
  lime sticker shadow, and characters with their ink outline.
- **Reactions (locked):** watchers' emoji float up from the bottom right like video-call reactions:
  the emoji big first, a small tag with the sender's face and name underneath, a gentle rise and
  fade, no pop.
- **Reveals (locked 2026-12-23):** the banner says what happened; the right answer gets a lime
  highlight and a tick while wrong ones fade; who voted for what shows as little faces; points land
  as "+N" chips in the players' strip; the round's star breaks in from the edge (a CAUGHT! or
  WINNER stamp where it fits); no timer, the hint says who moves on. Design:
  `docs/design/game-screens/reveals.html`.
- **Final results (locked 2026-12-23): "Drop in".** The fun is in the arrival, the end layout is
  simple. "And the winner is…" waits at the top while everyone drops from the sky, last place
  first, falling and bouncing with spring physics (squash and stretch); the winner drops last,
  lands hardest and shakes the screen, and their name springs out of the screen in a big banner
  ("…Kwesi!"). Size shows place: the winner big in the middle with a crown, 2nd and 3rd beside,
  the rest small in a row; each wears a rosette (gold, silver, bronze, then plain) that pops on as
  they land. Names sit on white tags with points in their own yellow "★ 11 pts" badge. Buttons
  stay: Play again (focused) and Back to games. Tried and dropped: a standings list, podium with end
  credits, race and climb scenes. Design: `docs/design/game-screens/results.html`.
- **Defaults not yet shown to the owner:** a tie drops the winners together and the banner names
  both ("…Leo & Ama!"); Most Likely To uses votes in place of points ("★ 5 votes", "Most called
  out is… Kojo!").

### D36. Trivia becomes Trivia Escape (2026-12-24)
- **Why:** Trivia felt a bit flat. The owner wanted the drama of a trivia race with a way out, but
  not a murder theme and nothing borrowed from another game's look, host or minigames. Changes
  D32's game (its categories and question bank stay; it's still `games/trivia.md`).
- **The game (locked):** the group is trapped in a haunted house and answers its way out. Five
  rooms (The Hall, Kitchen, Library, Attic, Cellar; `rooms:` in the game file), two questions each,
  the rooms taking the chosen categories in turn. The **corridor** to the exit replaces the players'
  strip on the TV, so everyone's place shows all game: three steps a room, a step forward for every
  right answer (ghosts too).
- **Locks (locked):** a living player who gets a question wrong (or doesn't answer) is locked in and
  faces a Lock straight away, on a red stage. The Locks take turns: **Pick a door** (three doors;
  the other players secretly vote which one is trapped, ties and no votes settled at random),
  **Crack the code** (a number question; close enough opens it), **Unscramble** (a jumbled word from
  the room's category; a wrong order is refused and you try again until the time runs out). 12, 15
  and 20 seconds. When everyone was right there is no Lock.
- **Ghosts (locked):** failing a Lock makes you a ghost, drawn see-through in a dashed sheet. You
  drop to one step behind the last living player (or one step back if you were last already), keep
  answering and moving, and come back to life when you catch up with the last living player.
  Nobody is swapped out. The drop is to behind the last living player, not one step, so a leading
  player who fails isn't "caught up" the moment they become a ghost. If everyone is a ghost, all come
  back. Ghosts face no Locks and can't leave by the exit.
- **The Run (locked):** after the rooms, questions with several right answers (tap every right one,
  then send). Each right tap is a step forward, each wrong one a step back. The first living player
  to reach the exit wins and ends the game; otherwise it ends after eight. Options are shuffled each
  game. Results place who escaped, then the living by steps from the door, then the ghosts.
- **Built as:** our own round types `## code`, `## scramble`, `## run` (escape games only; 48, 48
  and 32 of them, six, six and four per category), a plan that interleaves each room question with
  its Lock, and a corridor worked out from the reveals (nothing extra stored). Logo "Trivia
  Escape" with the bulb and an exit door; a six-beat tutorial with a new recording. Design:
  `docs/design/game-screens/escape.html`. The launcher preview and the game page's stage are a
  haunted corridor (cobwebs, crooked portraits, the open exit door); in the preview the gang heads
  for the door, one padlocked, Leo a ghost at the back; on the stage two bats flap about.

### D37. A join code on every game screen, to watch (2026-12-24)
- **Why:** once a game had started the TV showed no join code, so someone arriving mid-game had no
  way in. The night already lets a late arrival in as a watcher (D22); only the code was missing.
- **What (locked):** a small join code with "Scan to watch" sits at the right end of the players'
  strip on every game screen (Trivia Escape's corridor too), and "Scan to join the next game" on
  the final results. The strip's phone hint wraps to make room, so the code always fits. Someone
  scanning in mid-game watches on their phone and is asked to play the next game.

### D38. Game sounds (2026-12-24)
- **Why:** the trailer's whooshes, pops, dings and buzzes made the games feel alive; the owner wanted
  them in the real games too.
- **What (locked):** the TV plays a sound as a game moves: a big whoosh as it starts, a whoosh as each
  round or step slides in, a pop when someone's answer is in, a ding at the reveal, a buzz when it's
  bad news for someone (a Fake Out imposter caught, a Trivia Escape player locked in or turned into a
  ghost), a high pop when a reaction floats up, and a sparkle as the final results drop in.
  The music button mutes them with the rest. Worked out from each change of the TV's state
  (`core/game/tv/GameCues.kt`), so one change never sounds twice. The sounds are synthesized by
  `tvapp/scripts/render-game-sounds.py`, the same ones as the trailer's.

### D39. Players react too (2026-12-24)
- **Why:** reactions were for watchers only; the owner wanted everyone to be able to send one.
- **What (locked):** players and watchers both send the six emoji to the TV, with the same spam
  limit; someone still deciding whether they're in can't. A player's phone has a small 🎉 tab on its
  right edge that slides out the emoji (✕ closes it), so it never takes space from the answers;
  watchers keep the emoji on their screen, and everyone gets the tab on the results. Changes the
  watchers-only rule of D22 and D35.

### D40. Start-up in the sunny style (2026-12-25)
- **Why:** the app icon, TV banner, Android splash and intro were still in the night look of D24,
  so the app opened dark and then turned sunny.
- **What (locked):** the app icon is one big iris character (outlined) on a sunshine-yellow tile with
  confetti and an ink edge. The TV banner is cream with sun blobs and confetti, the dijo wordmark with
  its pink pop shadow, "GAMES" in violet and the three outlined characters. The window and the
  Android 12+ splash use the launcher's cream, with the icon. The intro pops the wordmark and the
  three characters in on cream; the wordmark glides to its place in the launcher's top bar and the
  characters shrink into the "here tonight" pill. Icon and banner are generated by
  `tvapp/scripts/gen-icons.py` and `render-banner.mjs`.

### D41. Fake Out: everyone writes at once, two rounds, a close-word hint (2027-01-02)
- **Why:** at a real game night, clues going round one at a time took too long, and people still
  ran out of time and had nothing to show.
- **What (locked):**
  - Each case has **2 clue rounds** (was 3 turns). In each, **everyone writes a clue at the same
    time** against one **90-second** timer; the round ends early once everyone has sent one. A sent
    clue can be edited until the round closes.
  - While writing, the TV shows each player with "…" or a tick, never a clue; all clues appear
    together when the round closes, then the room talks it over (the driver moves on), as before.
  - **Out of time:** what a player has typed (phones send it as a draft a moment after typing stops)
    counts as their clue; only an empty box is no clue ("·"). A draft that says the word is dropped,
    except the imposter's.
  - **The imposter's hint** is a close-but-wrong word from the same family (Turkey → Chicken,
    Beach → Lake), shown in round 1 only; in round 2 they have everyone's round-1 clues.
  - **Content:** 32 words in 7 categories (`games/imposter.md`), 3 cases a game picked with
    `rounds: 3` (question memory keeps a night from repeating words). The tutorial's word (Turkey)
    is never a game word; a test holds this.
  - Tutorial beats 1–3 updated (close hint; everyone writes at once; two rounds); two voice lines
    re-recorded. Vote, steal and scoring are unchanged.

### D42. A phone that sleeps isn't dropped (2027-01-02)
- **Why:** at a game night, phones whose screens turned off were dropped: a round could close
  without them and the driving moved on, and one drawing was drawn twice over after a phone reloaded.
- **What (locked):** when a phone's connection closes, its player still counts as here for
  **90 seconds** (the TV's grace period): rounds wait for them and they keep driving. Back within
  it, nothing changed; gone longer, the game carries on without them as before, and they get their
  seat back when they return. A woken phone reconnects at once. A phone that reloads mid-drawing
  gets its drawing so far back from the TV, so it carries on instead of drawing over it. (Keeping the
  screen awake needs HTTPS, which a home-network page doesn't have, so it isn't used.)

### D43. Timers warn before they end (2027-01-02)
- **What (locked):** every game's timer beeps on the TV at 5, 4, 3 and 2 seconds left, with a
  higher beep at 1 (muted with the music button, like the other sounds). An Android phone
  vibrates when it becomes your turn (your drawing, hot seat, Wavelength clue or Lock), and buzzes
  twice at 5 seconds left if you haven't answered. iPhones' browsers can't vibrate.

## Proposed (awaiting approval)

_None right now._

## Open

| # | Question | Notes |
|---|---|---|
| O1 | ~~Gate design~~ | **Closed by D11.** |
| O2 | ~~Fork Doot, or wrap it untouched?~~ | **Closed by D12 (wrap).** |
| O3 | ~~Where do launcher categories and tags come from?~~ | **Closed by D13.** |
| O4 | How many custom games make v1 feel finished? | |
| O5 | ~~Is Foreman on the critical path?~~ | **Closed by D10:** no. The games don't run on the Foreman cluster. |
| O6 | ~~Remote deploy (PRD spike 2)~~ | **Closed by D16:** no remote deploy. |
| O7 | ~~PRD v3~~ | **Done 2026-12-06:** the PRD doc has a "v3 update" table at the top covering D1 to D14. The older text below it stays as history. |
| O8 | ~~TLS between Cloudflare and the VM~~ | **Closed by D16.** |
| O9 | ~~Split Trivia~~ | **Closed by D13:** Quiz plus Guess & bet. |
| O10 | ~~Player filter UI~~ | **Closed by D14:** chip row. |
