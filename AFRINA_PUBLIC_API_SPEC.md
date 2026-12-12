# AFRINA Public API Specification (v1)

## Base URL
`https://api.afrina.ai/v1`

## Authentication
`Authorization: Bearer <API_KEY>`

API keys start with `afrina_live_` and are hashed using SHA-256 before persistence.

## Core Endpoints
- `POST /v1/image/generate`: Generate images from text or image prompts.
- `POST /v1/video/generate`: Generate video scenes with duration and aspect ratio options.
- `POST /v1/audio/generate`: Synthesize dialogue and voice tracks.
- `POST /v1/creative/projects`: Initialize screenplay and storyboard pre-production projects.
- `POST /v1/media/compose`: Timeline assembly, audio track integration, and export.
- `GET /v1/jobs/{job_id}`: Query asynchronous job status and progress.
- `POST /v1/jobs/{job_id}/cancel`: Cancel active jobs.
- `GET /v1/media/{media_id}`: Retrieve secure temporary download URL for generated assets.
