# AFRINA Core Architecture (Prompts 01 - 26)

## 1. System Topology
The AFRINA AI platform is structured across modular, decoupled layers:
- **Client & App Layer**: Android / Compose `:app` (FaceCard salon, studio client) and external apps communicating via `:afrina-core` SDK.
- **Unified Kernel & Runtime (`AfrinaCoreKernel`)**: Central entry point coordinating AI routing, personas, affective regulation, memory, agents, workflows, and security.
- **Multimodal & Production Engines**:
  - Image Generation Orchestrator (`ImageGenerationOrchestrator`)
  - Video Generation Orchestrator (`VideoGenerationOrchestrator`)
  - Scenario, Screenplay & Storyboard Pre-production (`CreativePreProductionEngine`)
  - AI Director & Production Task Orchestrator (`AiDirectorOrchestrator`)
  - Media Composition & Audio-Video Synchronization (`MediaCompositionEngine`)
  - Media Quality & Publishing Prep (`MediaQualityAnalyzer`, `MediaExportOrchestrator`)
- **First-Party Platform & Model Serving**:
  - Public API Gateway (`DefaultAfrinaPublicApiGateway`)
  - API Key & Customer Manager (`DefaultAfrinaApiKeyManager`)
  - Usage Metering & Quotas (`DefaultAfrinaUsageMeter`, `DefaultAfrinaQuotaManager`)
  - Model Registry (`DefaultAfrinaModelRegistry`)
  - GPU Worker Manager (`DefaultAfrinaGpuWorkerManager`)
  - Model Lab & Fine-Tuning (`DefaultAfrinaModelLab`)
  - Developer Portal (`DefaultDeveloperPortalManager`)

## 2. Independence and Sovereign Execution
AFRINA prioritizes self-hosted model execution (`AFRINA_SELF_HOSTED`) over third-party APIs. External commercial APIs (like Gemini, OpenAI, or Runway) are strictly optional fallbacks and never mandatory production requirements.
