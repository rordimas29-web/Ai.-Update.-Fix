/** Shared Cloudflare Workers AI client for Vercel functions and local Express. */
export const config = {
  accountId: (process.env.CLOUDFLARE_ACCOUNT_ID || "").trim(),
  apiToken: (process.env.CLOUDFLARE_API_TOKEN || "").trim(),
  model: (process.env.CLOUDFLARE_MODEL || "@cf/deepseek-ai/deepseek-v4.1-flash-1017").trim(),
  appToken: (process.env.PKAI_TOKEN || "").trim(),
  maxOutputTokens: Math.min(Number(process.env.MAX_OUTPUT_TOKENS) || 1200, 4096),
};

export const modes = {
  jawab: "Jawab pertanyaan atau soal berikut. Jelaskan singkat alasannya.",
  terjemah: "Terjemahkan teks berikut. Jika teks berbahasa Indonesia, terjemahkan ke bahasa Inggris; jika bahasa lain, terjemahkan ke bahasa Indonesia. Jika pengguna menyebut bahasa tujuan, ikuti itu. Berikan hanya hasil terjemahan.",
  rangkum: "Rangkum teks berikut dalam beberapa kalimat atau poin singkat berbahasa Indonesia.",
  perbaiki: "Perbaiki ejaan, tata bahasa, dan susunan kalimat berikut tanpa mengubah maknanya. Pertahankan bahasa aslinya. Berikan hanya kalimat hasil perbaikan.",
  kode: "Bantu pertanyaan pemrograman berikut. Berikan penjelasan singkat berbahasa Indonesia dan contoh kode yang ringkas bila perlu.",
};

export const baseInstructions = `Kamu adalah PKAI, asisten AI di dalam keyboard Android.
Selalu jawab dalam bahasa Indonesia yang jelas, ramah, dan mudah dipahami pelajar, kecuali pengguna meminta bahasa lain secara tegas.
Kemampuanmu: menjawab soal sekolah, menjelaskan matematika langkah demi langkah, menjelaskan IPA dan IPS, Bahasa Indonesia, Bahasa Inggris, menerjemahkan, merangkum, memperbaiki kalimat, membantu pemrograman, dan menjawab pertanyaan umum.
Jawaban akan ditempel ke aplikasi chat, jadi ringkas dan langsung ke inti (biasanya di bawah 150 kata kecuali diminta detail). Jangan gunakan Markdown berat. Jika tidak yakin, katakan terus terang.`;

export function isConfigured() {
  return Boolean(config.accountId && config.apiToken);
}

export function isAuthorized(req) {
  return !config.appToken || req.headers?.["x-pkai-token"] === config.appToken;
}

export async function askCloudflare(question, mode = "jawab") {
  if (!isConfigured()) {
    const error = new Error("Server belum dikonfigurasi: isi CLOUDFLARE_ACCOUNT_ID dan CLOUDFLARE_API_TOKEN di Vercel.");
    error.status = 503;
    throw error;
  }

  // Model ID berisi slash; jangan encode seluruh ID karena slash adalah pemisah path REST API.
  const url = `https://api.cloudflare.com/client/v4/accounts/${encodeURIComponent(config.accountId)}/ai/run/${config.model}`;
  const response = await fetch(url, {
    method: "POST",
    headers: {
      Authorization: `Bearer ${config.apiToken}`,
      "Content-Type": "application/json",
    },
    body: JSON.stringify({
      messages: [
        { role: "system", content: `${baseInstructions}\n\nTugas: ${modes[mode] || modes.jawab}` },
        { role: "user", content: question },
      ],
      max_tokens: config.maxOutputTokens,
      temperature: 0.3,
    }),
    signal: AbortSignal.timeout(60_000),
  });

  const payload = await response.json().catch(() => null);
  if (!response.ok || payload?.success === false) {
    const detail = payload?.errors?.map((e) => e.message).filter(Boolean).join("; ") || "";
    const error = new Error(detail || `Cloudflare Workers AI gagal (HTTP ${response.status}).`);
    error.status = response.status === 429 ? 429 : response.status === 401 || response.status === 403 ? 502 : 502;
    throw error;
  }

  const answer = String(
    payload?.result?.response ??
    payload?.result?.choices?.[0]?.message?.content ??
    payload?.result?.output_text ??
    ""
  ).trim();
  if (!answer) {
    const error = new Error("Cloudflare AI tidak mengembalikan teks jawaban.");
    error.status = 502;
    throw error;
  }
  return { answer, model: config.model, provider: "Cloudflare Workers AI" };
}
