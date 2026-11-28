# OpenJarvis Remote Diagnostics Bridge

This first milestone provides **remote, read-only diagnostics only**. It does not expose a phone port, accept remote commands, capture screen content, or execute code.

## Cloudflare deployment

1. Create a Cloudflare account and install Wrangler on a trusted computer or Cloudflare-supported environment.
2. Create a KV namespace:
   `npx wrangler kv namespace create JARVIS_DIAGNOSTICS`
3. Put the returned namespace ID in `worker/wrangler.toml`.
4. Generate a long random token (at least 32 random bytes) and set it as a Worker secret:
   `npx wrangler secret put JARVIS_BRIDGE_TOKEN`
5. Deploy from this directory:
   `npx wrangler deploy --config worker/wrangler.toml`
6. Configure the HTTPS Worker URL and the same token in OpenJarvis Settings.

Keep the token private. Do not commit it to GitHub or paste it into source code.

## API

All endpoints require `Authorization: Bearer <token>`.

- `GET /v1/health` — authenticated health check.
- `POST /v1/diagnostics` — stores a user-approved, sanitized support bundle, maximum 32 KiB.
- `GET /v1/diagnostics/latest` — reads the latest uploaded bundle.

The latest report expires after seven days. The bridge has no command endpoint. It is not yet connected to this ChatGPT conversation; that requires a separately configured, supported connector/API integration.
