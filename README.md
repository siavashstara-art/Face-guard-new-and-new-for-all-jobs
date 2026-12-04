# FaceCard — Multi-Industry Salon & Appointment Platform

**Ecosystem Identity Hierarchy:**  
`FB New Meta` -> `ABLE CITY (تواناسیتی)` -> `AFRINA (آفرینا)` -> **`FaceCard`**

- **Package / Application ID:** `com.facecard.salon`
- **Minimum SDK:** Android 7.0 (API 24)
- **Target / Compile SDK:** API 36 (36.1)
- **Languages:** Persian (`fa`, RTL default) + English (`en`, LTR switchable)
- **Visual Theme:** Obsidian Black, Royal Gold (`#D4AF37`), Champagne Gold (`#F2D98D`), Warm Ivory (`#F8F4EC`) with `Lalezar` + `Vazirmatn` + `JetBrains Mono` typography.

---

## Core Modules

1. **Multi-Industry Business Platform (`FaceCardDashboardScreen`)**
   Supports Men's Barbershops, Women's Beauty Salons, Beauty & Aesthetic Clinics, Bridal & Wedding Houses, Fashion Boutiques, and Other Appointment-Based Businesses.
2. **Tehran Salon Directory (`DirectoryScreen` & `DirectorySerializer`)**
   Offline Room SQLite database (`fc_businesses`), name & neighborhood search, category filtering, normalized signature deduplication (normalizing Persian/Arabic `ك`/`ک` and `ي`/`ی` variants + phone digits), CSV/JSON import & export, manual creation, and honest empty state (zero fabricated salon records).
3. **Field Visitor Sales Workspace & Camera Documentation (`VisitorWorkspaceScreen` & `FaceCardCameraCaptureDialog`)**
   8-stage visitor pipeline (`NEW` -> `CONVERTED` / `NOT_INTERESTED`), visit logs, follow-up scheduling, CameraX live viewfinder + `TakePicture` + zero-permission Android Photo Picker (`PickVisualMedia`), photo categorization (`EXTERIOR`, `INTERIOR`, `ENTRANCE`, `EQUIPMENT`, `STAFF`, `OTHER`), and app-private compressed storage isolated per `businessId` (`LocalPrivateMediaStorage`).
4. **Salon Operations, Owner Portal & Subscriptions (`SalonOperationsScreen`)**
   Customers, services, staff rosters, non-overlapping staff appointment scheduling (SQL time-overlap check), automatic commission settlement calculation, CRM interactions, ownership verification claims, 4-tier subscription entitlements (`FREE_DEMO`, `BASIC`, `PROFESSIONAL`, `PREMIUM`), and live business card preview.
5. **Ecosystem Settings & AFRINA Control Plane (`FaceCardEcosystemSettingsScreen` & `AFRINA Studio`)**
   Credential inventory, hardware-backed Android Keystore AES-256-GCM vault, language/theme switching, and full access to the preserved AFRINA Development Cloud studio (AI router, 4-persona architecture, CI/CD, and projects).

---

## Quick Verification & Build

```bash
# 1. Run all unit & Robolectric Compose UI / Room migration tests (50 tests)
gradle :app:testDebugUnitTest

# 2. Run Android Lint
gradle :app:lintDebug

# 3. Build Debug APK
gradle :app:assembleDebug

# 4. Provision upload keystore & optional GitHub secrets (run once locally)
./scripts/provision_upload_keystore.sh

# 5. Build Signed Release APK & AAB (with env vars configured)
gradle :app:assembleRelease :app:bundleRelease
```

See `/docs/` for detailed architecture, credential inventory, signing & recovery, and QA test reports.
