# FaceCard Credential & Environment Inventory

Zero secret values are embedded in APK/AAB builds or committed to version control.

| Service / Credential | Purpose | Required Now? | App Works Without It? | Storage Location | Owner Auth Needed? |
|---|---|---|---|---|---|
| `GEMINI_API_KEY` (Placeholder in `.env.example`) | Optional server/cloud AI proxy integration | No | Yes (Full offline FaceCard suite works) | AI Studio Secrets / Backend Secret Manager (never bundled cleanly in release APK) | Yes |
| `FACECARD_UPLOAD_KEYSTORE_BASE64` | Base64-encoded PKCS12 upload keystore for CI release builds | Yes (Release CI only) | Debug builds work without it | GitHub Actions Secrets | Yes (Repo Admin) |
| `STORE_PASSWORD` & `KEY_PASSWORD` | Release signing passwords read via env in Gradle | Yes (Release CI/Local) | Debug builds work without it | Environment Variables / GitHub Actions Secrets | Yes |
| `KEY_ALIAS` (`upload`) | Key alias inside upload keystore | Yes (Release) | Yes | GitHub Actions Secrets / `app/build.gradle.kts` (`upload`) | No |
| Android Keystore AES-256-GCM Vault | Hardware-backed encryption for local operator tokens | No | Yes | On-device `AndroidKeyStore` | No |
| Control-Plane OAuth2 / Backend HTTPS | Future multi-visitor sync, live directory cloud sync & AI proxy | Future Phase | Yes (Full offline Room DB + local media) | Remote Backend + Android Credential Manager / AppAuth | Yes |

## Secret Hygiene Checks
- `.gitignore` excludes `*.jks`, `*.keystore`, `*.p12`, `.env`, `.env.*`, `keystore.properties`, and `debug.keystore`.
- `.env.example` contains safe non-secret placeholder keys only (`GEMINI_API_KEY=your_api_key_here`).
