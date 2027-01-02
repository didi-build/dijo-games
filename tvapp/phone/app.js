// dijo phone controller. Connects to the TV that served this page, sends what the player
// does, and draws whatever state the TV sends back. The TV sends whole states, so drawing is
// always "from scratch" (except the character picker, which keeps its own gesture state).
(function () {
  'use strict';
  const A = window.dijoAvatar;
  const app = document.getElementById('app');
  const toastEl = document.getElementById('toast');
  const offlineEl = document.getElementById('offline');

  const REACTIONS = ['🤣', '💯', '🎉', '👎🏽', '👏🏽', '👀'];
  const REFUSALS = {
    NOT_THE_DRIVER: 'Only the driver can do that.',
    WRONG_PHASE: 'Too late for that.',
    NOT_A_PLAYER: "You're watching this one.",
    TOO_FEW_PLAYERS: 'Not enough players yet.',
    INVALID_ANSWER: "That answer didn't go through.",
    IS_THE_TRUTH: "That's the real answer! Write a fake one.",
    GIVES_IT_AWAY: "No saying the word! Try another clue.",
    NOT_YOUR_TURN: 'Not your turn yet.',
    TOO_SOON: 'Easy! One at a time.',
    NOT_A_MEMBER: 'Join first.',
    INVALID: "That didn't work.",
  };

  // ---- identity: remembered so a reload or reconnect rejoins as the same person ----
  // `?seat=2` keeps a separate identity, so one laptop can play as several people in tabs
  // (handy for trying a game alone).
  const seat = (new URLSearchParams(location.search).get('seat') || '').replace(/[^\w-]/g, '').slice(0, 8);
  const KEY = seat ? `dijo.me.${seat}` : 'dijo.me';
  const store = {
    get() { try { return JSON.parse(localStorage.getItem(KEY) || 'null'); } catch (e) { return null; } },
    set(v) { try { localStorage.setItem(KEY, JSON.stringify(v)); } catch (e) { /* private mode: memory only */ } },
  };
  let me = store.get(); // { name, character } once joined
  if (me && me.character) me.character = window.dijoAvatar.migrate(me.character); // a face retired in D35
  let state = null;
  let clockOffset = 0;
  let screen = '';
  let picker = null; // the character picker's working state
  let joining = false; // a join is on its way: don't flash the picker meanwhile
  let draft = ''; // what's typed in the answer box (survives redraws)
  let editing = false; // reopened a sent answer to change it
  let typingFor = ''; // the round the draft belongs to
  let fillDraft = {}; // Mad Libs / Split the Room: what's typed in each blank
  let dial = null; // Wavelength: where your dial is while you drag it, { key, value }

  // ---- connection ----
  let ws = null;
  let retry = 0;
  function connect() {
    ws = new WebSocket((location.protocol === 'https:' ? 'wss://' : 'ws://') + location.host + '/ws');
    ws.onopen = () => {
      retry = 0;
      offlineEl.hidden = true;
      if (me) { joining = true; send({ t: 'join', name: me.name, character: me.character }); }
    };
    ws.onmessage = (e) => {
      const msg = JSON.parse(e.data);
      if (msg.t === 'state') { state = msg; clockOffset = msg.now - Date.now(); render(); }
      else if (msg.t === 'joined') { joining = false; me = { name: msg.you.name, character: msg.you.character }; store.set(me); }
      else if (msg.t === 'refused') { if (!escRefused() && !draftRefused(msg.why)) toast(REFUSALS[msg.why] || "That didn't work."); }
      else if (msg.t === 'error') { toast(msg.message); if (joining) { joining = false; render(); } }
    };
    ws.onclose = () => {
      offlineEl.hidden = state === null;
      clearTimeout(retryTimer);
      retryTimer = setTimeout(connect, Math.min(5000, 500 * 2 ** retry++));
    };
  }
  // Woken from sleep (D42): reconnect at once rather than waiting out the retry delay. A socket
  // that looks open after a long sleep may be dead, so it's replaced too.
  let retryTimer = 0;
  let hiddenAt = 0;
  document.addEventListener('visibilitychange', () => {
    if (document.hidden) { hiddenAt = Date.now(); return; }
    const stale = ws && ws.readyState === 1 && Date.now() - hiddenAt > 15000;
    if (ws && ws.readyState === 1 && !stale) return;
    clearTimeout(retryTimer);
    retry = 0;
    if (ws) { ws.onclose = null; try { ws.close(); } catch (e) { /* already gone */ } }
    connect();
  });
  function send(msg) { if (ws && ws.readyState === 1) ws.send(JSON.stringify(msg)); }

  let toastTimer = 0;
  function toast(text) {
    toastEl.textContent = text;
    toastEl.hidden = false;
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => { toastEl.hidden = true; }, 2600);
  }

  // ---- helpers ----
  const esc = (s) => String(s == null ? '' : s).replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
  const person = (id) => state.here.find((p) => p.id === id);
  const nameOf = (id) => (person(id) || { name: id }).name;
  const av = (ch, size, label) => A.avatar(ch, size, 'all', null, label);
  const listNames = (ids) => ids.map(nameOf).reduce((s, n, i, a) => s + (i === 0 ? '' : i === a.length - 1 ? ' and ' : ', ') + esc(n), '');
  const top = (right) => `<div class="top"><span class="brand">dijo</span>${right || ''}</div>`;
  const myPill = () => state.you ? `<span class="pill">${av(state.you.character, 28)}${esc(state.you.name)}</span>` : '';
  const btn = (label, action, cls, value) => `<button type="button" class="btn ${cls || ''}" data-act="${action}"${value ? ` data-v="${value}"` : ''}>${label}</button>`;

  function setMyColor() {
    const c = (state && state.you && state.you.character.color) || (picker && picker.color) || 'iris';
    document.documentElement.style.setProperty('--me', A.COLORS[c] || A.COLORS.iris);
  }

  /** In a game the page takes the game's colour and stripes, as the TV does (D35); else cream. */
  function setGameColor(g) {
    document.body.classList.toggle('in-game', !!g);
    const c = g ? A.gameColor(g.id) : '#fff4d6';
    document.documentElement.style.setProperty('--game', g ? c : '#ffd23f');
    const meta = document.querySelector('meta[name="theme-color"]');
    if (meta) meta.setAttribute('content', c);
  }

  // ---- screens ----
  function render() {
    if (screen === 'join' && picker) return; // picking a character: keep its live state
    // Typing an answer: don't redraw under the person's thumbs (it would drop the keyboard).
    // Never redraw mid-stroke: the screen catches up when the finger lifts.
    if (pad && pad.drawing) { renderPending = true; return; }
    renderPending = false;
    const box = document.activeElement;
    if (box && box.classList && box.classList.contains('typing-input') && state.game && state.game.round && state.game.round.state === 'open' && screen === typingKey(state.game)) return;
    setMyColor();
    const g = state.game;
    const you = state.you;
    setGameColor(you && g);
    if (!you && joining) { app.innerHTML = '<p class="pad soft">Joining…</p>'; return; }
    if (!you) return showJoin();
    let name, html;
    const key = typingKey(g);
    if (key !== typingFor) { typingFor = key; draft = ''; fillDraft = {}; editing = false; }
    if (!g) [name, html] = ['tonight', tonight()];
    else if (g.phase === 'lobby') [name, html] = you.role === 'undecided' ? ['optin', optIn(g)] : you.role === 'player' ? ['in', inLobby(g)] : ['watch', watching(g)];
    else if (g.phase === 'round') [name, html] = you.role === 'player' ? [typingKey(g) || 'round', round(g)] : ['watch', watching(g)];
    else [name, html] = ['results', results(g)];
    screen = name;
    picker = null;
    buzzOnTurn(g, you);
    app.innerHTML = html;
    // Players react too (D39): a 🎉 tab on the right edge slides out the emoji. Watchers have them on their screen.
    if (g && g.phase !== 'lobby' && (you.role === 'player' || g.phase === 'results')) app.insertAdjacentHTML('beforeend', reactTab());
    mountPad();
    tickTimers();
  }

  let trayOpen = false;
  function reactTab() {
    const tray = REACTIONS.map((e, i) => `<button type="button" class="reaction" data-act="react" data-i="${i}" aria-label="Send ${e}">${e}</button>`).join('');
    return `<div class="rtab${trayOpen ? ' open' : ''}"><div class="rtab-tray" aria-label="Send a reaction to the TV">${tray}</div>
      <button type="button" class="rtab-btn" data-act="tray" aria-label="${trayOpen ? 'Close reactions' : 'React on the TV'}" aria-expanded="${trayOpen}">${trayOpen ? '✕' : '🎉'}</button></div>`;
  }

  function tonight() {
    const people = state.here.map((p) => `<div class="person${p.connected ? '' : ' away'}">${av(p.character, 50)}${esc(p.name)}</div>`).join('');
    return top(btn('Edit character', 'edit', 'text')) + `
      <div class="stack center" style="margin-top:20px">${av(state.you.character, 120, 'You')}
        <h1>You're here, ${esc(state.you.name)}</h1>
        <p class="soft" style="max-width:280px">Waiting for the TV to pick a game. You'll get asked if you want in.</p></div>
      <div class="stack"><p class="mute" style="font-weight:600">${state.here.length} here tonight</p><div class="people">${people}</div></div>
      <p class="card mute" style="margin-top:auto">Keep this page open. If you lose it, scan the code on the TV again and use the same name: you'll be back as yourself.</p>`;
  }

  function gameIntro(g) {
    return `<div class="stack" style="margin-top:24px"><p class="eyebrow">Up next on the TV</p><h1>${esc(g.title)}</h1>
      ${g.description ? `<p class="soft">${esc(g.description)}</p>` : ''}
      <p class="mute">${g.range[0]}–${g.range[1]} players</p></div>`;
  }

  function whoIsIn(g) {
    if (!g.players.length) return '<p class="card mute">Nobody is in yet.</p>';
    const stack = g.players.map((id) => `<span>${av((person(id) || {}).character, 30)}</span>`).join('');
    return `<div class="card row"><div class="stack-avatars">${stack}</div><span class="soft"><b style="color:var(--ink)">${listNames(g.players)}</b> ${g.players.length === 1 ? 'is' : 'are'} in</span></div>`;
  }

  function optIn(g) {
    return top(myPill()) + gameIntro(g) + categoriesCard(g) + whoIsIn(g) + `
      <div class="stack" style="margin-top:auto">${btn("I'm in", 'in')}${btn('Just watch', 'watch', 'ghost')}
        <p class="mute center">Watchers follow along on their phone and can join the next game.</p></div>`;
  }

  /** A picking game's categories (D32), on the driver's phone only: they tap them on and off. */
  function categoriesCard(g) {
    if (!g.categories || !state.you.driving) return '';
    const chosen = new Set(g.chosen || []);
    const chips = g.categories.map((c) => {
      const on = chosen.has(c);
      const last = on && chosen.size === 1;
      return `<button type="button" class="cat${on ? ' on' : ''}" data-act="cat" data-c="${esc(c)}" aria-pressed="${on}"${last ? ' title="At least one category stays on"' : ''}>${on ? '✓ ' : ''}${esc(c)}</button>`;
    }).join('');
    return `<section class="card stack" style="gap:10px"><div class="row" style="justify-content:space-between;align-items:baseline"><p style="margin:0;font:800 18px/1 var(--display)">Categories</p><span class="mute">${chosen.size} of ${g.categories.length} · tap to switch</span></div>
      <div class="cats">${chips}</div><p class="mute" style="margin:0">${g.rounds} questions. Ones you've already had come up last.</p></section>`;
  }

  function inLobby(g) {
    const driving = state.you.driving;
    const missing = Math.max(0, g.range[0] - g.players.length);
    const driverBox = driving
      ? `<div class="drive"><p>You're driving</p>${btn(missing ? `Need ${missing} more` : 'Start game', 'start')}</div>`
      : `<p class="card mute center">Waiting for ${esc(nameOf(g.driver))} to start.</p>`;
    return top(myPill()) + gameIntro(g) + categoriesCard(g) + whoIsIn(g) + `
      <div class="stack" style="margin-top:auto">${driverBox}${btn('Actually, just watch', 'watch', 'text')}</div>`
      .replace('data-act="start"', missing ? 'data-act="start" disabled' : 'data-act="start"');
  }

  function timerChip(r) {
    return r.deadline ? `<span class="chip" data-deadline="${r.deadline}"></span>` : '';
  }

  function round(g) {
    const r = g.round;
    const q = r.question;
    if (q.kind === 'input') return inputPrompts(g, r);
    if (q.kind === 'wavelength' || q.kind === 'wlguess') return wavelength(g, r);
    if (q.kind === 'impclue') return impClue(g, r);
    if (q.kind === 'impvote') return impVote(g, r);
    if (q.kind === 'impsteal') return impSteal(g, r);
    if (q.kind === 'headsup') return headsUp(g, r);
    if (q.kind === 'pictionary') return pictionary(g, r);
    if (q.kind === 'telestrations') return telestrations(g, r);
    if (q.kind === 'mostlikely') return mostLikely(g, r);
    if (q.kind === 'hivemind' || q.kind === 'quip') return typing(g, r);
    if (q.kind === 'vote') return quipVote(g, r);
    if (q.kind === 'fill') return fill(g, r);
    if (q.kind === 'fib') return fibVote(g, r);
    if (q.kind === 'split') return splitVote(g, r);
    if (q.kind === 'lock') return escLock(g, r);
    if (q.kind === 'run') return escRun(g, r);
    if (g.escape && q.kind === 'guess') return escQuestion(g, r);
    const head = `<div class="top"><span class="mute" style="font-weight:600">Round ${r.index + 1} of ${r.count}</span>${r.state === 'open' ? timerChip(r) : `<span class="mute">Your score <b style="color:var(--ink)">${g.scores[state.you.id] || 0}</b></span>`}</div>`;
    const mine = r.yourAnswer ? r.yourAnswer.choice : null;
    if (r.state === 'open') {
      const opts = q.options.map((label, i) => `<button type="button" class="option${mine === null ? '' : mine === i ? ' mine' : ' dim'}" style="background:${A.optionColor(i)}" data-act="pick" data-i="${i}" aria-pressed="${mine === i}">${A.optionShape(i, 30)}${esc(label)}</button>`).join('');
      const note = mine === null ? (q.kind === 'poll' ? 'No right answer: pick what you think.' : 'Tap your answer.') : 'Locked in. Tap another to change it.';
      return head + `<h1 class="question">${esc(q.prompt)}</h1><div class="options">${opts}</div><p class="mute center">${note}</p>`;
    }
    if (r.state === 'locked') {
      const answer = mine === null ? '<p class="soft">You didn\'t answer this one.</p>'
        : `<div class="big-answer" style="background:${A.optionColor(mine)}">${A.optionShape(mine, 32)}${esc(q.options[mine])}</div>`;
      return head + `<div class="stack center grow" style="justify-content:center;gap:18px"><p class="eyebrow" style="color:var(--soft)">Your answer</p>${answer}<h1>Answers are in</h1></div>` +
        (state.you.driving ? `<div class="drive"><p>You're driving</p>${btn('Reveal the answer', 'reveal')}</div>` : `<p class="mute center">Waiting for ${esc(nameOf(g.driver))} to reveal it.</p>`);
    }
    return head + reveal(g, r, mine) + driverNext(g);
  }

  function reveal(g, r, mine) {
    const q = r.question;
    const rv = r.reveal;
    if (q.kind === 'guess') {
      const right = mine === rv.correct;
      const icon = right
        ? '<svg class="result-icon" aria-hidden="true" viewBox="0 0 24 24" fill="none" stroke="#1b1530" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="10" fill="#c6f36b"/><path d="M7.5 12.5l3 3 6-6.5" stroke-width="2.4"/></svg>'
        : '<svg class="result-icon" aria-hidden="true" viewBox="0 0 24 24" fill="none" stroke="#1b1530" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="10" fill="#ff5d73"/><path d="M9 9l6 6M15 9l-6 6" stroke="#fff" stroke-width="2.4"/></svg>';
      const title = right ? 'Nice one! +1' : mine === null ? 'No answer this time' : 'Not this time';
      const said = mine === null ? '' : `You said <b>${esc(q.options[mine])}</b>. `;
      return `<div class="stack center grow" style="justify-content:center;gap:14px">${icon}<h1>${title}</h1>
        <p class="soft">${right ? '' : said}The answer was <b style="color:var(--mint)">${esc(q.options[rv.correct])}</b>.</p></div>`;
    }
    const total = rv.pickedBy.reduce((n, ids) => n + ids.length, 0);
    const same = mine === null ? 0 : rv.pickedBy[mine].length - 1;
    const text = mine === null ? 'You sat this one out.' : same === 0 ? `Only you said <b>${esc(q.options[mine])}</b>.` : `You and ${same} other${same === 1 ? '' : 's'} said <b>${esc(q.options[mine])}</b>.`;
    const bars = q.options.map((label, i) => {
      const n = rv.pickedBy[i].length;
      const pct = total ? Math.round((n / total) * 100) : 0;
      return `<div class="stack" style="gap:4px"><div class="row" style="justify-content:space-between"><b>${esc(label)}</b><span class="mute">${pct}%</span></div>
        <div style="height:16px;border-radius:99px;background:#fff;border:2.5px solid var(--ink);overflow:hidden"><div style="height:100%;width:${pct}%;background:${A.optionColor(i)}"></div></div></div>`;
    }).join('');
    return `<div class="stack grow" style="justify-content:center;gap:14px"><h1>The room has spoken</h1><p class="soft">${text}</p>${bars}</div>`;
  }

  // ---- "most likely to" (Wave 1): the options are the players; no points ----
  const CROWN = '<svg class="crown" aria-hidden="true" viewBox="0 0 24 24" fill="#ffd23f" stroke="#1b1530" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"><path d="M3 8l4.5 4L12 5l4.5 7L21 8l-2 11H5z"/></svg>';

  function mostLikely(g, r) {
    const q = r.question;
    const you = state.you.id;
    const mine = r.yourAnswer ? r.yourAnswer.choice : null;
    const head = `<div class="top"><span class="mute" style="font-weight:600">Round ${r.index + 1} of ${r.count}</span>${r.state === 'open' ? timerChip(r) : `<span class="mute" style="font-weight:600">Most Likely To</span>`}</div>`;
    const ask = `<div class="stack" style="gap:4px"><p class="eyebrow" style="color:var(--soft)">Who's most likely to…</p><h1 class="question">${esc(q.rest)}</h1></div>`;
    if (r.state === 'open') {
      const tiles = q.options.map((id) => {
        const p = person(id) || { name: id };
        const sel = mine === id;
        return `<button type="button" class="nominee${sel ? ' mine' : ''}" data-act="vote" data-id="${esc(id)}" aria-pressed="${sel}">${av(p.character, 56, p.name)}<span>${id === you ? 'You' : esc(p.name)}</span></button>`;
      }).join('');
      const note = mine === null ? 'Tap who fits best. Picking yourself is allowed.'
        : `<span class="soft">Your vote:</span> <b>${esc(nameOf(mine))}</b><br>Tap someone else to change it. Nobody sees your vote until the reveal.`;
      return head + ask + `<div class="nominees${q.options.length > 12 ? ' many' : ''}">${tiles}</div><p class="mute center" style="margin-top:auto">${note}</p>`;
    }
    if (r.state === 'locked') {
      const pick = mine === null ? '<p class="soft">You didn\'t vote this time.</p>'
        : `<div class="stack center">${av((person(mine) || {}).character, 96)}<p class="soft">Your vote: <b style="color:var(--ink)">${esc(nameOf(mine))}</b></p></div>`;
      return head + `<div class="stack center grow" style="justify-content:center;gap:18px">${pick}<h1>Votes are in</h1></div>` +
        (state.you.driving ? `<div class="drive"><p>You're driving</p>${btn('Show who the room picked', 'reveal')}</div>` : `<p class="mute center">Waiting for ${esc(nameOf(g.driver))} to reveal it.</p>`);
    }
    const rv = r.reveal;
    const winners = rv.winners;
    const votesFor = (id) => rv.votes[id] || [];
    const total = q.options.length;
    let body;
    if (!winners.length) {
      body = `<h1>Nobody voted</h1><p class="soft">The room had no opinion on this one.</p>`;
    } else if (winners.includes(you)) {
      const others = winners.filter((w) => w !== you);
      const by = votesFor(you);
      body = `${CROWN}${av(state.you.character, 132, 'You')}<h1>It's you, ${esc(state.you.name)}${others.length ? ` (tied with ${listNames(others)})` : ''}</h1>
        <p class="soft">${by.length} of ${total} think you're most likely to <b style="color:var(--ink)">${esc(q.rest.replace(/\?$/, ''))}</b>.</p>
        <div class="card stack center"><p class="mute" style="font-weight:600">Picked by</p><div class="row" style="flex-wrap:wrap;justify-content:center">${by.map((id) => av((person(id) || {}).character, 40, nameOf(id))).join('')}</div><p>${listNames(by)}</p></div>`;
    } else {
      const faces = winners.map((id) => av((person(id) || {}).character, winners.length > 1 ? 96 : 132, nameOf(id))).join('');
      const agreed = mine !== null && winners.includes(mine);
      body = `${CROWN}<div class="row" style="justify-content:center">${faces}</div><h1>The room says ${listNames(winners)}</h1>
        <p class="soft">${winners.length > 1 ? "It's a tie. " : ''}${votesFor(winners[0]).length} of ${total} vote${votesFor(winners[0]).length === 1 ? '' : 's'}${winners.length > 1 ? ' each' : ''}.</p>
        <p class="soft">${mine === null ? "You didn't vote." : agreed ? 'You agreed with the room.' : `You voted for ${esc(nameOf(mine))}.`}</p>`;
    }
    return head + `<div class="stack center grow" style="justify-content:center;gap:12px">${body}</div>` + driverNext(g);
  }

  // ---- typing rounds (Wave 2a): Hivemind, and Quip Clash's writing step ----
  function typingKey(g) {
    const r = g && g.round;
    if (!r) return '';
    const q = r.question;
    if (['hivemind', 'quip', 'fill', 'input', 'wavelength', 'wlguess', 'impsteal'].includes(q.kind)) return `type:${r.index}:${q.kind}`;
    if (q.kind === 'pictionary' && q.drawing && q.drawer !== (state.you && state.you.id) && !q.word) return `type:${r.index}:pic:${q.drawer}`;
    if (q.kind === 'telestrations' && (q.phase === 'write' || q.phase === 'guess')) return `type:${r.index}:tel:${q.phase}:${q.step}`;
    // Imposter (D41): everyone writes at once, a fresh box each clue round.
    if (q.kind === 'impclue') return `type:${r.index}:impclue:${q.turn}`;
    return '';
  }

  function roundHead(r, label) {
    return `<div class="top"><span class="mute" style="font-weight:600">Round ${r.index + 1} of ${r.count}${label ? ` · ${label}` : ''}</span>${r.state === 'open' ? timerChip(r) : `<span class="mute">Your score <b style="color:var(--ink)">${state.game.scores[state.you.id] || 0}</b></span>`}</div>`;
  }

  function typing(g, r) {
    const q = r.question;
    const hive = q.kind === 'hivemind';
    const sent = r.yourAnswer ? r.yourAnswer.text : null;
    const ask = `<div class="stack" style="gap:4px"><p class="eyebrow" style="color:var(--soft)">${hive ? 'Say what everyone else will say' : q.fib ? 'Write a believable fake answer' : 'Write your best answer'}</p><h1 class="question">${esc(q.prompt)}</h1></div>`;
    if (r.state === 'open') {
      if (sent !== null && !editing) {
        return roundHead(r, hive ? '' : 'write') + ask + `<div class="stack center grow" style="justify-content:center;gap:14px"><p class="eyebrow" style="color:var(--soft)">Sent</p>
          <p class="sent">${esc(sent)}</p>${btn('Edit', 'edit-answer', 'ghost')}</div>
          <p class="mute center">${hive ? 'Answers stay hidden until the reveal.' : "Answers stay anonymous during the vote."}</p>`;
      }
      const value = editing && !draft ? sent || '' : draft;
      return roundHead(r, hive ? '' : 'write') + ask + `<label class="stack" style="gap:6px"><span class="sr">Your answer</span>
          <textarea id="answer" class="answer typing-input" rows="3" maxlength="${q.maxLength}" placeholder="${esc(q.placeholder || 'Type your answer')}" autocomplete="off">${esc(value)}</textarea>
          <span class="mute" id="count" style="align-self:flex-end">${value.length} / ${q.maxLength}</span></label>${btn(q.fib ? 'Send my fake' : 'Send', 'send')}
        <p class="mute center" style="margin-top:auto">${hive ? 'Matching answers score. Capitals and punctuation don\'t matter.' : q.fib ? 'Make it believable: you score for every player it fools.' : 'Funny beats right. Everyone votes next.'}</p>`;
    }
    if (r.state === 'locked') {
      const yours = sent === null ? "<p class=\"soft\">You didn't answer this one.</p>" : `<p class="eyebrow" style="color:var(--soft)">Your answer</p><p class="sent">${esc(sent)}</p>`;
      return roundHead(r) + `<div class="stack center grow" style="justify-content:center;gap:14px">${yours}<h1>Answers are in</h1></div>` +
        (state.you.driving ? `<div class="drive"><p>You're driving</p>${btn('Show what the hive said', 'reveal')}</div>` : `<p class="mute center">Waiting for ${esc(nameOf(g.driver))} to reveal it.</p>`);
    }
    const clusters = r.reveal.clusters;
    const mine = clusters.find((c) => c.players.includes(state.you.id));
    const others = mine ? mine.players.filter((id) => id !== state.you.id) : [];
    const pts = others.length;
    const title = !mine ? 'No answer this time' : pts ? 'You matched the hive' : 'Nobody else said that';
    const said = mine ? `You said <b style="color:var(--ink)">${esc(sent || mine.label)}</b>${pts ? `, like ${listNames(others)}` : ''}.` : '';
    const list = clusters.slice(0, 6).map((c, i) => `<div class="row" style="justify-content:space-between"><span${i === 0 ? ' style="font-weight:600"' : ''}>${esc(c.label)}</span><span class="mute">${c.players.length}</span></div>`).join('');
    return roundHead(r) + `<div class="stack center grow" style="justify-content:center;gap:12px"><p class="eyebrow" style="color:var(--mint)">${title}</p>
        <h1 class="big-points${pts ? '' : ' none'}">+${pts}</h1><p class="soft">${said}</p>
        <div class="row" style="justify-content:center;flex-wrap:wrap">${others.map((id) => av((person(id) || {}).character, 44, nameOf(id))).join('')}</div>
        <section class="card stack" style="width:100%;text-align:left"><p class="mute" style="font-weight:600">What the room said</p>${list}</section></div>` + driverNext(g);
  }

  // ---- Quip Clash's vote: the answers without authors; not for your own ----
  function quipVote(g, r) {
    const q = r.question;
    const own = r.yourAnswer && r.yourAnswer.own != null ? r.yourAnswer.own : null;
    const mine = r.yourAnswer && r.yourAnswer.choice != null ? r.yourAnswer.choice : null;
    if (r.state === 'open') {
      if (q.options.length === 0) return roundHead(r, 'vote') + '<div class="stack center grow" style="justify-content:center"><h1>Nobody wrote anything</h1></div>';
      const opts = q.options.map((text, i) => {
        const yours = i === own;
        return `<button type="button" class="option quip${yours ? ' own' : mine === null ? '' : mine === i ? ' mine' : ' dim'}" style="background:${yours ? 'rgba(255,255,255,.12);color:var(--soft)' : A.optionColor(i)}" data-act="pick" data-i="${i}" aria-pressed="${mine === i}"${yours ? ' disabled' : ''}>${A.optionShape(i, 24)}<span class="grow">${storyHtml(q, i, text)}</span>${yours ? '<span class="tag">Yours</span>' : ''}</button>`;
      }).join('');
      return roundHead(r, 'vote') + `<div class="stack" style="gap:4px"><p class="eyebrow" style="color:var(--soft)">${esc(q.votePrompt)}</p><h1 class="question">${esc(q.prompt)}</h1></div>
        <div class="options">${opts}</div><p class="mute center">${own !== null ? "Your own answer is greyed out: you can't vote for it." : 'Tap your favourite.'}</p>`;
    }
    if (r.state === 'locked') {
      return roundHead(r, 'vote') + `<div class="stack center grow" style="justify-content:center;gap:14px"><h1>Votes are in</h1>${mine !== null ? `<p class="soft">You voted for <b style="color:var(--ink)">${esc(q.options[mine])}</b></p>` : ''}</div>` +
        (state.you.driving ? `<div class="drive"><p>You're driving</p>${btn('Show who wrote what', 'reveal')}</div>` : `<p class="mute center">Waiting for ${esc(nameOf(g.driver))} to reveal it.</p>`);
    }
    const entries = r.reveal.entries;
    const winners = r.reveal.winners;
    const me = state.you.id;
    const mineEntry = entries.find((e) => e.author === me);
    let body;
    if (mineEntry) {
      const n = mineEntry.voters.length;
      const title = winners.includes(me) ? (winners.length > 1 ? 'Joint winner!' : 'Your answer won the round') : n ? 'Votes for you' : 'No votes this time';
      const others = winners.filter((w) => w !== me);
      const won = others.length && !winners.includes(me) ? `<p class="soft">${listNames(others)} won with <b style="color:var(--ink)">${esc(entries.find((e) => e.author === others[0]).text)}</b></p>` : '';
      body = `<p class="eyebrow" style="color:var(--me)">${title}</p><h1 class="big-points${n ? '' : ' none'}"${n ? ' style="color:var(--me)"' : ''}>+${n}</h1><p class="sent">${esc(mineEntry.text)}</p>
        ${n ? `<p class="mute" style="font-weight:600">Voted for by</p><div class="row" style="justify-content:center;flex-wrap:wrap">${mineEntry.voters.map((id) => av((person(id) || {}).character, 40, nameOf(id))).join('')}</div><p>${listNames(mineEntry.voters)}</p>` : ''}${won}`;
    } else {
      body = `<h1>${winners.length ? `${listNames(winners)} won the round` : 'No votes this time'}</h1>`;
    }
    const top = winners.length ? entries.find((e) => e.author === winners[0]) : null;
    const voted = mine !== null ? `You voted for ${esc(nameOf(entries[mine].author))}'s answer.` : '';
    return roundHead(r) + `<div class="stack center grow" style="justify-content:center;gap:12px">${body}${!mineEntry && top ? `<p class="sent">${esc(top.text)}</p>` : ''}<p class="mute">${voted}</p></div>` + driverNext(g);
  }

  /** A Mad Libs story with its filled-in words marked, or the plain answer. */
  function storyHtml(q, i, text) {
    const parts = q.stories && q.stories[i];
    return parts ? parts.map((p) => (p.f ? `<b class="filled">${esc(p.t)}</b>` : esc(p.t))).join('') : esc(text);
  }

  // ---- Mad Libs and Split the Room: fill the blanks ----
  function fill(g, r) {
    const q = r.question;
    const sent = r.yourAnswer ? r.yourAnswer.values : null;
    const head = roundHead(r, q.split ? 'write' : 'fill');
    const ask = q.split
      ? `<div class="stack" style="gap:4px"><p class="eyebrow" style="color:var(--soft)">Split the Room</p><h1 class="question">Finish the dilemma so the room splits 50/50</h1></div>`
      : `<div class="stack" style="gap:4px"><p class="eyebrow" style="color:var(--soft)">Mad Libs</p><h1 class="question">Fill in the blanks</h1><p class="soft">No peeking: the story stays secret until the vote.</p></div>`;
    if (r.state !== 'open') return head + ask + '<div class="stack center grow" style="justify-content:center"><h1>Answers are in</h1></div>';
    const preview = q.split && q.template ? `<p class="dilemma">${esc(q.template).replace(/\{(\w+)\}/g, (_, id) => `<b class="filled">${esc((fillDraft[id] ?? (sent && sent[id])) || '___')}</b>`)}</p>` : '';
    if (sent && !editing) {
      const words = q.blanks.map((b) => `<p class="soft">${esc(b.label)}: <b style="color:var(--ink)">${esc(sent[b.id])}</b></p>`).join('');
      return head + ask + `${preview}<div class="stack center grow" style="justify-content:center;gap:12px"><p class="eyebrow" style="color:var(--soft)">Sent</p>${q.split ? '' : words}${btn('Edit', 'edit-answer', 'ghost')}</div>
        <p class="mute center">${q.split ? 'Next: everyone votes yes or no on each dilemma.' : 'Next: everyone votes for the funniest story.'}</p>`;
    }
    const inputs = q.blanks.map((b) => {
      const v = fillDraft[b.id] ?? (editing && sent ? sent[b.id] : '') ?? '';
      return `<label class="stack" style="gap:6px"><span class="mute" style="font-weight:600">${esc(q.split ? 'Fill the blank (make it a tough call!)' : b.label)}</span>
        <input type="text" class="blank typing-input" data-blank="${esc(b.id)}" maxlength="${q.maxLength}" value="${esc(v)}" autocomplete="off"></label>`;
    }).join('');
    return head + ask + preview + `<div class="stack" style="gap:12px">${inputs}</div>${btn('Send', 'send-fill')}
      <p class="mute center" style="margin-top:auto">${q.split ? 'Too easy or too wild scores less: aim for a tough call.' : 'Then everyone votes for the funniest story. Not your own.'}</p>`;
  }

  // ---- The Input round: everyone writes prompts for the game, anonymously (D31) ----
  function inputPrompts(g, r) {
    const q = r.question;
    const sent = r.yourAnswer ? r.yourAnswer.texts : null;
    const head = `<div class="top"><span class="mute" style="font-weight:600">Before round 1 · write</span>${r.state === 'open' ? timerChip(r) : ''}</div>`;
    const ask = `<div class="stack" style="gap:4px"><p class="eyebrow" style="color:var(--soft)">Your secret ${q.count > 1 ? 'prompts' : 'prompt'}</p><h1 class="question">${esc(q.prompt)}</h1></div>`;
    if (r.state !== 'open') return head + ask + '<div class="stack center grow" style="justify-content:center"><h1>Prompts are in</h1></div>';
    if (sent && !editing) {
      return head + ask + `<div class="stack center grow" style="justify-content:center;gap:12px"><p class="eyebrow" style="color:var(--soft)">Sent</p>
        ${sent.map((t) => `<p class="sent">${esc(t)}</p>`).join('')}${btn('Edit', 'edit-answer', 'ghost')}</div>
        <p class="mute center">Nobody will know which ones are yours. Waiting for the others.</p>`;
    }
    const inputs = Array.from({ length: q.count }, (_, i) => {
      const v = fillDraft[i] ?? (editing && sent ? sent[i] : '') ?? '';
      return `<label class="stack" style="gap:6px"><span class="sr">Prompt ${i + 1}</span>
        <input type="text" class="blank typing-input" data-blank="${i}" maxlength="${q.maxLength}" placeholder="${esc(q.placeholder || 'Type a prompt')}" value="${esc(v)}" autocomplete="off"></label>`;
    }).join('');
    return head + ask + `<div class="stack" style="gap:12px">${inputs}</div>${btn('Send', 'send-prompts')}
      <p class="mute center" style="margin-top:auto">The game plays everyone's prompts first, mixed up, then its own.</p>`;
  }

  // ---- Wavelength (D31): one clue-giver sees the target; everyone else turns their dial ----
  function scale(q, marks) {
    const pins = marks.map((m) => (m.cls === 'target'
      ? `<span class="zone" style="left:${m.at - 12}%;width:24%"></span><span class="pin target" style="left:${m.at}%"></span><span class="label" style="left:${Math.min(90, Math.max(10, m.at))}%">Target</span>`
      : `<span class="pin ${m.cls || ''}" style="left:${m.at}%" title="${esc(m.label || '')}"></span>`)).join('');
    return `<div class="scale"><div class="bar">${pins}</div><div class="ends"><span>${esc(q.left)}</span><span>${esc(q.right)}</span></div></div>`;
  }

  function wavelength(g, r) {
    const q = r.question;
    const me = state.you.id;
    const giving = q.giver === me;
    const head = roundHead(r, q.kind === 'wavelength' ? 'clue' : 'guess');
    const target = q.target != null ? [{ at: q.target, cls: 'target' }] : [];
    if (q.kind === 'wavelength') { // the clue step
      if (!giving) {
        return head + `<div class="stack center grow" style="justify-content:center;gap:14px">${av((person(q.giver) || {}).character, 96, nameOf(q.giver))}
          <h1>${esc(nameOf(q.giver))} is thinking of a clue</h1><p class="soft">They can see a secret spot on the scale. Get ready to turn your dial.</p></div>${scale(q, [])}`;
      }
      return head + `<div class="stack" style="gap:4px"><p class="eyebrow" style="color:var(--soft)">You're the clue-giver</p><h1 class="question">Give a clue that lands on the target</h1></div>
        ${scale(q, target)}
        <label class="stack" style="gap:6px"><span class="mute" style="font-weight:600">Your clue</span>
        <input type="text" id="answer" class="blank typing-input" maxlength="${q.maxLength}" placeholder="Something in between…" value="${esc(draft)}" autocomplete="off"></label>${btn('Send clue', 'send')}
        <p class="mute center" style="margin-top:auto">Only you can see the target. Everyone scores more the closer they get, and so do you.</p>`;
    }
    const clue = q.clue ? `<h1 class="question">"${esc(q.clue)}"</h1>` : '<h1 class="question">No clue this time</h1>';
    const ask = `<div class="stack" style="gap:4px"><p class="eyebrow" style="color:var(--soft)">${esc(nameOf(q.giver))}'s clue</p>${clue}</div>`;
    if (r.state === 'open') {
      if (giving) return head + ask + scale(q, target) + `<p class="soft center" style="margin-top:auto">Everyone's turning their dial. You score their average.</p>`;
      const mine = dial && dial.key === typingKey(g) ? dial.value : r.yourAnswer ? r.yourAnswer.dial : 50;
      return head + ask + scale(q, [{ at: mine, cls: 'me' }]) +
        `<input type="range" class="dial typing-input" data-dial min="0" max="100" value="${mine}" aria-label="Your dial, from ${esc(q.left)} to ${esc(q.right)}">
        <p class="mute center dial-note">${r.yourAnswer ? 'Saved. Move it until time runs out.' : 'Drag to where the clue lands.'}</p>`;
    }
    if (r.state === 'locked') {
      return head + ask + `<div class="stack center grow" style="justify-content:center"><h1>Dials are in</h1></div>` +
        (state.you.driving ? `<div class="drive"><p>You're driving</p>${btn('Show the target', 'reveal')}</div>` : `<p class="mute center">Waiting for ${esc(nameOf(g.driver))} to reveal it.</p>`);
    }
    const rv = r.reveal;
    const pts = (r.points || {})[me] || 0;
    const marks = [{ at: rv.target, cls: 'target' }].concat(Object.entries(rv.dials).map(([id, d]) => ({ at: d, cls: id === me ? 'me' : 'other', label: nameOf(id) })));
    const rows = Object.entries(r.points || {}).sort((a, b) => b[1] - a[1]).map(([id, n]) => `<div class="row" style="justify-content:space-between"><span>${id === me ? 'You' : esc(nameOf(id))}${id === q.giver ? ' <span class="mute">(clue)</span>' : ''}</span><b>+${n}</b></div>`).join('');
    const title = giving ? 'Your clue scored' : pts === 3 ? 'Bullseye!' : pts ? 'Close!' : 'Not quite';
    return head + ask + scale(q, marks) + `<div class="stack center" style="gap:8px"><p class="eyebrow" style="color:var(--mint)">${title}</p><h1 class="big-points${pts ? '' : ' none'}">+${pts}</h1></div>
      <section class="card stack">${rows || '<p class="mute">Nobody turned their dial.</p>'}</section>` + driverNext(g);
  }

  // ---- Imposter (D31, D41): everyone writes a clue at once, twice; a vote; a caught imposter's steal ----
  function caseHead(r, label) {
    return `<div class="top"><span class="mute" style="font-weight:600">Case ${r.index + 1} of ${r.count}${label ? ` · ${label}` : ''}</span>${r.state === 'open' ? timerChip(r) : `<span class="mute">Your score <b style="color:var(--ink)">${state.game.scores[state.you.id] || 0}</b></span>`}</div>`;
  }

  function secretCard(q) {
    if (q.imposter) {
      return `<div class="secret imp"><span class="big">You're the imposter</span><span class="soft">Category: <b style="color:var(--ink)">${esc(q.category)}</b></span>
        ${q.hint ? `<span class="imp-hint">Your hint: <b>${esc(q.hint)}</b></span><span class="mute">It's close to the word, not the word. Only for round 1.</span>` : '<span class="mute">Blend in. Listen for the word.</span>'}</div>`;
    }
    if (q.word) return `<div class="secret"><span class="soft">Category: ${esc(q.category)}</span><span class="mute">The secret word is</span><span class="big">${esc(q.word)}</span></div>`;
    return `<div class="secret"><span class="soft">Category: ${esc(q.category)}</span></div>`;
  }

  function clueList(q) {
    const ids = q.order || q.options || Object.keys(q.clues);
    const rows = ids.filter((id) => (q.clues[id] || []).length).map((id) => `<li><b style="color:${(person(id) || { character: {} }).character.color || 'var(--ink)'}">${id === state.you.id ? 'You' : esc(nameOf(id))}</b><span class="soft">${q.clues[id].map((c) => (c === null ? '·' : esc(c))).join(' · ')}</span></li>`).join('');
    return rows ? `<p class="mute" style="font-weight:600;margin:0">Clues so far</p><ol class="clues">${rows}</ol>` : '';
  }

  function impClue(g, r) {
    const q = r.question;
    const label = `round ${q.turn} of ${q.turns}`;
    if (r.state !== 'open') { // talk it over
      const last = q.turn >= q.turns;
      return caseHead(r, label) + secretCard(q) + `<div class="stack center" style="gap:4px"><h1>Talk it over</h1><p class="soft">Who doesn't know the word?</p></div>` + clueList(q) +
        (state.you.driving ? `<div class="drive" style="margin-top:auto"><p>You're driving</p>${btn(last ? 'Start the vote' : 'Next round', 'next')}</div>` : `<p class="mute center" style="margin-top:auto">${esc(nameOf(g.driver))} moves on when you're ready.</p>`);
    }
    const head = caseHead(r, label);
    const sent = r.yourAnswer ? r.yourAnswer.text : null;
    const waiting = (q.order || []).length - (q.done || []).length;
    if (sent !== null && !editing) {
      return head + secretCard(q) + `<div class="stack center" style="gap:10px"><p class="eyebrow" style="color:var(--soft)">Your clue</p><p class="sent">${esc(sent)}</p>${btn('Edit', 'edit-answer', 'ghost')}</div>
        <p class="mute center">${waiting ? `Waiting for ${waiting} more. ` : ''}Everyone's clues appear together.</p>` + clueList(q);
    }
    const value = editing && !draft ? sent || '' : draft;
    return head + secretCard(q) + `<div class="row"><span style="font:900 22px/1 Nunito,sans-serif">Everyone writes now</span><span class="soft">${q.imposter ? 'Sound like you know it' : "Prove you know it, but don't give it away"}</span></div>
      <label class="stack" style="gap:6px"><span class="sr">Your clue</span><input type="text" id="answer" class="blank typing-input" maxlength="${q.maxLength}" placeholder="One word is best" value="${esc(value)}" autocomplete="off" data-draft="1"></label>${btn('Send clue', 'send')}
      <p class="mute center">Out of time? Whatever you've typed is sent for you.</p>` + clueList(q);
  }

  function impVote(g, r) {
    const q = r.question;
    const me = state.you.id;
    const mine = r.yourAnswer ? r.yourAnswer.choice : null;
    const tiles = q.options.filter((id) => id !== me).map((id) => {
      const sel = mine === id;
      const said = (q.clues[id] || []).map((c) => (c === null ? '·' : c)).join(' · ');
      return `<button type="button" class="suspect${sel ? ' mine' : ''}" data-act="vote" data-id="${esc(id)}" aria-pressed="${sel}">${av((person(id) || {}).character, 40)}<span class="stack" style="gap:2px;align-items:flex-start"><b>${esc(nameOf(id))}</b><span class="soft">${esc(said || 'no clues')}</span></span></button>`;
    }).join('');
    const yours = q.imposter ? "You're the imposter: vote to blend in." : q.word ? `Your word was <b style="color:var(--ink)">${esc(q.word)}</b>` : '';
    return caseHead(r, 'vote') + `<div class="stack" style="gap:4px"><p class="eyebrow" style="color:var(--bad)">Imposter</p><h1 class="question">Who's the imposter?</h1><p class="soft">${yours}</p></div>
      <div class="stack" style="gap:8px">${tiles}</div><p class="mute center" style="margin-top:auto">Not yourself. Change your vote until time runs out.</p>`;
  }

  function impSteal(g, r) {
    const q = r.question;
    const me = state.you.id;
    if (r.state === 'open') { // a caught imposter is guessing
      if (q.imposter === me) {
        return caseHead(r, 'caught') + `<div class="stack center" style="gap:10px">${av(state.you.character, 96, 'You')}<h1>You were caught!</h1>
          <p class="soft">${q.votesFor} of ${q.voters} voted for you. Guess the word to steal the case: <b style="color:var(--ink)">+2</b> for you, nothing for them.</p></div>
          <label class="stack" style="gap:6px"><span class="mute" style="font-weight:600">Category: ${esc(q.category)}. The word is…</span>
          <input type="text" id="answer" class="blank typing-input" maxlength="40" value="${esc(draft)}" autocomplete="off"></label>${btn('Steal it', 'send')}
          <p class="mute center" style="margin-top:auto">One guess. Spelling and capitals are forgiven.</p>`;
      }
      return caseHead(r, 'caught') + `<div class="stack center grow" style="justify-content:center;gap:12px">${av((person(q.imposter) || {}).character, 96)}
        <h1>${esc(nameOf(q.imposter))} was caught!</h1><p class="soft">They get one guess at ${q.word ? `<b style="color:var(--ink)">${esc(q.word)}</b>` : 'the word'} to steal the case.</p></div>`;
    }
    if (r.state === 'locked') {
      return caseHead(r) + `<div class="stack center grow" style="justify-content:center"><h1>${q.caught ? 'The guess is in' : 'Votes are in'}</h1></div>` +
        (state.you.driving ? `<div class="drive"><p>You're driving</p>${btn('Reveal the imposter', 'reveal')}</div>` : `<p class="mute center">Waiting for ${esc(nameOf(g.driver))} to reveal it.</p>`);
    }
    const rv = r.reveal;
    const pts = (r.points || {})[me] || 0;
    const imp = rv.imposter === me ? 'You were' : `${esc(nameOf(rv.imposter))} was`;
    const outcome = !rv.caught ? `${imp} the imposter, and got away with it.`
      : rv.stolen ? `${imp} the imposter. Caught, but stole it by guessing <b style="color:var(--ink)">${esc(rv.guess)}</b>!`
      : `${imp} the imposter. Caught${rv.guess ? `, and guessed <b style="color:var(--ink)">${esc(rv.guess)}</b>` : ''}.`;
    return caseHead(r) + `<div class="stack center grow" style="justify-content:center;gap:12px">${av((person(rv.imposter) || {}).character, 96)}
      <p class="eyebrow" style="color:var(--bad)">The word was ${esc(rv.word)}</p><p class="soft">${outcome}</p><h1 class="big-points${pts ? '' : ' none'}">+${pts}</h1></div>` + driverNext(g, 'case');
  }

  // ---- Heads Up (D31): the hot-seat player taps; everyone else sees the word ----
  function headsUp(g, r) {
    const q = r.question;
    const me = state.you.id;
    const head = `<div class="top"><span class="mute" style="font-weight:600">Round ${r.index + 1} of ${r.count} · ${esc(q.category)}</span>${r.state === 'open' && q.running ? timerChip(r) : ''}</div>`;
    if (r.state !== 'open') {
      const rows = (r.reveal ? r.reveal.turns : []).slice().sort((a, b) => b.got.length - a.got.length)
        .map((t) => `<div class="row" style="justify-content:space-between"><span>${t.player === me ? 'You' : esc(nameOf(t.player))}</span><b>${t.got.length}</b></div>`).join('');
      return head + `<div class="stack center" style="gap:6px"><p class="eyebrow" style="color:var(--mint)">Round over</p><h1>Words got</h1></div><section class="card stack">${rows}</section>` + driverNext(g);
    }
    const counts = `<div class="row" style="justify-content:center"><span class="count got">${q.got} got</span><span class="count">${q.passed} passed</span></div>`;
    if (q.seat === me && !q.running) {
      return head + `<div class="stack center grow" style="justify-content:center;gap:14px">${av(state.you.character, 120, 'You')}<h1>${esc(state.you.name)}, you're up!</h1>
        <p class="soft">Category: <b style="color:var(--ink)">${esc(q.category)}</b>. Your friends will see the words; you won't. As many as you can before time runs out.</p></div>
        ${btn('Start my turn', 'hu', '', 'start')}<p class="mute center">Tap Got it when you guess right, Pass to skip.</p>`;
    }
    if (q.seat === me) {
      return head + `<div class="stack center grow" style="justify-content:center;gap:12px"><span class="soft">Word ${q.got + q.passed + 1} · ${esc(q.category)}</span><h1>Guess out loud!</h1>
        <p class="soft">Everyone else can see it. Tap when you get it.</p>${counts}</div>
        <div class="hu-buttons"><button type="button" class="hu-pass" data-act="hu" data-v="pass">Pass</button><button type="button" class="hu-got" data-act="hu" data-v="got">Got it!</button></div>`;
    }
    if (q.running) {
      return head + `<div class="card row">${av((person(q.seat) || {}).character, 36)}<span><b>${esc(nameOf(q.seat))}</b> <span class="soft">is guessing. Help them get it!</span></span></div>
        <div class="stack center grow" style="justify-content:center;gap:10px"><p class="eyebrow" style="color:var(--soft)">${esc(q.category)}</p><span class="hu-word">${esc(q.word || '')}</span>
        <span class="mute">Don't say the word or show your screen</span></div>
        <p class="mute center">${esc(nameOf(q.seat))} taps Got it or Pass, and the next word appears here.</p>`;
    }
    const last = q.lastTurn;
    const recap = last ? `<section class="card stack"><p class="mute" style="font-weight:600;margin:0">${last.player === me ? 'You' : esc(nameOf(last.player))} got ${last.got.length}</p><p class="soft" style="margin:0">${last.got.map(esc).join(' · ') || 'None this time'}</p></section>` : '';
    return head + `<div class="stack center grow" style="justify-content:center;gap:12px">${av((person(q.seat) || {}).character, 96)}<h1>${esc(nameOf(q.seat))} is up next</h1>
      <p class="soft">Waiting for them to start their turn. Get ready to help.</p></div>${recap}` +
      (state.you.driving ? btn(`Skip ${nameOf(q.seat)}`, 'hu', 'text', 'skip') : '');
  }

  // ---- Drawing (D31): one pad that survives redraws; strokes go to the server ----
  const INKS = ['#1b1b1f', '#ff5a5f', '#3d8bfd', '#2fbf71', '#ffc233'];
  const PAGE_W = 400, PAGE_H = 300, WIDTHS = [5, 14], MAX_STROKE = 600;
  let pad = null;
  let renderPending = false;

  /** A drawing as an SVG, for drawings someone else made. */
  function sketchSvg(strokes, cls) {
    const lines = (strokes || []).map((st) => {
      const p = st.p.length === 2 ? st.p.concat(st.p) : st.p;
      const pts = [];
      for (let i = 0; i < p.length; i += 2) pts.push(`${p[i]},${p[i + 1]}`);
      return `<polyline points="${pts.join(' ')}" stroke="${INKS[st.c] || INKS[0]}" stroke-width="${WIDTHS[st.w] || WIDTHS[0]}" fill="none" stroke-linecap="round" stroke-linejoin="round"/>`;
    }).join('');
    return `<svg class="sketch ${cls || ''}" viewBox="0 0 ${PAGE_W} ${PAGE_H}" role="img" aria-label="A drawing">${lines}</svg>`;
  }

  /**
   * The pad's place on a screen, with its tools. [live]: send strokes while they're drawn (Pictionary).
   * [drawn]: what the TV already has of this drawing. A fresh pad starts from it, so a phone that
   * reloaded mid-drawing (it slept, it dropped) carries on instead of drawing over its own drawing.
   */
  function padSlot(key, live, drawn) {
    if (!pad || pad.key !== key) pad = makePad(key, live, drawn);
    const dots = INKS.map((c, i) => `<button type="button" class="ink${pad.c === i ? ' on' : ''}" style="background:${c}" data-act="pad-ink" data-i="${i}" aria-label="Colour ${i + 1}" aria-pressed="${pad.c === i}"></button>`).join('');
    return `<div class="pad-slot"></div><div class="pad-tools"><div class="row" style="gap:8px">${dots}</div><div class="row" style="gap:6px">
      <button type="button" class="tool${pad.w ? ' on' : ''}" data-act="pad-thick" aria-label="Thick line" aria-pressed="${!!pad.w}">${pad.w ? '●' : '•'}</button>
      <button type="button" class="tool" data-act="pad-undo" aria-label="Undo">↶</button><button type="button" class="tool" data-act="pad-clear" aria-label="Clear">✕</button></div></div>`;
  }

  function mountPad() {
    const slot = app.querySelector('.pad-slot');
    if (slot && pad) { slot.appendChild(pad.el); paint(); }
  }

  function makePad(key, live, drawn) {
    const el = document.createElement('canvas');
    el.className = 'drawpad';
    el.width = PAGE_W * 2; el.height = PAGE_H * 2;
    // Stroke numbers start somewhere new each time, so a reloaded phone's first stroke can't be
    // taken for the last one the TV has (same number = "that stroke grew").
    const strokes = (drawn || []).map((st, i) => ({ id: i + 1, c: st.c, w: st.w, p: st.p.slice() }));
    const p = { key, live, el, ctx: el.getContext('2d'), strokes, c: 0, w: 0, seq: 1000 + Math.floor(Math.random() * 1e6) * 1000, drawing: false, cur: null, sentAt: 0 };
    // Where a finger is on the page: measured inside the canvas's border, where the drawing is.
    const at = (e) => {
      const b = el.getBoundingClientRect();
      const x = (e.clientX - b.left - el.clientLeft) / el.clientWidth;
      const y = (e.clientY - b.top - el.clientTop) / el.clientHeight;
      return [Math.round(Math.min(PAGE_W, Math.max(0, x * PAGE_W))), Math.round(Math.min(PAGE_H, Math.max(0, y * PAGE_H)))];
    };
    el.addEventListener('pointerdown', (e) => {
      e.preventDefault();
      el.setPointerCapture(e.pointerId);
      p.drawing = true;
      p.cur = { id: ++p.seq, c: p.c, w: p.w, p: at(e) };
      p.strokes.push(p.cur);
      paint();
    });
    el.addEventListener('pointermove', (e) => {
      if (!p.drawing) return;
      // Every point the finger passed through since the last event, not just the latest: smooth curves.
      const moves = e.getCoalescedEvents ? e.getCoalescedEvents() : [];
      for (const m of moves.length ? moves : [e]) {
        const [x, y] = at(m);
        const q = p.cur.p;
        if (Math.abs(x - q[q.length - 2]) + Math.abs(y - q[q.length - 1]) < 2) continue;
        if (q.length >= MAX_STROKE) { sendStroke(p.cur); p.cur = { id: ++p.seq, c: p.c, w: p.w, p: [q[q.length - 2], q[q.length - 1]] }; p.strokes.push(p.cur); }
        p.cur.p.push(x, y);
      }
      paint();
      if (p.live && Date.now() - p.sentAt > 120) sendStroke(p.cur);
    });
    const up = () => {
      if (!p.drawing) return;
      p.drawing = false;
      sendStroke(p.cur);
      if (renderPending) render();
    };
    el.addEventListener('pointerup', up);
    el.addEventListener('pointercancel', up);
    return p;
  }

  function sendStroke(st) {
    pad.sentAt = Date.now();
    send({ t: 'answer', answer: { draw: { id: st.id, c: st.c, w: st.w, p: st.p.slice() } } });
  }

  function paint() {
    const { ctx, strokes } = pad;
    ctx.setTransform(2, 0, 0, 2, 0, 0);
    ctx.fillStyle = '#ffffff';
    ctx.fillRect(0, 0, PAGE_W, PAGE_H);
    ctx.lineCap = 'round'; ctx.lineJoin = 'round';
    for (const st of strokes) {
      ctx.strokeStyle = INKS[st.c]; ctx.lineWidth = WIDTHS[st.w];
      ctx.beginPath();
      ctx.moveTo(st.p[0], st.p[1]);
      if (st.p.length === 2) ctx.lineTo(st.p[0] + 0.1, st.p[1]);
      for (let i = 2; i < st.p.length; i += 2) ctx.lineTo(st.p[i], st.p[i + 1]);
      ctx.stroke();
    }
  }

  function padTool(act, i) {
    if (!pad) return;
    if (act === 'pad-ink') pad.c = i;
    if (act === 'pad-thick') pad.w = pad.w ? 0 : 1;
    if (act === 'pad-undo' && pad.strokes.length) { pad.strokes.pop(); send({ t: 'answer', answer: { undo: true } }); }
    if (act === 'pad-clear' && pad.strokes.length) { pad.strokes = []; send({ t: 'answer', answer: { clear: true } }); }
    paint();
    app.querySelectorAll('[data-act="pad-ink"]').forEach((b) => { const on = Number(b.dataset.i) === pad.c; b.classList.toggle('on', on); b.setAttribute('aria-pressed', on); });
    const thick = app.querySelector('[data-act="pad-thick"]');
    if (thick) { thick.classList.toggle('on', !!pad.w); thick.textContent = pad.w ? '●' : '•'; thick.setAttribute('aria-pressed', !!pad.w); }
  }

  // ---- Pictionary (D31): pick 1 of 3 words, draw live on the TV; several can get it ----
  function pictionary(g, r) {
    const q = r.question;
    const me = state.you.id;
    const turnNo = q.drawer ? q.order.indexOf(q.drawer) + 1 : q.order.length;
    const head = `<div class="top"><span class="mute" style="font-weight:600">Pictionary · turn ${turnNo} of ${q.order.length}</span>${r.state === 'open' && q.drawer ? timerChip(r) : ''}</div>`;
    if (r.state !== 'open') {
      const pts = (r.points || {})[me] || 0;
      const rows = (r.reveal ? r.reveal.turns : []).map((t) => `<div class="row" style="justify-content:space-between"><span>${t.drawer === me ? 'You' : esc(nameOf(t.drawer))} drew <b>${esc(t.word || '(skipped)')}</b></span><span class="mute">${t.got.length} got it</span></div>`).join('');
      return head + `<div class="stack center" style="gap:6px"><p class="eyebrow" style="color:var(--mint)">Everyone has drawn</p><h1 class="big-points${pts ? '' : ' none'}">+${pts}</h1></div><section class="card stack">${rows}</section>` + driverNext(g);
    }
    if (q.drawer === me && !q.drawing) {
      const opts = q.options.map((o, i) => `<button type="button" class="word-choice" data-act="pic-pick" data-i="${i}"><b>${esc(o.word)}</b><span class="mute">${o.byPlayer ? 'Written by a player' : 'From the game'}</span></button>`).join('');
      return head + `<div class="row" style="gap:14px">${av(state.you.character, 64, 'You')}<div class="stack" style="gap:2px"><h1 style="margin:0">${esc(state.you.name)}, you're drawing!</h1><span class="soft">Pick a word. Your time starts when you tap.</span></div></div>
        <div class="stack" style="gap:10px">${opts}</div><p class="mute center" style="margin-top:auto">No pick in time: the first one is chosen.</p>`;
    }
    if (q.drawer === me) {
      const guesses = q.guesses.length ? q.guesses.map((x) => `${esc(nameOf(x.player))}: <b>${esc(x.text)}</b>`).join(' · ') : 'None yet';
      return head + `<div class="row" style="justify-content:space-between;align-items:baseline"><div class="stack" style="gap:2px"><p class="eyebrow" style="color:var(--soft)">Draw</p><h1 style="margin:0">${esc(q.word)}</h1></div><span class="mute">only you see it</span></div>
        ${padSlot(`pic:${r.index}:${turnNo}`, true, q.drawn)}
        <p class="mute" style="margin:0">${q.got.length} of ${q.order.length - 1} got it · wrong guesses: ${guesses}</p>`;
    }
    if (q.word) {
      return head + `<div class="stack center grow" style="justify-content:center;gap:12px"><p class="eyebrow" style="color:var(--mint)">You got it · ${['1st', '2nd', '3rd'][q.place] || `${q.place + 1}th`}</p>
        <h1 style="font-size:44px;margin:0">${esc(q.word)}</h1><h1 class="big-points">+${q.points}</h1><p class="soft">Keep it to yourself! The others are still guessing.</p></div>
        <p class="mute center">${q.got.length} of ${q.order.length - 1} got it</p>`;
    }
    if (q.drawing) {
      const mine = (q.mine || []).map((t) => `<span class="wrong">${esc(t)}</span>`).join('');
      return head + `<div class="card row">${av((person(q.drawer) || {}).character, 36)}<span><b>${esc(nameOf(q.drawer))}</b> <span class="soft">is drawing. Watch the TV!</span></span></div>
        <label class="stack" style="gap:6px"><span class="mute" style="font-weight:600">Your guess</span><input type="text" id="answer" class="blank typing-input" maxlength="40" value="${esc(draft)}" autocomplete="off"></label>${btn('Guess', 'send')}
        ${mine ? `<div class="stack" style="gap:6px"><span class="mute" style="font-weight:600">Your guesses</span><div class="row" style="flex-wrap:wrap;gap:8px">${mine}</div></div>` : ''}
        <p class="mute center" style="margin-top:auto">Guess as often as you like. ${q.got.length ? `${q.got.length} got it already.` : 'First right guess scores the most.'}</p>`;
    }
    const last = q.lastTurn;
    const recap = last ? `<section class="card stack"><p class="mute" style="font-weight:600;margin:0">The word was ${esc(last.word || '(skipped)')}</p><p class="soft" style="margin:0">${last.got.length ? `${listNames(last.got)} got it` : 'Nobody got it'}</p></section>` : '';
    return head + `<div class="stack center grow" style="justify-content:center;gap:12px">${av((person(q.drawer) || {}).character, 96)}<h1>${esc(nameOf(q.drawer))} is picking a word</h1><p class="soft">Get ready to guess.</p></div>${recap}` +
      (state.you.driving ? btn(`Skip ${nameOf(q.drawer)}`, 'flag', 'text', 'skip') : '');
  }

  // ---- Telestrations (D31): write, draw, guess, pass it on; then each chain on the TV ----
  let suggestAt = 0;
  function telestrations(g, r) {
    const q = r.question;
    const me = state.you.id;
    const doneMe = q.done.includes(me);
    const left = q.order.length - q.done.length;
    const label = q.phase === 'write' ? `step 1 of ${q.steps + 1}` : ['draw', 'guess'].includes(q.phase) ? `step ${q.step + 1} of ${q.steps + 1}` : q.chain != null ? `chain ${q.chain + 1} of ${q.order.length}` : '';
    const head = `<div class="top"><span class="mute" style="font-weight:600">Telestrations${label ? ` · ${label}` : ''}</span>${r.state === 'open' && r.deadline ? timerChip(r) : ''}</div>`;
    const waiting = (msg) => `<div class="stack center grow" style="justify-content:center;gap:12px"><h1>${msg}</h1><p class="soft">Waiting for ${left} more.</p></div>`;
    if (r.state !== 'open') {
      const pts = (r.points || {})[me] || 0;
      return head + `<div class="stack center grow" style="justify-content:center;gap:10px"><p class="eyebrow" style="color:var(--mint)">Votes for your moments</p><h1 class="big-points${pts ? '' : ' none'}">+${pts}</h1></div>` + driverNext(g);
    }
    if (q.phase === 'write') {
      if (q.mine && !editing) return head + `<div class="stack center grow" style="justify-content:center;gap:12px"><p class="eyebrow" style="color:var(--soft)">Your chain starts with</p><p class="sent">${esc(q.mine)}</p>${btn('Edit', 'edit-answer', 'ghost')}</div><p class="mute center">Waiting for ${left} more.</p>`;
      const list = q.suggestions || [];
      const three = [0, 1, 2].map((k) => list[(suggestAt + k) % Math.max(1, list.length)]).filter(Boolean);
      const chips = three.map((t) => `<button type="button" class="chip-btn" data-act="tel-suggest" data-t="${esc(t)}">${esc(t)}</button>`).join('');
      const value = editing && !draft ? q.mine || '' : draft;
      return head + `<div class="stack" style="gap:4px"><p class="eyebrow" style="color:var(--soft)">Your chain</p><h1 class="question">Write something to draw</h1><p class="soft">It'll be drawn, guessed, drawn again… Funny and specific works best.</p></div>
        <label class="stack" style="gap:6px"><span class="sr">Your word or phrase</span><input type="text" id="answer" class="blank typing-input" maxlength="60" value="${esc(value)}" autocomplete="off"></label>
        <div class="stack" style="gap:8px"><span class="mute" style="font-weight:600">Stuck? Tap one</span><div class="row" style="flex-wrap:wrap;gap:8px">${chips}<button type="button" class="chip-btn more" data-act="tel-more" aria-label="Three more">↻</button></div></div>
        ${btn('Start my chain', 'send')}`;
    }
    if (q.phase === 'draw') {
      if (doneMe) return head + waiting('Done!');
      return head + `<div class="stack" style="gap:2px"><p class="eyebrow" style="color:var(--soft)">Draw this</p><h1 style="margin:0">${esc(q.prompt)}</h1></div>
        ${padSlot(`tel:${r.index}:${q.step}`, false, q.drawn)}${btn('Done', 'flag', '', 'done')}<p class="mute center" style="margin:0">No words or letters. When time runs out, your drawing is passed on as it is.</p>`;
    }
    if (q.phase === 'guess') {
      if (doneMe) return head + waiting('Sent!');
      return head + `<div class="stack" style="gap:2px"><p class="eyebrow" style="color:var(--soft)">Guess</p><h1 style="margin:0">What is this?</h1></div>${sketchSvg(q.strokes)}
        <label class="stack" style="gap:6px"><span class="sr">Your guess</span><input type="text" id="answer" class="blank typing-input" maxlength="60" value="${esc(draft)}" autocomplete="off" placeholder="Your guess"></label>${btn('Send guess', 'send')}
        <p class="mute center" style="margin:0">Your guess is what the next person draws.</p>`;
    }
    const owner = q.owner === me ? 'your' : `${esc(nameOf(q.owner))}'s`;
    if (q.phase === 'show') {
      const all = q.shown >= q.total;
      return head + `<div class="stack center grow" style="justify-content:center;gap:12px"><p class="eyebrow" style="color:var(--soft)">On the TV</p><h1>Watch ${owner} chain</h1><p class="soft">Step ${q.shown} of ${q.total}</p></div>` +
        (state.you.driving ? `<div class="drive"><p>You're driving</p>${btn(all ? 'Vote on this chain' : 'Show the next step', 'flag', '', 'next')}</div>` : `<p class="mute center">${esc(nameOf(g.driver))} moves it on.</p>`);
    }
    const tiles = q.items.map((it, i) => {
      const own = it.author === me;
      const on = q.myVote === i;
      const win = q.phase === 'result' && (q.winners || []).includes(i);
      const body = it.strokes ? sketchSvg(it.strokes, 'thumb') : `<span class="said">"${esc(it.text)}"</span>`;
      return `<button type="button" class="moment${on ? ' mine' : ''}${win ? ' win' : ''}" data-act="tel-vote" data-i="${i}"${own || q.phase === 'result' ? ' disabled' : ''} aria-pressed="${on}">${body}<span class="mute">${own ? 'You' : esc(nameOf(it.author))} ${it.strokes ? 'drew' : i === 0 ? 'wrote' : 'guessed'}${win ? ' · funniest!' : ''}</span></button>`;
    }).join('');
    if (q.phase === 'vote') {
      return head + `<div class="stack" style="gap:4px"><p class="eyebrow" style="color:var(--soft)">Vote</p><h1 class="question">Funniest moment in ${owner} chain?</h1><p class="soft">1 point to whoever made it. Not your own.</p></div><div class="moments">${tiles}</div>`;
    }
    return head + `<div class="stack" style="gap:4px"><p class="eyebrow" style="color:var(--mint)">The room voted</p><h1 class="question">${owner === 'your' ? 'Your' : owner} chain</h1></div><div class="moments">${tiles}</div>` +
      (state.you.driving ? `<div class="drive"><p>You're driving</p>${btn(q.chain + 1 >= q.order.length ? 'See the scores' : 'Next chain', 'flag', '', 'next')}</div>` : '');
  }

  // ---- Fib Finder: find the real answer among everyone's fakes ----
  function fibVote(g, r) {
    const q = r.question;
    const own = r.yourAnswer && r.yourAnswer.own != null ? r.yourAnswer.own : null;
    const mine = r.yourAnswer && r.yourAnswer.choice != null ? r.yourAnswer.choice : null;
    if (r.state === 'open') {
      const opts = q.options.map((text, i) => {
        const yours = i === own;
        return `<button type="button" class="option quip${yours ? ' own' : mine === null ? '' : mine === i ? ' mine' : ' dim'}" style="background:${yours ? 'rgba(255,255,255,.12);color:var(--soft)' : A.optionColor(i)}" data-act="pick" data-i="${i}" aria-pressed="${mine === i}"${yours ? ' disabled' : ''}>${A.optionShape(i, 24)}<span class="grow">${esc(text)}</span>${yours ? '<span class="tag">Yours</span>' : ''}</button>`;
      }).join('');
      return roundHead(r, 'vote') + `<div class="stack" style="gap:4px"><p class="eyebrow" style="color:var(--soft)">${esc(q.votePrompt)}</p><h1 class="question">${esc(q.prompt)}</h1></div>
        <div class="options">${opts}</div><p class="mute center">Find the real one. ${own !== null ? 'Your own fake is greyed out.' : ''}</p>`;
    }
    if (r.state === 'locked') {
      return roundHead(r, 'vote') + `<div class="stack center grow" style="justify-content:center;gap:14px"><h1>Votes are in</h1>${mine !== null ? `<p class="soft">You picked <b style="color:var(--ink)">${esc(q.options[mine])}</b></p>` : ''}</div>` +
        (state.you.driving ? `<div class="drive"><p>You're driving</p>${btn('Show the truth', 'reveal')}</div>` : `<p class="mute center">Waiting for ${esc(nameOf(g.driver))} to reveal it.</p>`);
    }
    const rv = r.reveal;
    const truth = rv.entries[rv.truth];
    const found = mine === rv.truth;
    const ownEntry = rv.entries.find((e) => e.author === state.you.id);
    const fooled = ownEntry ? ownEntry.voters : [];
    const pts = (found ? 2 : 0) + fooled.length;
    const tick = '<svg aria-hidden="true" width="28" height="28" viewBox="0 0 24 24" fill="none" stroke="#1b1530" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="10" fill="#c6f36b"/><path d="M7.5 12.5l3 3 6-6.5" stroke-width="2.6"/></svg>';
    const cross = '<svg aria-hidden="true" width="28" height="28" viewBox="0 0 24 24" fill="none" stroke="#1b1530" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="10" fill="#ff5d73"/><path d="M9 9l6 6M15 9l-6 6" stroke="#fff" stroke-width="2.6"/></svg>';
    const truthRow = `<div class="card row" style="text-align:left">${found ? tick : cross}<span class="grow">${found ? 'You found the truth' : mine === null ? "You didn't pick" : `You picked <b>${esc(rv.entries[mine].text)}</b>${rv.entries[mine].author ? ` (${esc(nameOf(rv.entries[mine].author))}'s fake)` : ''}`}</span>${found ? '<b style="color:var(--mint)">+2</b>' : ''}</div>`;
    const fakeRow = ownEntry ? `<div class="card row" style="text-align:left"><span class="row" style="gap:4px">${fooled.map((id) => av((person(id) || {}).character, 30, nameOf(id))).join('')}</span><span class="grow">Your fake <b>${esc(ownEntry.text)}</b> ${fooled.length ? `fooled ${listNames(fooled)}` : 'fooled nobody'}</span>${fooled.length ? `<b style="color:var(--me)">+${fooled.length}</b>` : ''}</div>` : '';
    return roundHead(r) + `<div class="stack center grow" style="justify-content:center;gap:12px"><p class="eyebrow" style="color:var(--mint)">The real answer</p><h1>${esc(truth.text)}</h1>
      <h1 class="big-points${pts ? '' : ' none'}">+${pts}</h1><div class="stack" style="width:100%">${truthRow}${fakeRow}</div></div>` + driverNext(g);
  }

  // ---- Split the Room: yes or no on every dilemma but your own ----
  function splitVote(g, r) {
    const q = r.question;
    const own = r.yourAnswer && r.yourAnswer.own != null ? r.yourAnswer.own : null;
    const votes = (r.yourAnswer && r.yourAnswer.votes) || {};
    if (r.state === 'open') {
      const rows = q.options.map((text, i) => {
        const yours = i === own;
        const v = votes[i];
        const b = (val, label) => `<button type="button" class="yn${v === val ? ' on' : ''}" data-act="yn" data-i="${i}" data-v="${val}" aria-pressed="${v === val}"${yours ? ' disabled' : ''}>${label}</button>`;
        return `<div class="card stack${yours ? ' own-row' : ''}" style="gap:10px"><p class="dilemma small">${storyHtml(q, i, text)}</p>
          <div class="row">${yours ? '<span class="mute grow center">Yours: the others decide</span>' : b('yes', 'Yes') + b('no', 'No')}</div></div>`;
      }).join('');
      const left = q.options.filter((_, i) => i !== own && !votes[i]).length;
      return roundHead(r, 'vote') + `<div class="stack" style="gap:4px"><p class="eyebrow" style="color:var(--soft)">${esc(q.votePrompt)}</p></div>
        <div class="stack" style="gap:10px">${rows}</div><p class="mute center" style="margin-top:auto">${left ? `${left} left to answer` : 'All answered. Change any until time runs out.'}</p>`;
    }
    if (r.state === 'locked') {
      return roundHead(r, 'vote') + '<div class="stack center grow" style="justify-content:center"><h1>Votes are in</h1></div>' +
        (state.you.driving ? `<div class="drive"><p>You're driving</p>${btn('Show how the room split', 'reveal')}</div>` : `<p class="mute center">Waiting for ${esc(nameOf(g.driver))} to reveal it.</p>`);
    }
    const es = r.reveal.entries;
    const mineIdx = es.findIndex((e) => e.author === state.you.id);
    const bar = (e, i) => {
      const total = e.yes.length + e.no.length;
      const pct = total ? Math.round((e.yes.length / total) * 100) : 0;
      return `<div class="stack" style="gap:6px;text-align:left"><p class="dilemma small">${storyHtml(q, i, e.text)}</p>
        <div class="split-bar" role="img" aria-label="${e.yes.length} yes, ${e.no.length} no"><span style="width:${pct}%"></span></div>
        <p class="mute">Yes ${e.yes.length} · No ${e.no.length} · ${esc(nameOf(e.author))} +${e.points}</p></div>`;
    };
    const mine = mineIdx >= 0 ? es[mineIdx] : null;
    const others = es.map((e, i) => [e, i]).filter(([, i]) => i !== mineIdx).map(([e, i]) => bar(e, i)).join('');
    return roundHead(r) + `<div class="stack center grow" style="gap:14px">${mine ? `<p class="eyebrow" style="color:var(--me)">Your dilemma</p><h1 class="big-points${mine.points ? '' : ' none'}"${mine.points ? ' style="color:var(--me)"' : ''}>+${mine.points}</h1>${bar(mine, mineIdx)}` : ''}
      <section class="card stack" style="width:100%;gap:14px">${others}</section></div>` + driverNext(g);
  }

  function verdicts(g) {
    const top1 = g.calledOut[0];
    const crown = top1 ? `<section class="card row" style="background:var(--lime)">${av((person(top1.id) || {}).character, 56)}<div class="grow"><p class="eyebrow">Most called out</p><h2>${esc(nameOf(top1.id))}</h2></div><b class="pts">${top1.votes}</b></section>` : '';
    const rows = g.verdicts.map((v) => `<li>${v.winners.length ? v.winners.map((id) => av((person(id) || {}).character, 32, nameOf(id))).join('') : ''}<span class="grow"><span class="mute">${esc(v.prompt)}</span><br><b>${v.winners.length ? listNames(v.winners) + (v.winners.length > 1 ? ' (tie)' : '') : 'Nobody'}</b></span></li>`).join('');
    return crown + `<section class="card"><ol class="board verdicts">${rows}</ol></section>`;
  }

  // ---- Trivia Escape (D36): rooms, Locks, ghosts, The Run ----
  // Local drafts for the open step: the code being typed, the letters tapped, The Run's taps.
  let esc$ = { key: '', code: '', tiles: [], wrong: false, sent: false, run: new Set() };
  function escFresh(r) {
    const q = r.question;
    const key = `${r.index}:${q.kind}:${q.type || ''}:${r.state === 'open'}`;
    if (esc$.key !== key) esc$ = { key, code: '', tiles: [], wrong: false, sent: false, run: new Set((r.yourAnswer && r.yourAnswer.picks) || []) };
  }
  /** A wrong order for an Unscramble Lock is refused: shake it off and let them try again. */
  // Fake Out (D41): what's typed in the clue box goes to the TV as a draft (not a clue), so it
  // counts if time runs out before it's sent. Sent a moment after typing stops.
  let draftTimer = null;
  let draftSentAt = 0;
  function saveDraft() {
    clearTimeout(draftTimer);
    draftTimer = setTimeout(() => {
      const r = state.game && state.game.round;
      if (!r || r.state !== 'open' || r.question.kind !== 'impclue') return;
      draftSentAt = Date.now();
      send({ t: 'answer', answer: { draft } });
    }, 400);
  }
  /** A draft that arrived just after the round closed: nothing to tell anyone. */
  function draftRefused(why) {
    return Date.now() - draftSentAt < 2000 && (why === 'WRONG_PHASE' || why === 'INVALID_ANSWER');
  }

  function escRefused() {
    const r = state.game && state.game.round;
    if (!r || r.question.kind !== 'lock' || r.question.type !== 'scramble' || !esc$.sent) return false;
    esc$.tiles = []; esc$.sent = false; esc$.wrong = true;
    render();
    return true;
  }
  const escMe = (g) => state.you.id;
  const isGhost = (g, id) => (g.escape.ghosts || []).includes(id);
  function lastLiving(g) {
    const e = g.escape;
    const living = g.players.filter((id) => !e.ghosts.includes(id) && !e.escaped.includes(id));
    return living.sort((a, b) => (e.positions[a] || 0) - (e.positions[b] || 0))[0];
  }
  /** Where you are in the corridor, in a line. */
  function escStatus(g) {
    const e = g.escape, me = escMe(g);
    const pos = e.positions[me] || 0;
    if (isGhost(g, me)) {
      const last = lastLiving(g);
      const gap = last ? Math.max(0, (e.positions[last] || 0) - pos) : 0;
      return `<p class="esc-status ghost">You're a ghost.${last ? ` Catch up with <b>${esc(nameOf(last))}</b> to come back${gap ? ` (${gap} step${gap === 1 ? '' : 's'} behind)` : ''}.` : ''}</p>`;
    }
    const room = e.rooms[Math.min(e.rooms.length - 1, Math.floor(pos / 3))];
    return `<p class="esc-status">Step <b>${pos}</b> of ${e.exit} · ${esc(room)}</p>`;
  }
  function escHead(r, label) {
    return `<div class="top"><span class="mute" style="font-weight:600">${esc(label)}</span>${r.state === 'open' ? timerChip(r) : ''}</div>`;
  }
  function escDriver(g, r, verb) {
    if (r.state === 'locked') return state.you.driving ? `<div class="drive"><p>You're driving</p>${btn(verb, 'reveal')}</div>` : `<p class="mute center">Waiting for ${esc(nameOf(g.driver))} to reveal it.</p>`;
    if (!state.you.driving) return `<p class="mute center">Waiting for ${esc(nameOf(g.driver))} to move on.</p>`;
    return `<div class="drive"><p>You're driving</p>${btn('Next', 'next')}${btn('End game now', 'end', 'text')}</div>`;
  }
  const RESULT_OK = '<svg class="result-icon" aria-hidden="true" viewBox="0 0 24 24" fill="none" stroke="#1b1530" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="10" fill="#c6f36b"/><path d="M7.5 12.5l3 3 6-6.5" stroke-width="2.4"/></svg>';
  const LOCK_ICON = '<svg class="esc-lock" aria-hidden="true" viewBox="0 0 100 120"><path d="M26 54V36a24 24 0 0 1 48 0v18" fill="none" stroke="#1b1530" stroke-width="10" stroke-linecap="round"/><rect x="10" y="52" width="80" height="62" rx="12" fill="#ff5d73" stroke="#1b1530" stroke-width="5"/><circle cx="50" cy="78" r="8" fill="#1b1530"/><path d="M50 82v14" stroke="#1b1530" stroke-width="7" stroke-linecap="round"/></svg>';
  const GHOST_ICON = '<svg class="esc-ghost" aria-hidden="true" viewBox="0 0 40 50"><path d="M4 47V20a16 16 0 0 1 32 0v27l-5-4-5 4-6-4-6 4-5-4z" fill="#fff" stroke="#1b1530" stroke-width="2.2" stroke-dasharray="4 3"/><circle cx="15" cy="22" r="2.6" fill="#1b1530"/><circle cx="25" cy="22" r="2.6" fill="#1b1530"/></svg>';
  const doorSvg = (n) => `<svg viewBox="0 0 120 190" aria-hidden="true"><rect x="6" y="20" width="108" height="168" rx="6" fill="#fff4d6" stroke="#1b1530" stroke-width="6"/><rect x="18" y="32" width="84" height="156" rx="3" fill="#ffb86b" stroke="#1b1530" stroke-width="6"/><circle cx="88" cy="112" r="7" fill="#ffd23f" stroke="#1b1530" stroke-width="4"/><text x="60" y="110" text-anchor="middle" font-family="Nunito" font-weight="900" font-size="52" fill="#1b1530">${n}</text></svg>`;

  /** A room's question: the usual four answers, under the room's name and where you stand. */
  function escQuestion(g, r) {
    const q = r.question;
    const me = escMe(g);
    const mine = r.yourAnswer ? r.yourAnswer.choice : null;
    const head = escHead(r, `${q.room} · room ${q.roomIndex + 1} of ${q.rooms}`);
    if (r.state === 'open') {
      const opts = q.options.map((label, i) => `<button type="button" class="option${mine === null ? '' : mine === i ? ' mine' : ' dim'}" style="background:${A.optionColor(i)}" data-act="pick" data-i="${i}" aria-pressed="${mine === i}">${A.optionShape(i, 30)}${esc(label)}</button>`).join('');
      const note = mine === null ? (isGhost(g, me) ? 'Ghosts answer too: a right one is a step forward.' : 'Get it wrong and you face a Lock.') : 'Locked in. Tap another to change it.';
      return head + escStatus(g) + `<h1 class="question">${esc(q.prompt)}</h1><div class="options">${opts}</div><p class="mute center">${note}</p>`;
    }
    if (r.state === 'locked') {
      const answer = mine === null ? '<p class="soft">You didn\'t answer this one.</p>' : `<div class="big-answer" style="background:${A.optionColor(mine)}">${A.optionShape(mine, 32)}${esc(q.options[mine])}</div>`;
      return head + `<div class="stack center grow" style="justify-content:center;gap:18px"><p class="eyebrow" style="color:var(--soft)">Your answer</p>${answer}<h1>Answers are in</h1></div>` + escDriver(g, r, 'Reveal the answer');
    }
    const right = mine === r.reveal.correct;
    const ghost = isGhost(g, me);
    const back = (g.escape.revived || []).includes(me);
    const [icon, title, line] = back ? [RESULT_OK, "You're back!", 'You caught up with the last one alive. Welcome back to life.']
      : right ? [RESULT_OK, 'Right! One step forward', ghost ? 'Keep going, ghost: catch up to come back.' : '']
      : ghost ? [GHOST_ICON, 'Not this time', 'Ghosts don\'t face Locks. Catch up to come back.']
      : [LOCK_ICON, "You're locked in!", 'A Lock is next. Beat it, or become a ghost.'];
    return head + `<div class="stack center grow" style="justify-content:center;gap:14px">${icon}<h1>${title}</h1>
      <p class="soft">The answer was <b>${esc(q.options[r.reveal.correct])}</b>.${line ? ' ' + line : ''}</p>${escStatus(g)}</div>` + escDriver(g, r);
  }

  /** A Lock: the one locked in plays it; in Pick a door the others set the trap. */
  function escLock(g, r) {
    escFresh(r);
    const q = r.question;
    const me = escMe(g);
    const locked = q.locked;
    const who = listNames(locked);
    const title = { door: 'Pick a door', code: 'Crack the code', scramble: 'Unscramble' }[q.type];
    const head = escHead(r, `${who}'s Lock · ${title}`);
    const mine = r.yourAnswer;
    if (r.state === 'open') {
      if (q.role === 'locked') {
        if (q.type === 'door') {
          const doors = [0, 1, 2].map((i) => `<button type="button" class="esc-door${mine && mine.door === i ? ' mine' : ''}" data-act="esc-door" data-i="${i}" aria-label="Door ${i + 1}" aria-pressed="${!!(mine && mine.door === i)}">${doorSvg(i + 1)}</button>`).join('');
          return head + `<div class="stack center">${LOCK_ICON}<h1>You're locked in!</h1><p class="soft">Pick a door. One is trapped: the others chose which.</p></div><div class="esc-doors">${doors}</div>
            <p class="mute center">${mine ? `Door ${mine.door + 1}. Tap another to change your mind.` : 'Choose quickly!'}</p>`;
        }
        if (q.type === 'code') {
          if (mine) return head + `<div class="stack center grow" style="justify-content:center;gap:14px">${LOCK_ICON}<h1>${Number(mine.number).toLocaleString()}</h1><p class="soft">Locked in. Did it open? Watch the TV.</p></div>`;
          const keys = ['1', '2', '3', '4', '5', '6', '7', '8', '9', 'del', '0', 'go'].map((k) => `<button type="button" class="esc-key${k === 'go' ? ' go' : ''}" data-act="esc-key" data-k="${k}" aria-label="${k === 'del' ? 'Delete' : k === 'go' ? 'Send' : k}">${k === 'del' ? '⌫' : k === 'go' ? '✓' : k}</button>`).join('');
          return head + `<h1 class="question">${esc(q.prompt)}</h1><div class="esc-display" aria-live="polite">${esc$.code ? Number(esc$.code).toLocaleString() : '&nbsp;'}</div><div class="esc-keys">${keys}</div><p class="mute center">Close enough opens the lock.</p>`;
        }
        if (mine && mine.solved) return head + `<div class="stack center grow" style="justify-content:center;gap:14px">${RESULT_OK}<h1>You cracked it!</h1><p class="soft">Waiting for the others.</p></div>`;
        const letters = q.letters.split('');
        const slots = letters.map((_, k) => {
          const t = esc$.tiles[k];
          return t === undefined ? '<span class="esc-slot"></span>' : `<button type="button" class="esc-slot full" data-act="esc-untile" data-i="${k}" aria-label="Take back ${letters[t]}">${letters[t]}</button>`;
        }).join('');
        const tiles = letters.map((ch, i) => `<button type="button" class="esc-tile${esc$.tiles.includes(i) ? ' used' : ''}" data-act="esc-tile" data-i="${i}" ${esc$.tiles.includes(i) ? 'disabled' : ''}>${ch}</button>`).join('');
        return head + `<div class="stack center"><h1>Unscramble it</h1><p class="soft">${esc(q.prompt)}</p></div><div class="esc-slots${esc$.wrong ? ' wrong' : ''}">${slots}</div><div class="esc-tiles">${tiles}</div>
          <p class="mute center">${esc$.wrong ? 'Not quite. Try again!' : 'Tap the letters in order. Tap a placed one to take it back.'}</p>`;
      }
      if (q.role === 'trap') {
        const doors = [0, 1, 2].map((i) => `<button type="button" class="esc-door trap${mine && mine.trap === i ? ' mine' : ''}" data-act="esc-trap" data-i="${i}" aria-label="Trap door ${i + 1}" aria-pressed="${!!(mine && mine.trap === i)}">${doorSvg(i + 1)}</button>`).join('');
        return head + `<div class="stack center"><h1>Set the trap</h1><p class="soft">${who} ${locked.length === 1 ? 'is' : 'are'} picking a door. Which one hides the trap?</p></div><div class="esc-doors">${doors}</div>
          <p class="mute center">${mine ? `You chose door ${mine.trap + 1}. ` : ''}Most votes wins. ${who} can't see this.</p>`;
      }
      return head + `<div class="stack center grow" style="justify-content:center;gap:14px">${LOCK_ICON}<h1>${who} ${locked.length === 1 ? 'is' : 'are'} locked in</h1><p class="soft">${q.type === 'code' ? 'They\'re cracking the code.' : 'They\'re unscrambling a word.'} Watch the TV.</p>${escStatus(g)}</div>`;
    }
    if (r.state === 'locked') return head + `<div class="stack center grow" style="justify-content:center;gap:14px">${LOCK_ICON}<h1>Time's up</h1></div>` + escDriver(g, r, 'Reveal the Lock');
    const rv = r.reveal;
    const passed = rv.passed.includes(me), failed = rv.failed.includes(me);
    const answer = q.type === 'door' ? `The trap was behind door ${rv.trapped + 1}.` : q.type === 'code' ? `The answer was ${Number(rv.answer).toLocaleString()}.` : `The word was ${esc(rv.word)}.`;
    const [icon, h] = passed ? [RESULT_OK, 'You broke free!'] : failed ? [GHOST_ICON, "You're a ghost"] : [LOCK_ICON, rv.failed.length ? `${listNames(rv.failed)} ${rv.failed.length === 1 ? 'is a ghost' : 'are ghosts'}` : `${who} broke free`];
    return head + `<div class="stack center grow" style="justify-content:center;gap:14px">${icon}<h1>${h}</h1><p class="soft">${answer}${failed ? ' Keep answering: catch up with the last one alive to come back.' : ''}</p>${escStatus(g)}</div>` + escDriver(g, r);
  }

  /** The Run: tap every right answer, then send. Right taps are steps forward, wrong ones back. */
  function escRun(g, r) {
    escFresh(r);
    const q = r.question;
    const me = escMe(g);
    const head = escHead(r, 'The Run');
    if (r.state === 'open') {
      const chips = q.options.map((label, i) => `<button type="button" class="esc-chip${esc$.run.has(i) ? ' on' : ''}" data-act="esc-run" data-i="${i}" aria-pressed="${esc$.run.has(i)}">${esc(label)}</button>`).join('');
      const sent = r.yourAnswer ? r.yourAnswer.picks.length : 0;
      return head + escStatus(g) + `<h1 class="question">${esc(q.prompt)}</h1><div class="esc-chips">${chips}</div>
        ${btn(sent ? `Sent ${sent}. Send again` : esc$.run.size ? `Run! (${esc$.run.size})` : 'Tap every right one', 'esc-run-go').replace('data-act="esc-run-go"', esc$.run.size ? 'data-act="esc-run-go"' : 'data-act="esc-run-go" disabled')}
        <p class="mute center">A wrong tap is a step back.${isGhost(g, me) ? ' Ghosts can\'t leave by the door.' : ''}</p>`;
    }
    if (r.state === 'locked') return head + `<div class="stack center grow" style="justify-content:center;gap:14px"><h1>Taps are in</h1></div>` + escDriver(g, r, 'Show the answers');
    const steps = (r.reveal.steps || {})[me];
    const out = (g.escape.escaped || []).includes(me);
    const right = new Set(r.reveal.correct);
    const chips = q.options.map((label, i) => `<span class="esc-chip${right.has(i) ? ' on' : ' off'}">${esc(label)}</span>`).join('');
    const title = out ? 'You escaped!' : steps === undefined ? 'No taps this time' : steps > 0 ? `${steps} step${steps === 1 ? '' : 's'} forward` : steps < 0 ? `${-steps} step${steps === -1 ? '' : 's'} back` : 'You stayed put';
    return head + `<div class="stack center grow" style="justify-content:center;gap:14px"><h1>${title}</h1><div class="esc-chips">${chips}</div>${out ? '' : escStatus(g)}</div>` + escDriver(g, r);
  }

  function driverNext(g, unit = 'round') {
    if (!state.you.driving) return `<p class="mute center">Waiting for ${esc(nameOf(g.driver))} to move on.</p>`;
    const last = g.round.index + 1 >= g.round.count;
    return `<div class="drive"><p>You're driving</p>${btn(last ? 'See the results' : `Next ${unit}`, 'next')}${last ? '' : btn('End game now', 'end', 'text')}</div>`;
  }

  function standings(g) {
    if (g.escape) {
      const e = g.escape;
      return e.standings.map((id, i) => {
        const label = e.escaped.includes(id) ? 'escaped!' : e.ghosts.includes(id) ? 'ghost' : `${e.exit - (e.positions[id] || 0)} to go`;
        return `<li><span class="rank">${i + 1}</span>${av((person(id) || {}).character, 32)}<span class="grow" style="font-weight:600">${esc(nameOf(id))}</span><span class="pts">${label}</span></li>`;
      }).join('');
    }
    const rows = Object.entries(g.scores).sort((a, b) => b[1] - a[1] || nameOf(a[0]).localeCompare(nameOf(b[0])));
    return rows.map(([id, pts], i) => `<li><span class="rank">${i + 1}</span>${av((person(id) || {}).character, 32)}<span class="grow" style="font-weight:600">${esc(nameOf(id))}</span><span class="pts">${pts}</span></li>`).join('');
  }

  function watching(g) {
    const why = state.you.watchReason;
    const title = why === 'full' ? 'This game is full' : why === 'late' ? "You're watching this one" : "You're watching";
    const sub = why === 'late' ? `${esc(g.title)} was already going when you arrived. You'll be asked to join the next game.`
      : why === 'full' ? `${esc(g.title)} has all the players it can take. You'll be asked first next time.`
      : `Following ${esc(g.title)} from the sidelines.`;
    const canJoin = g.phase === 'lobby' && g.players.length < g.range[1];
    const live = g.phase === 'round'
      ? `<div class="row" style="justify-content:space-between"><h2>${esc(g.title)}</h2><span class="mute" style="color:var(--mint);font-weight:600">Round ${g.round.index + 1} of ${g.round.count}</span></div><ol class="board">${standings(g)}</ol>`
      : `<h2>${esc(g.title)}</h2>${whoIsIn(g)}`;
    const tray = REACTIONS.map((e, i) => `<button type="button" class="reaction" data-act="react" data-i="${i}" aria-label="Send ${e}">${e}</button>`).join('');
    return top(`<span class="pill">${av(state.you.character, 28)}Watching</span>`) + `
      <div class="stack" style="margin-top:16px"><h1>${title}</h1><p class="soft">${sub}</p></div>
      <section class="card stack" aria-label="Live game">${live}</section>
      ${canJoin ? btn('Join in instead', 'in', 'ghost') : ''}
      <section class="stack" style="margin-top:auto" aria-label="Send a reaction"><p class="mute" style="font-weight:600">React on the TV</p><div class="reactions">${tray}</div></section>`;
  }

  function results(g) {
    const onlyVerdicts = g.verdicts && Object.values(g.scores).every((p) => p === 0);
    return top(myPill()) + `<div class="stack" style="margin-top:20px"><p class="eyebrow">${onlyVerdicts ? 'The verdicts' : 'Final results'}</p><h1>${esc(g.title)}</h1></div>
      ${onlyVerdicts ? verdicts(g) : `<section class="card"><ol class="board">${standings(g) || '<li class="mute">No scores in this one.</li>'}</ol></section>${g.verdicts ? verdicts(g) : ''}`}
      <p class="mute center" style="margin-top:auto">The TV picks what's next.</p>`;
  }

  // ---- join: the character picker (D23) ----
  function showJoin(editing) {
    if (screen === 'join' && picker) return; // keep the picker's live state
    screen = 'join';
    const prev = (me && me.character) || {};
    const shapes = A.SHAPES, faces = A.FACES;
    const any = (xs) => Math.floor(Math.random() * xs.length);
    picker = {
      color: prev.color || Object.keys(A.COLORS)[any(Object.keys(A.COLORS))],
      shape: Math.max(0, shapes.indexOf(prev.shape || shapes[any(shapes)])),
      face: Math.max(0, faces.indexOf(prev.face || 'happy')),
      editing: !!editing,
    };
    const swatches = Object.keys(A.COLORS).map((c) => `<button type="button" class="swatch" style="background:${A.COLORS[c]}" data-color="${c}" aria-label="${A.COLOR_NAMES[c]}"></button>`).join('');
    app.innerHTML = top(`<button type="button" class="pill" data-act="shuffle" style="padding:10px 16px">Surprise me</button>`) + `
      <div class="stage" id="stage" aria-label="Your character">
        <div class="reel v" id="shapes"></div><div class="reel h" id="faces"></div>
        <div class="hint" id="hint"><span>&#8597; shape</span><span class="mute">·</span><span>&#8596; face</span></div>
        <button type="button" class="sr" data-act="shape-1">Previous shape</button><button type="button" class="sr" data-act="shape+1">Next shape</button>
        <button type="button" class="sr" data-act="face-1">Previous face</button><button type="button" class="sr" data-act="face+1">Next face</button>
      </div>
      <label class="sr" for="name">Your name</label>
      <input class="name" id="name" maxlength="16" autocomplete="nickname" placeholder="Your name" value="${esc((me && me.name) || '')}">
      <div class="stack"><p class="mute" style="font-weight:600">Colour</p><div class="swatches">${swatches}</div></div>
      <button type="button" class="btn" data-act="join" style="margin-top:auto">${picker.editing ? 'Save' : "That's me, join"}</button>`;
    drawReels(0, null, false);
    wireStage();
  }

  const STEP = 140;
  function drawReels(d, axis, anim) {
    if (!picker) return;
    const shapes = A.SHAPES, faces = A.FACES;
    const wrap = (i, n) => ((i % n) + n) % n;
    const near = (pos) => Math.min(Math.abs(pos) / STEP, 1);
    const ch = { color: picker.color, shape: shapes[picker.shape], face: faces[picker.face] };
    const sEl = document.getElementById('shapes'), fEl = document.getElementById('faces');
    sEl.classList.toggle('anim', anim); fEl.classList.toggle('anim', anim);
    sEl.innerHTML = [-2, -1, 0, 1, 2].map((k) => {
      const pos = k * STEP + (axis === 'y' ? d : 0);
      return `<div style="transform:translateY(${pos}px) scale(${1 - 0.32 * near(pos)});opacity:${1 - 0.4 * near(pos)}">${A.avatar({ color: ch.color, shape: shapes[wrap(picker.shape + k, shapes.length)] }, 130, 'shape')}</div>`;
    }).join('');
    fEl.innerHTML = [-2, -1, 0, 1, 2].map((k) => {
      const pos = k * STEP + (axis === 'x' ? d : 0);
      const ink = '#0b0a1f';
      return `<div style="transform:translateX(${pos}px) scale(${1 - 0.32 * near(pos)});opacity:${1 - 0.3 * near(pos)}">${A.avatar({ face: faces[wrap(picker.face + k, faces.length)] }, 130, 'face', ink)}</div>`;
    }).join('');
    document.querySelectorAll('.swatch').forEach((b) => b.setAttribute('aria-pressed', String(b.dataset.color === picker.color)));
    document.documentElement.style.setProperty('--me', A.COLORS[picker.color]);
  }

  let busy = false;
  function commit(axis, dir) {
    if (busy || !picker) return;
    busy = true;
    document.getElementById('hint').classList.add('gone');
    drawReels(-dir * STEP, axis, true);
    setTimeout(() => {
      if (picker) {
        const n = axis === 'y' ? A.SHAPES.length : A.FACES.length;
        const key = axis === 'y' ? 'shape' : 'face';
        picker[key] = (((picker[key] + dir) % n) + n) % n;
        drawReels(0, null, false);
      }
      busy = false;
    }, 240);
  }

  function wireStage() {
    const stage = document.getElementById('stage');
    let p = null;
    stage.addEventListener('pointerdown', (e) => {
      if (busy || e.target.closest('button')) return;
      p = { x: e.clientX, y: e.clientY, axis: null };
      stage.setPointerCapture(e.pointerId);
    });
    stage.addEventListener('pointermove', (e) => {
      if (!p) return;
      const dx = e.clientX - p.x, dy = e.clientY - p.y;
      if (!p.axis && Math.max(Math.abs(dx), Math.abs(dy)) > 8) {
        p.axis = Math.abs(dy) > Math.abs(dx) ? 'y' : 'x';
        document.getElementById('hint').classList.add('gone');
      }
      if (p.axis) drawReels(p.axis === 'y' ? dy : dx, p.axis, false);
    });
    const end = (e) => {
      if (!p) return;
      const q = p; p = null;
      if (!q.axis) {
        const r = stage.getBoundingClientRect();
        const rx = e.clientX - r.left, ry = e.clientY - r.top;
        if (ry < 60) commit('y', -1); else if (ry > r.height - 60) commit('y', 1);
        else if (rx < 60) commit('x', -1); else if (rx > r.width - 60) commit('x', 1);
        return;
      }
      const dist = q.axis === 'y' ? e.clientY - q.y : e.clientX - q.x;
      if (Math.abs(dist) > STEP * 0.3) commit(q.axis, dist < 0 ? 1 : -1);
      else drawReels(0, q.axis, true);
    };
    stage.addEventListener('pointerup', end);
    stage.addEventListener('pointercancel', () => { if (p) { p = null; drawReels(0, null, true); } });
  }

  // ---- actions ----
  app.addEventListener('click', (e) => {
    const b = e.target.closest('button');
    if (!b || b.disabled) return;
    if (b.dataset.color && picker) { picker.color = b.dataset.color; drawReels(0, null, false); return; }
    const act = b.dataset.act;
    const i = Number(b.dataset.i);
    switch (act) {
      case 'join': {
        const name = document.getElementById('name').value.trim();
        if (!name) { toast('Pick a name first.'); document.getElementById('name').focus(); return; }
        const character = { color: picker.color, shape: A.SHAPES[picker.shape], face: A.FACES[picker.face] };
        me = { name, character };
        store.set(me);
        picker = null;
        screen = '';
        joining = true;
        send({ t: 'join', name, character });
        if (state.you) render();
        return;
      }
      case 'shuffle':
        picker.color = Object.keys(A.COLORS)[Math.floor(Math.random() * 6)];
        picker.shape = Math.floor(Math.random() * A.SHAPES.length);
        picker.face = Math.floor(Math.random() * A.FACES.length);
        drawReels(0, null, false);
        return;
      case 'shape-1': return commit('y', -1);
      case 'shape+1': return commit('y', 1);
      case 'face-1': return commit('x', -1);
      case 'face+1': return commit('x', 1);
      case 'edit': screen = ''; picker = null; return showJoin(true);
      case 'in': return send({ t: 'optIn', playing: true });
      case 'watch': return send({ t: 'optIn', playing: false });
      case 'start': return send({ t: 'start' });
      case 'pick': return send({ t: 'answer', answer: { choice: i } });
      case 'vote': return send({ t: 'answer', answer: { choice: b.dataset.id } });
      case 'send': {
        const text = (document.getElementById('answer').value || '').trim();
        if (!text) { toast('Type something first.'); return; }
        draft = ''; editing = false;
        send({ t: 'answer', answer: { text } });
        document.getElementById('answer').blur();
        return;
      }
      case 'edit-answer': editing = true; draft = ''; fillDraft = {}; screen = ''; render(); { const a = document.querySelector('.typing-input'); if (a) a.focus(); } return;
      case 'send-fill': {
        const values = {};
        for (const el of document.querySelectorAll('[data-blank]')) {
          const v = el.value.trim();
          if (!v) { toast('Fill every blank first.'); el.focus(); return; }
          values[el.dataset.blank] = v;
        }
        fillDraft = {}; editing = false;
        send({ t: 'answer', answer: { values } });
        if (document.activeElement) document.activeElement.blur();
        return;
      }
      case 'send-prompts': {
        const texts = [];
        for (const el of document.querySelectorAll('[data-blank]')) {
          const v = el.value.trim();
          if (!v) { toast(texts.length || document.querySelectorAll('[data-blank]').length > 1 ? 'Fill in every prompt first.' : 'Type something first.'); el.focus(); return; }
          texts.push(v);
        }
        fillDraft = {}; editing = false;
        send({ t: 'answer', answer: { texts } });
        if (document.activeElement) document.activeElement.blur();
        return;
      }
      case 'hu': case 'flag': return send({ t: 'answer', answer: { [b.dataset.v]: true } });
      case 'pad-ink': case 'pad-thick': case 'pad-undo': case 'pad-clear': return padTool(act, i);
      case 'cat': {
        const chosen = new Set(state.game.chosen || []);
        const c = b.dataset.c;
        if (chosen.has(c)) {
          if (chosen.size === 1) { toast('At least one category stays on.'); return; }
          chosen.delete(c);
        } else chosen.add(c);
        return send({ t: 'categories', categories: state.game.categories.filter((x) => chosen.has(x)) });
      }
      case 'pic-pick': return send({ t: 'answer', answer: { pick: i } });
      case 'tel-vote': return send({ t: 'answer', answer: { vote: i } });
      case 'tel-more': suggestAt += 3; render(); return;
      case 'tel-suggest': {
        draft = b.dataset.t;
        const box = document.getElementById('answer');
        if (box) box.value = draft;
        return;
      }
      case 'yn': {
        const votes = Object.assign({}, (state.game.round.yourAnswer && state.game.round.yourAnswer.votes) || {});
        votes[i] = b.dataset.v;
        return send({ t: 'answer', answer: { votes } });
      }
      case 'esc-door': return send({ t: 'answer', answer: { door: i } });
      case 'esc-trap': return send({ t: 'answer', answer: { trap: i } });
      case 'esc-key': {
        const k = b.dataset.k;
        if (k === 'del') esc$.code = esc$.code.slice(0, -1);
        else if (k === 'go') { if (esc$.code) send({ t: 'answer', answer: { number: Number(esc$.code) } }); return; }
        else if (esc$.code.length < 9) esc$.code = (esc$.code === '0' ? '' : esc$.code) + k;
        render(); return;
      }
      case 'esc-tile': {
        if (esc$.tiles.includes(i)) return;
        esc$.tiles.push(i); esc$.wrong = false;
        const q = state.game.round.question;
        if (esc$.tiles.length === q.letters.length) { esc$.sent = true; send({ t: 'answer', answer: { text: esc$.tiles.map((t) => q.letters[t]).join('') } }); }
        render(); return;
      }
      case 'esc-untile': esc$.tiles.splice(i, 1); render(); return;
      case 'esc-run': {
        const picks = esc$.run;
        if (picks.has(i)) picks.delete(i); else picks.add(i);
        render(); return;
      }
      case 'esc-run-go': if (esc$.run.size) send({ t: 'answer', answer: { picks: [...esc$.run].sort((a, b2) => a - b2) } }); return;
      case 'reveal': return send({ t: 'reveal' });
      case 'next': return send({ t: 'next' });
      case 'end': return send({ t: 'end' });
      case 'tray': trayOpen = !trayOpen; render(); return;
      case 'react': {
        send({ t: 'react', emoji: REACTIONS[i] });
        const fly = document.createElement('span');
        fly.className = 'fly';
        fly.textContent = REACTIONS[i];
        fly.style.left = `${b.offsetLeft + b.offsetWidth / 2 - 20}px`;
        b.parentElement.appendChild(fly);
        setTimeout(() => fly.remove(), 1150);
        return;
      }
    }
  });
  app.addEventListener('input', (e) => {
    if (e.target.dataset && e.target.dataset.blank) {
      fillDraft[e.target.dataset.blank] = e.target.value;
      const preview = app.querySelector('.dilemma .filled');
      if (preview) preview.textContent = e.target.value || '___';
      return;
    }
    if (e.target.dataset && e.target.dataset.dial !== undefined) {
      dial = { key: typingKey(state.game), value: Number(e.target.value) };
      const pin = app.querySelector('.scale .pin.me');
      if (pin) pin.style.left = `${dial.value}%`;
      return;
    }
    if (e.target.id !== 'answer') return;
    draft = e.target.value;
    if (e.target.dataset.draft) saveDraft();
    const count = document.getElementById('count');
    if (count) count.textContent = `${draft.length} / ${e.target.maxLength}`;
  });
  // Wavelength: the dial is saved when you let go (and can be moved again until time runs out).
  app.addEventListener('change', (e) => {
    if (!e.target.dataset || e.target.dataset.dial === undefined) return;
    send({ t: 'answer', answer: { dial: Number(e.target.value) } });
    // The screen doesn't redraw while the dial has focus, so say so here.
    const note = app.querySelector('.dial-note');
    if (note) note.textContent = 'Saved. Move it until time runs out.';
  });
  app.addEventListener('keydown', (e) => {
    if (e.key === 'Enter' && e.target.id === 'name') app.querySelector('[data-act="join"]').click();
  });

  function tickTimers() {
    const now = Date.now() + clockOffset;
    document.querySelectorAll('[data-deadline]').forEach((el) => {
      el.textContent = `${Math.max(0, Math.ceil((Number(el.dataset.deadline) - now) / 1000))} s`;
    });
    buzzNearTheEnd(now);
  }

  // ---- buzzes (D43): the phone vibrates when it's your turn, and near the end if you haven't answered ----
  // (Android phones; iPhones' browsers can't vibrate.)
  function buzz(pattern) { try { if (navigator.vibrate) navigator.vibrate(pattern); } catch (e) { /* not allowed yet */ } }
  /** It's you the game is waiting on: your drawing, your hot seat, your clue, your Lock. */
  function myTurn(g, you) {
    const r = g && g.phase === 'round' && g.round;
    if (!r || r.state !== 'open' || !you || you.role !== 'player') return false;
    const q = r.question, me = you.id;
    return (q.kind === 'pictionary' && q.drawer === me) || (q.kind === 'headsup' && q.seat === me)
      || (q.kind === 'wavelength' && q.giver === me) || (q.kind === 'lock' && q.role === 'locked');
  }
  let wasMyTurn = false;
  function buzzOnTurn(g, you) {
    const turn = myTurn(g, you);
    if (turn && !wasMyTurn) buzz([220]);
    wasMyTurn = turn;
  }
  let buzzedFor = 0;
  function buzzNearTheEnd(now) {
    const g = state && state.game, r = g && g.phase === 'round' && g.round;
    if (!r || r.state !== 'open' || !r.deadline || !state.you || state.you.role !== 'player' || r.yourAnswer) return;
    const left = r.deadline - now;
    if (left > 0 && left <= 5000 && buzzedFor !== r.deadline) { buzzedFor = r.deadline; buzz([90, 70, 90]); }
  }
  setInterval(tickTimers, 250);

  // Before the first state arrives, show the join screen if we don't know this phone yet.
  if (!me) { state = { here: [], game: null, you: null }; showJoin(); }
  else app.innerHTML = '<p class="pad soft">Connecting to the TV…</p>';
  connect();
})();
