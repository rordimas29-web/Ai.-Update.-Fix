import assert from "node:assert/strict";
process.env.NODE_ENV = "test";
process.env.CLOUDFLARE_ACCOUNT_ID = "";
process.env.CLOUDFLARE_API_TOKEN = "";
process.env.PKAI_TOKEN = "pkai-test-token";
const { server } = await import("./server.js");
await new Promise((resolve) => server.listen(0, "127.0.0.1", resolve));
const base = `http://127.0.0.1:${server.address().port}`;
const headers = { "content-type": "application/json", "x-pkai-token": "pkai-test-token" };
try {
  let r = await fetch(`${base}/health`); assert.equal(r.status, 401);
  r = await fetch(`${base}/health`, { headers }); let j = await r.json();
  assert.equal(r.status, 200); assert.equal(j.provider, "Cloudflare Workers AI"); assert.equal(j.model, "@cf/deepseek-ai/deepseek-v4.1-flash-1017");
  r = await fetch(`${base}/api/ask`, { method: "POST", headers, body: JSON.stringify({ question: "" }) }); assert.equal(r.status, 400);
  r = await fetch(`${base}/api/ask`, { method: "POST", headers, body: "{broken" }); assert.equal(r.status, 400);
  r = await fetch(`${base}/api/ask`, { method: "POST", headers, body: JSON.stringify({ question: "Halo" }) }); j = await r.json();
  assert.equal(r.status, 503); assert.match(j.error, /CLOUDFLARE_ACCOUNT_ID/);
  r = await fetch(`${base}/unknown`); assert.equal(r.status, 404);
  console.log("Semua 6 tes backend lulus.");
} finally { server.close(); }
