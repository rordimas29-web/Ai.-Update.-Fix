import { config, isAuthorized, isConfigured } from "../backend/cloudflare.js";

export default function handler(req, res) {
  res.setHeader("Cache-Control", "no-store");
  if (req.method !== "GET") return res.status(405).json({ error: "Method tidak diizinkan." });
  if (!isAuthorized(req)) return res.status(401).json({ error: "Token aplikasi salah atau belum diisi. Periksa menu Pengaturan PKAI." });
  return res.status(200).json({
    status: "ok",
    service: "PKAI Backend",
    version: "1.2.0",
    provider: "Cloudflare Workers AI",
    model: config.model,
    apiKeyConfigured: isConfigured(),
    tokenRequired: Boolean(config.appToken),
    modelAvailable: null,
    modelCheckError: "",
    time: new Date().toISOString(),
  });
}
