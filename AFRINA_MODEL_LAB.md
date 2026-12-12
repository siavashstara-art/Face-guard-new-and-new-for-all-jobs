# AFRINA Model Lab

## Overview
The AFRINA Model Lab is an internal research and model adaptation engine enabling AFRINA to fine-tune and develop specialized models independently.

## Lab Subsystems
- **Dataset Registry (`AfrinaDatasetRegistry`)**: Stores metadata, versioning, provenance, and sensitive-data filters.
- **Training Manager (`AfrinaTrainingManager`)**: Orchestrates LoRA and adapter fine-tuning jobs on dedicated GPU workers.
- **Checkpoint Manager (`AfrinaCheckpointManager`)**: Preserves intermediate weights and step losses for fault tolerance.
- **Model Evaluator (`AfrinaModelEvaluator`)**: Runs quality, prompt adherence, temporal consistency, and safety evaluations.
- **Version Manager (`AfrinaModelVersionManager`)**: Enforces lifecycle transitions (`EXPERIMENTAL` → `EVALUATED` → `APPROVED` → `STAGING` → `PRODUCTION`).
