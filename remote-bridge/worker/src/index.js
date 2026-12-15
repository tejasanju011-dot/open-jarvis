const MAX_BYTES = 32 * 1024;

function json(data, status = 200) {
  return new Response(JSON.stringify(data), {
    status,
    headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store" }
  });
}

async function readLimitedText(request) {
  if (!request.body) return "";
  const reader = request.body.getReader();
  const decoder = new TextDecoder();
  let totalBytes = 0;
  let text = "";
  try {
    while (true) {
      const { done, value } = await reader.read();
      if (done) break;
      totalBytes += value.byteLength;
      if (totalBytes > MAX_BYTES) {
        await reader.cancel("payload too large");
        throw new Error("payload_too_large");
      }
      text += decoder.decode(value, { stream: true });
    }
    text += decoder.decode();
    return text;
  } finally {
    reader.releaseLock();
  }
}

function authorized(request, env) {
  const supplied = request.headers.get("authorization") || "";
  const expected = env.JARVIS_BRIDGE_TOKEN || "";
  if (!expected || !supplied.startsWith("Bearer ")) return false;
  const actual = supplied.slice(7);
  if (actual.length !== expected.length) return false;
  let mismatch = 0;
  for (let i = 0; i < actual.length; i++) mismatch |= actual.charCodeAt(i) ^ expected.charCodeAt(i);
  return mismatch === 0;
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (request.method === "GET" && url.pathname === "/v1/health") {
      if (!authorized(request, env)) return json({ error: "unauthorized" }, 401);
      return json({ status: "ok", service: "openjarvis-diagnostics-bridge", mode: "read-only" });
    }

    const shareMatch = url.pathname.match(/^\/v1\/share\/([a-f0-9]{64})$/);
    if (request.method === "GET" && shareMatch) {
      const shareKey = `share:${shareMatch[1]}`;
      const shareRecord = await env.JARVIS_DIAGNOSTICS.get(shareKey);
      if (!shareRecord) return json({ error: "share_link_expired_or_used" }, 410);
      // Delete the capability before returning its captured snapshot.
      await env.JARVIS_DIAGNOSTICS.delete(shareKey);
      const share = JSON.parse(shareRecord);
      return new Response(share.reportBody, {
        headers: {
          "content-type": "text/plain; charset=utf-8",
          "cache-control": "no-store, max-age=0",
          "x-content-type-options": "nosniff"
        }
      });
    }

    if (!authorized(request, env)) return json({ error: "unauthorized" }, 401);

    if (request.method === "POST" && url.pathname === "/v1/diagnostics") {
      const declaredHeader = request.headers.get("content-length");
      if (declaredHeader !== null) {
        const declared = Number(declaredHeader);
        if (!Number.isSafeInteger(declared) || declared < 0 || declared > MAX_BYTES) {
          return json({ error: "payload_too_large" }, 413);
        }
      }
      let body;
      try {
        body = await readLimitedText(request);
      } catch (error) {
        if (error instanceof Error && error.message === "payload_too_large") {
          return json({ error: "payload_too_large" }, 413);
        }
        throw error;
      }
      if (!body.trim()) return json({ error: "invalid_payload" }, 400);
      const record = { receivedAt: new Date().toISOString(), contentType: "text/plain", body };
      await env.JARVIS_DIAGNOSTICS.put("latest", JSON.stringify(record), { expirationTtl: 60 * 60 * 24 * 7 });
      return json({ status: "stored", receivedAt: record.receivedAt });
    }

    if (request.method === "POST" && url.pathname === "/v1/diagnostics/share") {
      const latest = await env.JARVIS_DIAGNOSTICS.get("latest");
      if (!latest) return json({ error: "no_diagnostics_uploaded" }, 404);
      const report = JSON.parse(latest);
      const bytes = new Uint8Array(32);
      crypto.getRandomValues(bytes);
      const token = Array.from(bytes, value => value.toString(16).padStart(2, "0")).join("");
      await env.JARVIS_DIAGNOSTICS.put(
        `share:${token}`,
        JSON.stringify({ createdAt: new Date().toISOString(), reportBody: report.body }),
        { expirationTtl: 300 }
      );
      return json({ status: "created", expiresInSeconds: 300, shareUrl: `${url.origin}/v1/share/${token}` });
    }

    if (request.method === "GET" && url.pathname === "/v1/diagnostics/latest") {
      const record = await env.JARVIS_DIAGNOSTICS.get("latest");
      if (!record) return json({ error: "no_diagnostics_uploaded" }, 404);
      return new Response(record, {
        headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store" }
      });
    }

    return json({ error: "not_found" }, 404);
  }
};
