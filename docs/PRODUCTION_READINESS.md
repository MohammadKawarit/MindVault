# MindVault — Production Readiness Review

**Review date:** March 2026
**Verdict:** **Not production-ready** until critical security and release items are addressed.

---

## Executive summary

The app has a solid multi-module architecture, on-device AI, and encrypted storage. Several **blocker** issues (PIN stored in plaintext, missing release signing, missing ProGuard rules) and a number of **should-fix** items must be resolved before shipping to production.

---

## Critical (must fix before production)

### 1. **PIN stored and compared in plaintext (security)**

- **Location:** `PinSetupActivity.kt`, `PinAuthActivity.kt`, `PreferenceRepositoryImpl` (SharedPreferences key `hashed_pin`).
- **Issue:** The “PIN” is stored and compared as plain text. Comments say “for simplicity” / “placeholder for hashing.”
- **Risk:** Anyone with backup or root access can read the PIN from SharedPreferences.
- **Fix:** Store only a one-way hash (e.g. SHA-256 with salt, or use AndroidX Security Crypto). On setup: hash the PIN and save the hash. On auth: hash the entered PIN and compare with stored hash. Never store or compare raw PIN.

### 2. **Missing ProGuard rules**

- **Location:** `app/build.gradle.kts` references `proguard-rules.pro` for release; the file does not exist.
- **Risk:** Release build may fail or strip required classes (Koin, ObjectBox, ONNX, reflection).
- **Fix:** Add `app/proguard-rules.pro` with keep rules for Koin, ObjectBox, Room, ONNX Runtime, and any model/serialization used at runtime. A minimal starter file has been added; expand as needed.

### 3. **No release signing configuration**

- **Location:** `app/build.gradle.kts` — no `signingConfigs` or `release.signingConfig`.
- **Risk:** You cannot build a Play Store–ready release APK/AAB.
- **Fix:** Add a `release` signing config (keystore path, key alias, passwords). Use environment variables or a separate, gitignored properties file for credentials; never commit keystore or passwords.

---

## High priority (should fix before production)

### 4. **ObjectBox not using encryption in production**

- **Location:** `App.kt` — `MyObjectBox.builder().androidContext(this).build()` with no `.encryption(key)`.
- **Issue:** ObjectBox is built without encryption; only Room uses SQLCipher.
- **Risk:** ObjectBox data (e.g. embeddings, vector index) is stored in plaintext on device.
- **Fix:** Use `SecurityUtils.getObjectBoxEncryptionKey(this)` (or equivalent) and pass it to `MyObjectBox.builder().encryption(key).androidContext(this).build()`, handling key generation/retrieval as in `SecurityUtils`.

### 5. **Billing / Play services on unsupported devices**

- **Location:** Logs show “In-app billing API version 3 is not supported” and “Billing client setup failed” on emulator/some devices.
- **Issue:** No graceful degradation when Billing is unavailable; possible null or inconsistent subscription state.
- **Risk:** Crashes or wrong tier (e.g. Pro vs Free) on devices without Play or with old Play version.
- **Fix:** Treat “billing unavailable” as free tier; guard all billing and subscription UI with null/availability checks; avoid assuming `BillingClient` is always connected.

### 6. **Database schema export disabled**

- **Location:** `AppDatabase.kt` — `exportSchema = false`.
- **Issue:** Room schema is not exported; migrations are harder to maintain and verify.
- **Fix:** Set `exportSchema = true`, point to a directory (e.g. `schemas/`), and add the schema to version control so future migrations are safe and reviewable.

### 7. **ChatActivity and other activities without explicit `android:exported`**

- **Location:** `AndroidManifest.xml` — `ChatActivity`, `PinAuthActivity`, `PinSetupActivity` have no `android:exported`.
- **Risk:** On older AGP/targetSdk, default can be true; unnecessary exposure.
- **Fix:** Set `android:exported="false"` for any activity that is not the launcher and has no intent-filters that should open from outside the app.

---

## Medium priority (recommended)

### 8. **No crash or analytics reporting**

- **Issue:** No Firebase Crashlytics, Sentry, or similar; only `Log` and in-memory error handling.
- **Risk:** Production crashes and errors are hard to detect and debug.
- **Fix:** Add a crash-reporting SDK (e.g. Crashlytics), with user consent and privacy policy; optionally add minimal analytics for non-PII events.

### 9. **Verbose / debug logging in production**

