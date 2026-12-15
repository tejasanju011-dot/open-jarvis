#!/system/bin/sh
# Legacy Termux CLI transport intentionally disabled.
# The hardened Android bridge no longer exposes an unauthenticated TCP port.
echo "Jarvis CLI transport is currently disabled on the hardened bridge." >&2
echo "The Android service now requires same-app local IPC; Termux runs under a different UID." >&2
echo "Do not re-enable the old TCP listener. A separately authenticated Termux transport is required." >&2
exit 2
