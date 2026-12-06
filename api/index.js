import { config } from "../backend/cloudflare.js";

export default function handler(_req, res) {
  res.setHeader("Cache-Control", "no-store");
  res.status(200).json({
    name: "PKAI Backend",
    status: "ok",
    provider: "Cloudflare Workers AI",
    model: config.model,
    endpoints: ["GET /health", "POST /api/ask"],
  });
}
