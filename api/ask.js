import { askCloudflare, config, isAuthorized, modes } from "../backend/cloudflare.js";

const hits = new Map();
const MAX_QUESTION_CHARS = 4000;
const RATE_LIMIT_PER_MINUTE = Number(process.env.RATE_LIMIT_PER_MINUTE) || 20;

export default async function handler(req, res) {
  res.setHeader("Cache-Control", "no-store");
  if (req.method !== "POST") return res.status(405).json({ error: "Gunakan POST untuk bertanya ke AI." });
  if (!isAuthorized(req)) return res.status(401).json({ error: "Token aplikasi salah atau belum diisi. Periksa menu Pengaturan PKAI." });

  const ip = String(req.headers["x-forwarded-for"] || req.socket?.remoteAddress || "unknown").split(",")[0].trim();
  const now = Date.now();
  const recent = (hits.get(ip) || []).filter((time) => now - time < 60_000);
  if (recent.length >= RATE_LIMIT_PER_MINUTE) return res.status(429).json({ error: "Terlalu banyak pertanyaan. Tunggu 1 menit lalu coba lagi." });
  recent.push(now);
  hits.set(ip, recent);
  if (hits.size > 5000) hits.clear();

  const body = typeof req.body === "string" ? (() => { try { return JSON.parse(req.body); } catch { return {}; } })() : (req.body || {});
  const question = typeof body.question === "string" ? body.question.trim() : "";
  const mode = typeof body.mode === "string" && modes[body.mode] ? body.mode : "jawab";
  if (!question) return res.status(400).json({ error: "Pertanyaan tidak boleh kosong." });
  if (question.length > MAX_QUESTION_CHARS) return res.status(400).json({ error: `Pertanyaan terlalu panjang (maksimal ${MAX_QUESTION_CHARS} karakter).` });

  try {
    const result = await askCloudflare(question, mode);
    return res.status(200).json({ ...result, mode });
  } catch (error) {
    const status = Number(error.status) || 502;
    if (status === 429) return res.status(429).json({ error: "Kuota atau batas permintaan Cloudflare Workers AI tercapai. Coba lagi setelah kuota tersedia." });
    console.error("[PKAI] Cloudflare request error:", error.message);
    return res.status(status >= 400 && status < 600 ? status : 502).json({ error: error.message || "Backend gagal menghubungi Cloudflare Workers AI." });
  }
}
