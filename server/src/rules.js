// What the server allows and what each request costs, in paise. Kept free of Cloudflare so it can be tested alone.
export class HttpError extends Error {
  constructor(status, code, message) { super(message); this.status = status; this.code = code; }
}
export const BOUNDARY = "valabhi-pages-7c1f0a";
const bad = (message) => new HttpError(400, "BAD_REQUEST", message);

const LANGUAGES = /^(hi|bn|mr|te|ta|gu|ur|kn|od|ml|pa|as|mai|sa|ne|kok|sd|doi|ks|mni|brx|sat|en)-IN$/;

/** Counts files in a ZIP from its directory, and refuses anything but page images. */
export function pagesInZip(b) {
  const v = new DataView(b.buffer, b.byteOffset, b.byteLength);
  let end = b.length - 22;
  while (end >= 0 && end > b.length - 66_000 && v.getUint32(end, true) !== 0x06054b50) end--;
  if (end < 0 || b.length < 22 || v.getUint32(end, true) !== 0x06054b50) throw bad("The upload is not a ZIP of pages.");
  const count = v.getUint16(end + 10, true);
  let at = v.getUint32(end + 16, true);
  if (at + v.getUint32(end + 12, true) !== end || end + 22 !== b.length) throw bad("The upload is not a ZIP of pages.");
  for (let i = 0; i < count; i++) {
    if (at + 46 > b.length || v.getUint32(at, true) !== 0x02014b50) throw bad("The upload is not a ZIP of pages.");
    const n = v.getUint16(at + 28, true);
    if (!/^page_\d{3,}\.jpg$/.test(new TextDecoder().decode(b.subarray(at + 46, at + 46 + n)))) throw bad("The upload may hold only page images.");
    at += 46 + n + v.getUint16(at + 30, true) + v.getUint16(at + 32, true);
  }
  if (at !== end || count < 1 || count > 5) throw bad("Send 1 to 5 pages at a time.");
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
    const [system, user] = q.messages ?? [];
    if (q.messages?.length !== 2 || system.role !== "system" || user.role !== "user" || !system.content?.startsWith("You are an archivist's assistant."))
      throw bad("Only catalogue drafts are allowed.");
    text(system.content, 4000);
    // About Rs 10 per million tokens in and Rs 25 out; a flat 25 paise covers the largest request allowed.
    return pack(25, {
      model: "sarvam-105b", temperature: Math.min(1, Number(q.temperature) || 0), max_tokens: 2000, reasoning_effort: "low",
      messages: [{ role: "system", content: system.content }, { role: "user", content: text(user.content, 16_000) }], response_format: q.response_format,
    });
  }
  throw new HttpError(404, "NOT_FOUND", "Not found.");
}

/** Daily spending caps. [kv] needs get, put, delete and list. Days turn over at midnight in India. */
export class Ledger {
  constructor(kv, limits) { this.kv = kv; this.limits = limits; }
  day(now) { return new Date(now.getTime() + 5.5 * 3600_000).toISOString().slice(0, 10); }
  get(k) { return this.kv.get(k) ?? 0; }

  /** Returns null and records the spend, or says why not. */
  spend(device, paise, now) {
    const d = this.day(now);
    if (this.kv.get("day") !== d) {
      for (const [k] of [...this.kv.list({ prefix: "spent:" })]) this.kv.delete(k);
      this.kv.put("day", d); this.kv.put("total", 0); this.kv.put("devices", 0);
    }
    const mine = this.kv.get(`spent:${device}`);
    if (mine === undefined && this.get("devices") >= this.limits.devices) return "Valabhi's shared trial is full for today. It opens again at midnight.";
    if ((mine ?? 0) + paise > this.limits.device) return "You have reached today's free limit. Your pages are safe, and you can carry on after midnight.";
    if (this.get("total") + paise > this.limits.total) return "Valabhi's shared trial has reached today's limit. Your pages are safe, and you can carry on after midnight.";
    if (mine === undefined) this.kv.put("devices", this.get("devices") + 1);
    this.kv.put(`spent:${device}`, (mine ?? 0) + paise);
    this.kv.put("total", this.get("total") + paise);
    return null;
  }
  refund(device, paise, now) {
    if (this.kv.get("day") !== this.day(now)) return;
    this.kv.put(`spent:${device}`, Math.max(0, this.get(`spent:${device}`) - paise));
    this.kv.put("total", Math.max(0, this.get("total") - paise));
  }
  own(job, device) { this.kv.put(`job:${job}`, device); }
  owner(job) { return this.kv.get(`job:${job}`); }
}
