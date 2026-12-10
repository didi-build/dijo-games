"""Generate the app's vector icons from the character art (same paths as CharacterArt.kt).

    python3 tvapp/scripts/gen-icons.py tvapp/app/src/main/res tvapp/phone/avatar.js
"""
import sys, math, re, pathlib

res = pathlib.Path(sys.argv[1])
js = pathlib.Path(sys.argv[2]).read_text()

def jsstr(name):
    return re.search(name + r": '([^']+)'", js).group(1)

bodies = {k: jsstr(k) for k in ['round', 'square', 'ghost', 'cat', 'drop']}
def dot(x, y, r): return f"M{x-r} {y}a{r} {r} 0 1 0 {2*r} 0a{r} {r} 0 1 0 {-2*r} 0Z"
eyes = dot(36, 52, 6) + dot(64, 52, 6)
smile = 'M38 67Q50 79 62 67'
faces = {
    'happy': dict(fill=eyes, stroke=smile),
    'wink': dict(fill=dot(36, 52, 6), stroke='M58 53Q64 47 70 53' + smile),
    'silly': dict(fill='M34 64H66Q66 81 50 81Q34 81 34 64Z', tongue='M43 72Q43 86 50 86Q57 86 57 72Z', stroke='M31 45L41 51L31 57M69 45L59 51L69 57'),
}
colors = {'iris': '#FF8E8CFF', 'mint': '#FF5EEAD4', 'mango': '#FFFFB86B'}
INK = '#FF0B0A1F'

def character(color, shape, face, x, y, size, rot):
    s = size / 100
    f = faces[face]
    paths = [f'<path android:fillColor="{colors[color]}" android:pathData="{bodies[shape]}"/>']
    if f.get('fill'): paths.append(f'<path android:fillColor="{INK}" android:pathData="{f["fill"]}"/>')
    if f.get('tongue'): paths.append(f'<path android:fillColor="#FFFF5D8F" android:pathData="{f["tongue"]}"/>')
    if f.get('stroke'): paths.append(f'<path android:strokeColor="{INK}" android:strokeWidth="5" android:strokeLineCap="round" android:strokeLineJoin="round" android:pathData="{f["stroke"]}"/>')
    inner = '\n            '.join(paths)
    return f'''    <group android:translateX="{x}" android:translateY="{y}">
        <group android:scaleX="{s:.3f}" android:scaleY="{s:.3f}" android:rotation="{rot}" android:pivotX="50" android:pivotY="50">
            {inner}
        </group>
    </group>'''

# App icon: design canvas "App icon" (300x300 tile, radius 72).
crew = [
    character('mint', 'ghost', 'silly', 18, 300 + 18 - 128, 128, -9),
    character('mango', 'cat', 'wink', 300 - 14 - 134, 300 + 14 - 134, 134, 8),
    character('iris', 'round', 'happy', 78, 44, 146, 0),
]
tile = 'M72 0H228A72 72 0 0 1 300 72V228A72 72 0 0 1 228 300H72A72 72 0 0 1 0 228V72A72 72 0 0 1 72 0Z'
icon = f'''<?xml version="1.0" encoding="utf-8"?>
<!-- Generated from the character art (see CharacterArt.kt); matches the design canvas's app icon. -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="96dp" android:height="96dp"
    android:viewportWidth="300" android:viewportHeight="300">
    <clip-path android:pathData="{tile}"/>
    <path android:fillColor="#FF06080C" android:pathData="{tile}"/>
{chr(10).join(crew)}
</vector>
'''
(res / 'drawable' / 'ic_launcher.xml').write_text(icon)

# Notification icon: a white round character silhouette (status icons are single-colour).
note = f'''<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="24dp" android:height="24dp"
    android:viewportWidth="100" android:viewportHeight="100">
    <path android:fillColor="#FFFFFFFF" android:fillType="evenOdd" android:pathData="{bodies['round']}{eyes}"/>
</vector>
'''
(res / 'drawable' / 'ic_notification.xml').write_text(note)
print('ok')
