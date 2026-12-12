# AFRINA Public API Specification

## Authentication
All requests to the AFRINA Public API must include an Authorization header with a valid API key:
`Authorization: Bearer afrina_live_...`

## Endpoints
- `POST /api/v1/inference/image`: Submit text-to-image or image-to-image generation requests.
- `POST /api/v1/inference/video`: Submit text-to-video or image-to-video jobs.
- `GET /api/v1/inference/jobs/{jobId}`: Poll job status, progress, and output asset URIs.
- `DELETE /api/v1/inference/jobs/{jobId}`: Cancel an active inference job.
