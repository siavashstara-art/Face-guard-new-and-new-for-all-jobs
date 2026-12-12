# AFRINA Inference Operations

## Operations & Monitoring
- **VRAM Backpressure**: `AfrinaGpuWorkerManager` monitors free VRAM before dispatching jobs to prevent Out-Of-Memory (OOM) crashes.
- **Circuit Breakers**: Consecutive inference errors pause new allocations to unhealthy workers.
- **Audit Trails**: Every inference run is recorded in `AfrinaUsageMeter` with elapsed time, tokens/seconds, and seed parameters.
