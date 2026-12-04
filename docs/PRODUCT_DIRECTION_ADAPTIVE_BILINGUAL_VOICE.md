# Jarvis Product Direction: Adaptive, Bilingual Voice Companion

**Status:** Product direction approved by the project owner  
**Applies to:** Android Jarvis / Open Jarvis

## Product vision

Jarvis should feel like a capable personal AI companion that lives on the user's Android phone—not merely a command parser or chat screen. The experience is voice-first, context-aware, useful across everyday conversation and device tasks, and respectful of user control.

The inspiration is the fictional JARVIS assistant from Iron Man: composed, capable, conversational, context-aware and proactive when useful. This is a product inspiration, not a claim that the app can reproduce fictional capabilities.

## Approved personality

**Adaptive personality** is the default.

- Everyday conversation: warm, natural and conversational.
- Device operations: concise, clear and action-oriented.
- Complex reasoning or research: structured, analytical and transparent about uncertainty.
- Urgent or safety-sensitive situations: calm, direct and careful.
- Light humour is welcome when context supports it; never force jokes or imitate a human identity.

Jarvis should retain a consistent underlying character while adapting tone to the task and user's cues. It must not pretend to have feelings, consciousness, or abilities it does not have.

## Approved language direction

**Primary spoken languages: English and Telugu.**

- Understand English, Telugu and natural English-Telugu code-switching.
- Respond in the language or mix the user is using, unless the user asks otherwise.
- Preserve names, app labels, technical terms and commands accurately.
- Support spoken Telugu and English TTS where the selected Android voice engine provides them.
- Provide a clear fallback when a language, voice or recognition model is unavailable.

## Core experience requirements

1. **Voice-first conversation:** spoken input and spoken replies, with text as a companion interface.
2. **Natural turn-taking:** follow-up context, interruption/cancellation where technically supported, and clear listening/thinking/speaking states.
3. **Wake phrase:** hands-free activation where Android permissions, foreground-service rules, microphone indicators and battery constraints allow it.
4. **Personal memory:** retain useful preferences and ongoing context with user-visible controls, correction and deletion workflows.
5. **Phone actions:** execute permitted Android actions, verify outcomes and request confirmation for consequential operations.
6. **General intelligence:** combine the configured AI provider, local deterministic actions and optional on-device models; clearly distinguish online-only capabilities.
7. **Proactive assistance:** reminders and timely suggestions only when enabled and relevant; avoid intrusive or excessive notifications.
8. **Safe self-improvement:** observe failures, diagnose, create isolated proposals and run tests. Human approval remains mandatory before merge or release.

## Experience principles

- Be useful before being theatrical.
- Never claim an action succeeded until its outcome is verified.
- Ask before sending messages, making purchases, deleting data, transferring money or taking other consequential actions.
- Make microphone, accessibility, notification and background-service status understandable and controllable.
- Minimize collection and retention of personal data; do not expose secrets in logs or prompts.
- Degrade gracefully offline: local commands and cached capabilities should remain available, while cloud reasoning is identified as unavailable.
- Respect Android's real background-execution, microphone and battery restrictions. Do not promise unrestricted 24/7 listening.

## Delivery roadmap

### Stage A — Voice foundation
Audit the existing STT, TTS, wake-word and voice-service implementation. Establish a reliable conversation loop, spoken responses, language selection/code-switching tests, listening states, interruption behavior and clear permission handling.

### Stage B — Adaptive personality
Introduce a versioned personality configuration and response policy. Test the same requests across casual conversation, device control, complex reasoning and urgent contexts. Keep the persona separate from safety policy and tool permissions.

### Stage C — Personal memory
Define opt-in memory categories, retrieval relevance, user correction, retention and deletion. Test continuity across sessions without leaking unrelated private context.

### Stage D — Reliable Android action layer
Complete action coverage, foreground-app checks, screen-state verification, approval gates and recovery. Voice commands must report partial completion accurately.

### Stage E — Proactive and offline capabilities
Add opt-in reminders and context-aware suggestions. Expand deterministic offline commands and evaluate on-device models against device performance and battery budgets.

### Stage F — Safe evolution
Keep diagnostics and code proposals isolated, tested and reviewable. Require explicit human approval for merging and releasing.

## Acceptance criteria for the first voice milestone

- User can speak in English, Telugu or a natural mixture and receive an understandable spoken response.
- Jarvis responds in a compatible language style without requiring the user to select a language for every turn.
- A multi-turn conversation preserves relevant immediate context.
- User can stop/cancel speech output and return to listening where supported.
- The UI clearly indicates listening, processing, speaking, offline and permission/error states.
- No background microphone behavior is enabled without explicit permission and clear system disclosure.
- Automated tests cover language-routing decisions and conversation-state transitions; device tests cover actual STT/TTS behavior on supported Android versions.

## Non-goals and honest limitations

Jarvis is not conscious, omniscient or literally equivalent to the fictional assistant. Wake-word reliability, continuous background availability, offline speech quality and Telugu voice availability depend on Android, hardware, installed voice services and model support. These capabilities must be measured on target devices rather than promised in advance.
