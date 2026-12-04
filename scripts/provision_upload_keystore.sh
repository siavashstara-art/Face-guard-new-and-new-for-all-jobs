#!/usr/bin/env bash
set -euo pipefail

# Idempotent FaceCard Android upload keystore provisioner.
# Generates my-upload-key.jks locally (never printed or committed) and optionally uploads
# signing secrets to GitHub Actions via authenticated `gh` CLI.

KEYSTORE_FILE="${KEYSTORE_PATH:-my-upload-key.jks}"
KEY_ALIAS="${KEY_ALIAS:-upload}"
DNAME="${KEYSTORE_DNAME:-CN=FaceCard, OU=AFRINA, O=ABLE CITY, L=Tehran, S=Tehran, C=IR}"

if ! command -v keytool >/dev/null 2>&1; then
  echo "ERROR: keytool not found on PATH." >&2
  exit 1
fi

if [ ! -f "$KEYSTORE_FILE" ]; then
  echo "Generating new PKCS12 upload keystore at $KEYSTORE_FILE (alias=$KEY_ALIAS)..."
  GEN_PASS=$(python3 - <<'PY'
import secrets, string
alphabet = string.ascii_letters + string.digits
print(''.join(secrets.choice(alphabet) for _ in range(32)))
PY
)
  STORE_PASSWORD="${STORE_PASSWORD:-$GEN_PASS}"
  KEY_PASSWORD="${KEY_PASSWORD:-$STORE_PASSWORD}"

  keytool -genkeypair \
    -v \
    -keystore "$KEYSTORE_FILE" \
    -storetype PKCS12 \
    -alias "$KEY_ALIAS" \
    -keyalg RSA \
    -keysize 2048 \
    -validity 10000 \
    -storepass "$STORE_PASSWORD" \
    -keypass "$KEY_PASSWORD" \
    -dname "$DNAME" >/dev/null 2>&1

  chmod 600 "$KEYSTORE_FILE"
  echo "Keystore created cleanly at $KEYSTORE_FILE (permissions 600)."
  echo "IMPORTANT: Store your STORE_PASSWORD / KEY_PASSWORD and base64 backup in a secure password manager."
else
  echo "Keystore $KEYSTORE_FILE already exists. Skipping generation."
  if [ -z "${STORE_PASSWORD:-}" ] || [ -z "${KEY_PASSWORD:-}" ]; then
    echo "NOTE: Provide existing STORE_PASSWORD and KEY_PASSWORD env vars to sync GitHub Secrets."
  fi
fi

# Verify SHA fingerprints safely without exposing passwords
if [ -n "${STORE_PASSWORD:-}" ]; then
  echo "Public Certificate Fingerprints:"
  keytool -list -v -keystore "$KEYSTORE_FILE" -alias "$KEY_ALIAS" -storepass "$STORE_PASSWORD" \
    | grep -E "Alias name:|Owner:|Valid from:|SHA1:|SHA256:" || true
fi

if command -v gh >/dev/null 2>&1 && gh auth status >/dev/null 2>&1; then
  if [ -n "${STORE_PASSWORD:-}" ] && [ -n "${KEY_PASSWORD:-}" ]; then
    echo "Uploading signing secrets to GitHub repository via gh CLI..."
    base64 -w 0 "$KEYSTORE_FILE" | gh secret set FACECARD_UPLOAD_KEYSTORE_BASE64
    printf '%s' "$STORE_PASSWORD" | gh secret set STORE_PASSWORD
    printf '%s' "$KEY_PASSWORD" | gh secret set KEY_PASSWORD
    printf '%s' "$KEY_ALIAS" | gh secret set KEY_ALIAS
    echo "GitHub Secrets synced: FACECARD_UPLOAD_KEYSTORE_BASE64, STORE_PASSWORD, KEY_PASSWORD, KEY_ALIAS"
  else
    echo "SKIPPED GitHub Secret upload: STORE_PASSWORD or KEY_PASSWORD not set in environment."
  fi
else
  echo "NOTICE: gh CLI is not installed or not authenticated. Manual secret setup required in GitHub UI."
fi
