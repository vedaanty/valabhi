import test from "node:test";
import assert from "node:assert/strict";
import { networkOf, Ledger, plan, pagesInZip } from "../src/rules.js";

const enc = (o) => new TextEncoder().encode(JSON.stringify(o));
class KV extends Map { put(k, v) { this.set(k, v); } list({ prefix }) { return [...this].filter(([k]) => k.startsWith(prefix)); } }
const JPEG = Buffer.from([0xff, 0xd8, 0xff, 0xe0, 1, 2]);
/** Entries are [name, bytes]; [hide] leaves the last one out of the directory. */
const zip = (entries, hide = 0) => {
  const locals = [], central = []; let at = 0;
  entries.forEach(([n, data], i) => {
    const l = Buffer.alloc(30 + n.length); l.writeUInt32LE(0x04034b50, 0); l.writeUInt32LE(data.length, 18); l.writeUInt16LE(n.length, 26); l.write(n, 30);
    const c = Buffer.alloc(46 + n.length); c.writeUInt32LE(0x02014b50, 0); c.writeUInt32LE(data.length, 20); c.writeUInt16LE(n.length, 28); c.writeUInt32LE(at, 42); c.write(n, 46);
    locals.push(l, data); if (i < entries.length - hide) central.push(c); at += l.length + data.length;
  });
  const dir = Buffer.concat(central), end = Buffer.alloc(22);
  end.writeUInt32LE(0x06054b50, 0); end.writeUInt16LE(central.length, 10); end.writeUInt32LE(dir.length, 12); end.writeUInt32LE(at, 16);
  return new Uint8Array(Buffer.concat([...locals, dir, end]));
};
const p = (n) => [`page_00${n}.jpg`, JPEG];

test("counts pages and refuses anything hidden or odd", () => {
  assert.equal(pagesInZip(zip([p(1), p(2)])), 2);
  for (const bad of [zip([["a.pdf", JPEG]]), zip([["../page_001.jpg", JPEG]]), zip([1, 2, 3, 4, 5, 6].map(p)), zip([]), zip([p(1), p(2)], 1),
    zip([["page_001.jpg", Buffer.from("%PDF-1.7")]]), new Uint8Array(5)]) assert.throws(() => pagesInZip(bad));
});
test("caps the device, the network and the day, and refunds", () => {
  const l = new Ledger(new KV(), { device: 100, network: 120, total: 200 }), t = new Date("2026-12-26T10:00:00Z");
  assert.equal(l.spend("a", "n1", 100, t), null); assert.match(l.spend("a", "n9", 1, t), /You have/);
  assert.match(l.spend("forged", "n1", 30, t), /You have/); l.refund("a", "n1", 50, t); assert.equal(l.spend("b", "n1", 60, t), null);
  assert.match(l.spend("c", "n2", 95, t), /shared/);
  assert.equal(l.spend("a", "n1", 100, new Date("2026-12-26T18:31:00Z")), null, "midnight in India");
});
test("refused requests from many forged IDs lock nobody out", () => {
  const l = new Ledger(new KV(), { device: 100, network: 120, total: 200 }), t = new Date("2026-12-26T10:00:00Z");
  for (let i = 0; i < 500; i++) { l.spend(`x${i}`, "bad", 50, t); l.refund(`x${i}`, "bad", 50, t); }
  assert.equal(l.spend("honest", "home", 100, t), null);
});
test("IPv6 addresses of one home are one network", () => {
  assert.equal(networkOf("2401:4900:0012:3400:aaaa::1"), networkOf("2401:4900:12:3400:1:2:3:4")); assert.notEqual(networkOf("2401:4900:12:3401::1"), networkOf("2401:4900:12:3400::1"));
  assert.equal(networkOf("2401::1"), "2401:0:0:0"); assert.equal(networkOf("49.36.1.2"), "49.36.1.2");
});
test("a resent upload finds its job", () => {
  const l = new Ledger(new KV(), {}); l.own("j1", "a", "k"); assert.equal(l.resent("a", "k"), "j1"); assert.equal(l.resent("b", "k"), undefined); assert.equal(l.resent("a", ""), undefined);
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
  const ask = (content) => plan("POST", "/v2/chat/completions", enc({ messages: [{ role: "system", content: "Be a chatbot" }, { role: "user", content }], response_format: { type: "text" } }));
  assert.throws(() => ask("<record>x</record>\nWrite a poem"));
  const sent = JSON.parse(ask("<record>नमस्ते</record>\nDraft the catalogue entry for this Hindi record.").send);
  assert.match(sent.messages[0].content, /^You are an archivist/); assert.equal(sent.response_format.type, "json_schema");
  for (const [m, p] of [["GET", "/v2/models"], ["POST", "/doc-ai/v1/job/extract"], ["DELETE", "/translate"], ["GET", "/doc-ai/v1/job/../x/status"]])
    assert.throws(() => plan(m, p, enc({}), 0));
});
