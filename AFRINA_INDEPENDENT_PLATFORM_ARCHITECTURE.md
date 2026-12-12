# AFRINA Independent AI Platform Architecture

## Overview
AFRINA AI CORE is structured as a first-party, independent AI platform rather than a mere client wrapper around third-party APIs. The architecture separates public API gateway operations, customer identity, API key management, usage metering, quotas, model registries, and GPU inference worker execution.

## Architectural Layers
1. **Public API Gateway (`AfrinaPublicApiGateway`)**: Authenticates clients via HMAC / SHA-256 API keys (`AfrinaApiKeyManager`), enforces rate limits and quotas (`AfrinaQuotaManager`), and routes requests to self-hosted or optional providers.
2. **First-Party Control Plane**: Manages tenant isolation, billing contracts (`AfrinaBillingContract`), usage metering (`AfrinaUsageMeter`), and inference job queues (`AfrinaInferenceJobManager`).
3. **Inference Workers & Model Registry (`AfrinaModelRegistry`)**: Independent GPU execution nodes running self-hosted open-weight image and video models (`SelfHostedModelAdapter`).
