// Holds the Sarvam key and caps what the app can spend. Pages pass through; nothing is stored or logged.
import { DurableObject } from "cloudflare:workers";
import { BOUNDARY, indiaDay, networkOf, Ledger, plan, pagesInZip, HttpError } from "./rules.js";

const SARVAM = "https://api.sarvam.ai";

export class Meter extends DurableObject {
  constructor(ctx, env) {
    super(ctx, env);
    this.ledger = new Ledger(ctx.storage.kv, {
      device: Number(env.DEVICE_PAISE), network: Number(env.NETWORK_PAISE), total: Number(env.TOTAL_PAISE),
    });
  }
  spend(device, network, paise) { return this.ledger.spend(device, network, paise, new Date()); }
  refund(device, network, paise) { this.ledger.refund(device, network, paise, new Date()); }
  own(job, device, key) { this.ledger.own(job, device, key); }
  resent(device, key) { return this.ledger.resent(device, key); }
  owner(job) { return this.ledger.owner(job); }
}

const hash = async (s) => [...new Uint8Array(await crypto.subtle.digest("SHA-256", new TextEncoder().encode(s)))].slice(0, 16).map((x) => x.toString(16).padStart(2, "0")).join("");

const reply = (status, code, message, headers = {}) =>
  Response.json({ error: { code, message } }, { status, headers: { "Cache-Control": "no-store", ...headers } });

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (url.pathname === "/health") return Response.json({ ok: true });
    try {
      const device = request.headers.get("x-valabhi-device") ?? "";
      if (!/^[0-9a-f-]{36}$/.test(device)) throw new HttpError(401, "NO_DEVICE", "This request did not come from Valabhi.");
      const meter = env.METER.get(env.METER.idFromName("all"));

      let body = null;
      if (request.method === "POST") {
        const length = Number(request.headers.get("content-length") ?? NaN);
        const limit = url.pathname === "/doc-ai/v1/job/parse" ? 26_000_000 : 64_000;
        if (!(length > 0 && length <= limit)) throw new HttpError(413, "TOO_LARGE", "That is too large to send.");
        body = await request.arrayBuffer();
        if (body.byteLength > limit) throw new HttpError(413, "TOO_LARGE", "That is too large to send.");
      }

      const isParse = url.pathname === "/doc-ai/v1/job/parse";
      const pages = isParse && body ? pagesInZip(new Uint8Array(body)) : 0;
      const { path, paise, job, send } = plan(request.method, url.pathname, body, pages, url.searchParams);
      if (job && (await meter.owner(job)) !== device) throw new HttpError(404, "NOT_FOUND", "No such job.");

      const key = (request.headers.get("idempotency-key") ?? "").slice(0, 120);
      if (isParse) {
        const before = await meter.resent(device, key);
        if (before) return Response.json({ job_id: before, status: "pending" });
      }
      const network = paise ? await hash(`${indiaDay(new Date())}|${networkOf(request.headers.get("cf-connecting-ip") ?? "local")}`) : "";
      if (paise) {
        const refusal = await meter.spend(device, network, paise);
        if (refusal) return reply(429, "DAILY_LIMIT", refusal, { "X-Valabhi-Limit": "daily" });
      }
      const headers = new Headers({ "api-subscription-key": env.SARVAM_API_KEY });
      if (body) headers.set("content-type", isParse ? `multipart/form-data; boundary=${BOUNDARY}` : "application/json");
      if (key) headers.set("idempotency-key", `${device}-${key}`);

      let answer;
      try {
        answer = await fetch(SARVAM + path, { method: request.method, headers, body: isParse ? new Blob([send, body, `\r\n--${BOUNDARY}--\r\n`]) : send, redirect: "manual" });
      } catch {
        if (paise) await meter.refund(device, network, paise);
        return reply(502, "UPSTREAM", "Sarvam could not be reached.");
      }
      if (!answer.ok && paise) await meter.refund(device, network, paise);
      if (answer.status === 401 || answer.status === 403) return reply(503, "SERVER_KEY", "The Valabhi server needs attention.");
      if (answer.status === 402) return reply(429, "DAILY_LIMIT", "Valabhi's shared credits have run out for now.", { "X-Valabhi-Limit": "daily" });

      const out = new Headers({ "Cache-Control": "no-store", "content-type": answer.headers.get("content-type") ?? "application/json" });
      if (answer.headers.has("retry-after")) out.set("retry-after", answer.headers.get("retry-after"));
      if (isParse && answer.ok) {
        const text = await answer.text();
        await meter.own(JSON.parse(text).job_id, device, key);
        return new Response(text, { status: answer.status, headers: out });
      }
      if (path.endsWith("/results") && answer.ok) {
        // Sarvam includes signed links to the uploaded pages; the app does not need them.
        const data = await answer.json();
        for (const d of data.documents ?? []) delete d.source_file;
        return Response.json(data, { headers: { "Cache-Control": "no-store" } });
      }
      return new Response(answer.body, { status: answer.status, headers: out });
    } catch (e) {
      if (e instanceof HttpError) return reply(e.status, e.code, e.message);
      return reply(500, "SERVER", "The Valabhi server had a problem.");
    }
  },
};
