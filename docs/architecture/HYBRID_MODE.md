# VIRUS HYBRID MODE — LOCAL-FIRST

## Status

Architecture decision for VIRUS CORE. This document records the product and engineering direction; it does not claim that every capability described here is already implemented.

## Core principle

VIRUS uses a hybrid architecture with a **LOCAL-FIRST development and runtime priority**.

Local inference is the primary capability to optimize and validate. Online services are optional extensions that may improve capability when a network connection is available. Loss of internet access must not make the core assistant unusable, provided a compatible local model is installed and available.

## Runtime modes

The user-facing mode setting should support:

- **Automatic** (default): use online capabilities when available and appropriate; fall back to the installed local model when connectivity is unavailable or the online service cannot be reached.
- **Online only**: use online inference; clearly report when unavailable rather than silently switching to local.
- **Local only**: keep inference on the device and do not send conversation content to remote model services.

The automatic mode should detect actual service reachability, not merely whether Wi-Fi or mobile data is enabled. Switching should preserve the conversation context where technically possible and inform the user when the active inference mode changes. Do not silently upload local conversation history during a switch.

If no usable local model is installed or loaded when offline, explain that generation is unavailable and provide a clear recovery path. Do not imply that offline generation is possible without a local model.

## Local-first guarantees and boundaries

When operating locally:

- Model inference runs on the Android device.
- Conversation history and local memory remain on-device.
- Local text-to-speech and other offline-capable tools may remain available.
- Network-dependent search, cloud models, and external services are unavailable.
- External actions still require the existing VIRUS SECURITY permission and confirmation rules.

Online capabilities are opt-in extensions governed by explicit privacy and permission boundaries. Conversation data must not be sent to a remote model or service without the user's applicable consent.

## Primary engineering objective: reduce request latency

The immediate development priority is to make local request processing faster and more predictable on supported Android hardware. Optimize and measure the complete request path rather than relying on subjective impressions.

Track at minimum:

- prompt/prefill duration;
- prefill tokens per second;
- time to first generated token;
- generation duration;
- generated tokens per second;
- total request duration;
- memory use and thermal state during sustained inference.

Optimization work should be evidence-driven and preserve correctness, cancellation, UI responsiveness, and thermal safety. Evaluate prompt length and context size, prefill chunking and batch size, model/runtime configuration, token sampling, and unnecessary work in the request path. Do not increase batch or context settings blindly: validate latency, memory pressure, stability, and device temperature on target hardware.

## Development order

1. Stabilize local inference and on-device diagnostics.
2. Establish repeatable latency and throughput measurements on target devices.
3. Improve time-to-first-token and sustained generation speed without compromising stability or thermal limits.
4. Verify offline operation with network disabled.
5. Add automatic online/local fallback and user-visible mode selection.
6. Add and validate optional online integrations with explicit privacy controls.

## Scope note

This is an architectural decision, not a claim that automatic fallback, all offline tools, or every memory capability is already implemented. Implementation and device verification must be tracked separately from this decision.
