# AFRINA Deployment Readiness

## 7-State Capability Assessment Matrix
1. **AFRINA Core Kernel & Security**: `IMPLEMENTED_AND_TESTED` (Room v6, Keystore AES-GCM, tenant isolation, audit redactor).
2. **SDK Client (`:afrina-core`)**: `IMPLEMENTED_AND_TESTED` (Clean modular architecture, 100% decoupling from Android UI).
3. **Scenario & Storyboard Pre-production**: `IMPLEMENTED_AND_TESTED` (Persian & English story breakdown, character profiles).
4. **AI Director & Production Task DAG**: `IMPLEMENTED_AND_TESTED` (Dependencies, checkpoints, cost tracking, recovery).
5. **Media Composition & Audio-Video Sync**: `IMPLEMENTED_AND_TESTED` (Duration alignment, offsets, timeline tracks, export profiles).
6. **Public API Gateway & Developer Portal**: `IMPLEMENTED_AND_TESTED` (API key hashing, customer tiers, quotas, usage meter).
7. **Model Development Lab & LoRA Fine-Tuning**: `IMPLEMENTED_AND_TESTED` (Dataset registry, validation, checkpoints, model evaluator).
8. **Physical GPU Model Inference (Image)**: `MODEL_WEIGHTS_REQUIRED` & `GPU_INFRASTRUCTURE_REQUIRED` (Tested in `SIMULATED_SANDBOX`).
9. **Physical GPU Model Inference (Video)**: `MODEL_WEIGHTS_REQUIRED` & `GPU_INFRASTRUCTURE_REQUIRED` (Tested in `SIMULATED_SANDBOX`).
10. **Cloud External Paid Provider API Calls**: `CONFIGURATION_REQUIRED` (Fails closed when API keys / tokens are unconfigured in Keystore).
