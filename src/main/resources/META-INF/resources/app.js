const $ = id => document.getElementById(id);
const COLUMNS = 8, ROWS = 5, CELL = .5;
let socket, race = null, picture = null, camera = null, curve = [], ends = null;
const send = text => { if (socket?.readyState === WebSocket.OPEN) socket.send(text); };
const hint = text => { if (text) $('hint').textContent = text; $('hint').className = text ? '' : 'gone'; };
const fit = canvas => { const r = canvas.getBoundingClientRect(), d = Math.min(2, devicePixelRatio), w = Math.round(r.width * d), h = Math.round(r.height * d); if (canvas.width !== w || canvas.height !== h) { canvas.width = w; canvas.height = h; } const pen = canvas.getContext('2d'); pen.setTransform(d, 0, 0, d, 0, 0); return [pen, r.width, r.height]; };

// the stage: old generations at the back, the newest in front
const hill = x => race.hills * (1 - Math.cos(1.1 * x));
const runner = i => { const size = 2 * race.points + race.muscles, at = i * size; return {point: p => [picture.numbers[at + 2 * p], picture.numbers[at + 2 * p + 1]], muscle: m => picture.numbers[at + 2 * race.points + m]}; };
const middle = r => { let sum = 0; for (let p = 0; p < race.points; p++) sum += r.point(p)[0]; return sum / race.points; };
const mix = (a, b, t) => a.map((v, i) => Math.round(v + (b[i] - v) * t));
let lanes = [];
function stage() {
  requestAnimationFrame(stage);
  const [pen, w, h] = fit($('stage'));
  const sky = pen.createLinearGradient(0, 0, 0, h); sky.addColorStop(0, '#121a33'); sky.addColorStop(.45, '#33324f'); sky.addColorStop(.62, '#7a4c56'); pen.fillStyle = sky; pen.fillRect(0, 0, w, h);
  if (!race || !picture) return;
  const count = race.generations.length, all = race.generations.map((_, i) => runner(i)), far = all.map(middle);
  const lead = Math.max(...far), scale = Math.min(w / 12, h / 5.8), view = w / scale;
  const goal = Math.max(view * .3, lead - view * .22); camera = camera === null ? goal : camera + (goal - camera) * .08;
  pen.fillStyle = '#ffd9a0'; pen.beginPath(); pen.arc(w * .78, h * .3, h * .07, 0, 7); pen.fill();
  for (const [part, height, colour] of [[.06, .19, '#4a3a55'], [.14, .1, '#3a2f49']]) { // mountains go by slowly
    pen.fillStyle = colour; pen.beginPath(); pen.moveTo(0, h);
    for (let x = 0; x <= w; x += 6) { const u = x / scale + camera * part + part * 90; pen.lineTo(x, h * .56 - h * height * (.5 + .3 * Math.sin(u * .9) + .2 * Math.sin(u * 2.3 + 1))); } pen.lineTo(w, h); pen.fill();
  }
  lanes = []; const labels = [];
  for (let i = 0; i < count; i++) {
    const t = count > 1 ? i / (count - 1) : 1, s = scale * (.72 + .28 * t), y0 = h * (.6 + .3 * t), X = x => w / 2 + (x - camera) * s, Y = y => y0 - y * s;
    const ground = mix([52, 46, 66], [30, 34, 48], t); pen.fillStyle = `rgb(${ground})`; pen.beginPath(); pen.moveTo(0, h); const left = camera - w / 2 / s, right = camera + w / 2 / s;
    for (let x = left; x <= right + .1; x += race.hills ? .1 : right - left) pen.lineTo(X(x), Y(hill(x))); pen.lineTo(w, h); pen.fill();
    pen.strokeStyle = `rgba(255,255,255,${.12 + .1 * t})`; pen.lineWidth = 1; pen.fillStyle = `rgba(255,255,255,${.25 + .3 * t})`; pen.font = `${11 + 2 * t}px system-ui`; pen.textAlign = 'center';
    for (let m = Math.ceil(left); m <= right; m++) { const five = m % 5 === 0; pen.beginPath(); pen.moveTo(X(m), Y(hill(m)) + 1); pen.lineTo(X(m), Y(hill(m)) + (five ? 9 : 4)); pen.stroke(); if (five && i === count - 1) pen.fillText(`${m} m`, X(m), Y(hill(m)) + 23); }
    const r = all[i], fade = .5 + .5 * t; lanes.push({X, Y, s, r, i});
    pen.fillStyle = `rgba(0,0,0,.28)`; pen.beginPath(); pen.ellipse(X(far[i]), Y(hill(far[i])) + 3, 1.3 * s, .1 * s, 0, 0, 7); pen.fill();
    pen.lineJoin = 'round'; pen.lineWidth = .07 * s; let top = null;
    for (const [a, b, c, d, muscle] of race.cells) {
      const corners = [a, b, d, c].map(p => r.point(p)), pull = muscle < 0 ? 0 : r.muscle(muscle);
      const colour = muscle < 0 ? [143, 184, 201] : pull < 0 ? mix([232, 116, 78], [255, 66, 48], -pull) : mix([232, 116, 78], [255, 205, 130], pull);
      pen.fillStyle = pen.strokeStyle = `rgb(${mix([70, 60, 84], colour, fade)})`; pen.beginPath(); corners.forEach(([x, y], k) => pen[k ? 'lineTo' : 'moveTo'](X(x), Y(y))); pen.closePath(); pen.fill(); pen.stroke();
      pen.strokeStyle = 'rgba(20,14,24,.25)'; pen.lineWidth = .025 * s; pen.stroke(); pen.lineWidth = .07 * s;
      const q = race.start?.get(b) ?? 0; if (!top || q > top[0]) top = [q, corners];
    }
    if (top) { // an eye in the cell at the front of the top row
      const [p, q, u, v] = top[1], at = (x, y) => [0, 1].map(k => (1 - y) * ((1 - x) * p[k] + x * q[k]) + y * ((1 - x) * v[k] + x * u[k])), eye = at(.62, .58), look = at(.72, .56);
      pen.fillStyle = '#fff'; pen.beginPath(); pen.arc(X(eye[0]), Y(eye[1]), .13 * s, 0, 7); pen.fill(); pen.fillStyle = '#17131d'; pen.beginPath(); pen.arc(X(look[0]), Y(look[1]), .065 * s, 0, 7); pen.fill();
    }
    const generation = race.generations[i], label = generation === 1 ? 'first generation' : i === count - 1 ? `generation ${generation}, the newest` : `generation ${generation}`, inside = far[i] > left + 1;
    const high = Math.max(...race.cells.flatMap(c => c.slice(0, 4)).map(p => r.point(p)[1]));
    labels.push({t, inside, text: `${inside ? '' : '◀ '}${label}: ${(far[i] - race.middle).toFixed(1)} m`, x: inside ? X(far[i]) : 12, y: inside ? Y(high) - 12 : Y(.25)});
  }
  const drawn = [];
  for (const {t, inside, text, x, y} of labels.reverse()) { // the newest first; older ones only where there is room
    pen.fillStyle = `rgba(255,255,255,${.6 + .4 * t})`; pen.font = `600 ${12 + 3 * t}px system-ui`; pen.textAlign = inside ? 'center' : 'left';
    const wide = pen.measureText(text).width, from = inside ? x - wide / 2 : x; if (drawn.some(d => Math.abs(d.y - y) < 19 && from < d.to && from + wide > d.from)) continue;
    drawn.push({from, to: from + wide, y}); pen.shadowColor = '#000a'; pen.shadowBlur = 5; pen.fillText(text, x, y); pen.shadowBlur = 0;
  }
}
requestAnimationFrame(stage);

