// These are recordings. No live model calls are made by the website.
const paper = $('#paper')
const ctx = paper.getContext('2d')
const pen = $('.tip')
const control = $('#play-ink')
const progress = $('#scrub')
const count = $('#count')
const colors = ['#352737', '#f75d38', '#ed9e1b', '#269c78', '#387bdc', '#8d59cf', '#ea5684', '#fff']
const distance = (a,b) => Math.hypot(a.x - b.x, a.y - b.y)
const limit = (v,max = 1) => Math.max(0, Math.min(max, v))

// Match the app's cubics, brush pressure, and pen lifts.
function stroke([color, width, ...pairs]) {
  const pts = Array.from({length: pairs.length / 2}, (_,i) => ({x: pairs[i*2], y: pairs[i*2+1]}))
  const start = pts[0]
  const end = pts.at(-1)
  const loop = pts.length > 3 && distance(start,end) === 0
  const curve = document.createElementNS(svgNS, 'path')
  let d = 'M' + start.x + ' ' + start.y
  pts.slice(1).forEach((b, i) => {
    const a = pts[i]
    const before = pts[i-1] || (loop ? pts.at(-2) : a)
    const after = pts[i+2] || (loop ? pts[1] : b)
    const length = distance(a,b)
    if (!length) return
    const c = (p,q,r,axis) => limit(p[axis] + (q[axis]-p[axis] + (p[axis]-r[axis]) * length / Math.max(1,distance(p,r))) / 6, 100)
    d += ' C' + [c(a,b,before,'x'), c(a,b,before,'y'), c(b,a,after,'x'), c(b,a,after,'y'), b.x, b.y].join(' ')
  })
  curve.setAttribute('d', d)
  const length = curve.getTotalLength()
  const size = .24 + .17 * width
  const samples = Math.max(20, Math.min(768, Math.round(length*2.2)))
  const edges = Array.from({length:samples + 1}, (_,i) => {
    const t = i / samples
    const point = curve.getPointAtLength(length*t)
    const from = curve.getPointAtLength(Math.max(0,length*t-.035))
    const to = curve.getPointAtLength(Math.min(length,length*t+.035))
    const d = distance(from,to) || 1
    const dx = (to.x-from.x) / d
    const dy = (to.y-from.y) / d
    const k = Math.min(8*t, 5*(1-t), 1)
    const taper = loop ? 1 : .26 + .74*k*k*(3-2*k)
    const radius = size * taper * (.77 + .21*Math.abs(dy) + .11*Math.sin(2*Math.PI*t))
    return {x: point.x, y: point.y, r:radius, dx: -dy*radius, dy: dx*radius}
  })
  function trace(t) {
    const last = Math.round(samples*t)
    const p = edges[last]
    const path = new Path2D()
    path.moveTo(edges[0].x, edges[0].y)
    for (const e of edges.slice(0,last+1)) path.lineTo(e.x-e.dx,e.y-e.dy)
    path.quadraticCurveTo(p.x + p.dy*1.5,p.y-p.dx*1.5,p.x+p.dx,p.y+p.dy)
    for (const e of edges.slice(0,last+1).reverse()) path.lineTo(e.x+e.dx,e.y+e.dy)
    path.closePath()
    if (!length) path.arc(start.x,start.y,size*(.25+.95*t),0,2*Math.PI)
    return path
  }
  const finished = trace(1)
  return {
    start, end, duration: Math.min(1680,108+5.2*length+8*pts.length),
    show(t) {
      ctx.fillStyle = colors[color]
      if (t > 0) ctx.fill(t >= 1 ? finished : trace(t))
      return edges[Math.round(samples*t)]
    }
  }
}

let lines = []
let duration = 0
let elapsed = 0
let tick = 0
let last = 0
let inkVisible = false
let resumeInk = true
let requested = 0

