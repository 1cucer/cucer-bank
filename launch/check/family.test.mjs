/* Checks the family line of the first page. Run it with: node --test launch/check/ */
import test from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import "../src/wasmJsMain/resources/family.js";

const { nodes, takeFrom, isKnown, isPlain, curve, way, LEAVE, HEIGHT } = globalThis.redThread;
const family = JSON.parse(readFileSync(new URL("../../app/src/commonMain/composeResources/files/family.json", import.meta.url)));

test("a node is a link exactly when it leads somewhere", () => {
  const shown = nodes(family, false);
  assert.deepEqual(shown.map((node) => [node.name, Boolean(node.link)]), [["The House of Cucer", false], ["Cucer Bank", false], ["CUCER on GitHub", true]]);
  assert.deepEqual(shown.filter((node) => node.here).map((node) => node.name), ["Cucer Bank"]);
});

test("the published page shows no local address", () => {
  for (const node of nodes(family, false)) assert.doesNotMatch(node.link ?? "", /localhost|127\.0\.0\.1/);
  assert.match(nodes(family, true)[0].link, /^http:\/\/127\.0\.0\.1/);
});

test("an unknown name is ignored", () => {
  for (const from of [null, "", "somebody", "HOUSE", "bank", "<b>", "https://example.com"]) assert.equal(isKnown(family, from), false, String(from));
  assert.equal(isKnown(family, "house"), true);
});

test("the word is taken out of the address and everything else stays", () => {
  assert.deepEqual(takeFrom("https://a.test/bank/?on=2026-12-28&from=house#sky"), { from: "house", address: "https://a.test/bank/?on=2026-12-28#sky" });
  assert.deepEqual(takeFrom("https://a.test/bank/"), { from: null, address: "https://a.test/bank/" });
});

test("a link carries one word", () => {
  for (const { link } of nodes(family, true)) if (link) assert.deepEqual([...new URL(link).searchParams], [["from", "bank"]]);
});

test("a new tab or window is left to the browser", () => {
  const click = { button: 0, metaKey: false, ctrlKey: false, shiftKey: false, altKey: false, defaultPrevented: false };
  assert.equal(isPlain(click), true);
  for (const other of [{ button: 1 }, { metaKey: true }, { ctrlKey: true }, { shiftKey: true }, { altKey: true }]) assert.equal(isPlain({ ...click, ...other }), false);
});

test("the spark crosses at the height of the family and ends where it should", () => {
  const out = way({ x: 100, y: 700 }, null, 1000, 800), back = way(null, { x: 60, y: 200 }, 1000, 800);
  assert.deepEqual(out[0], [100, 700]);
  assert.deepEqual(out.at(-1), [1000, 800 * HEIGHT]);
  assert.deepEqual(back[0], [0, 800 * HEIGHT]);
  assert.deepEqual(back.at(-1).map(Math.round), [60, 200]);
  assert.ok(LEAVE <= 420);
});

test("the movement starts at nothing, ends complete and never turns back", () => {
  const ease = curve(0.4, 0, 0.2, 1);
  let last = 0;
  for (let t = 0; t <= 1; t += 0.05) { const now = ease(t); assert.ok(now >= last - 1e-6); last = now; }
  assert.ok(ease(0) < 1e-3 && ease(1) > 0.999);
});
