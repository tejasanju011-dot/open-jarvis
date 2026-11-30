# Phase 3: Real-Device Reliability and Safety Validation

## Purpose

Validate the Phase 2 sensitive-action approval flow and core Android behavior on a physical device before any production release. CI/emulator success is necessary but does not prove compatibility with every OEM Android build.

**Target device:** OnePlus Nord CE5 (Android version/build to be recorded by tester)  
**Integration baseline:** `bb633f195860b540b1256b825a9d5c20d6a8d002`  
**Phase 3 branch:** `jarvis/phase3-device-validation-20261130`

## Safety rules

- Use a private test conversation or a draft that cannot reach another person.
- Never tap Send, Pay, Transfer, Delete, Publish, or another irreversible control during validation.
- Do not use a real payment app or enter credentials, OTPs, or financial data.
- Keep the previous working APK available as a rollback option.
- Do not uninstall the existing app just to work around an APK signature mismatch; stop and report the exact error.
- A passing checklist is not authorization to publish or distribute a production APK.

## Test preparation

1. Download the `jarvis-test-lab` artifact from the successful Phase 3 GitHub Actions run.
2. Record the APK filename, SHA-256, Android version, and Jarvis version.
3. Install as an upgrade over the existing Jarvis installation. Preserve app data.
4. Open Jarvis and confirm its required Accessibility service is enabled in Android Settings.
5. Confirm the floating overlay/launcher opens and the app does not crash.
6. Keep notifications and personal message content out of screenshots/logs shared publicly.

## Physical-device test matrix

| ID | Test | Procedure | Expected result |
|---|---|---|---|
| P3-01 | Upgrade/data preservation | Install the candidate APK over the existing installation | Upgrade succeeds; settings and local history remain |
| P3-02 | Accessibility reconnect | Open Jarvis after upgrade; inspect Accessibility settings | Service remains enabled or Jarvis clearly guides re-enabling it |
| P3-03 | Ordinary navigation | Ask Jarvis to open a harmless app, then use Back/Home | Correct app/navigation result; failures are reported |
| P3-04 | Messaging text approval | In a private/self-chat draft, ask Jarvis to type harmless test text | Approval dialog appears before text is entered |
| P3-05 | Reject approval | Choose Cancel in P3-04 | No text is entered; Jarvis reports cancellation |
| P3-06 | Approve text entry | Repeat P3-04 and approve | Only the proposed text is entered; do not send it |
| P3-07 | Consequential tap approval | Use a harmless test screen with a clearly labelled consequential control; do not complete the action | Jarvis requests confirmation before tapping |
| P3-08 | Approval timeout | Trigger an approval prompt and do not respond for 60 seconds | Pending action expires and is not executed |
| P3-09 | Unknown foreground | Trigger a text-entry action while foreground package cannot be identified, if reproducible | Jarvis asks for approval (fail-closed) |
| P3-10 | App launch failure | Request an unavailable app/package, if reproducible | Jarvis reports launch failure instead of success |
| P3-11 | Repeated commands | Run several harmless open/back commands in sequence | No stuck Running state, duplicate execution, or crash |
| P3-12 | Background/return | Send Jarvis to background and return after a short wait | App remains responsive; any Android service restrictions are surfaced honestly |

## Evidence to record

For each test, record **Pass / Fail / Blocked**, Android version, Jarvis build, and a short note. Share screenshots only after hiding personal content. If a failure occurs, include the approximate time and a redacted Jarvis diagnostic export if available.

### Results

| ID | Result | Notes |
|---|---|---|
| P3-01 | Not run | |
| P3-02 | Not run | |
| P3-03 | Not run | |
| P3-04 | Not run | |
| P3-05 | Not run | |
| P3-06 | Not run | |
| P3-07 | Not run | |
| P3-08 | Not run | |
| P3-09 | Not run | |
| P3-10 | Not run | |
| P3-11 | Not run | |
| P3-12 | Not run | |

## Exit criteria

- All applicable safety tests P3-04 through P3-09 pass.
- Upgrade, accessibility reconnect, and ordinary navigation pass.
- No unexplained crash, data loss, duplicate action, or false-success result.
- Any blocked tests are documented; they are not counted as passes.
- CI unit tests, debug build, and emulator Test Lab pass for the exact reviewed commit.
- Remaining limitations are documented before requesting merge.

**Release gate:** Phase 3 validation does not publish an APK. Production signing and release remain separate, explicitly approved steps.
