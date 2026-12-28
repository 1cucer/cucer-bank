/*
 * The first page. One account becomes a thread, the thread becomes 2,000 futures, and a payment brings down those that
 * cannot bear it. The figures come from the Kotlin engine; this file only draws them and listens to the visitor.
 */
"use strict";
const el = (id) => document.getElementById(id);
const calm = matchMedia("(prefers-reduced-motion: reduce)").matches;
/** The invented purchases that the app offers in its demo. */
const IDEAS = [["Weekend in Lisbon", 420], ["Camera lens", 890], ["Course fee", 1500]];
/**
 * Where things lie on the page, in pixels, set by layout(): the horizon, the first and the last day, the highest line,
 * and the whole picture, which reaches below the words so that what falls can fall all the way down.
 */
const at = { horizon: 1, left: 0, right: 1, roof: 0, width: 1, height: 1 };
/** How long a falling future glows, in seconds. */
const FALL = 2.4;
/** Pieces that every falling future breaks into. */
const PIECES = 14;

const ease = (t) => (t <= 0 ? 0 : t >= 1 ? 1 : t * t * (3 - 2 * t));
const euros = (n) => "€" + Math.round(n).toLocaleString("en-US");

/** The graphics card's part: every line of every future, and the pieces of those that fall. */
const SHARED = `#version 300 es
precision highp float; precision highp sampler2D;
uniform sampler2D money;   // one row for each future, one column for each day, in euros
uniform sampler2D middle;  // the middle future, day after day
uniform sampler2D fate;    // for each future: falls or not, since when, the day it crosses zero
uniform float days, spread, edge, paid, payday, top, now;
uniform vec4 room;         // horizon, first day, last day and highest line, as shares of the picture
float rand(float n) { return fract(sin(n * 78.233) * 43758.5453); }
// The balance of a future on a day. It opens out of the middle future, starting at the sun.
float balance(int future, int day) {
  float own = texelFetch(money, ivec2(day, future), 0).r, mid = texelFetch(middle, ivec2(day, 0), 0).r;
  float open = smoothstep(0.0, 1.0, spread * 2.0 - float(day) / days);
  return mix(mid, own, open) - paid * clamp(float(day) - payday + 1.0, 0.0, 1.0);
}
vec2 place(float day, float euros) {
  return vec2(mix(room.y, room.z, day / days), room.x - euros / top * (room.x - room.w));
}
vec4 clip(vec2 p) { return vec4(p.x * 2.0 - 1.0, 1.0 - p.y * 2.0, 0.0, 1.0); }
`;
const LINES = SHARED + `
flat out float sunk; out vec2 at;
void main() {
  int width = int(days) + 1, future = gl_VertexID / width, day = gl_VertexID % width;
  vec4 f = texelFetch(fate, ivec2(future, 0), 0);
  float turn = clamp((now - f.g) / 0.35, 0.0, 1.0);
  sunk = mix(1.0 - f.r, f.r, turn);
  at = place(float(day), balance(future, day));
  gl_Position = clip(at);
}`;
const LINE_COLOUR = `#version 300 es
precision highp float;
uniform float edge, strength; uniform vec4 room; flat in float sunk; in vec2 at; out vec4 colour;
void main() {
  if (at.x > edge) discard;
  bool below = at.y > room.x;
  vec4 hope = vec4(1.0, 0.945, 0.91, 0.17), doomed = below ? vec4(0.95, 0.08, 0.1, 0.42) : vec4(0.157, 0.012, 0.012, 0.3);
  colour = mix(hope, doomed, sunk);
  // Far below zero the lines fade, because the words stand there.
  colour.a *= strength * (below ? 1.0 - smoothstep(0.05, 0.16, at.y - room.x) : 1.0);
  colour.rgb *= colour.a;
}`;
const EMBERS = SHARED + `
uniform float dot; out float glow;
void main() {
  int future = gl_VertexID / ${PIECES}, piece = gl_VertexID % ${PIECES};
  vec4 f = texelFetch(fate, ivec2(future, 0), 0);
  float seed = float(gl_VertexID), t = now - f.g - rand(seed + 3.0) * 0.5;
  glow = 0.0; gl_PointSize = 0.0; gl_Position = vec4(2.0);
  if (f.r < 0.5 || t < 0.0 || t > ${FALL.toFixed(1)}) return;
  // Each piece starts on the line, on a day around the one on which its future crosses zero.
  float day = clamp(f.b + (rand(seed) - 0.6) * 14.0, 0.0, days);
  vec2 p = place(day, balance(future, int(day)));
  p.x += (rand(seed + 1.0) - 0.4) * 0.05 * t;
  p.y += -0.07 * rand(seed + 2.0) * t + (0.05 + 0.09 * rand(seed + 4.0)) * t * t;
  float life = 1.0 - t / ${FALL.toFixed(1)};
  glow = life * life;
  gl_PointSize = dot * (0.5 + 1.6 * pow(rand(seed + 5.0), 3.0)) * (0.5 + 0.5 * life);
  gl_Position = clip(p);
}`;
const EMBER_COLOUR = `#version 300 es
precision highp float; in float glow; out vec4 colour;
void main() {
  float r = length(gl_PointCoord - 0.5) * 2.0, a = glow * 0.8 * (1.0 - smoothstep(0.35, 1.0, r));
  colour = vec4(mix(vec3(0.95, 0.09, 0.08), vec3(1.0, 0.8, 0.68), glow * glow) * a, a * 0.8);
}`;
const THREAD = SHARED + `
uniform vec2 size; uniform float bold; out float x;
void main() {
  int day = gl_VertexID / 2, last = int(days); float side = float(gl_VertexID % 2) * 2.0 - 1.0;
  #define P(d) (place(float(d), texelFetch(middle, ivec2(d, 0), 0).r - paid * clamp(float(d) - payday + 1.0, 0.0, 1.0)) * size)
  vec2 along = normalize(P(min(day + 1, last)) - P(max(day - 1, 0))), p = P(day) + vec2(-along.y, along.x) * side * bold;
  x = p.x / size.x; gl_Position = clip(p / size);
}`;
const THREAD_COLOUR = `#version 300 es
precision highp float; uniform float edge; in float x; out vec4 colour;
void main() { if (x > edge) discard; colour = vec4(1.0); }`;