function showTime(ms) {
  elapsed = Math.min(ms,duration)
  ctx.setTransform(1,0,0,1,0,0)
  ctx.clearRect(0,0,paper.width,paper.height)
  const unit = paper.width * .0085
  ctx.setTransform(unit,0,0,unit,paper.width*.075,paper.width*.075)
  let drawn = 0
  let nib
  let lift = 0
  for (const line of lines) {
    if (elapsed < line.begins) {
      const from = lines[drawn-1]?.end || line.start
      const f = 1 - limit((line.begins - elapsed) / line.travel)
      const eased = f*f*(3-2*f)
      lift = Math.sin(Math.PI*f)
      nib = {
        x: from.x + (line.start.x - from.x)*eased,
        y: from.y + (line.start.y - from.y)*eased - 3*lift
      }
      break
    }
    const t = limit((elapsed - line.begins) / line.duration)
    nib = line.show(t - .084*Math.sin(2*Math.PI*t))
    drawn++
    if (t < 1) break
  }
  pen.style.display = nib && elapsed > 0 && elapsed < duration ? 'block' : 'none'
  if (nib) {
    pen.style.left = (7.5+nib.x*.85) + '%'
    pen.style.top = (7.5+nib.y*.85) + '%'
    pen.style.transform = `translate(-8.8%,-8.8%) rotate(${-5-13*lift}deg) scale(${1+.17*lift})`
  }
  progress.value = Math.round(1000*elapsed/duration)
  const label = drawn + ' / ' + lines.length
  if (count.textContent !== label) {
    count.textContent = label
    progress.setAttribute('aria-valuetext', drawn + ' of ' + lines.length + ' strokes')
  }
}

function pauseInk() {
  cancelAnimationFrame(tick)
  tick = 0
  resumeInk = false
  if (elapsed >= duration) icon(control,'replay','Replay drawing')
  else icon(control,'play','Continue drawing')
}

function paintFrame(now) {
  showTime(elapsed + Math.min(75,now - last))
  last = now
  if (elapsed < duration) tick = requestAnimationFrame(paintFrame)
  else pauseInk()
}

function startInk() {
  if (!lines.length || tick) return
  resumeInk = false
  if (elapsed >= duration) showTime(0)
  last = performance.now()
  icon(control,'pause','Pause drawing')
  tick = requestAnimationFrame(paintFrame)
}

async function selectArt(button, reveal) {
  const token = ++requested
  pauseInk()
  try {
    const response = await fetch('assets/' + button.dataset.art + '.json')
    if (!response.ok) throw Error()
    const {draw} = await response.json()
    if (token !== requested) return
    choose(button)
    lines = draw.map(stroke)
    duration = 0
    lines.forEach((line,i) => {
      line.travel = i ? Math.min(240, 72 + distance(lines[i-1].end,line.start)*2.8) : 170
      line.begins = duration + line.travel
      duration = line.begins + line.duration
    })
    paper.setAttribute('aria-label',button.dataset.alt)
    $('.draw-words .aside').textContent = 'Drag to replay the strokes from the phone recording.'
    showTime(duration)
    pauseInk()
    resumeInk = !reduced.matches
    if (reveal && !inkVisible) paper.scrollIntoView({block:'center'})
    if (inkVisible && resumeInk) startInk()
  } catch {
    if (token === requested) $('.draw-words .aside').textContent = 'Couldn’t load the sketch. Tap its name to retry.'
  }
}

for (const button of all('[data-art]')) button.addEventListener('click', () => selectArt(button,true))
control.addEventListener('click', () => {
  if (tick) return pauseInk()
  if (!inkVisible) paper.scrollIntoView({block:'center'})
  startInk()
})
progress.addEventListener('input', () => {
  if (!duration) return
  showTime(progress.valueAsNumber * duration / 1000)
  pauseInk()
})
watch(paper,.45, visible => {
  inkVisible = visible
  if (!visible && tick) {
    pauseInk()
    resumeInk = true
  } else if (visible && resumeInk && !reduced.matches) startInk()
})
reduced.addEventListener('change', () => {
  if (!reduced.matches) return
  if (lines.length) showTime(duration)
  pauseInk()
})
selectArt($('[data-art]'),false)
