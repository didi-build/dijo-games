# Spike 05: native launcher (Compose for TV) vs web launcher

**Question.** Does a launcher drawn natively in Kotlin feel noticeably better on Kojo's TV
than our web launcher in the WebView? It only matters for the part you drive with the remote:
Doot's game screens stay web either way (phones always use the browser).

**What was built** (branch `spike-tv-host`, same APK as spike 04):

- A second home-screen tile, **dijo native** (dark banner with an Iris-purple shape), next to
  **dijo games** (the web launcher). Both use the same server, relay, catalog and covers.
- `tvapp/app/.../launcher/`: Compose for TV (`androidx.tv:tv-material` 1.0.0, Compose BOM
  2024.12.01). Home: player chips (Any · 2 · 3 · 4 · 5–8 · 9+), a hero for the focused game,
  one row per shelf, focus scale + Iris border + glow. Detail: Host game / Back.
  Host game opens Doot's host page in `GameActivity` (the WebView screen); Back returns.
- Filter rules are a 1:1 port of the web launcher's (`core/.../launcher/Launcher.kt`, tested
  in `LauncherTest`).
- `LauncherScreensTest` drives it with D-pad keys on a 1080p TV-sized screen under
  Robolectric and saves PNGs to `app/build/screens/` (needs `-PsiteDir`). Robolectric cannot
  draw blend modes, so the hero's edge fade is applied to the bitmap's pixels instead
  (works the same everywhere).

The Doot theme (`theme/dijo.css`, Iris glass + Nunito/Inter) is now in the app too: the
server links `/dijo/theme.css` into every Doot page (not the launcher), fonts served from
the TV. `-PnoTheme` builds without it.

## Test on the TV (after spike 04's checklist items 1–6)

If an older dijo build is installed, uninstall it first (same package; v1 over an old v2
would be a downgrade).

| # | Do | Note down |
|---|----|-----------|
| N1 | Open **dijo games**, scroll the shelves with the remote for ~30 s | smoothness (1–5), any stutter or lag after a key press |
| N2 | Open **dijo native**, same | smoothness (1–5); which one *feels* better and why |
| N3 | In native: change the player chip, open a game, Back | focus lands where you expect? |
| N4 | Native → Host game → play a round with a phone → Back | returns to the native launcher; relay still fine? |
| N5 | Any Doot game screen (both launchers) | theme visible (dark glass, purple main button, rounded Nunito headings)? |
| N6 | During a round, watch the countdown and the answer buttons | glass blur smooth or janky? If janky, note which screen |
| N7 | Native: hold Right on a long shelf | does focus keep up, or does it lag behind the key? |

**Decision this informs:** keep the web launcher (one codebase with the launcher in the repo,
easy to change) or move the launcher to native Kotlin (smoother, but two UIs to maintain).
