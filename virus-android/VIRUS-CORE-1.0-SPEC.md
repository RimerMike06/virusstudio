# VIRUS AI CORE 1.0 — Technical specification

## Product decisions
- Deployment: on-device first; no mandatory application backend.
- Connectivity: online extensions are optional; core conversation state and user data remain local.
- Platform: Android first, with domain interfaces designed for future clients.
- Personality: lively, curious, proactive, honest and respectful.
- Memory: retain conversation history by default after clear user consent; derive long-term memories as a separate, inspectable layer.
- Autonomy: propose plans independently; require explicit user confirmation before external, sensitive, destructive or irreversible actions.
- Voice: multiple selectable voice profiles; voice services are adapters and may use device or optional online engines.

## Runtime layers
1. Presentation: Jetpack Compose screens and ViewModels.
2. Application core: conversation orchestration, prompt assembly, cancellation and streaming.
3. Domain: personality, messages, memory contracts, model contract, tool/action contracts.
4. Local infrastructure: model runtime, Room database, local search index, Android speech services.
5. Optional online adapters: web search and remote services. These adapters must not be required for local chat or reading local history.
6. Security boundary: Android Keystore-backed encryption, permission checks, confirmation gates and audit records.

## Model abstraction
The application must depend on a LanguageModel contract rather than a specific model vendor. The first production adapter should run a quantized model locally, with model files downloaded only after the user chooses a model and accepts storage requirements. Verify model source and checksum; show model size, RAM/storage needs and supported device capabilities before download. Never silently upload chat history to a remote model.

## Memory design
- Conversation log: append-only messages with timestamps and conversation IDs.
- Long-term memory: separately stored extracted facts/preferences with source message references, confidence, creation time and user-editable status.
- Retrieval: keyword search first; local embedding/vector retrieval can follow when the on-device model/runtime supports it.
- Controls: inspect, edit, export, delete one item, clear all, and pause memory.
- Privacy: exclude credentials and payment secrets from long-term memory; do not infer sensitive traits. Ask before retaining especially sensitive information.
- Retention: user-configurable; explain that deleting a memory should also remove its derived index entries.

## Reasoning and autonomy
A planner produces a structured proposal: goal, steps, required tools, data touched, risk level and reversibility. A policy gate classifies actions:
- Read-only/local: may proceed within granted app permissions.
- External or state-changing: show a preview and require confirmation.
- Destructive, financial, account/security or public actions: require explicit, action-specific confirmation immediately before execution.
The model never gets unrestricted shell, filesystem or network access. Tools are typed, allow-listed and scoped.

## Voice
Use Android speech recognition and TextToSpeech as the initial adapters. Voice profiles are presentation preferences, not separate personalities. Microphone access is only active during an explicit voice session; show a clear recording state and provide a stop control. No always-on listening in CORE 1.0.

## Reliability and observability
- Handle model unavailable, low-memory, cancellation, corrupt model and storage errors.
- Keep chat usable when offline; show when an online-only feature is unavailable.
- Do not claim an action succeeded until its adapter confirms success.
- Local diagnostics must avoid logging conversation contents by default.

## Acceptance criteria for CORE 1.0 foundation
- Native Android app shell launches.
- Personality profile is centralized and testable.
- Conversation orchestration uses an injectable model interface.
- Conversation memory is abstracted behind an interface.
- No network or microphone permission is required for the foundation.
- No external action can run without an explicit confirmation path.
- Persistent encrypted memory and a real local model adapter are required before calling the product a fully functional offline AI assistant.

## Implementation milestones
A. Foundation (current): Android project skeleton, Compose entry screen, personality and model/memory interfaces.
B. Persistence: Room entities/DAO, encryption strategy, conversation management and user memory controls.
C. Local inference: select and benchmark a mobile-capable model/runtime; model download, checksum, lifecycle and token streaming.
D. Memory retrieval: summarization, fact extraction, source links, search and user review.
E. Voice: speech input/output, voice selection, interruption and audio-session controls.
F. Tools: typed allow-listed tools, plan preview, confirmation, execution and audit.
G. Hardening: unit/instrumentation tests, accessibility, performance, privacy review and Android CI.

## Repository boundary
The existing repository also contains Virus Studio Mobile, a web/PWA development environment. The native project lives under virus-android/. The existing Capacitor APK workflow does not compile this Kotlin project; a separate Gradle-based Android workflow is required before native APK builds can be claimed.