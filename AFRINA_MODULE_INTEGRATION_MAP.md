# AFRINA Module Integration Map

## End-to-End Pipeline
```
[External Dev / Android App]
             │
             ▼
[AfrinaSdkClient / AfrinaPublicApiGateway]
             │  (HMAC / SHA-256 Auth & Quota Check)
             ▼
[AfrinaCoreKernel & Security Engine]
             │  (RBAC & Tenant Namespace Isolation)
             ▼
[Creative Pre-Production Engine]
  ├─ Scenario Generation
  ├─ Character Consistency
  └─ Storyboard Shot Breakdown
             │
             ▼
[AI Director Orchestrator]
  ├─ Dependency DAG
  ├─ Cost Tracking & Ledger
  └─ Human Approval Checkpoints
             │
      ┌──────┴──────┐
      ▼             ▼
[Image Engine]  [Video Engine]
      │             │
      └──────┬──────┘
             ▼
[Voice Engine / TTS & Music Cues]
             │
             ▼
[Media Composition Engine]
  ├─ Timeline Assembly
  └─ Audio/Video Duration Synchronization
             │
             ▼
[Quality Control & Export Preset]
             │
             ▼
[Storage & Asset Delivery URL]
```
