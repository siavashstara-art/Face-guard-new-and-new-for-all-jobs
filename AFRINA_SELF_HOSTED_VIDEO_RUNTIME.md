# AFRINA Self-Hosted Video Runtime

## Architecture
- `AfrinaVideoInferenceRuntime`: Handles asynchronous video diffusion jobs.
- `VideoInferenceRequest`: Supports text-to-video, image-to-video, scene breakdown, duration, resolution, and frame rate.
- `OperationalState`: Distinguishes between simulated sandbox runs and verified production GPU inference.
