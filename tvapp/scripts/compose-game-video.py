#!/usr/bin/env python3
"""Puts a filmed game night together (see game-video.sh): the TV's frames, each shown from the
wall-clock time it was drawn until the next, beside the phones' own recordings, each started at
the moment its phone opened. Writes game.mp4 in the same folder."""
import json
import subprocess
import sys
from pathlib import Path

d = Path(sys.argv[1])
times = [tuple(map(int, line.split())) for line in (d / "tv-times.txt").read_text().split("\n") if line.strip()]
t0, end = times[0][1], times[-1][1]
lines = ["ffconcat version 1.0"]
for (f, t), nxt in zip(times, times[1:] + [(None, end + 100)]):
    lines += [f"file 'tv-{f:05d}.jpg'", f"duration {(nxt[1] - t) / 1000:.3f}"]
lines.append(f"file 'tv-{times[-1][0]:05d}.jpg'")
(d / "tv.ffconcat").write_text("\n".join(lines) + "\n")

meta = json.loads((d / "phones" / "phones.json").read_text())
names = list(meta["phones"])
args = ["ffmpeg", "-v", "error", "-y", "-f", "concat", "-safe", "0", "-i", str(d / "tv.ffconcat")]
for n in names:
    args += ["-i", meta["phones"][n]["file"]]
INK, CREAM = "0x1B1530", "0xFFF4D6"
parts = [f"[0:v]fps=30,scale=1280:720,setsar=1[tv]"]
for i, n in enumerate(names, 1):
    lead = max(0.0, (meta["phones"][n]["start"] - t0) / 1000)
    parts.append(f"[{i}:v]fps=30,tpad=start_duration={lead:.3f}:color={CREAM},scale=332:720,setsar=1,pad=348:720:16:0:color={INK}[p{i}]")
parts.append("[tv]" + "".join(f"[p{i}]" for i in range(1, len(names) + 1)) + f"hstack=inputs={len(names) + 1}[v]")
args += ["-filter_complex", ";".join(parts), "-map", "[v]", "-t", f"{(end - t0) / 1000:.3f}",
         "-c:v", "libx264", "-pix_fmt", "yuv420p", "-crf", "21", "-preset", "medium", str(d / "game.mp4")]
subprocess.run(args, check=True)
# The TV's frames are only needed to make the video: about 30 MB a minute of film.
for f in d.glob("tv-*.jpg"):
    f.unlink()
print(f"{d / 'game.mp4'} ({(end - t0) / 1000:.0f} s, TV at {len(times) / ((end - t0) / 1000):.1f} frames a second, imposter {meta['imposter']})")
