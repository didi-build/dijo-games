#!/usr/bin/env python3
"""Synthesizes the game sounds (D38) into res/raw as OGG: the whoosh as a round slides in, a pop
when an answer is in, a ding at the reveal, a buzz when someone's caught or locked in, a high pop
for a watcher's reaction, a sparkle for the final results, a big whoosh to start a game, and the
beeps of a timer's last five seconds (D43).
The same sounds as the trailer's. Run after changing one:  python3 tvapp/scripts/render-game-sounds.py
(needs numpy and ffmpeg)."""
import os, subprocess, tempfile, wave
import numpy as np

SR = 44100
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'app', 'src', 'main', 'res', 'raw')
TMP = tempfile.mkdtemp()
rng = np.random.default_rng(7)


def save(name, x, gain=0.9):
    x = x / (np.max(np.abs(x)) + 1e-9) * gain
    wav = os.path.join(TMP, name + '.wav')
    with wave.open(wav, 'wb') as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR)
        w.writeframes((x * 32767).astype(np.int16).tobytes())
    subprocess.run(['ffmpeg', '-y', '-loglevel', 'error', '-i', wav, '-c:a', 'libvorbis', '-q:a', '5', os.path.join(OUT, name + '.ogg')], check=True)


def t(sec):
    return np.arange(int(SR * sec)) / SR


def bandpass_sweep(noise, f0, f1, q=2.5):
    """A resonant band-pass whose centre glides from f0 to f1 (a state-variable filter)."""
    n = len(noise)
    fc = np.geomspace(f0, f1, n)
    low = band = 0.0
    out = np.empty(n)
    for i in range(n):
        f = 2 * np.sin(np.pi * fc[i] / SR)
        high = noise[i] - low - band / q
        band += f * high
        low += f * band
        out[i] = band
    return out


def whoosh(dur, f0, f1, name, peak=0.6):
    x = bandpass_sweep(rng.standard_normal(int(SR * dur)), f0, f1)
    tt = t(dur)
    env = np.where(tt < peak * dur, (tt / (peak * dur)) ** 2, np.exp(-(tt - peak * dur) / (dur * 0.18)))
    save(name, x * env, 0.8)


def pop(f0, f1, dur, name):
    tt = t(dur)
    f = f1 + (f0 - f1) * np.exp(-tt / (dur * 0.25))
    phase = 2 * np.pi * np.cumsum(f) / SR
    x = np.sin(phase) * np.exp(-tt / (dur * 0.28))
    x[:40] *= np.linspace(0, 1, 40)
    save(name, x, 0.85)


def ding(f, dur, name, partials=((1, 1), (2.76, .35), (5.4, .12), (2.0, .2))):
    tt = t(dur)
    x = sum(a * np.sin(2 * np.pi * f * r * tt) * np.exp(-tt * (2.2 + r)) for r, a in partials)
    x[:60] *= np.linspace(0, 1, 60)
    save(name, x, 0.8)


def buzz(dur, name):
    tt = t(dur)
    saw = 2 * ((tt * 98) % 1) - 1 + 0.6 * (2 * ((tt * 147) % 1) - 1)
    env = np.minimum(1, tt / 0.01) * np.exp(-tt / (dur * 0.7)) * (1 + 0.35 * np.sin(2 * np.pi * 14 * tt))
    save(name, np.tanh(2.2 * saw) * env, 0.7)


def sparkle(name):
    out = np.zeros(int(SR * 1.4))
    for k, f in enumerate([1568, 1976, 2349, 2637, 3136]):
        d = t(0.9)
        tone = (np.sin(2 * np.pi * f * d) + .3 * np.sin(2 * np.pi * f * 2 * d)) * np.exp(-d * 5)
        s = int(SR * k * 0.07)
        out[s:s + len(tone)] += tone * (1 - k * .1)
    save(name, out, 0.6)


def beep(f, dur, name):
    """A clean electronic beep: a square-ish tone with a fast attack and a short tail."""
    tt = t(dur)
    x = np.tanh(3 * np.sin(2 * np.pi * f * tt)) * np.minimum(1, tt / 0.004) * np.exp(-np.maximum(0, tt - dur * 0.55) / (dur * 0.12))
    save(name, x, 0.55)


whoosh(0.55, 300, 3200, 'sfx_whoosh')        # a round slides in
whoosh(0.8, 200, 2400, 'sfx_whoosh_big', .7)  # the game starts
pop(1100, 380, 0.09, 'sfx_pop')               # an answer is in
pop(1500, 600, 0.07, 'sfx_pop_hi')            # a reaction floats up
ding(1318.5, 1.2, 'sfx_ding')                 # the reveal
buzz(0.42, 'sfx_buzz')                        # caught, locked in, a ghost
sparkle('sfx_sparkle')                        # the final results
beep(988, 0.11, 'sfx_beep')                   # a timer's last seconds: 5, 4, 3, 2
beep(1480, 0.32, 'sfx_beep_last')             # ... and its last
print('game sounds written to', os.path.normpath(OUT))
