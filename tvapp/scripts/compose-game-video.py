#!/usr/bin/env python3
"""Puts a filmed game night together (see game-video.sh). The TV fills the top, each of its
frames shown from the wall-clock time it was drawn until the next; the three phones sit in a row
underneath, each started at the moment its phone opened. Under it, the TV's sound as the TV plays
it: the looping music at LauncherMusic's levels (the launcher's, lower in a game, dipped under the
tutorial's voice), the voice clips, and the UI sounds. Writes game.mp4 in the same folder."""
import json
import re
import subprocess
import sys
from pathlib import Path

d = Path(sys.argv[1])
tvapp = Path(__file__).resolve().parents[1]
raw, voice = tvapp / "app/src/main/res/raw", tvapp / "app/src/main/assets/voice"

times = [tuple(map(int, line.split())) for line in (d / "tv-times.txt").read_text().split("\n") if line.strip()]
t0, end = times[0][1], times[-1][1]
length = (end - t0) / 1000
lines = ["ffconcat version 1.0"]
for (f, t), nxt in zip(times, times[1:] + [(None, end + 100)]):
    lines += [f"file 'tv-{f:05d}.jpg'", f"duration {(nxt[1] - t) / 1000:.3f}"]
lines.append(f"file 'tv-{times[-1][0]:05d}.jpg'")
# The TV's frames become one video first (kept), so the mix can be redone without refilming.
tv_video = d / "tv.mp4"
if any(d.glob("tv-*.jpg")):
    (d / "tv.ffconcat").write_text("\n".join(lines) + "\n")
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "concat", "-safe", "0", "-i", str(d / "tv.ffconcat"),
                    "-vf", "fps=30", "-c:v", "libx264", "-pix_fmt", "yuv420p", "-crf", "16", str(tv_video)], check=True)
    for f in d.glob("tv-*.jpg"):
        f.unlink()

# ---- the TV's sound ----
sounds = [(int(a) - t0, rest.split()) for a, rest in (l.split(" ", 1) for l in (d / "sounds.txt").read_text().split("\n") if l.strip())]
music_kt = (tvapp / "core/src/main/kotlin/build/didi/dijo/tv/core/music/LauncherMusic.kt").read_text()
level = lambda name: float(re.search(rf"const val {name} = ([0-9.]+)f", music_kt).group(1))
ms = lambda name: int(re.search(rf"const val {name} = ([0-9_]+)L", music_kt).group(1).replace("_", ""))
LAUNCHER, GAME, VOICE = level("VOLUME"), level("GAME_VOLUME"), level("VOICE_VOLUME")
# The music's level over time, as LauncherMusic glides it: (start s, ramp s, target).
in_game, under_voice, steps = False, False, [(0.0, 1.5, LAUNCHER)]
for t, (kind, *arg) in sounds:
    if kind == "game": in_game, ramp = arg[0] == "true", ms("LEVEL_CHANGE_MS")
    elif kind == "voice": under_voice, ramp = arg[0] == "true", ms("VOICE_DIP_MS")
    else: continue
    steps.append((max(0, t) / 1000, ramp / 1000, VOICE if under_voice else GAME if in_game else LAUNCHER))
env, prev = "0", 0.0
for start, ramp, target in steps:
    env = f"if(lt(t,{start:.3f}),{env},if(lt(t,{start + ramp:.3f}),{prev}+({target}-{prev})*(t-{start:.3f})/{ramp:.3f},{target}))"
    prev = target
# A video is heard on headphones or a laptop, not across a living room: everything a few times
# louder than the TV plays it, keeping the TV's balance between music, voice and sounds.
BOOST = 4.0

meta = json.loads((d / "phones" / "phones.json").read_text())
names = list(meta["phones"])
args = ["ffmpeg", "-v", "error", "-y", "-i", str(tv_video)]
for n in names:
    args += ["-i", meta["phones"][n]["file"]]
args += ["-stream_loop", "-1", "-i", str(raw / "launcher_music.ogg")]
music_in = len(names) + 1
INK, CREAM = "0x1B1530", "0xFFF4D6"
# The TV across the top; the phones in a row under it, as big as fit (296 x 640 for three), with room around them.
pw = min(296, 1280 // len(names) - 32) // 2 * 2
ph = round(pw * 844 / 390) // 2 * 2
parts = ["[0:v]fps=30,scale=1280:720,setsar=1[tv]"]
for i, n in enumerate(names, 1):
    lead = max(0.0, (meta["phones"][n]["start"] - t0) / 1000)
    parts.append(f"[{i}:v]fps=30,tpad=start_duration={lead:.3f}:color={CREAM},scale={pw}:{ph},setsar=1,pad={pw + 32}:{ph + 48}:16:24:color={INK}[p{i}]")
parts.append("".join(f"[p{i}]" for i in range(1, len(names) + 1)) + f"hstack=inputs={len(names)},pad=1280:{ph + 48}:(ow-iw)/2:0:color={INK}[row]")
parts.append("[tv][row]vstack=inputs=2[v]")
audio = [f"[{music_in}:a]atrim=0:{length:.3f},asetpts=N/SR/TB,volume='{env}':eval=frame[m]"]
labels, k = ["[m]"], music_in + 1
for t, (kind, *arg) in sounds:
    if kind not in ("clip", "sfx") or t < 0: continue
    src = voice / arg[0] if kind == "clip" else raw / arg[0]
    args += ["-i", str(src)]
    vol = 1.0 if kind == "clip" else 0.7
    audio.append(f"[{k}:a]volume={vol},adelay={t}|{t}[s{k}]")
    labels.append(f"[s{k}]")
    k += 1
audio.append("".join(labels) + f"amix=inputs={len(labels)}:duration=first:normalize=0,volume={BOOST},alimiter=limit=0.95[a]")
args += ["-filter_complex", ";".join(parts + audio), "-map", "[v]", "-map", "[a]", "-t", f"{length:.3f}",
         "-c:v", "libx264", "-pix_fmt", "yuv420p", "-crf", "21", "-preset", "medium", "-c:a", "aac", "-b:a", "160k", str(d / "game.mp4")]
subprocess.run(args, check=True)
clips = sum(1 for _, (kind, *_) in sounds if kind == "clip")
print(f"{d / 'game.mp4'} ({length:.0f} s, {clips} voice clips{', ' + meta['note'] if meta.get('note') else ''})")
