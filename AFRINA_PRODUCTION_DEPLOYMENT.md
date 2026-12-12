# AFRINA Production Deployment Guide

## Deployment Checklist
1. **Control Plane**:
   - Ensure TLS 1.3 certificates configured.
   - Configure PostgreSQL database with connection pooling.
   - Set control-plane secrets in environment variables (`AFRINA_CONTROL_PLANE_SECRET`).
2. **GPU Worker Nodes**:
   - Install NVIDIA Container Toolkit.
   - Verify CUDA 12.4+ drivers.
   - Mount local NVMe storage for weights cache.
3. **Smoke Tests**:
   - Run `./gradlew testDebugUnitTest :afrina-core:test`.
   - Submit test generation job using founder API key.