/** Draws with WebGL. Throws when the browser has none, and the plain picture is used instead. */
function graphics(canvas, data) {
  const gl = canvas.getContext("webgl2", { alpha: false, antialias: true, powerPreference: "high-performance", preserveDrawingBuffer: false });
  if (!gl) throw new Error("no WebGL 2");
  const program = (vertex, fragment) => {
    const p = gl.createProgram();
    for (const [kind, text] of [[gl.VERTEX_SHADER, vertex], [gl.FRAGMENT_SHADER, fragment]]) {
      const shader = gl.createShader(kind);
      gl.shaderSource(shader, text); gl.compileShader(shader); gl.attachShader(p, shader);
      if (!gl.getShaderParameter(shader, gl.COMPILE_STATUS)) throw new Error(gl.getShaderInfoLog(shader));
    }
    gl.linkProgram(p);
    if (!gl.getProgramParameter(p, gl.LINK_STATUS)) throw new Error(gl.getProgramInfoLog(p));
    const places = {};
    return { p, set: (name) => (places[name] ??= gl.getUniformLocation(p, name)) };
  };
  const texture = (unit, width, height, inside, format, values) => {
    gl.activeTexture(gl.TEXTURE0 + unit); gl.bindTexture(gl.TEXTURE_2D, gl.createTexture());
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.NEAREST); gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.NEAREST);
    gl.texImage2D(gl.TEXTURE_2D, 0, inside, width, height, 0, format, gl.FLOAT, values);
  };
  const width = data.days + 1;
  texture(0, width, data.count, gl.R32F, gl.RED, data.balances);
  texture(1, width, 1, gl.R32F, gl.RED, data.middle);
  texture(2, data.count, 1, gl.RGBA32F, gl.RGBA, data.fate);
  const lines = program(LINES, LINE_COLOUR), embers = program(EMBERS, EMBER_COLOUR), thread = program(THREAD, THREAD_COLOUR);
  // Two ends for every day of every future.
  const ends = new Uint32Array(data.count * data.days * 2);
  for (let f = 0, i = 0; f < data.count; f++) for (let d = 0; d < data.days; d++) { ends[i++] = f * width + d; ends[i++] = f * width + d + 1; }
  gl.bindVertexArray(gl.createVertexArray());
  gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, gl.createBuffer()); gl.bufferData(gl.ELEMENT_ARRAY_BUFFER, ends, gl.STATIC_DRAW);
  gl.enable(gl.BLEND); gl.blendFunc(gl.ONE, gl.ONE_MINUS_SRC_ALPHA);
  const use = (it, s) => {
    gl.useProgram(it.p);
    gl.uniform1i(it.set("money"), 0); gl.uniform1i(it.set("middle"), 1); gl.uniform1i(it.set("fate"), 2);
    for (const name of ["spread", "edge", "paid", "payday", "now"]) gl.uniform1f(it.set(name), s[name]);
    gl.uniform4f(it.set("room"), at.horizon / at.height, at.left / at.width, at.right / at.width, at.roof / at.height);
    gl.uniform1f(it.set("days"), data.days); gl.uniform1f(it.set("top"), data.top);
  };
  return {
    /** Sends the fate of the futures to the card after it changed. */
    judge() { gl.activeTexture(gl.TEXTURE2); gl.texSubImage2D(gl.TEXTURE_2D, 0, 0, 0, data.count, 1, gl.RGBA, gl.FLOAT, data.fate); },
    draw(s, shown) {
      const w = canvas.width, h = canvas.height, ground = Math.round(h * (1 - at.horizon / at.height)), scale = s.scale;
      gl.viewport(0, 0, w, h);
      gl.clearColor(0.859, 0.071, 0.09, 1); gl.clear(gl.COLOR_BUFFER_BIT);
      gl.enable(gl.SCISSOR_TEST); gl.scissor(0, 0, w, ground); gl.clearColor(0.102, 0.043, 0.035, 1); gl.clear(gl.COLOR_BUFFER_BIT); gl.disable(gl.SCISSOR_TEST);
      if (s.spread > 0) {
        use(lines, s);
        gl.uniform1f(lines.set("strength"), Math.min(1, s.spread * 3) * (data.count / shown) ** 0.5);
        gl.drawElements(gl.LINES, shown * data.days * 2, gl.UNSIGNED_INT, 0);
        if (s.now < s.burning) { use(embers, s); gl.uniform1f(embers.set("dot"), 3 * scale); gl.drawArrays(gl.POINTS, 0, shown * PIECES); }
      }
      use(thread, s);
      gl.uniform2f(thread.set("size"), w, h); gl.uniform1f(thread.set("bold"), 1.3 * scale);
      gl.drawArrays(gl.TRIANGLE_STRIP, 0, width * 2);
    },
  };
}

