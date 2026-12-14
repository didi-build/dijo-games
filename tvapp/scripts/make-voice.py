#!/usr/bin/env python3
"""Records the tutorial voice (D33): one clip per beat's narration in docs/previews.md.

Usage:  python3 tvapp/scripts/make-voice.py [--games imposter,trivia] [--plan] [--force] [--out DIR]

  --plan   say what would be recorded and roughly what it costs, without recording anything
  --force  re-record lines even if unchanged (e.g. after changing VOICE or MODEL below)

Clips go to tvapp/app/src/main/assets/voice/<game>-<beat>.mp3 (beats from 1), which the app
plays instead of the TV's own voice. A manifest beside them records what each clip says and when
each word starts (the scenes time their moments to the words), so a run only records lines that
changed; a test fails if the script no longer matches a clip.

The ElevenLabs key is never in this repo. In a Claude Code cloud session the network proxy adds
it to requests to api.elevenlabs.io; elsewhere set ELEVENLABS_API_KEY.
"""
import argparse
import base64
import hashlib
import json
import os
import re
import subprocess
import sys
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
DOC = ROOT / "docs" / "previews.md"
GAMES = ROOT / "games"
OUT = ROOT / "tvapp" / "app" / "src" / "main" / "assets" / "voice"

# Pinned so every clip sounds like the same person, whenever it was recorded.
VOICE = {"name": "Jessica", "id": "cgSgspJ2msm6clMCkdW9"}
MODEL = "eleven_multilingual_v2"
FORMAT = "mp3_44100_128"


def narrations():
    """{game id: [narration, ...]} from docs/previews.md (a blank narration reads the caption)."""
    ids = {}
    for f in GAMES.glob("*.md"):
        first = f.read_text().splitlines()[0]
        ids[first.removeprefix("# ").strip()] = f.stem
    doc = DOC.read_text()
    out = {}
    for section in re.split(r"\n## ", doc)[1:]:
        title, body = section.split("\n", 1)
        if title.strip() not in ids:
            continue
        rows = [r for r in body.splitlines() if re.match(r"^\| \d+ \|", r)]
        cells = [[c.strip() for c in r.strip().strip("|").split("|")] for r in rows]
        out[ids[title.strip()]] = [(c[4] if len(c) > 4 and c[4] else c[1]) for c in cells]
    return out


def fingerprint(text):
    return hashlib.sha256(f"{VOICE['id']}|{MODEL}|{text}".encode()).hexdigest()[:16]


def record(text, path):
    """Writes the clip; returns ([[character index where a word starts, ms], ...], length in ms)."""
    body = json.dumps({"text": text, "model_id": MODEL}).encode()
    req = urllib.request.Request(
        f"https://api.elevenlabs.io/v1/text-to-speech/{VOICE['id']}/with-timestamps?output_format={FORMAT}",
        data=body,
        headers={"Content-Type": "application/json", "xi-api-key": os.environ.get("ELEVENLABS_API_KEY", "proxy-injected")},
    )
    with urllib.request.urlopen(req) as r:
        got = json.load(r)
    path.write_bytes(base64.b64decode(got["audio_base64"]))
    al = got["alignment"]
    chars, starts = al["characters"], al["character_start_times_seconds"]
    if "".join(chars) != text:
        sys.exit(f"alignment doesn't match the text for {path.name}")
    words = [[i, round(starts[i] * 1000)] for i in range(len(text)) if not text[i].isspace() and (i == 0 or text[i - 1].isspace())]
    return words, round(al["character_end_times_seconds"][-1] * 1000)


def clip_ms(path):
    """A clip's length from the file itself (for clips recorded before lengths were kept)."""
    out = subprocess.run(["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", str(path)], capture_output=True, text=True)
    return round(float(out.stdout.strip()) * 1000) if out.returncode == 0 and out.stdout.strip() else None


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--games", help="comma-separated game ids (default: all)")
    p.add_argument("--out", type=Path, default=OUT)
    p.add_argument("--force", action="store_true", help="re-record even unchanged lines")
    p.add_argument("--plan", action="store_true", help="list what would be recorded and the cost; record nothing")
    a = p.parse_args()

    all_captions = narrations()
    wanted = a.games.split(",") if a.games else sorted(all_captions)
    a.out.mkdir(parents=True, exist_ok=True)
    manifest_path = a.out / "manifest.json"
    manifest = json.loads(manifest_path.read_text()) if manifest_path.exists() else {"clips": {}}
    manifest.update(voice=VOICE["name"], voiceId=VOICE["id"], model=MODEL)

    spent = 0
    for game in wanted:
        if game not in all_captions:
            sys.exit(f"no captions for {game} in {DOC}")
        for i, text in enumerate(all_captions[game], start=1):
            name = f"{game}-{i}.mp3"
            old = manifest["clips"].get(name, {})
            if not a.force and old.get("fingerprint") == fingerprint(text) and "words" in old and (a.out / name).exists():
                continue
            spent += len(text)
            if a.plan:
                print(f"would record {name} ({len(text)} chars): {text}")
                continue
            print(f"recording {name}: {text}")
            words, ms = record(text, a.out / name)
            manifest["clips"][name] = {"text": text, "fingerprint": fingerprint(text), "words": words, "durationMs": ms}
        # A beat that no longer exists loses its clip.
        n = len(all_captions[game])
        for stale in [k for k in manifest["clips"] if k.startswith(f"{game}-") and int(k[len(game) + 1:-4]) > n]:
            if a.plan:
                print(f"would delete {stale} (the beat is gone)")
                continue
            (a.out / stale).unlink(missing_ok=True)
            del manifest["clips"][stale]

    if a.plan:
        print(f"plan: about {spent} characters (credits) to record; nothing recorded")
        return
    # Clips recorded before lengths were kept get theirs from the file.
    for name, entry in manifest["clips"].items():
        if "durationMs" not in entry and (a.out / name).exists():
            ms = clip_ms(a.out / name)
            if ms is not None:
                entry["durationMs"] = ms

    manifest["clips"] = dict(sorted(manifest["clips"].items()))
    manifest_path.write_text(json.dumps(manifest, indent=2, ensure_ascii=False) + "\n")
    print(f"done: about {spent} characters recorded")


if __name__ == "__main__":
    main()
