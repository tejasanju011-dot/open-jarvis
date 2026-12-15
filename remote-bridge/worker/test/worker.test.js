import test from "node:test";
import assert from "node:assert/strict";
import worker from "../src/index.js";

const TOKEN = "test-bridge-token-which-is-long-enough";
const BASE = "https://worker.example.test";

function makeEnv() {
  const store = new Map();
  return {
    JARVIS_BRIDGE_TOKEN: TOKEN,
    JARVIS_DIAGNOSTICS: {
      async get(key) { return store.get(key) ?? null; },
      async put(key, value) { store.set(key, value); },
      async delete(key) { store.delete(key); }
    }
  };
}

function authHeaders(extra = {}) {
  return { authorization: `Bearer ${TOKEN}`, ...extra };
}

async function call(env, path, init = {}) {
  return worker.fetch(new Request(`${BASE}${path}`, init), env);
}

test("health endpoint requires bearer authentication", async () => {
  const response = await call(makeEnv(), "/v1/health");
  assert.equal(response.status, 401);
});

test("health endpoint accepts the configured bearer token", async () => {
  const response = await call(makeEnv(), "/v1/health", { headers: authHeaders() });
  assert.equal(response.status, 200);
  assert.equal((await response.json()).mode, "read-only");
});

test("diagnostics upload accepts a payload at the 32 KiB limit", async () => {
  const env = makeEnv();
  const body = "x".repeat(32 * 1024);
  const response = await call(env, "/v1/diagnostics", {
    method: "POST", headers: authHeaders({ "content-type": "text/plain" }), body
  });
  assert.equal(response.status, 200);
});

test("diagnostics upload rejects oversized streamed body without Content-Length", async () => {
  const env = makeEnv();
  const chunks = [new Uint8Array(20 * 1024), new Uint8Array(20 * 1024)];
  const body = new ReadableStream({
    start(controller) {
      for (const chunk of chunks) controller.enqueue(chunk);
      controller.close();
    }
  });
  const request = new Request(`${BASE}/v1/diagnostics`, {
    method: "POST",
    headers: authHeaders({ "content-type": "text/plain" }),
    body,
    duplex: "half"
  });
  const response = await worker.fetch(request, env);
  assert.equal(response.status, 413);
  assert.equal((await response.json()).error, "payload_too_large");
});

test("share link returns the captured snapshot once, even after a later upload", async () => {
  const env = makeEnv();
  const headers = authHeaders({ "content-type": "text/plain" });
  await call(env, "/v1/diagnostics", { method: "POST", headers, body: "snapshot A" });
  const create = await call(env, "/v1/diagnostics/share", { method: "POST", headers });
  assert.equal(create.status, 200);
  const shareUrl = (await create.json()).shareUrl;
  const sharePath = new URL(shareUrl).pathname;
  await call(env, "/v1/diagnostics", { method: "POST", headers, body: "snapshot B" });

  const firstRead = await call(env, sharePath);
  assert.equal(firstRead.status, 200);
  assert.equal(await firstRead.text(), "snapshot A");

  const secondRead = await call(env, sharePath);
  assert.equal(secondRead.status, 410);
});

test("malformed share tokens are not treated as share capabilities", async () => {
  const response = await call(makeEnv(), `/v1/share/${"z".repeat(64)}`, {
    headers: authHeaders()
  });
  assert.equal(response.status, 404);
});
