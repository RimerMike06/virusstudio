# VIRUS HYBRID MODE — LOCAL-FIRST, ONLINE-WHEN-AVAILABLE

## Status

Architecture decision for VIRUS CORE. This document records product and engineering direction; it does not claim that every capability described here is already implemented.

## Core principle

VIRUS must be **independent of the internet, but must not ignore the internet when it is available**.

The local model and on-device capabilities are the reliability foundation: basic assistant operation must remain possible without a network connection, provided a compatible local model is installed and available. Online services are auxiliary capability extensions, not a prerequisite.

When a suitable online capability is reachable and useful for the current request, VIRUS should use it by default. This includes online inference where configured, current web research, and connected external services. Local inference is the fallback when online capability is unavailable, unsuitable, disallowed by the selected mode, or not consented to.

In short: **online when available and appropriate; local always ready as the independent fallback.**

## Runtime modes

The user-facing mode setting should support:

- **Automatic** (default): prefer suitable online capabilities when reachable and enabled; use the installed local model when online capability is unavailable, unsuitable, or disallowed. Preserve conversation context where technically possible and visibly indicate which mode/service handled the request.
- **Online only**: use online inference and services; clearly report when unavailable rather than silently switching to local.
- **Local only**: keep inference on the device and do not send conversation content to remote model services.

Automatic mode must detect actual service reachability, not merely whether Wi-Fi or mobile data is enabled. It should choose the best available capability for the task, not blindly route every request to the cloud. A task that can be handled more reliably or privately on-device may remain local.

Switching between online and local processing should preserve context where technically possible and inform the user when the active inference mode changes. Do not silently upload local conversation history during a switch.

If no usable local model is installed or loaded when offline, explain that generation is unavailable and provide a clear recovery path. Do not imply that offline generation is possible without a local model.

## Local-first guarantees and boundaries

When operating locally:

- Model inference runs on the Android device.
- Conversation history and local memory remain on-device.
- Local text-to-speech and other offline-capable tools may remain available.
- Network-dependent search, cloud models, and external services are unavailable.
- External actions still require the existing VIRUS SECURITY permission and confirmation rules.

Online capabilities are auxiliary extensions governed by explicit privacy and permission boundaries. Conversation data must not be sent to a remote model or service without the user's applicable consent. The availability of internet does not override privacy settings or user-selected Local only mode.

## Primary engineering priorities

The engineering plan has two parallel tracks:

1. **Guarantee and improve the local foundation.** Stabilize local inference, measure latency and throughput, reduce time-to-first-token, and ensure the assistant remains useful offline.
2. **Make online assistance useful whenever available.** Add online capability detection and routing, online inference/search adapters, service health checks, and safe fallback to local operation. Online integrations should be developed as extensions, not as dependencies that block core functionality.

The immediate product behavior in Automatic mode is online-when-available, with local fallback. The immediate reliability requirement is that local operation remains functional without the network.

## Performance and diagnostics

Measure the complete request path rather than relying on subjective impressions. Track at minimum:

- prompt/prefill duration;
- prefill tokens per second;
- time to first generated token;
- generation duration;
- generated tokens per second;
- total request duration;
- memory use and thermal state during sustained local inference;
- selected inference route (online/local), provider/model identifier where applicable, and fallback reason.

Do not log prompt or answer text in performance diagnostics by default. Optimization work must preserve correctness, cancellation, UI responsiveness, privacy, and thermal safety. Do not increase batch or context settings blindly: validate latency, memory pressure, stability, and device temperature on target hardware.

## Development order

1. Stabilize the local inference path and on-device diagnostics so the offline fallback is real and measurable.
2. Add the routing layer and Automatic / Online only / Local only mode selection, with online preferred when suitable and reachable.
3. Integrate the first online inference and current-information capabilities behind explicit privacy and permission controls.
4. Implement reliable reachability checks, visible route selection, context-safe fallback, and clear failure reporting.
5. Establish repeatable local latency and throughput measurements; improve time-to-first-token and sustained generation speed without compromising stability or thermal limits.
6. Verify offline operation with network disabled, then verify online-to-local fallback and recovery on target hardware.
7. Expand optional online integrations without making any of them mandatory for core assistant operation.

## Scope note

This is an architectural decision, not a claim that automatic routing, fallback, online integrations, all offline tools, or every memory capability are already implemented. Implementation, compilation, and device verification must be tracked separately from this decision.