- **Location:** `ClipEmbeddingService.kt`, `GemmaQaService.kt` — `Log.d` / `Log.w` with model names and timing.
- **Risk:** Leaks implementation details and timing in logcat.
- **Fix:** Use `BuildConfig.DEBUG` or a logger that is no-op in release (e.g. `AppLogger`), or strip verbose logs via ProGuard.

### 10. **AI model assets are placeholders**

- **Location:** `ai/src/main/assets/` — `text_encoder.onnx`, `image_encoder.onnx`, `gemma-2b-it-quantized.onnx`, `tokenizer.model` are 0-byte.
- **Issue:** App tolerates missing models (good), but core AI features do nothing until real models are shipped or downloaded.
- **Fix:** Document clearly in README and in-app that “full AI” requires downloading or bundling real models; consider in-app model download with progress and error handling.

### 11. **MainActivity closes app on biometric “unknown error”**

- **Location:** `MainActivity.kt` — `else -> { isAuthenticated = false; finishAndRemoveTask(); }`.
- **Issue:** Any unrecognized biometric state exits the app immediately.
- **Fix:** Prefer falling back to PIN (e.g. `checkPinFallback()`) when possible; only finish if no PIN is available or after user cancel.

### 12. **Limited test coverage**

- **Location:** Only `domain` has unit tests (e.g. `SemanticSearchUseCaseTest`, `AskQuestionUseCaseTest`).
- **Issue:** No integration or UI tests; regressions in app/worker/ai/data are easy to introduce.
- **Fix:** Add critical-path tests (e.g. search, chat, PIN flow, billing state) and run them in CI.

---

## Low priority / polish

### 13. **Version and versioning strategy**

- **Location:** `versionCode = 1`, `versionName = "1.0"` in `app/build.gradle.kts`.
- **Fix:** Plan versionCode bumps for every Play upload and optional versionName scheme (e.g. semantic or date-based).

### 14. **Backup and fullBackupContent**

- **Location:** `android:allowBackup="true"` with `fullBackupContent="@xml/backup_rules"`.
- **Risk:** If backup rules include sensitive prefs (e.g. security_prefs, PIN), they could be restored to another device.
- **Fix:** Ensure `backup_rules` and `data_extraction_rules` exclude encryption keys, PIN hash, and any sensitive DB or prefs; document what is backed up.

### 15. **Dependency freshness**

- **Location:** Various libraries in `build.gradle.kts` and module scripts.
- **Fix:** Periodically update dependencies and check for CVEs (e.g. Android Security Bulletin, dependency check tools).

---

## What’s in good shape

- **Architecture:** Clear separation (app, domain, data, ai, worker); use cases and repositories are well scoped.
- **Security (partial):** Room DB encrypted with SQLCipher; keys in Android Keystore; `SecurityUtils` for DB and ObjectBox key generation.
- **Stability:** Embedding/QA services tolerate missing or empty ONNX assets; single BoxStore instance; onboarding and permissions avoid duplicate prompts when already granted/completed.
- **Release build:** Minify and ProGuard are enabled for release; once `proguard-rules.pro` and signing are in place, the pipeline is close.
- **UX:** Search and chat show loading and error states; errors are surfaced to the user in a basic but acceptable way.

---

## Checklist before first production release

| Item | Status |
|------|--------|
| PIN hashed (never plaintext) | ❌ |
| ProGuard rules added and tested | ⚠️ (starter file added) |
| Release signing configured | ❌ |
| ObjectBox encryption enabled | ❌ |
| Billing unavailable = free tier, no crash | ⚠️ |
| Room exportSchema = true | ❌ |
| android:exported set on all activities | ❌ |
| Crash reporting (e.g. Crashlytics) | ❌ |
| Production AI models or clear “download required” flow | ❌ |
| Privacy policy and consent for data/crash | ❌ (assumed) |

---

## Recommended order of work

1. **Security:** Implement PIN hashing and secure comparison; enable ObjectBox encryption.
2. **Build:** Add and verify ProGuard rules; configure release signing; test `assembleRelease` and install on a real device.
3. **Robustness:** Harden billing and biometric/PIN fallback; add crash reporting.
4. **Quality:** Enable Room schema export; add tests and CI; then iterate on analytics and dependency updates.

Once the critical and high-priority items are done, the app can be considered **production-ready** for a cautious first release (e.g. internal or limited rollout), with medium/low items addressed in follow-up updates.
