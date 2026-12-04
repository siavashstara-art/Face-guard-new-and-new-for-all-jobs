# FaceCard System Architecture & Security Model

**Brand Hierarchy:** `FB New Meta -> ABLE CITY (تواناسیتی) -> AFRINA (آفرینا) -> FaceCard`  
**Package ID:** `com.facecard.salon` (`namespace = "com.example"`)  

## 1. Layer Separation (MVVM + Clean Architecture)
- **Domain Models (`com.example.afrina.facecard.model`)**: Immutable Kotlin domain models covering 6 business categories, visitor sales pipeline statuses, media categories, salon customers/services/staff/appointments, commission settlements, CRM records, ownership claims, and subscription entitlements.
- **Persistence (`com.example.afrina.core.data.local` & `facecard.data.local`)**: Room Database (`AfrinaDatabase` v4) with full migration chain `MIGRATION_1_2 -> MIGRATION_2_3 -> MIGRATION_3_4`. FaceCard introduces 10 relational tables (`fc_businesses`, `fc_business_photos`, `fc_visitor_visits`, `fc_customers`, `fc_services`, `fc_staff`, `fc_appointments`, `fc_commission_settlements`, `fc_crm_interactions`, `fc_ownership_requests`).
- **Media Storage (`MediaStoragePort` / `LocalPrivateMediaStorage`)**: Stores JPEG images compressed on `Dispatchers.IO` inside `filesDir/facecard_media/<sanitized_businessId>/`. Enforces cross-business isolation and canonical path boundaries before deleting files. Designed around a clean `MediaStoragePort` interface so cloud object storage sync can be plugged in later without rewriting ViewModels or DAOs.
- **Repository (`FaceCardRepository`)**: Enforces business invariants including signature deduplication, cross-business cover/logo guard, SQL time-overlap conflict check for staff appointments, commission percentage rounding, and security audit logging.
- **Presentation (`com.example.afrina.facecard.ui.*` & `AfrinaNavigation`)**: Jetpack Compose Material 3 with responsive bottom bar / tablet navigation rail, Snackbar feedback loop, RTL Persian + LTR English typography, and nested access to AFRINA Studio with `BackHandler`.

## 2. Database Integrity & Business Invariants
- **No Fabricated Data:** Directory starts empty (`fc_businesses`) until rows are imported from verified CSV/JSON files or recorded manually in the field.
- **Payment Integrity:** Subscription tiers define plan entitlements cleanly (`maxStaff`, `aiAssistantIncluded`, `crmEnabled`, `analyticsEnabled`) without simulating fake payment approvals or gateway charges.
- **Appointment Safety:** `SalonAppointmentDao.countOverlappingForStaff` prevents double-booking a staff member across `[startEpochMs, endEpochMs)` while ignoring cancelled appointments.

## 3. Security Rules
- Android Keystore AES-256-GCM hardware-backed vault (`AndroidKeystoreVault`) encrypts optional user-supplied tokens at rest.
- No private AI API keys, keystore passwords, or server credentials are hardcoded in source files or packaged into APKs.
- Runtime `CAMERA` permission requested explicitly via Jetpack Compose `RequestPermission`; zero broad storage permissions (`READ_MEDIA_IMAGES` / `READ_EXTERNAL_STORAGE`) declared — gallery picks use `PickVisualMedia`.
