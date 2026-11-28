const MAX_BYTES = 32 * 1024;

function json(data, status = 200) {
  return new Response(JSON.stringify(data), {
    status,
    headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store" }
  });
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

    if (!authorized(request, env)) return json({ error: "unauthorized" }, 401);

    if (request.method === "POST" && url.pathname === "/v1/diagnostics") {
      const declared = Number(request.headers.get("content-length") || "0");
      if (declared > MAX_BYTES) return json({ error: "payload_too_large" }, 413);
      const body = await request.text();
      if (!body.trim() || new TextEncoder().encode(body).length > MAX_BYTES) {
        return json({ error: "invalid_or_too_large_payload" }, 413);
      }
      const record = {
        receivedAt: new Date().toISOString(),
        contentType: "text/plain",
        body
      };
      await env.JARVIS_DIAGNOSTICS.put("latest", JSON.stringify(record), { expirationTtl: 60 * 60 * 24 * 7 });
      return json({ status: "stored", receivedAt: record.receivedAt });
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
