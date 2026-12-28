/*
 * The way to the other products of the House of Cucer and back: the family line at the foot of the page, and the red
 * thread that runs from one product to the next. A link carries one word, the name of the product it was pressed in.
 * The addresses are in family.json, which is the same file that the app uses.
 */
"use strict";
{
  const HERE = "bank";
  /** The lengths, in milliseconds, and the height of the crossing are the same in every product of the house. */
  const LEAVE = 420, ARRIVE = 480, SIGN = 160, HEIGHT = 0.62;
  const RED = "#ff3b3b";

  /**
   * The products in their order, each with the address that works for the person who looks, or without one. What works
   * only on the computer of the makers is left out, except in development. A page cannot tell which apps are
   * installed, so it leads to pages only.
   */
  function nodes(family, development) {
    return family.products.map(({ id, name, line, web }) => {
      const works = id !== HERE && web && (web.reach === "public" || (development && web.reach === "local"));
      if (!works) return { name, line, here: id === HERE, link: null };
      const address = new URL(web.url);
      address.searchParams.set("from", HERE);
      return { name, line, here: false, link: address.href };
    });
  }

  /** Splits an address into the product somebody came from, or null, and the same address without that word. */
  function takeFrom(href) {
    const address = new URL(href), from = address.searchParams.get("from");
    address.searchParams.delete("from");
    return { from, address: address.href };
  }

  /** Whether a name from an address is another product of the family. Everything else is ignored. */
  const isKnown = (family, from) => from !== HERE && family.products.some((product) => product.id === from);

  /** The browser keeps its own way for a new tab, a new window and everything else that is not a plain click. */
  const isPlain = (event) => event.button === 0 && !(event.metaKey || event.ctrlKey || event.shiftKey || event.altKey || event.defaultPrevented);

  /** A curve as in CSS: how far a movement has come after the share t of its time. */
  function curve(x1, y1, x2, y2) {
    const at = (a, b, u) => 3 * a * u * (1 - u) ** 2 + 3 * b * u * u * (1 - u) + u ** 3;
    return (t) => {
      let low = 0, high = 1;
      for (let i = 0; i < 24; i++) { const middle = (low + high) / 2; if (at(x1, x2, middle) < t) low = middle; else high = middle; }
      return at(y1, y2, (low + high) / 2);
    };
  }
  const leaving = curve(0.4, 0, 0.2, 1), arriving = curve(0, 0, 0.2, 1);

  /** The way of the spark as points: from the pressed link to the edge, or from the edge to the sun. */
  function way(from, to, width, height) {
    const points = [], cross = height * HEIGHT;
    const bend = (a, b, c, d) => {
      for (let i = 0; i <= 40; i++) {
        const u = i / 40, v = 1 - u, mix = (k) => v ** 3 * a[k] + 3 * v * v * u * b[k] + 3 * v * u * u * c[k] + u ** 3 * d[k];
        points.push([mix(0), mix(1)]);
      }
    };
    if (from) {
      const x = (share) => from.x + (width - from.x) * share;
      bend([from.x, from.y], [x(0.3), from.y], [x(0.3), cross], [x(0.6), cross]);
      points.push([width, cross]);
    } else {
      // Out to the right and back in a bow, because the sun stands close to the edge the spark comes from.
      const bow = Math.max(to.x * 2, width * 0.45);
      bend([0, cross], [bow, cross], [bow, to.y], [to.x, to.y]);
    }
    return points;
  }

  /** Lets the spark run along the points and draws the thread behind it. Resolves when it is there. */
  function travel(points, length, ease, horizon, sign) {
    const canvas = document.createElement("canvas"), pen = canvas.getContext("2d");
    const scale = Math.min(devicePixelRatio || 1, 2), width = innerWidth, height = innerHeight;
    canvas.className = "thread"; canvas.setAttribute("aria-hidden", "true");
    canvas.width = width * scale; canvas.height = height * scale;
    document.body.append(canvas); pen.scale(scale, scale); pen.lineCap = pen.lineJoin = "round"; pen.lineWidth = 2;
    const steps = points.map((p, i) => (i ? Math.hypot(p[0] - points[i - 1][0], p[1] - points[i - 1][1]) : 0));
    const whole = steps.reduce((sum, step) => sum + step, 0);
    const picture = (share, pulse) => {
      let left = whole * share, spark = points[0];
      const drawn = [spark];
      for (let i = 1; i < points.length && left > 0; i++) {
        const part = Math.min(1, left / (steps[i] || 1)), [x, y] = points[i - 1];
        spark = [x + (points[i][0] - x) * part, y + (points[i][1] - y) * part];
        drawn.push(spark); left -= steps[i];
      }
      pen.clearRect(0, 0, width, height);
      // On the red sky the thread is black and has no glow. On the dark ground it is red.
      for (const [y0, y1, colour] of [[0, horizon, "#000"], [horizon, height, RED]]) {
        if (y1 <= y0) continue;
        pen.save(); pen.beginPath(); pen.rect(0, y0, width, y1 - y0); pen.clip();
        pen.globalAlpha = 1 - pulse; pen.strokeStyle = pen.fillStyle = colour;
        pen.beginPath(); for (const [x, y] of drawn) pen.lineTo(x, y); pen.stroke();
        if (colour === RED) {
          const glow = pen.createRadialGradient(...spark, 0, ...spark, 24);
          glow.addColorStop(0, "rgba(255,59,59,.55)"); glow.addColorStop(1, "rgba(255,59,59,0)");
          pen.fillStyle = glow; pen.beginPath(); pen.arc(...spark, 24, 0, 7); pen.fill(); pen.fillStyle = RED;
        }
        pen.beginPath(); pen.arc(...spark, 4 * (1 + 3 * pulse), 0, 7); pen.fill(); pen.restore();
      }
    };
    return new Promise((there) => {
      const begun = performance.now();
      let landed = false;
      const frame = (now) => {
        const t = Math.max(0, now - begun);
        if (t >= length && !landed) { landed = true; there(); }
        if (!landed) picture(ease(t / length), 0);
        else if (sign && t < length + SIGN) picture(1, 1 - (1 - (t - length) / SIGN) ** 2);
        // The line that leaves stays until the next page takes its place.
        else { if (sign) canvas.remove(); else picture(1, 0); return; }
        requestAnimationFrame(frame);
      };
      requestAnimationFrame(frame);
    });
  }

  /** Draws the family line into the page. The horizon is asked for later, because it moves with the window. */
  function show(family, list, { development, calm, horizon }) {
    for (const node of nodes(family, development)) {
      const item = document.createElement("li"), name = document.createElement(node.link ? "a" : "span"), line = document.createElement("small");
      name.textContent = node.name; line.textContent = node.here ? "You are here." : node.line;
      if (node.here) item.setAttribute("aria-current", "page");
      if (node.link) {
        name.href = node.link;
        name.onclick = (event) => {
          if (calm || !isPlain(event)) return;
          event.preventDefault();
          // The next page begins to load now, not only when the spark has left.
          const soon = document.createElement("link"); soon.rel = "prefetch"; soon.href = node.link; document.head.append(soon);
          const box = item.getBoundingClientRect();
          travel(way({ x: box.left + 7, y: box.top + 7 }, null, innerWidth, innerHeight), LEAVE, leaving, horizon(), false).then(() => { location.href = node.link; });
        };
      }
      item.append(name, line); list.append(item);
    }
    list.parentElement.hidden = false;
    // The browser may keep this page as it was, with the thread on it, and show it again on the way back.
    addEventListener("pageshow", (event) => { if (event.persisted) for (const old of document.querySelectorAll(".thread")) old.remove(); });
  }

  /** Lets the spark in and lands it on the sun, which stands at the place given. */
  const arrive = (sun, horizon) => travel(way(null, sun, innerWidth, innerHeight), ARRIVE, arriving, horizon, true);

  globalThis.redThread = { nodes, takeFrom, isKnown, isPlain, curve, way, show, arrive, HERE, LEAVE, ARRIVE, SIGN, HEIGHT };
}
