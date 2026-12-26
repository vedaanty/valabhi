// What the server allows and what each request costs, in paise. Kept free of Cloudflare so it can be tested alone.
import catalogue from "../../core/src/main/resources/catalogue.json" with { type: "json" };

export class HttpError extends Error {
  constructor(status, code, message) { super(message); this.status = status; this.code = code; }
}
export const BOUNDARY = "valabhi-pages-7c1f0a";
const bad = (message) => new HttpError(400, "BAD_REQUEST", message);

const LANGUAGES = /^(hi|bn|mr|te|ta|gu|ur|kn|od|ml|pa|as|mai|sa|ne|kok|sd|doi|ks|mni|brx|sat|en)-IN$/;

/** The date in India, where the daily limits turn over. */
export const indiaDay = (now) => new Date(now.getTime() + 5.5 * 3600_000).toISOString().slice(0, 10);

/** One home or phone is given a whole IPv6 /64, so its addresses count as one network. */
export function networkOf(ip) {
  if (!ip.includes(":") || ip.includes(".")) return ip;
  const [head, tail] = ip.toLowerCase().split("::");
  const left = head ? head.split(":") : [], right = tail ? tail.split(":") : [];
  const all = tail === undefined ? left : [...left, ...Array(Math.max(0, 8 - left.length - right.length)).fill("0"), ...right];
  return all.slice(0, 4).map((x) => x.replace(/^0+(?=.)/, "")).join(":");
}

/** Counts files in a ZIP from its directory, and refuses anything but page images. */
export function pagesInZip(b) {
  const v = new DataView(b.buffer, b.byteOffset, b.byteLength);
  let end = b.length - 22;
  while (end >= 0 && end > b.length - 66_000 && v.getUint32(end, true) !== 0x06054b50) end--;
  if (end < 0 || b.length < 22 || v.getUint32(end, true) !== 0x06054b50) throw bad("The upload is not a ZIP of pages.");
  const count = v.getUint16(end + 10, true);
  let at = v.getUint32(end + 16, true);
  if (at + v.getUint32(end + 12, true) !== end || end + 22 !== b.length) throw bad("The upload is not a ZIP of pages.");
  // Walk the pages from the start of the file too, so nothing can hide between or before the listed ones.
  const directory = at;
  let next = 0;
  for (let i = 0; i < count; i++) {
    if (at + 46 > b.length || v.getUint32(at, true) !== 0x02014b50) throw bad("The upload is not a ZIP of pages.");
    const n = v.getUint16(at + 28, true);
    if (!/^page_\d{3,}\.jpg$/.test(new TextDecoder().decode(b.subarray(at + 46, at + 46 + n)))) throw bad("The upload may hold only page images.");
    const size = v.getUint32(at + 20, true), start = v.getUint32(at + 42, true);
    if (v.getUint16(at + 10, true) !== 0 || start !== next || start + 30 > directory || v.getUint32(start, true) !== 0x04034b50) throw bad("The upload is not a ZIP of pages.");
    const page = start + 30 + v.getUint16(start + 26, true) + v.getUint16(start + 28, true);
    next = page + size;
    if (next > directory || size < 4 || b[page] !== 0xff || b[page + 1] !== 0xd8 || b[page + 2] !== 0xff) throw bad("The upload may hold only page images.");
    at += 46 + n + v.getUint16(at + 30, true) + v.getUint16(at + 32, true);
  }
  if (next !== directory || at !== end || count < 1 || count > 5) throw bad("Send 1 to 5 pages at a time.");
  return count;
}

