# AFRINA GPU Infrastructure Requirements

## Requirements per Node
- **Image Generation (e.g. Stable Diffusion XL / Flow models)**: Min 16GB VRAM, 32GB System RAM, 100GB NVMe Storage.
- **Video Generation (e.g. Open-Weight Diffusion Video)**: Min 24GB+ VRAM (NVIDIA A10G / RTX 4090 / A100), 64GB System RAM, 250GB NVMe Storage.
- **Control Plane**: Can run on standard CPU instances (no GPU required).
