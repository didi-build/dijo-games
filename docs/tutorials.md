# Tutorials: how to change one, or make one

Every game explains itself (D33): a silent preview behind the launcher, and a voiced "How to play"
in its lobby. This page is the procedure for changing a tutorial's words or scenes, and for
giving a new game its tutorial, so each change goes the same way and every tutorial sounds and
looks like the others.

## Where things live

| What | Where | Who reads it |
|---|---|---|
| The words: caption, phone line, narration, and a description of each scene | `docs/previews.md` | People, the tests, the voice script |
| The scenes, as data | `tvapp/core/.../core/tutorial/Tutorials.kt` | The app (drawn by `ui/preview/StagePainter.kt`) |
| The recorded voice, and what each clip says, with word timings | `tvapp/app/src/main/assets/voice/` (`<game>-<beat>.mp3`, `manifest.json`) | The app |
| Recording the voice | `tvapp/scripts/make-voice.py` | You |
| Watching a tutorial before it ships | `tvapp/scripts/tutorial-video.sh` | You |

`docs/previews.md` is the source of truth for the words. `Tutorials.kt` repeats them next to the
scenes, and a test fails if the two disagree in any way. A second test fails if a recorded clip no
longer says what the script says. So a change can't half-land: the words, the scenes and the
voice move together or the build stops.

## The house style

**The cast** is always Ama (iris cat), Kwesi (sky square), Leo (mint ghost) and Maya (mango
round). Leo plays whoever has the twist (the imposter, the hot seat); the winner varies.

**The voice** is ElevenLabs "Jessica" (playful, bright, American), model `eleven_multilingual_v2`,
pinned in `make-voice.py`. Changing either means re-recording every clip (`--force`), so every
game keeps sounding like the same host.

**Each beat** has four things:

| | Style | Limit (tested) |
|---|---|---|
| **Caption** (on screen) | Short and punchy: the rule in a few words. | 18 words (two lines) |
| **Narration** (read aloud) | The same rule in full, friendly sentences, like a host explaining it to the room. Says what's happening in the scene, and how you score or win where that matters. Blank in the doc means "read the caption". | 30 words (about 11 s) |
| **Phone line** | What your phone is doing at this point. Not read aloud. | 12 words (one line) |
| **Scene** | The cast acting the rule out, with each moment landing on the word that describes it. | |

A tutorial is 5 or 6 beats. It follows a game's own order: setup, a turn, the reveal, scoring,
the end ("Most points wins", then "Press OK to play." on the phones). Use the game's real rules
and numbers: check its block in `tvapp/core/.../game/block/` (scoring is in `points()`).

**Narration voice:** "you" for the players, present tense, contractions, no jargon ("round",
not "block"). One idea a sentence. End the last beat on a send-off ("Good luck, detectives!").

## The scene building blocks

Scenes are built from these parts (all in `core/tutorial/Scene.kt`). A part with a character
sits above their head; a later part above the same head takes its place. The rest sit centre stage.

