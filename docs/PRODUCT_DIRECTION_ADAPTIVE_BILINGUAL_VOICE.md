# Jarvis Product Direction: Adaptive, Bilingual Voice Companion

**Status:** Product direction approved by the project owner  
**Applies to:** Android Jarvis / Open Jarvis

## Product vision

Jarvis should feel like a capable personal AI companion that lives on the user's Android phone—not merely a command parser or chat screen. The experience is voice-first, context-aware, useful across everyday conversation and device tasks, and respectful of user control. The Android experience is a replacement Home launcher, not a conventional chatbot app.

## Approved personality

**Adaptive personality** is the default. Everyday conversation is warm and natural; device operations are concise; complex reasoning is structured; urgent tasks are calm and direct. Jarvis must not pretend to have feelings, consciousness, or abilities it does not have.

## Approved language direction

**Primary spoken languages: English and Telugu.** Understand both and natural code-switching. Respond in a compatible style, preserve names and technical terms, and gracefully report unavailable speech voices or recognition models.

## Core experience requirements

1. A true Android Home launcher with home screen, app drawer, app search, shortcuts and widgets.
2. Voice-first conversation with spoken input and spoken replies.
3. Natural turn-taking, follow-up context and speech interruption where supported.
4. Wake phrase with explicit microphone permission, foreground notification and battery-aware behavior.
5. Personal memory with user-visible controls, correction and deletion.
6. Permitted Android actions with outcome verification and confirmation for consequential operations.
7. Online reasoning plus useful deterministic offline capabilities.
8. Optional, non-intrusive reminders and proactive suggestions.
9. Safe self-improvement: isolated proposals and tests; human approval before merge or release.

## Experience principles

Be useful before being theatrical. Never claim an action succeeded until verified. Ask before sending messages, buying, deleting or other consequential operations. Respect Android background, microphone and battery restrictions. Do not promise unrestricted 24/7 listening.

## Delivery roadmap

Build the launcher shell and app discovery first, then connect voice, adaptive personality, memory, reliable Android actions, proactive/offline capabilities and safe evolution into one integrated product. Comprehensive feature testing follows integration rather than requiring a user approval after every feature.

## Honest limitations

Jarvis is not conscious or omniscient. Wake-word reliability, background availability, offline speech quality and Telugu TTS depend on Android, hardware, installed voice services and model support.
