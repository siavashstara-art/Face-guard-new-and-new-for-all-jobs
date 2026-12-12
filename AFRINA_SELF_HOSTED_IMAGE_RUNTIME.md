# AFRINA Self-Hosted Image Runtime

## Architecture
- `AfrinaImageInferenceRuntime`: Central interface managing job dispatch and status.
- `DefaultAfrinaGpuWorkerManager`: Manages VRAM allocation and active worker node health.
- `ImageInferenceRequest`: Encapsulates model ID, prompt, dimensions, guidance scale, and seed.
- `OperationalState`: Transparently reports `SIMULATED_SANDBOX`, `GPU_INFRASTRUCTURE_REQUIRED`, or `REAL_INFERENCE_TESTED`.
