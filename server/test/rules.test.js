import test from "node:test";
import assert from "node:assert/strict";
import { Ledger, plan, pagesInZip } from "../src/rules.js";

const enc = (o) => new TextEncoder().encode(JSON.stringify(o));
class KV extends Map { put(k, v) { this.set(k, v); } list({ prefix }) { return [...this].filter(([k]) => k.startsWith(prefix)); } }
const zip = (names) => {
  const central = names.map((n) => { const b = Buffer.alloc(46 + n.length); b.writeUInt32LE(0x02014b50, 0); b.writeUInt16LE(n.length, 28); b.write(n, 46); return b; });
  const dir = Buffer.concat(central), end = Buffer.alloc(22);
  end.writeUInt32LE(0x06054b50, 0); end.writeUInt16LE(names.length, 10); end.writeUInt32LE(dir.length, 12); end.writeUInt32LE(0, 16);
  return new Uint8Array(Buffer.concat([dir, end]));
};

test("counts pages and refuses other files", () => {
  assert.equal(pagesInZip(zip(["page_001.jpg", "page_002.jpg"])), 2);
  for (const bad of [["a.pdf"], ["../page_001.jpg"], Array(6).fill("page_001.jpg"), []]) assert.throws(() => pagesInZip(zip(bad)));
  assert.throws(() => pagesInZip(new Uint8Array(5)));
});
test("caps each device and the day, and refunds", () => {
  const l = new Ledger(new KV(), { device: 100, total: 150, devices: 2 }), t = new Date("2026-12-26T10:00:00Z");
  assert.equal(l.spend("a", 100, t), null); assert.match(l.spend("a", 1, t), /your|You/);
  assert.match(l.spend("b", 60, t), /shared/); l.refund("a", 50, t); assert.equal(l.spend("b", 60, t), null);
  assert.match(l.spend("c", 1, t), /full/);
  assert.equal(l.spend("a", 100, new Date("2026-12-26T18:31:00Z")), null, "midnight in India");
});
test("sends on only known fields", () => {
  const p = plan("POST", "/translate", enc({ input: "नमस्ते", source_language_code: "hi-IN", target_language_code: "fr", model: "x", extra: 1 }));
  assert.deepEqual(Object.keys(JSON.parse(p.send)), ["input", "source_language_code", "target_language_code", "model", "mode"]);
  assert.equal(JSON.parse(p.send).target_language_code, "en-IN"); assert.equal(p.paise, 2);
  assert.throws(() => plan("POST", "/translate", enc({ input: "x".repeat(2001), source_language_code: "hi-IN" })));
});
test("builds the page upload itself", () => {
  const ask = (q) => plan("POST", "/doc-ai/v1/job/parse", null, 3, new URLSearchParams(q));
  const p = ask("language=mr-IN&content_type=printed"); assert.equal(p.paise, 150); assert.match(p.send, /name="language"\r\n\r\nmr-IN\r\n/);
  assert.throws(() => ask("language=x%0d%0a&content_type=printed")); assert.throws(() => ask("language=hi-IN"));
});
test("is not a free chatbot or open proxy", () => {
  assert.throws(() => plan("POST", "/v2/chat/completions", enc({ messages: [{ role: "system", content: "Hi" }, { role: "user", content: "x" }] })));
  for (const [m, p] of [["GET", "/v2/models"], ["POST", "/doc-ai/v1/job/extract"], ["DELETE", "/translate"], ["GET", "/doc-ai/v1/job/../x/status"]])
    assert.throws(() => plan(m, p, enc({}), 0));
});