// drag a creature to push it
let grabbed = null;
const at = e => { const r = $('stage').getBoundingClientRect(); return [e.clientX - r.left, e.clientY - r.top]; };
$('stage').onpointerdown = e => {
  const [x, y] = at(e); let best = [90, null];
  for (const lane of lanes) for (let p = 0; p < race.points; p++) { const [u, v] = lane.r.point(p), d = Math.hypot(lane.X(u) - x, lane.Y(v) - y); if (d <= best[0]) best = [d, lane]; }
  if (best[1]) { grabbed = {lane: best[1].i, x, y}; $('stage').setPointerCapture(e.pointerId); hint(''); }
};
$('stage').onpointermove = e => {
  if (!grabbed) return; const lane = lanes[grabbed.lane]; if (!lane) return; const [x, y] = at(e), dx = (x - grabbed.x) / lane.s, dy = (grabbed.y - y) / lane.s;
  if (Math.hypot(dx, dy) < .03) return;
  send(`push ${grabbed.lane} ${(camera + (x - $('stage').clientWidth / 2) / lane.s).toFixed(2)} ${((lane.Y(0) - y) / lane.s).toFixed(2)} ${(dx * 7).toFixed(2)} ${(dy * 7).toFixed(2)}`); grabbed.x = x; grabbed.y = y;
};
$('stage').onpointerup = $('stage').onpointercancel = () => { grabbed = null; };

