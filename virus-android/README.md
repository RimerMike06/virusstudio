# VIRUS AI for Android — CORE 1.0 foundation

This is the native Android foundation for VIRUS AI. It is intentionally separate from the Virus Studio PWA. The existing Studio is a web-based development environment; its current Capacitor workflow does not compile this native Kotlin project.

## Architecture decisions
- Local-first: conversation orchestration and user data live on the device.
- Online is optional: network-backed capabilities are adapters, not requirements for core operation.
- Android first: Kotlin + Jetpack Compose; domain contracts are kept independent of UI.
- Model runtime: a local inference adapter will be added behind `LanguageModel`. No model weights or third-party runtime are bundled in this initial foundation.
- Memory: conversation history is local. Long-term memory extraction/retrieval will be added as a separate layer with user controls.
- Autonomy: VIRUS may suggest plans, but tool execution requires explicit confirmation.

## Current foundation
- Native Compose application shell.
- VIRUS personality profile and system instruction.
- Core conversation orchestrator with a replaceable model interface.
- Local in-memory conversation repository for development; persistent Room storage is the next implementation step.
- No network calls, background recording, or automatic external actions.

## Build
Open this directory in Android Studio (or include it as a project) with JDK 17 and Android SDK 35. The project uses Gradle Kotlin DSL. The first build may need internet to download Gradle and Android dependencies.

## Next steps
1. Add Room persistence and encrypted database key management.
2. Integrate a local model runtime and model download/verification flow.
3. Add retrieval over conversation memory.
4. Add voice input/output adapters.
5. Add a permissioned action registry and confirmation UI.
6. Add tests and CI for the native Android project.
