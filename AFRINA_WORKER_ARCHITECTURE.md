# AFRINA Worker Architecture

## Worker Model
1. **Heartbeat & Health Monitoring**: Workers report VRAM availability, active job count, and temperatures every 10 seconds.
2. **Task Pulling & Work Queues**: Workers pull queued jobs from `AfrinaInferenceJobManager` matching their registered model capabilities.
3. **Graceful Cancellation & Preemption**: Jobs can be cancelled mid-step without corrupting worker memory or model weights.
4. **Fault Recovery**: Interrupted jobs automatically requeue or fail with actionable diagnostics.