function charts() {
  const [pen, w, h] = fit($('curve')); pen.clearRect(0, 0, w, h); pen.font = '12px system-ui';
  const most = Math.max(5, ...curve.map(c => c.best)), Y = v => h - 18 - Math.max(0, v) / most * (h - 28), last = Math.max(20, curve.at(-1)?.seconds ?? 0), X = s => 34 + s / last * (w - 44);
  for (let k = 0; k <= 2; k++) { const v = most * k / 2; pen.strokeStyle = '#2b3440'; pen.beginPath(); pen.moveTo(34, Y(v)); pen.lineTo(w, Y(v)); pen.stroke(); pen.fillStyle = '#9aa7b5'; pen.fillText(`${v.toFixed(0)} m`, 0, Y(v) + 4); }
  pen.fillText('0 s', 34, h - 2); pen.textAlign = 'right'; pen.fillText(`${last.toFixed(0)} s of learning`, w - 4, h - 2);
  for (const [key, colour] of [['best', '#ff9d5c80'], ['mean', '#ff9d5c']]) { pen.strokeStyle = colour; pen.lineWidth = 2; pen.beginPath(); curve.forEach((c, i) => pen[i ? 'lineTo' : 'moveTo'](X(c.seconds), Y(c[key]))); pen.stroke(); }
  const now = curve.at(-1); $('learned').textContent = now ? `Generation ${now.generation}: ${now.mean.toFixed(1)} m on average, ${now.best.toFixed(1)} m the best` : '';
  const [dots, a, b] = fit($('ends')); dots.clearRect(0, 0, a, b); if (!ends) return; dots.font = '12px system-ui'; dots.textAlign = 'center';
  const end = Math.max(20, Math.min(100, ends.findLastIndex(n => n > 0) + 4)), top = Math.max(...ends), bar = (a - 10) / end;
  for (let i = 0; i < end; i++) { if (ends[i]) { dots.fillStyle = `hsl(${12 + 28 * i / end} 100% 66%)`; const q = Math.max(2, ends[i] / top * (b - 26)); dots.fillRect(5 + i * bar, b - 18 - q, Math.max(1, bar - 2), q); } if ((i - 10) % 10 === 0) { dots.fillStyle = '#9aa7b5'; dots.fillText(`${(i - 10) / 2} m`, 5 + i * bar, b - 2); } }
}
const forget = () => { curve = []; ends = null; charts(); };

// bodies
const BODIES = {Dog: 'SSSSS/MMMMM/M...M/M...M', Worm: 'MMMMMMM', Table: 'SSSSSS/M.MM.M/M.MM.M', Giraffe: '...SS/...S/MMMM/M..M/M..M', Block: 'MMM/MSM/MMM'};
let cells = Array.from({length: ROWS}, () => Array(COLUMNS).fill('.')), paint = 'M', painting = false;
const boxes = cells.map((row, r) => row.map((_, c) => { const i = document.createElement('i'); i.dataset.at = `${r} ${c}`; $('cells').append(i); return i; }));
const drawCells = () => cells.forEach((row, r) => row.forEach((kind, c) => { boxes[r][c].className = kind; }));
const text = () => { const rows = cells.map(row => row.join('')).filter((_, r) => cells.slice(0, r + 1).some(x => x.some(k => k !== '.'))); while (rows.length && !/[SM]/.test(rows.at(-1))) rows.pop(); return rows.map(r => r.replace(/\.+$/, '') || '.').join('/'); };
let born = '';
const birth = () => { const body = text(); if (body === born) return; if (!body.includes('M')) { hint('Without a muscle it cannot move'); return; } if (!whole()) { hint('All cells must touch: this would fall apart'); return; } born = body; hint(''); send(`body ${body}`); forget(); document.querySelectorAll('#bodies button').forEach(b => { b.ariaPressed = String(BODIES[b.textContent] === body); }); };
const whole = () => { // are all cells connected?
  const left = new Set(); cells.forEach((row, r) => row.forEach((k, c) => { if (k !== '.') left.add(r * 10 + c); })); const next = [[...left][0]]; left.delete(next[0]);
  while (next.length) { const n = next.pop(); for (const d of [-10, 10, -1, 1]) if (left.delete(n + d)) next.push(n + d); } return left.size === 0;
};
const put = body => { const rows = body.split('/'); cells = cells.map((row, r) => row.map((_, c) => rows[r - (ROWS - rows.length)]?.[c] ?? '.')); drawCells(); };
for (const name in BODIES) { const b = document.createElement('button'); b.textContent = name; b.ariaPressed = String(name === 'Dog'); b.onclick = () => { put(BODIES[name]); birth(); }; $('bodies').append(b); }
put(BODIES.Dog); born = text();
const touch = e => { const box = document.elementFromPoint(e.clientX, e.clientY); if (!box?.dataset.at) return; const [r, c] = box.dataset.at.split(' '); cells[r][c] = paint; drawCells(); };
$('cells').onpointerdown = e => { painting = true; touch(e); e.preventDefault(); }; addEventListener('pointermove', e => { if (painting) touch(e); }); addEventListener('pointerup', () => { if (painting) { painting = false; birth(); } });
document.querySelectorAll('[data-paint]').forEach(b => { b.onclick = () => { paint = b.dataset.paint; document.querySelectorAll('[data-paint]').forEach(o => { o.ariaPressed = String(o === b); }); }; });
document.querySelectorAll('[data-world]').forEach(b => { b.onclick = () => { send(`world ${b.dataset.world}`); document.querySelectorAll('[data-world]').forEach(o => { o.ariaPressed = String(o === b); }); hint('Another world: what they learned may not help here. Watch'); setTimeout(() => hint(''), 5000); }; });
$('race').onclick = () => send('race'); $('forget').onclick = () => { send('forget'); forget(); };
$('pause').onclick = () => { const on = $('pause').ariaPressed !== 'true'; $('pause').ariaPressed = String(on); send(`pause ${on ? 1 : 0}`); };