/** The same picture without a graphics card: fewer lines, and none of them break. */
function plain(canvas, data) {
  const pen = canvas.getContext("2d"), width = data.days + 1;
  return {
    judge() {},
    draw(s) {
      const w = canvas.width, h = canvas.height, X = (d) => (at.left + (at.right - at.left) * d / data.days) * s.scale;
      const Y = (e, d) => (at.horizon - (e - (d >= s.payday ? s.paid : 0)) / data.top * (at.horizon - at.roof)) * s.scale;
      pen.fillStyle = "#db1217"; pen.fillRect(0, 0, w, h); pen.fillStyle = "#1a0b09"; pen.fillRect(0, at.horizon * s.scale, w, h);
      const line = (value) => { pen.beginPath(); for (let d = 0; d < width; d++) pen.lineTo(X(d), Y(value(d), d)); pen.stroke(); };
      if (s.spread > 0) for (let f = 0; f < 200; f++) {
        pen.strokeStyle = data.fate[4 * f] ? "rgba(140,8,10,.8)" : "rgba(255,241,232,.45)";
        line((d) => data.balances[f * width + d]);
      }
      pen.strokeStyle = "#fff"; pen.lineWidth = 2.6 * s.scale; line((d) => data.middle[d]); pen.lineWidth = 1;
    },
  };
}

