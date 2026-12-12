# AFRINA Model Deployment Guide

## Deployment Steps
1. Register model weights and descriptors in `AfrinaModelRegistry`.
2. Provision GPU worker nodes supporting CUDA / ROCm runtimes.
3. Configure `SelfHostedModelAdapter` health checks and resource monitoring.
