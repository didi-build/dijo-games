// Test helper, linked into every Doot page by the TV server: follows the look chosen on the
// phone page (/__tv/) without reloading, and shows an FPS meter when asked.
(() => {
  const theme = document.getElementById('dijo-theme')
  const noBlur = document.getElementById('dijo-noblur')
  let meter = null
  let raf = 0

  function startMeter() {
    if (meter) return
    meter = document.createElement('div')
    meter.style.cssText = 'position:fixed;top:6px;left:50%;transform:translateX(-50%);z-index:2147483647;' +
      'font:600 14px/1 ui-monospace,monospace;color:#fff;background:rgba(0,0,0,.72);padding:6px 10px;' +
      'border-radius:8px;pointer-events:none'
    meter.textContent = '… fps'
    document.documentElement.appendChild(meter)
    let frames = 0, worst = 0, last = performance.now(), start = last
    const tick = (t) => {
      const gap = t - last
      last = t; frames++
      if (gap > worst) worst = gap
      if (t - start >= 1000) {
        meter.textContent = `${Math.round((frames * 1000) / (t - start))} fps · worst ${Math.round(worst)} ms`
        frames = 0; worst = 0; start = t
      }
      raf = requestAnimationFrame(tick)
    }
    raf = requestAnimationFrame(tick)
  }

  function stopMeter() {
    if (!meter) return
    cancelAnimationFrame(raf)
    meter.remove()
    meter = null
  }

  function apply(state) {
    if (theme) theme.media = state.look === 'off' ? 'not all' : 'all'
    if (noBlur) noBlur.media = state.look === 'noblur' ? 'all' : 'not all'
    if (state.fps) startMeter(); else stopMeter()
  }

  async function poll() {
    try { apply(await (await fetch('/__tv/look', { cache: 'no-store' })).json()) } catch (_) { /* server busy or gone */ }
    setTimeout(poll, 2000)
  }

  if (document.currentScript && document.currentScript.dataset.fps === 'true') startMeter()
  poll()
})()
