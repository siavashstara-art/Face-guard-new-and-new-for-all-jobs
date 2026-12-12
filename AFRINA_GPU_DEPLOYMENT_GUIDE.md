# AFRINA GPU Deployment Guide

## Hardware Specifications
- **Video Generation Nodes**: NVIDIA A100 (40GB/80GB) or RTX 4090 (24GB).
- **Image Generation Nodes**: NVIDIA RTX 4080 (16GB) or A10G (24GB).

## Deployment Commands
```bash
# Verify NVIDIA driver and CUDA installation
nvidia-smi

# Launch AFRINA worker container
docker run --gpus all -d \
  -e AFRINA_CONTROL_PLANE_URL=https://api.afrina.ai \
  -e WORKER_AUTH_TOKEN=secret_token \
  afrina/gpu-worker:v1.0.0
```
