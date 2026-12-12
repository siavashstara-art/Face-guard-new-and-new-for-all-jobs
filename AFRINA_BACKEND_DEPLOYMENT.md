# AFRINA Backend Deployment Guide

## Architecture Layout
- **Control Plane**: Standard Ubuntu 22.04 LTS / 24.04 LTS instance (2-4 vCPUs, 8GB RAM, SSD storage). Runs JVM runtime or containerized `:afrina-core` control-plane services.
- **Database & Storage**: PostgreSQL or SQLite for metadata, and S3-compatible object storage (e.g. MinIO, Cloudflare R2, AWS S3) for generated media assets.
- **GPU Inference Cluster**: Kubernetes / Ray / Slurm cluster managing NVIDIA A100 / H100 / RTX 4090 workers running PyTorch / vLLM / Diffusers.
