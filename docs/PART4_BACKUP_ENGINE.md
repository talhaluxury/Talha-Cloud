# Part 4: Real Backup Engine

## How a backup runs
1. The user taps Backup (all, or one category). The engine only starts from a user tap and only for enabled categories.
2. Preflight: Drive connected, internet available, Wi-Fi-only respected.
3. Scan each category and sync the `backup_files` table. Files that vanished are forgotten locally; Drive copies are never deleted.
4. Per file: skip if size + modified time match the last backup; else SHA-256 the real bytes; skip if the same content is already backed up; else upload (resumable) and store the Drive file id.
5. Progress comes from real bytes/files. Pause happens at chunk boundaries (4 MiB), Cancel stops the coroutine, Retry failed re-runs only FAILED rows.

## Categories
| Category | Source | Access |
|---|---|---|
| Photos / Videos | MediaStore | READ_MEDIA_IMAGES/VIDEO (API 33+), "selected photos" access on 14+, READ_EXTERNAL_STORAGE (API 26-32) |
| Documents | folders/files the user picks (SAF), filtered to document types | persistable URI permission |
| Downloads | files/sub-folders the user picks (SAF) | persistable URI permission. Android 11+ blocks picking the whole Download folder |
| Selected folders | folders the user picks (SAF) | persistable URI permission |
| Contacts | ContactsContract, exported to `contacts.vcf` (vCard 3.0) in the app cache | READ_CONTACTS, asked only when the user turns Contacts on |

## Drive flow
`Talha Cloud Backups/{Photos,Videos,Documents,Contacts,Downloads,Selected Folders}`. Folders are looked up by name under the saved root first and only created if missing (once per job, serialised by a mutex). Upload = `POST uploadType=resumable` -> `PUT` 4 MiB chunks with `Content-Range`; after a network error the server offset is queried and the file is re-read from that offset. 401 triggers one token refresh. Changed files replace their own Drive copy, unless another tracked file shares that Drive file, then a new copy is made. Only the `drive.file` scope is used.

## Database (version 2, migration 1->2 only adds tables)
`backup_files`, `backup_jobs`, `backup_history`, `backup_sources` (new); `backup_records` and `backup_categories` unchanged (records still feed the dashboard's recent activity).

## Known limits
- Runs while the app process is alive. There is no foreground service yet, so Android may stop a long backup after the app goes to the background. Scheduling and background work belong to Part 5 (WorkManager).
- Pause stops at the next chunk boundary, not mid-chunk.
- Photo location EXIF is redacted by Android unless ACCESS_MEDIA_LOCATION is added (not requested).
- Contacts export skips photos and custom fields; no restore yet.
- Re-selecting a Drive account does not migrate old backups.
