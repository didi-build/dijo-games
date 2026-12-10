// Player characters (D23), drawn as SVG. The same shapes and faces as the design canvas and
// the TV (keep the three in step): a 100x100 body path, plus face paths filled or stroked
// in ink, a pink tongue and white eye shines.
(function () {
  'use strict';

  const COLORS = {
    iris: '#8e8cff', sky: '#4da3ff', mint: '#5eead4', mango: '#ffb86b', bubblegum: '#ff8fc7', lime: '#c6f36b',
  };
  const COLOR_NAMES = { iris: 'Iris', sky: 'Sky', mint: 'Mint', mango: 'Mango', bubblegum: 'Bubblegum', lime: 'Lime' };

  const BODIES = {
    round: 'M50 4A46 46 0 1 1 49.99 4Z',
    square: 'M30 6H70A24 24 0 0 1 94 30V70A24 24 0 0 1 70 94H30A24 24 0 0 1 6 70V30A24 24 0 0 1 30 6Z',
    ghost: 'M12 94V48A38 38 0 0 1 88 48V94L75 84L62 94L50 84L38 94L25 84Z',
    cat: 'M12 46L16 6L40 24Q50 20 60 24L84 6L88 46Q92 95 50 95Q8 95 12 46Z',
    drop: 'M50 4Q92 50 90 64A40 32 0 0 1 10 64Q8 50 50 4Z',
  };

  const dot = (x, y, r) => `M${x - r} ${y}a${r} ${r} 0 1 0 ${2 * r} 0a${r} ${r} 0 1 0 ${-2 * r} 0Z`;
  const eyes = dot(36, 52, 6) + dot(64, 52, 6);
  const smile = 'M38 67Q50 79 62 67';
  const FACES = {
    happy: { fill: eyes, stroke: smile },
    wink: { fill: dot(36, 52, 6), stroke: 'M58 53Q64 47 70 53' + smile },
    wow: { fill: eyes + dot(50, 73, 7) },
    cool: { fill: 'M25 45H47V52A8 8 0 0 1 39 60H33A8 8 0 0 1 25 52ZM53 45H75V52A8 8 0 0 1 67 60H61A8 8 0 0 1 53 52Z', stroke: 'M47 48H53M42 72Q53 77 61 69' },
    sleepy: { stroke: 'M30 54Q36 59 42 54M58 54Q64 59 70 54M45 71H55' },
    woozy: { fill: dot(35, 50, 7), stroke: 'M58 51Q64 56 70 49M36 72Q41 66 46 72T56 72T66 69' },
    silly: { fill: 'M34 64H66Q66 81 50 81Q34 81 34 64Z', tongue: 'M43 72Q43 86 50 86Q57 86 57 72Z', stroke: 'M31 45L41 51L31 57M69 45L59 51L69 57' },
    kiss: { fill: eyes, stroke: 'M49 64Q57 67 50 70Q57 73 49 76' },
    weary: { fill: 'M37 77Q50 62 63 77Q50 71 37 77Z', stroke: 'M30 48L41 53M70 48L59 53M28 40L38 44M72 40L62 44' },
    tired: { fill: 'M29 51H43Q36 58 29 51ZM57 51H71Q64 58 57 51Z', stroke: 'M30 61Q36 65 42 61M58 61Q64 65 70 61M44 74H56' },
    pleading: { fill: dot(36, 52, 9) + dot(64, 52, 9), shine: dot(39, 48, 3) + dot(67, 48, 3), stroke: 'M27 37Q33 33 40 36M60 36Q67 33 73 37M44 74Q50 69 56 74' },
  };

  /** SVG markup for a character. part: 'all' | 'shape' | 'face'. */
  function avatar(ch, size, part, ink, label) {
    part = part || 'all';
    ink = ink || '#0b0a1f';
    const c = ch || {};
    const face = part === 'shape' ? {} : (FACES[c.face] || FACES.happy);
    const body = part === 'face' ? '' : (BODIES[c.shape] || BODIES.round);
    const color = COLORS[c.color] || COLORS.iris;
    const aria = label ? `role="img" aria-label="${label}"` : 'aria-hidden="true"';
    return `<svg class="avatar" ${aria} width="${size}" height="${size}" viewBox="0 0 100 100">` +
      (body ? `<path d="${body}" fill="${color}"/>` : '') +
      (face.fill ? `<path d="${face.fill}" fill="${ink}"/>` : '') +
      (face.tongue ? `<path d="${face.tongue}" fill="#ff5d8f"/>` : '') +
      (face.shine ? `<path d="${face.shine}" fill="#fff"/>` : '') +
      (face.stroke ? `<path d="${face.stroke}" fill="none" stroke="${ink}" stroke-width="5" stroke-linecap="round" stroke-linejoin="round"/>` : '') +
      '</svg>';
  }

  // Answer options: colour + shape, so they match the TV without reading (and without colour alone).
  const OPTION_COLORS = ['#8e8cff', '#4da3ff', '#5eead4', '#ffb86b', '#ff8fc7', '#c6f36b'];
  const OPTION_SHAPES = ['M12 3a9 9 0 1 0 0 18a9 9 0 1 0 0-18z', 'M12 3l10 18H2z', 'M4 4h16v16H4z', 'M12 2l10 10-10 10L2 12z', 'M12 2l3 7h7l-5.5 4.5 2 7.5-6.5-4.5-6.5 4.5 2-7.5L2 9h7z', 'M3 12a9 9 0 0 1 18 0z'];
  const optionColor = (i) => OPTION_COLORS[i % OPTION_COLORS.length];
  const optionShape = (i, size) =>
    `<svg aria-hidden="true" width="${size}" height="${size}" viewBox="0 0 24 24" fill="#0b0a1f"><path d="${OPTION_SHAPES[i % OPTION_SHAPES.length]}"/></svg>`;

  window.dijoAvatar = {
    COLORS, COLOR_NAMES,
    SHAPES: Object.keys(BODIES),
    FACES: Object.keys(FACES),
    avatar, optionColor, optionShape,
  };
})();
