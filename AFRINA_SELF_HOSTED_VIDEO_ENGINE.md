# AFRINA Self-Hosted Video Engine

## Capabilities
- Text-to-Video and Image-to-Video inference pipelines.
- Scene-based video generation with multi-shot consistency.
- Distributed GPU worker queuing and asynchronous job recovery.

## Status
- **Software Architecture**: Fully implemented (`DefaultVideoGenerationOrchestrator`, `DefaultAfrinaInferenceJobManager`).
- **Inference Execution**: Configured via `AFRINA_SELF_HOSTED` adapters; marked as `NOT_CONFIGURED` when GPU hardware is absent.
