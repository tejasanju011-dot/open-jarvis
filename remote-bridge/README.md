# OpenJarvis Remote Diagnostics Bridge

This milestone provides **remote, read-only diagnostics only**. It does not expose a phone TCP port, accept remote commands, capture screen content, or execute code.

## Cloudflare deployment

1. Create a Cloudflare account and install Wrangler in a trusted environment.
2. Create a KV namespace:
   `npx wrangler kv namespace create JARVIS_DIAGNOSTICS`
3. Put the returned namespace ID in `worker/wrangler.toml`.
4. Generate a long random token (at least 32 random bytes) and set it as a Worker secret:
   `npx wrangler secret put JARVIS_BRIDGE_TOKEN`
5. Deploy from this directory:
   `npx wrangler deploy --config worker/wrangler.toml`
6. Configure the HTTPS Worker origin (no path) and the same token in OpenJarvis Settings.

Keep the token private. Do not commit it to GitHub or paste it into source code.

## API

Authenticated endpoints use `Authorization: Bearer <token>`.

- `GET /v1/health` — authenticated health check.
- `POST /v1/diagnostics` — stores a user-approved support bundle as plain text, maximum 32 KiB.
- `GET /v1/diagnostics/latest` — reads the latest uploaded bundle.
- `POST /v1/diagnostics/share` — creates a five-minute, one-time share capability for the current report snapshot.

The unauthenticated `GET /v1/share/<token>` route returns only the report snapshot captured when the share capability was created. A later upload does not change the contents of an already-created share link. The token is deleted before the response is returned; Cloudflare KV does not provide transactional compare-and-delete, so strict race-proof single-use semantics require a Durable Object and are not claimed here.

Reports expire after seven days. Share capabilities expire after five minutes. The bridge has no command endpoint and is not a remote-control channel.
