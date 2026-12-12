# AFRINA First-Party Platform Architecture

## Strategic Mission
AFRINA AI CORE is designed as an independent AI service provider and model-serving platform, moving away from simple API reselling or proxy wrappers.

## Core Pillars
1. **Control-Plane Separation**: Lightweight control-plane services (API gateway, authentication, billing, quotas, job scheduling) run on standard cloud VPS instances without GPU overhead.
2. **GPU Worker Isolation**: Dedicated GPU inference nodes handle heavy video diffusion and image generation tasks.
3. **Model Sovereignty**: First-party self-hosted model adapters (`AFRINA_SELF_HOSTED`) are prioritized over external APIs.
4. **Clean SDK Reuse**: The `:afrina-core` module provides a stable public client (`AfrinaSdkClient`) for both local Android applications and remote REST consumers.
