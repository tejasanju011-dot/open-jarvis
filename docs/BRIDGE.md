# Open Jarvis CLI Bridge

## Current status

The legacy Termux CLI transport is **disabled/incompatible** with the hardened Android bridge.

The Android app now uses an Android abstract local socket named `openjarvis.bridge` and checks the connecting process UID against the app UID. A Termux shell runs under a different Android app UID, so it is intentionally not authorized. The old TCP port file (`jarvis.port`) is no longer created, and the app no longer listens on a TCP port.

Do not try to restore the old unauthenticated TCP listener or weaken the peer-UID check to make the legacy CLI work.

## What still works

- Commands issued inside the Android app continue to use the in-process agent.
- The local socket is reserved for a future authenticated same-app IPC client.
- Remote diagnostics use a separate outbound-only HTTPS Cloudflare Worker relay. That relay accepts diagnostic uploads and one-time report sharing; it does not accept device-control commands.

## Termux / ADB CLI

The previous `scripts/jarvis.sh` TCP client and ADB port-forward instructions are obsolete. They must not be used with this hardened branch.

A future Termux integration needs a separately designed authentication boundary, such as an explicit user-approved Android-bound IPC service or a narrowly scoped authenticated relay. It must not expose unrestricted device-control commands to arbitrary network clients.

## Security notes

- The local socket checks kernel-provided peer credentials rather than the server process UID.
- The bridge is not a public network service.
- The remote diagnostics relay is not a command bridge.
- Do not put bridge tokens in shell history, source control, or APK resources.
