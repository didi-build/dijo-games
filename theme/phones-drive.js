// Phones run the game (D19). Linked by the TV server into Doot's host pages only: once the
// lobby appears, tick Doot's own "Let the first to join drive" box, so the first player to join
// gets the host controls (Start, Open voting, Reveal, Next round) on their phone and the TV
// remote is only needed to pick a game. Doot itself is unchanged; this is the same click a
// person would make. Ticked once per page: if someone unticks it, that choice stands.
(() => {
  const LABEL = 'Let the first to join drive'
  const find = () =>
    document.querySelector('label.cohost-first input[type="checkbox"]') ||
    [...document.querySelectorAll('label')].find((l) => l.textContent.trim() === LABEL)?.querySelector('input[type="checkbox"]')

  let done = false
  const tick = () => {
    if (done) return
    const box = find()
    if (!box) return
    done = true
    observer.disconnect()
    if (!box.checked) box.click()   // fires Doot's own change handler
  }
  const observer = new MutationObserver(tick)
  observer.observe(document.documentElement, { childList: true, subtree: true })
  tick()
  setTimeout(() => observer.disconnect(), 120000)   // the lobby never showed up: stop watching
})()