let started = false, ready = false;
async function facts() {
  const server = await (await fetch('/api/server')).json(), s = ms => (ms / 1000).toFixed(2);
  started = server.gpuMillis > 0;
  $('server-facts').textContent = `Java ${server.java}, page after ${s(server.startMillis)} s, ${started ? `GPU after ${s(server.gpuMillis)} s` : 'GPU starting'}, ${server.aotCache ? 'with' : 'without'} Leyden AOT cache`;
  return server;
}
function hear(news) {
  if (news.type === 'race') {
    race = news; picture = null; camera = null; race.start = null;
  } else { if (curve.length && news.generation <= curve.at(-1).generation) curve = []; curve.push(news); if (curve.length > 1200) curve.shift(); ends = news.ends; charts(); }
}
function see(data) {
  if (!race || new DataView(data).getInt32(0, true) !== race.race) return;
  picture = {numbers: new Float32Array(data, 8)};
  if (!race.start) { const r = runner(0); race.start = new Map(); for (let p = 0; p < race.points; p++) { const [x, y] = r.point(p); race.start.set(p, x + 100 * Math.round(y / CELL)); } race.middle = middle(r); }
}
function connect() {
  socket = new WebSocket(`${location.protocol === 'https:' ? 'wss' : 'ws'}://${location.host}/nursery`); socket.binaryType = 'arraybuffer';
  socket.onopen = async () => { const {version} = await facts(); $('server').className = 'server'; $('server-name').textContent = `Quarkus ${version} is running`; };
  socket.onmessage = ({data}) => { if (typeof data === 'string') hear(JSON.parse(data)); else see(data); };
  socket.onclose = () => { started = ready = false; $('server').className = 'server down'; $('server-name').textContent = 'Quarkus has stopped'; $('server-facts').textContent = 'waiting for it to come back'; $('speed').textContent = ''; setTimeout(connect, 1500); };
}
connect(); charts();
setInterval(async () => {
  if (socket.readyState !== WebSocket.OPEN) return;
  try {
    if (!started) await facts();
    const s = await (await fetch('/api/status')).json();
    if (s.ready && !ready) { ready = true; hint('Drag a creature to push it'); setTimeout(() => hint(''), 7000); }
    if (s.problem) hint(`It cannot run here: ${s.problem}`);
    $('speed').textContent = s.ready && s.millis ? `${s.creatures.toLocaleString('en')} lives of 6 s in ${Math.round(s.millis)} ms on the ${s.device}` : '';
  } catch { /* the socket tells when the server is gone */ }
}, 500);

const escape = s => s.replace(/[&<>]/g, c => ({'&': '&amp;', '<': '&lt;', '>': '&gt;'})[c]);
const highlight = text => escape(text).replace(
  /(\/\*[\s\S]*?\*\/|\/\/.*)|("[^"\n]*")|(@\w+)|\b(static|final|void|float|double|int|long|for|while|if|else|return|new|var|private|char|byte|boolean|class|extends)\b|\b(\d[\w.]*)/g,
  (all, comment, string, annotation, keyword) => `<span class="${comment ? 'c' : string || annotation ? 'a' : keyword ? 'k' : 'n'}">${all}</span>`);
let code;
const select = tab => { document.querySelectorAll('[data-tab]').forEach(b => { b.ariaSelected = String(b.dataset.tab === tab); }); $('code').innerHTML = highlight(code[tab]); $('code').scrollTop = 0; };
document.querySelectorAll('[data-tab]').forEach(b => { b.onclick = () => select(b.dataset.tab); });
$('show').onclick = async () => { const on = $('show').ariaPressed !== 'true'; $('show').ariaPressed = String(on); if (on) { code = await (await fetch('/api/code')).json(); select('life'); } $('panel').hidden = !on; };
