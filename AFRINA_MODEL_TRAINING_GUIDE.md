# AFRINA Model Training Guide

## Fine-Tuning Execution Flow
1. Register curated dataset in `AfrinaDatasetRegistry`.
2. Configure LoRA hyperparameters (learning rate `1e-4`, rank 16, alpha 32).
3. Request owner approval checkpoint for compute allocation.
4. Launch training worker; stream loss metrics and checkpoints to `AfrinaCheckpointManager`.
5. Save final artifact in Safetensors format.
