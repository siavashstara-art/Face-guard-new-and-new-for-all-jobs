# Signing & Keystore Recovery Guide (`com.facecard.salon`)

## 1. Keystore Architecture
`app/build.gradle.kts` reads release signing configuration exclusively from environment variables (never hardcoded):
- `KEYSTORE_PATH` (defaults to `${rootDir}/my-upload-key.jks`)
- `STORE_PASSWORD`
- `KEY_PASSWORD`
- `keyAlias = "upload"`

Debug builds use `debug.keystore` (`debugConfig`), which is gitignored and never modified.

## 2. Generating Upload Keystore & Configuring GitHub Secrets
Run the idempotent provisioning script locally (requires `keytool`, and optionally `gh` CLI authenticated to your repository):

```bash
./scripts/provision_upload_keystore.sh
```

Required GitHub Actions Repository Secrets (for `.github/workflows/android-ci-release.yml`):
1. `FACECARD_UPLOAD_KEYSTORE_BASE64`: `base64 -w 0 my-upload-key.jks`
2. `STORE_PASSWORD`: Keystore password (stored only in password manager + GitHub Secrets)
3. `KEY_PASSWORD`: Key password (stored only in password manager + GitHub Secrets)
4. `KEY_ALIAS`: `upload`

## 3. Verifying Release Artifacts Locally
```bash
apksigner verify --verbose --print-certs app/build/outputs/apk/release/app-release.apk
jarsigner -verify -verbose -certs app/build/outputs/bundle/release/app-release.aab
```

## 4. Upload Key Loss & Recovery Playbook
If `my-upload-key.jks` is lost or compromised **before Play App Signing upload**:
- Simply generate a fresh keystore locally (`rm -f my-upload-key.jks && ./scripts/provision_upload_keystore.sh`) and replace the 4 GitHub Secrets.

If lost or compromised **after publishing on Google Play with Play App Signing enabled**:
1. Generate a **new** upload keystore (`./scripts/provision_upload_keystore.sh`) — do NOT reuse a compromised key.
2. Export the new **public certificate PEM**:
   ```bash
   keytool -export -rfc -keystore my-upload-key.jks -alias upload -file upload_certificate.pem
   ```
3. Open Google Play Console -> **Setup -> App integrity -> App signing -> Request upload key reset**.
4. Upload `upload_certificate.pem` (contains **public** key only — never `.jks` or passwords) and await Google verification.
5. Update `FACECARD_UPLOAD_KEYSTORE_BASE64`, `STORE_PASSWORD`, and `KEY_PASSWORD` in GitHub Secrets once Google confirms the new upload certificate is active.
6. **Never commit `.jks`, `.keystore`, `.p12`, `.env`, or plaintext passwords to Git.**
