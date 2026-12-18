# Talha Cloud

Personal cloud backup app for Android (Kotlin, Jetpack Compose, Material 3). Google Drive is the storage backend (connection added in Part 3, backup engine in Part 4).

**Status: Part 3 of 8 — Google Drive authorization (on top of Parts 1-2).** You can connect your own Google Drive; the app creates a visible "Talha Cloud Backups" folder. There is still **no backup engine, no restore and no encryption**; the UI says so honestly and nothing is faked.

**Before Drive can connect you must finish the one-time Google Cloud setup: see `docs/GOOGLE_DRIVE_SETUP.md`.**

## What Part 1 contains
- Premium dark purple theme (coral/orange accent, glass cards, glowing dotted storage ring), all native Compose.
- Four tabs: Home, Backup, Files, Settings (Navigation Compose, saved/restored back stack).
- Six backup categories with persisted on/off state (DataStore). Defaults: all enabled, automatic backup off, manual mode, Wi-Fi only on.
- Room database (`backup_records`, `backup_categories`) with DAOs and repositories, ready for Part 4.
- Hilt DI, use cases, ViewModels with immutable `StateFlow` UI state.
- WorkManager dependency only (used in Part 5).

## Build
Requirements: Android Studio Koala+ (or JDK 17 + Android SDK 34), Gradle 8.9.

1. Open the folder in Android Studio and let Gradle sync (it reads `gradle/wrapper/gradle-wrapper.properties`). If the wrapper jar is missing, run `gradle wrapper --gradle-version 8.9` once.
2. Run on a device/emulator (API 26+), or: `./gradlew :app:assembleDebug`
3. Unit tests: `./gradlew :app:testDebugUnitTest`
4. Instrumented tests (Room, navigation): `./gradlew :app:connectedDebugAndroidTest`

GitHub Actions: `.github/workflows/android.yml` runs unit tests and builds the debug APK on every push.

See `docs/ARCHITECTURE.md` for structure and the Part 2–8 extension points.

## Part 2 changes (UI only)
- Palette aligned to the Part 2 spec; new `Spacing`, `TalhaShapes`, `Motion` (appear + press feedback), `SecondaryButton`, `StatusPill` in `core/designsystem`.
- Home: Drive status pill, used/available labels, `StorageInfo?` state (null until Part 3 so no fake values), animated ring.
- Backup: manual-mode card, idle progress card (`BackupProgressUi`), animated category selection.
- Files: connection status, file rows with type icons, category + search filtering (list stays empty until Part 3).
- Settings: "Coming soon" pills for Encryption and Recovery key.
- Navigation: fade + slide transitions.

## Part 3 changes (Google Drive)
- `data/remote`: Identity Services `AuthorizationClient` wrapper, Drive v3 client (HttpURLConnection), find-or-create folder logic, DataStore session store (email + folder id only).
- `domain`: `DriveRepository`, Drive models/errors, use cases. Access tokens live in memory only; never logged, never in Room/DataStore.
- UI: Home (real status + quota), Settings (connect / account / folder / disconnect), Files (folder status).
- Only new permission: `INTERNET`. Scope requested: `drive.file`.
- Tests: fake authorizer / Drive API / store; see `app/src/test/.../data` and `.../feature/DriveViewModelTest.kt`.

## Signing
Permanent signing via GitHub Secrets: see `docs/SIGNING_SETUP.md`. No keystore or password is stored in the repo.
