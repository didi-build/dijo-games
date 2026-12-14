"""Lays a recorded tutorial's clips and the looping music (at the app's levels) under its frames.

Used by tutorial-video.sh:  mix-tutorial.py <frames dir> <voice dir> <music file> <out.mp4>
The levels are LauncherMusic's own (read from its source): the game level in the lobby, dipping to
the voice level while the tutorial plays, and back.
"""
import glob, os, re, subprocess, sys
from pathlib import Path
frames, voice, music, out = sys.argv[1:5]
ev = [l.split() for l in open(os.path.join(frames, 'events.txt'))]
on = [int(e[1]) / 1000 for e in ev if e[0] == 'voice' and e[2] == 'true'][0]
off = [int(e[1]) / 1000 for e in ev if e[0] == 'voice' and e[2] == 'false'][0]
clips = [(int(e[1]), e[2]) for e in ev if e[0] == 'clip']
n = len(glob.glob(os.path.join(frames, 'frame-*.jpg')))
total = min(n * 0.032, off + 2.5)
# The app's own levels, read from LauncherMusic so the preview can't drift from the TV.
music_kt = (Path(__file__).resolve().parents[1] / "core/src/main/kotlin/build/didi/dijo/tv/core/music/LauncherMusic.kt").read_text()
level = lambda name: float(re.search(rf"const val {name} = ([0-9.]+)f", music_kt).group(1))
game, voice_level, dip = level("GAME_VOLUME"), level("VOICE_VOLUME"), int(re.search(r"VOICE_DIP_MS = ([0-9_]+)L", music_kt).group(1).replace("_", "")) / 1000
# In the lobby the music sits at the game level; it dips under the voice while the tutorial plays, and back.
d = game - voice_level
env = f"if(lt(t,{on}),{game},if(lt(t,{on+dip}),{game}-{d}*(t-{on})/{dip},if(lt(t,{off}),{voice_level},if(lt(t,{off+dip}),{voice_level}+{d}*(t-{off})/{dip},{game}))))"
inputs = ['-framerate', '31.25', '-i', os.path.join(frames, 'frame-%05d.jpg'), '-stream_loop', '-1', '-i', music]
fc = [f"[1:a]atrim=0:{total},asetpts=N/SR/TB,volume='{env}':eval=frame[m]"]
labels = ['[m]']
for k, (ms, name) in enumerate(clips):
    inputs += ['-i', os.path.join(voice, name)]
    fc.append(f"[{k+2}:a]adelay={ms}|{ms}[c{k}]"); labels.append(f'[c{k}]')
fc.append(''.join(labels) + f"amix=inputs={len(labels)}:duration=first:normalize=0[a]")
subprocess.run(['ffmpeg', '-v', 'error', '-y', *inputs, '-filter_complex', ';'.join(fc), '-map', '0:v', '-map', '[a]',
                '-c:v', 'libx264', '-pix_fmt', 'yuv420p', '-crf', '20', '-preset', 'medium', '-c:a', 'aac', '-b:a', '160k', '-t', str(total), out], check=True)