// Where the visitor came from. It is taken out of the address at once, so that a copied or reloaded page has none.
const came = redThread.takeFrom(location.href);
if (came.from !== null) history.replaceState(history.state, "", came.address);

/** Shows the family line and says whether the visitor came from another product of the house. Without the file there is neither. */
async function meetFamily() {
  try {
    const family = await (await fetch("family.json")).json();
    const horizon = () => el("sky").getBoundingClientRect().top + at.horizon;
    redThread.show(family, el("family"), { development: ["localhost", "127.0.0.1"].includes(location.hostname), calm, horizon });
    return !calm && redThread.isKnown(family, came.from);
  } catch (reason) {
    console.info("No family line:", reason.message);
    return false;
  }
}

/** Starts once the engine is there. */
async function start() {
  const [engine, isGuest] = await Promise.all([globalThis.launch, meetFamily()]);
  // Another day can be named in the address, so that a picture can be made again exactly as it was.
  const asked = /^(\d{4})-(\d\d)-(\d\d)$/.exec(new URLSearchParams(location.search).get("on") ?? "");
  const today = asked ? new Date(+asked[1], asked[2] - 1, +asked[3]) : new Date();
  engine.begin(today.getFullYear(), today.getMonth() + 1, today.getDate());

  const count = engine.count(), days = engine.days(), lastDay = engine.lastDay(), width = days + 1;
  const bands = engine.bands(), balances = engine.balances();
  const middle = new Float32Array(width);
  for (let d = 0; d < width; d++) middle[d] = bands[3 * d + 1];
  // The richest day of all futures touches the roof, so no line ever runs through the heading.
  const top = balances.reduce((most, euros) => Math.max(most, euros), 500);
  // For each future: does it fall, since when, on which day it first is below zero, and one place that stays free.
  const fate = new Float32Array(count * 4).fill(0);
  for (let f = 0; f < count; f++) fate[4 * f + 1] = -9;
  const data = { count, days, balances, middle, top, fate };

  let canvas = el("futures"), painter;
  try { painter = graphics(canvas, data); } catch (reason) {
    console.info("Drawing without WebGL:", reason.message);
    const fresh = canvas.cloneNode(); canvas.replaceWith(fresh); canvas = fresh; painter = plain(canvas, data);
  }

  // What is drawn. "Wanted" is where the visitor or the opening wants it, and the picture follows a little behind.
  const s = { spread: 0, edge: 0, paid: 0, payday: 0, now: 0, burning: 0, scale: 1 };
  const wanted = { price: 0, day: 0 };
  let sunk = 0, said = 0, shown = count, opening = !calm, clock = null, awaited = isGuest, busy = 0, slow = 0;
  const flags = new Float32Array(count);
  const date = (day) => new Date(today.getFullYear(), today.getMonth(), today.getDate() + day);
  const spoken = (day) => (day === 0 ? "today" : "on " + date(day).toLocaleDateString("en-GB", { day: "numeric", month: "long" }));

  /** Asks the engine which futures fall, and lets those that are new begin to. */
  function judge() {
    const price = wanted.price, day = wanted.day;
    sunk = engine.sinking(price, day, flags);
    let changed = 0;
    for (let f = 0; f < count; f++) if (fate[4 * f] !== flags[f]) changed++;
    // Many at once come down one after the other. A few follow the finger at once.
    const over = calm ? 0 : Math.min(0.9, changed / 900);
    for (let f = 0; f < count; f++) {
      if (fate[4 * f] === flags[f]) continue;
      fate[4 * f] = flags[f];
      let cross = 0;
      if (flags[f]) while (cross < days && balances[f * width + cross] - (cross >= day ? price : 0) >= 0) cross++;
      fate[4 * f + 1] = s.now + (((f * 7919) % 1000) / 1000) * over;
      fate[4 * f + 2] = cross;
    }
    if (changed) s.burning = s.now + over + FALL + 0.3;
    painter.judge();
    wake();
  }

  /** Puts the same price and day into the controls and the words. */
  function speak(story) {
    const { price, day } = wanted;
    el("price").value = price; el("price").style.setProperty("--at", price / 30 + "%"); el("amount").textContent = euros(price);
    el("story").textContent = story ?? (price ? `Pay ${euros(price)} ${spoken(day)}.` : "Pay nothing extra.");
    el("what").textContent = sunk === 1 ? `of ${count.toLocaleString("en-US")} futures falls below zero` : `of ${count.toLocaleString("en-US")} futures fall below zero`;
    const sun = el("sun");
    sun.setAttribute("aria-valuemax", lastDay); sun.setAttribute("aria-valuenow", day);
    sun.setAttribute("aria-valuetext", date(day).toLocaleDateString("en-GB", { day: "numeric", month: "long" }));
    for (const idea of el("ideas").children) idea.setAttribute("aria-pressed", String(+idea.value === price));
    const good = price ? engine.goodDay(price) : 0;
    el("safe").disabled = !price || good === day || good < 0;
    el("safe").textContent = good < 0 ? "No good day in sight" : price && good === day ? "This day is fine" : "Find a good day";
  }
  function change(price, day, story) { wanted.price = price; wanted.day = Math.max(0, Math.min(lastDay, Math.round(day))); judge(); speak(story); }

  /** The visitor takes over. What is left of the opening is skipped. */
  function yours() {
    if (!opening && document.body.classList.contains("yours")) return;
    opening = false; s.spread = 1; s.edge = 1.1;
    document.body.classList.add("yours");
  }

  // The opening, step by step: from which second on, and what happens then.
  const LENS = 890, better = engine.goodDay(LENS);
  const steps = [
    [1.5, () => { el("story").textContent = "One account. Its next five months, simulated"; el("what").textContent = "times"; }],
    [4.6, () => change(LENS, 0, `Buy a ${euros(LENS)} camera lens today.`)],
    [8.6, () => { if (better > 0) change(LENS, better, `Wait until ${spoken(better).replace("on ", "")}.`); }],
    [11.6, () => { yours(); speak(); }],
  ];

  function layout() {
    const sky = el("sky"), page = document.querySelector("main"), dpr = Math.min(devicePixelRatio || 1, 2);
    at.width = page.clientWidth; at.height = page.clientHeight; at.horizon = Math.round(sky.clientHeight * 0.88);
    at.left = Math.max(at.width * 0.05, el("sun").clientWidth / 2 + 8); at.right = at.width * 0.97; at.roof = el("top").offsetHeight + 8;
    s.scale = dpr; canvas.width = Math.round(at.width * dpr); canvas.height = Math.round(at.height * dpr);
    const marks = el("marks"); marks.textContent = "";
    const put = (text, style, name) => { const m = document.createElement("span"); m.innerHTML = "<b></b>"; m.firstChild.textContent = text; m.className = name; Object.assign(m.style, style); marks.append(m); };
    let free = 0;
    for (let d = 1; d < days; d++) {
      if (date(d).getDate() !== 1) continue;
      const x = at.left + (at.right - at.left) * d / days;
      if (x < free || x > at.width - 44) continue;
      put(date(d).toLocaleDateString("en-GB", { month: "short" }), { left: x + "px", top: at.horizon + "px" }, "month");
      free = x + 56;
    }
    wake();
  }

  /** Where the sun stands on the sky, in pixels. */
  function sunPlace() {
    const day = Math.min(s.payday, days - 1), d0 = Math.floor(day);
    const money = middle[d0] + (middle[d0 + 1] - middle[d0]) * (day - d0) - s.paid;
    return { x: at.left + (at.right - at.left) * day / days, y: Math.max(at.roof, Math.min(at.horizon + 20, at.horizon - money / top * (at.horizon - at.roof))) };
  }

  function frame(time) {
    // The spark of another product is still on its way. The account begins where it lands.
    if (awaited) { painter.draw(s, shown); busy = 0; clock = null; return; }
    clock ??= time - 16;
    const step = Math.min(0.1, (time - clock) / 1000); clock = time;
    s.now += step;
    if (opening) {
      s.edge = 0.03 + 1.05 * ease(s.now / 1.4);
      s.spread = ease((s.now - 1.5) / 2.4);
      while (opening && steps.length && s.now >= steps[0][0]) steps.shift()[1]();
    }
    // The picture goes most of the remaining way in every tenth of a second, whatever the frame rate.
    const near = calm ? 1 : 1 - Math.exp(-step * (opening ? 5 : 16));
    s.paid += (wanted.price - s.paid) * near; s.payday += (wanted.day - s.payday) * near;
    if (Math.abs(wanted.price - s.paid) < 0.5) s.paid = wanted.price;
    if (Math.abs(wanted.day - s.payday) < 0.01) s.payday = wanted.day;
    const target = opening && s.now < 4.6 ? (s.now < 1.5 ? 1 : 1 + (count - 1) * ease((s.now - 1.5) / 2.2)) : sunk;
    said += (target - said) * (calm || (opening && s.now < 4.6) ? 1 : 1 - Math.exp(-step * 9));
    if (Math.abs(target - said) < 0.6) said = target;
    el("number").textContent = Math.round(said).toLocaleString("en-US");
    painter.draw(s, shown);

    // The sun stands on the middle future, on the day of the payment.
    const { x, y } = sunPlace();
    el("sun").style.visibility = "visible";
    el("sun").style.transform = `translate(${x}px, ${y}px)`;

    // Where the device cannot keep up, fewer lines are drawn. The figures always use all of them.
    if (s.spread === 1 && step > 0.03) slow++; else if (slow) slow -= 0.5;
    if (slow > 20 && shown > 500) { shown = Math.round(shown / 2); slow = 0; }
    // Nothing moves any more, so nothing is drawn until something changes.
    const moving = opening || s.now < s.burning || s.paid !== wanted.price || s.payday !== wanted.day || said !== target;
    busy = moving ? 3 : busy - 1;
    if (busy > 0) requestAnimationFrame(frame); else clock = null;
  }
  function wake() { if (busy <= 0) { busy = 3; requestAnimationFrame(frame); } else busy = 3; }

  // What the visitor can do.
  for (const [name, price] of IDEAS) {
    const button = document.createElement("button");
    button.type = "button"; button.value = price; button.textContent = name; button.title = euros(price);
    button.onclick = () => { yours(); change(price, wanted.day); };
    el("ideas").append(button);
  }
  el("price").oninput = (event) => { yours(); change(+event.target.value, wanted.day); };
  el("safe").onclick = () => { yours(); const good = engine.goodDay(wanted.price); if (good >= 0) change(wanted.price, good); };
  el("try").onsubmit = (event) => event.preventDefault();
  const drag = (event) => {
    yours(); change(wanted.price || LENS, (event.clientX - at.left) / (at.right - at.left) * days);
  };
  el("sky").onpointerdown = (event) => { if (event.target.closest("a") || event.button) return; el("sky").setPointerCapture(event.pointerId); drag(event); };
  el("sky").onpointermove = (event) => { if (el("sky").hasPointerCapture(event.pointerId)) drag(event); };
  el("sun").onkeydown = (event) => {
    const move = { ArrowRight: 1, ArrowUp: 1, ArrowLeft: -1, ArrowDown: -1, PageUp: 7, PageDown: -7, Home: -days, End: days }[event.key];
    if (!move) return;
    event.preventDefault(); yours(); change(wanted.price || LENS, wanted.day + move);
  };
  const watch = new ResizeObserver(layout); watch.observe(el("sky")); watch.observe(document.querySelector("main"));
  if (calm) { yours(); change(LENS, 0); } else speak("One account."), el("what").textContent = "possible future";
  layout();
  if (awaited) {
    const sky = el("sky").getBoundingClientRect(), sun = sunPlace();
    await redThread.arrive({ x: sky.left + sun.x, y: sky.top + sun.y }, sky.top + at.horizon);
    awaited = false; wake();
  }
}
if (window.engineReady) start(); else addEventListener("engine", start, { once: true });