| Over a head | Looks like |
|---|---|
| `Bubble(who, text, wobbly, struck)` | A speech bubble (wobbly: unsure; struck: a wrong guess) |
| `Badge(who, text, tone)` | A round badge: "+3", "?", "!" (tone: GOOD mint, BAD red, PLAIN white, GOLD) |
| `Card(who, text, note, tone)` | A card held up ("Turkey"; BAD: the imposter's red "?") |
| `Peek(who, text)` | A phone only they can see |
| `Typing(who)`, `Tick(who)`, `Crown(who)`, `Trophy(who, label)` | Typing dots, a tick, a crown, a trophy |
| `Bar(who, points)` | A score bar rising (the last beat) |
| `Picks(who, words, chosen)`, `HeldSketch(who, doodle)` | Three word cards fanned out; a small drawing held up |

| Centre stage | Looks like |
|---|---|
| `Title(text)`, `Prompt(text)` | A pill at the top; a big prompt card |
| `Chips(labels, off)`, `Question(text, answers, right)` | Category chips; a question with four answers |
| `Bowl(ballot)`, `Slip(who)` | A bowl (or ballot box), and paper slips flying into it |
| `Arrows(to, from)` | Vote arcs; one neighbour to the next is a low hand-off hop |
| `Scale(left, right)`, `Target(at, seenBy)`, `Pin(who, at)` | Wavelength's scale, target and pins |
| `Answers(texts, authors)`, `Vote(who, on)` | Cards in a row; coloured vote dots landing on one |
| `Sketch(doodle)`, `Chain(links)` | A drawing appearing live; a telestrations chain |
| `Timer(seconds)`, `Counter(label, upTo)`, `Stamp(text, over)` | A countdown ring; a counter; a stamp slammed on |

**Pose** (how the cast stand): `dim`, `spotlight`, `forward`, `bob` (the lively bounce of a
discussion), `wobble`, `stretch`, `faces`. Everyone always bobs and breathes gently anyway.

**Timing:**
- Parts appear in order, `stepMillis` apart.
- `carried = n` means the first n parts were on screen in the beat before, so they stay put
  instead of popping in again.
- `.cued(2 to "votes")` makes part 2 wait for the word "votes" in the narration; the parts after
  it follow on from there.
- `poseCue = "But"` holds the pose back until that word.

Cue the moments the narration names. Leave the rest to follow on. Cues are timed from the
recorded clip's word timings. When there's no clip (the TV's own voice), the timings are
estimated. Silent, they're ignored, and the launcher preview keeps its even rhythm.

New kinds of picture (a new part, a new doodle) are code: add the part to `Scene.kt` and draw it in
`StagePainter.kt`. Keep it to things more than one game can use.

## Changing an existing tutorial

1. **Edit the words** in `docs/previews.md`: caption, phone line, narration, and the scene
   description if the scene changes.
2. **Edit the scene** to match in `Tutorials.kt`: the same words, and the parts and cues.
3. **Check:** `cd tvapp && ./gradlew :core:test`. It fails, naming the line, if the doc and the
   code disagree, a cue word isn't in its narration, a line is over its limit, or a clip is stale
   (it will be, if you changed a narration: that's step 4).
4. **Re-record only what changed:** `python3 tvapp/scripts/make-voice.py --games <game> --plan`
   shows the lines and the cost; run it again without `--plan` to record them. Unchanged lines
   are left alone.
5. **Watch it:** `tvapp/scripts/tutorial-video.sh <game>` records the real TV screens with the
   voice and music into `tvapp/app/build/tutorial-video/<game>.mp4`.
6. **Run the full checks** (`:core:test :app:testDebugUnitTest :app:assembleDebug`, then
   `scripts/check-apk-assets.sh` on the APK), commit, and release (push to `main`).

## A new game's tutorial

The catalog test fails as soon as a new game is in `games/` without a tutorial, so this can't be
forgotten.

1. **Write the script** in `docs/previews.md`: a `## <Game title>` section (the title exactly as
   in the game's `# ` line) with the five-column table. Draft all of it (words and scenes) before
   any code.
2. **Watch it silent first:** write the scenes in `Tutorials.kt` (copy a similar game's shape),
   then `tutorial-video.sh <game>`. With no clips yet, each line is timed as the TV's own voice
   would read it, but silent, so the scenes and pacing can be judged for free.
3. **Record:** `make-voice.py --games <game> --plan`, then without `--plan`.
4. **Watch it voiced** with `tutorial-video.sh <game>`, adjust the cues, and continue from step 6
   above.

## The voice key

The ElevenLabs key is never in the repo. In a Claude Code cloud session, it's a network secret
on the "Default" environment: the proxy adds it to requests to `api.elevenlabs.io`. Anywhere else,
set `ELEVENLABS_API_KEY` before running `make-voice.py`. A whole game costs about 500 to 700
characters (credits); one changed line about 100.