/** Decides where a request goes and what it costs. Bodies are rebuilt from known fields only. */
export function plan(method, path, body, pages, query) {
  const job = path.match(/^\/doc-ai\/v1\/job\/([0-9a-zA-Z-]{8,64})\/(status|results)$/);
  if (method === "GET" && job) return { path, paise: 0, job: job[1] };
  if (method !== "POST") throw new HttpError(404, "NOT_FOUND", "Not found.");
  const language = (s) => { if (!LANGUAGES.test(s)) throw bad("Unknown language."); return s; };
  if (path === "/doc-ai/v1/job/parse") {
    const type = query.get("content_type");
    if (!["printed", "handwritten", "mixed"].includes(type)) throw bad("Unknown kind of page.");
    const field = (k, x) => `--${BOUNDARY}\r\nContent-Disposition: form-data; name="${k}"\r\n\r\n${x}\r\n`;
    return { path, paise: pages * 50, send: field("language", language(query.get("language"))) + field("content_type", type) + field("output_format", "json") +
      `--${BOUNDARY}\r\nContent-Disposition: form-data; name="file"; filename="pages.zip"\r\nContent-Type: application/zip\r\n\r\n` };
  }

  let q;
  try { q = JSON.parse(new TextDecoder().decode(body)); } catch { throw bad("The request could not be read."); }
  const text = (s, max) => { if (typeof s !== "string" || !s || s.length > max) throw bad("The text is missing or too long."); return s; };
  const pack = (paise, o) => ({ path, paise: Math.max(1, Math.ceil(paise)), send: JSON.stringify(o) });

  if (path === "/translate") {
    const mayura = q.model === "mayura:v1";
    return pack(text(q.input, mayura ? 1000 : 2000).length * 0.2, {
      input: q.input, source_language_code: language(q.source_language_code), target_language_code: "en-IN",
      model: mayura ? "mayura:v1" : "sarvam-translate:v1", mode: mayura ? "modern-colloquial" : "formal",
    });
  }
  if (path === "/text-to-speech") {
    if (!/^[a-z_]{3,40}$/.test(q.speaker)) throw bad("Unknown voice.");
    return pack(text(q.text, 2500).length * 0.2, {
      text: q.text, language_code: language(q.language_code), model: "bulbul:v4-flash", speaker: q.speaker, pace: 1, output_audio_codec: "mp3",
    });
  }
  if (path === "/v2/chat/completions") {
    // Only the record is taken from the app. The instructions and the answer format are the server's own.
    const record = q.messages?.[1]?.content;
    if (typeof record !== "string" || !/^<record>[^<]*<\/record>\nDraft the catalogue entry for this [A-Z][a-z]+ record\.$/.test(record)) throw bad("Only catalogue drafts are allowed.");
    // Rs 10 per million tokens in and Rs 25 out. Even at a token a byte, 16,000 characters cost about 50 paise.
    return pack(55, {
      model: "sarvam-105b", temperature: q.temperature > 0.2 ? 0.4 : 0.1, max_tokens: 2000, reasoning_effort: "low",
      messages: [{ role: "system", content: catalogue.system }, { role: "user", content: text(record, 16_000) }],
      response_format: { type: "json_schema", json_schema: { name: "catalogue", strict: true, schema: catalogue.schema } },
    });
  }
  throw new HttpError(404, "NOT_FOUND", "Not found.");
}

/** Daily spending caps. [kv] needs get, put, delete and list. Days turn over at midnight in India. */
export class Ledger {
  constructor(kv, limits) { this.kv = kv; this.limits = limits; }
  day(now) { return indiaDay(now); }
  get(k) { return this.kv.get(k) ?? 0; }

  /**
   * Returns null and records the spend, or says why not. A device ID is easy to forge, so the
   * network it comes from has a cap as well; [network] is a hash that changes daily.
   */
  spend(device, network, paise, now) {
    const d = this.day(now);
    if (this.kv.get("day") !== d) {
      for (const [k] of [...this.kv.list({ prefix: "spent:" })]) this.kv.delete(k);
      this.kv.put("day", d); this.kv.put("total", 0);
    }
    if (this.get(`spent:${device}`) + paise > this.limits.device || this.get(`spent:${network}`) + paise > this.limits.network)
      return "You have reached today's free limit. Your pages are safe, and you can carry on after midnight.";
    if (this.get("total") + paise > this.limits.total) return "Valabhi's shared trial has reached today's limit. Your pages are safe, and you can carry on after midnight.";
    for (const k of [`spent:${device}`, `spent:${network}`, "total"]) this.kv.put(k, this.get(k) + paise);
    return null;
  }
  refund(device, network, paise, now) {
    if (this.kv.get("day") !== this.day(now)) return;
    for (const k of [`spent:${device}`, `spent:${network}`, "total"]) this.kv.put(k, Math.max(0, this.get(k) - paise));
  }
  own(job, device, key) { this.kv.put(`job:${job}`, device); if (key) this.kv.put(`key:${device}:${key}`, job); }
  owner(job) { return this.kv.get(`job:${job}`); }
  /** The job an earlier, identical upload started, so a resend after a lost reply costs nothing. */
  resent(device, key) { return key ? this.kv.get(`key:${device}:${key}`) : undefined; }
}
