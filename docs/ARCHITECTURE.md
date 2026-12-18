# Architecture

Clean Architecture + MVVM. Dependencies point inward: `feature → domain ← data`.

```
com.talhacloud
├── MainActivity.kt            single activity (edge-to-edge)
├── app/                       Application (Hilt, seeds categories), root composable
├── core/
│   ├── common/                qualifiers, formatters
│   ├── designsystem/          theme, colors, GlassCard, GradientButton, StorageRing, CategoryStyle
│   ├── navigation/            TopLevelDestination, NavHost, bottom bar
│   ├── database/              Room: TalhaDatabase, entities, DAOs
│   └── preferences/           DataStore: UserPreferencesDataSource
├── data/
│   ├── remote/                Part 3: GoogleAuthorizer (Identity Services), DriveApiClient (Drive v3), DriveRemoteDataSource, DriveSessionStore
│   ├── local/                 entity <-> domain mappers
│   └── repository/            repository implementations
├── domain/
│   ├── model/                 pure Kotlin models
│   ├── repository/            interfaces
│   └── usecase/               use cases
├── feature/                   dashboard, backup, files, settings (Screen + ViewModel each)
└── di/                        Hilt modules
```

## Data ownership
- **DataStore** is the source of truth for the user's category selection, auto-backup flag, backup mode, Wi-Fi-only and theme.
- **Room** tracks backup records and per-category last-backup time. `BackupCategoryEntity.enabled` is reserved for Part 4. No credentials or tokens are ever stored in Room.
- Auto-backup and backup mode are written together so they cannot disagree.

## UI conventions
- One immutable `UiState` data class per screen, exposed as `StateFlow`, collected with `collectAsStateWithLifecycle`. Loading, empty and error states exist for each screen.
- One-shot messages (snackbars) are modelled as state and cleared after display.
- All strings are in `strings.xml`. Test tags: `home_screen`, `backup_screen`, `files_screen`, `settings_screen`, `nav_*`.

## Extension points
| Part | Where to extend |
|---|---|
| 2 UI refinement | `core/designsystem`, feature screens |
| 3 Google OAuth + Drive v3 | **Done.** `data/remote`, `DriveRepositoryImpl`, `feature/drive/DriveViewModel`. Part 4 should obtain tokens through `DriveRepository`/`GoogleAuthorizer` and read the folder id from `DriveConnectionState.Connected.folder` |
| 4 Backup engine | `StartBackupUseCase` (returns `EngineUnavailable` now), `BackupRecordRepository`, `BackupCategoryRepository.setLastBackupAt` |
| 5 Scheduling | WorkManager (dependency already added); read `UserSettings.autoBackupEnabled` / `wifiOnly` |
| 6 Restore | `FilesViewModel` + `CloudFileItem` |
| 7 Encryption | Settings "Encryption" / "Recovery key" rows |
| 8 Release | `proguard-rules.pro`, signing, final test pass |

## Google Drive (Part 3)
- `DriveRepositoryImpl` is the single owner of connection state (`StateFlow<DriveConnectionState>`, `StateFlow<DriveStorageState>`).
- Token: in-memory field only. On 401 or missing token it asks `GoogleAuthorizer.authorize()` again (silent when consent exists, otherwise a consent screen launched by the UI via `StartIntentSenderForResult`).
- DataStore keys: `drive_account_email`, `drive_account_name`, `drive_folder_id`, `drive_folder_name`. No tokens anywhere on disk.
- Folder logic: saved id (verified) -> search app-visible folder -> create. Never `appDataFolder`.
- Background limitation: see `docs/GOOGLE_DRIVE_SETUP.md` ("Limits for future background backup").
