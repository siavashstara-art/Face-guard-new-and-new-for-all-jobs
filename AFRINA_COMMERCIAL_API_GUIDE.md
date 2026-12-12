# AFRINA Commercial API Guide

## Quick Start
```bash
curl -X POST https://api.afrina.ai/v1/image/generate \
  -H "Authorization: Bearer afrina_live_..." \
  -H "Content-Type: application/json" \
  -d '{
    "prompt": "Modern architectural portrait with natural lighting",
    "width": 1024,
    "height": 1024
  }'
```

## Error Codes
- `401 Unauthorized`: Missing or revoked API key.
- `403 Quota Exceeded`: Monthly quota consumed.
- `429 Rate Limited`: Request frequency exceeded plan limit.
- `503 Service Unavailable`: GPU workers temporarily drained or reloading models.
