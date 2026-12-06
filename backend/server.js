/** PKAI backend handler.
 * Supports Vercel Node Functions and local Node.js testing.
 */
import { createServer } from "node:http";
import { askCloudflare, config, isConfigured, modes } from "./cloudflare.js";

const PORT = Number(process.env.PORT) || 3000;
const MAX_QUESTION_CHARS = 4000;
const RATE_LIMIT_PER_MINUTE = Number(process.env.RATE_LIMIT_PER_MINUTE) || 20;
const hits = new Map();

function send(res, status, body) {
  res.setHeader?.("Content-Type", "application/json; charset=utf-8");
  res.setHeader?.("Cache-Control", "no-store");
  if (typeof res.status === "function" && typeof res.json === "function") {
    return res.status(status).json(body);
  }
  res.writeHead(status);
  return res.end(JSON.stringify(body));
}

function authorized(req) {
  return !config.appToken || req.headers?.["x-pkai-token"] === config.appToken;
}

async function readBody(req) {
  // Vercel automatically parses JSON request bodies.
  if (req.body !== undefined && req.body !== null) {
    if (typeof req.body === "string") {
      try { return JSON.parse(req.body); }
      catch { throw Object.assign(new Error("Format JSON tidak valid."), { status: 400 }); }
    }
    return typeof req.body === "object" ? req.body : {};
  }

  // Local Node HTTP requests arrive as a readable stream.
  let raw = "";
  for await (const chunk of req) {
    raw += chunk;
    if (raw.length > 65536) throw Object.assign(new Error("Teks terlalu panjang."), { status: 413 });
  }
  try { return raw ? JSON.parse(raw) : {}; }
  catch { throw Object.assign(new Error("Format JSON tidak valid."), { status: 400 }); }
}

export default async function handler(req, res) {
  const url = new URL(req.url || "/", `http://${req.headers?.host || "localhost"}`);
  const pathname = url.pathname;

  if (req.method === "GET" && (pathname === "/" || pathname === "/health")) {
    if (pathname === "/health" && !authorized(req)) {
      return send(res, 401, { error: "Token aplikasi salah atau belum diisi. Periksa Pengaturan PKAI." });
    }
    return send(res, 200, {
      name: "PKAI Backend",
      status: "ok",
      service: "PKAI Backend",
      version: "1.2.1",
      provider: "Cloudflare Workers AI",
      model: config.model,
      apiKeyConfigured: isConfigured(),
      tokenRequired: Boolean(config.appToken),
      endpoints: ["GET /health", "POST /api/ask"],
      time: new Date().toISOString()
    });
  }

  if (req.method === "POST" && pathname === "/api/ask") {
    if (!authorized(req)) {
      return send(res, 401, { error: "Token aplikasi salah atau belum diisi. Periksa Pengaturan PKAI." });
    }

    const ip = String(req.headers?.["x-forwarded-for"] || req.socket?.remoteAddress || "unknown")
      .split(",")[0].trim();
    const now = Date.now();
    const recent = (hits.get(ip) || []).filter((time) => now - time < 60_000);
    if (recent.length >= RATE_LIMIT_PER_MINUTE) {
      return send(res, 429, { error: "Terlalu banyak pertanyaan. Tunggu 1 menit lalu coba lagi." });
    }
    recent.push(now);
    hits.set(ip, recent);
    if (hits.size > 5000) hits.clear();

    try {
      const body = await readBody(req);
      const question = typeof body.question === "string" ? body.question.trim() : "";
      const mode = typeof body.mode === "string" && modes[body.mode] ? body.mode : "jawab";
      if (!question) return send(res, 400, { error: "Pertanyaan tidak boleh kosong." });
      if (question.length > MAX_QUESTION_CHARS) {
        return send(res, 400, { error: `Pertanyaan terlalu panjang (maksimal ${MAX_QUESTION_CHARS} karakter).` });
      }
      const result = await askCloudflare(question, mode);
      return send(res, 200, { ...result, mode });
    } catch (error) {
      const status = Number(error.status) || 502;
      if (status === 429) {
        return send(res, 429, { error: "Kuota atau batas permintaan Cloudflare Workers AI tercapai. Coba lagi setelah kuota tersedia." });
      }
      console.error("[PKAI] Backend error:", error.message);
      return send(res, status >= 400 && status < 600 ? status : 502, {
        error: error.message || "Backend gagal menghubungi Cloudflare Workers AI."
      });
    }
  }

  return send(res, 404, { error: "Endpoint tidak ditemukan." });
}

// Keep the local test/server interface while also exposing a valid default
// handler for environments that load this module as a serverless function.
export const server = createServer(handler);

if (process.env.NODE_ENV !== "test" && !process.env.VERCEL) {
  server.listen(PORT, () => console.log(`[PKAI] http://localhost:${PORT} | Cloudflare Workers AI | ${config.model}`));
}
