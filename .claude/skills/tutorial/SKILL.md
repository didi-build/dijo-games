---
name: tutorial
description: Change a dijo game's tutorial (its captions, narration, phone lines or scenes), re-record its voice, or write the tutorial for a new game. Use whenever docs/previews.md, core/tutorial/Tutorials.kt or assets/voice are involved.
---

# Changing or making a dijo tutorial

Follow `docs/tutorials.md` (read it first, every time): it's the procedure and the house style.
In short:

1. **Words first**, in `docs/previews.md` (the source of truth): caption (≤18 words, punchy),
   phone line (≤12), narration (≤30, full friendly sentences, says how you score or win), scene
   description. Use the game's real rules: check its block's `points()` in
   `tvapp/core/.../game/block/`.
2. **Scenes** in `tvapp/core/.../core/tutorial/Tutorials.kt`, with the same words; cue the moments
   the narration names (`.cued(i to "word")`, `poseCue`), use `carried` for parts that stay from
   the beat before. Only the parts listed in `docs/tutorials.md`; new ones are code in `Scene.kt`
   and `StagePainter.kt`.
3. `cd tvapp && ./gradlew :core:test`: it names any mismatch, missing cue word, overlong line or
   stale clip.
4. Show it before spending credits: `tvapp/scripts/tutorial-video.sh <game>` (silent but timed
   when there are no clips), and send the owner the MP4.
5. Record only with the owner's go-ahead: `python3 tvapp/scripts/make-voice.py --games <game> --plan`,
   then without `--plan`. Never change the pinned voice or model without asking (it means
   re-recording every game).
6. Watch the voiced video, then the full checks (`:core:test :app:testDebugUnitTest
   :app:assembleDebug`, `tvapp/scripts/check-apk-assets.sh` on the APK), commit, and release per
   `CLAUDE.md`.

The ElevenLabs key is a network secret of the cloud environment (never ask for it in chat, never
commit it). If requests to api.elevenlabs.io fail with 401, the key isn't on this session's
environment: say so and stop.
