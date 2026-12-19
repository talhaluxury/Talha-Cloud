# My Google Drive: OAuth scopes and verification

## What the feature does
Files tab -> "My Google Drive": lists the signed-in user's existing Drive files (Drive API v3, 50 per page with page tokens), folder navigation, search by name, sort (name, modified, size), real thumbnails from Google, preview of images and PDFs, and download to a location the user chooses. Google Docs/Sheets/Slides are exported to PDF; Forms and other Google-only types cannot be downloaded. It sends only GET requests, so it cannot change, upload or delete anything in the user's Drive.

It is separate from Talha Cloud Backups: backups keep using `drive.file` and the "Talha Cloud Backups" folder. My Drive has its own authorizer (`GmsReadonlyAuthorizer`), its own in-memory token and its own opt-in flag.

## Which scope is the minimum?
| Scope | Class (Google) | Can it list and download files the app did not create? |
|---|---|---|
| `drive.file` | non-sensitive | No. Only files the app created or the user opened/picked with the app. |
| `drive.metadata.readonly` | restricted | Lists metadata only, no file content. |
| `drive.readonly` | restricted | Yes: "See and download all your Drive files". |
| `drive` | restricted | Yes, but also write/delete. Not needed. |

Browsing and downloading everything the user already has needs `drive.readonly`, the narrowest scope that does it. Google recommends `drive.file` with the Google Picker where possible. A picker-based design (user chooses each file) would avoid a restricted scope but cannot offer a full Drive browser, which is what this feature asks for. Decision: keep `drive.file` for backups; use `drive.readonly` only for My Google Drive.

## How the app asks for it
- Nothing is requested before the user taps "Allow read-only access" (the app does not even contact Google for this feature until then).
- The tap starts Google Identity Services authorization for `drive.readonly`; Google shows its own consent screen for the extra scope. Backups are unaffected if the user declines.
- The opt-in is remembered (a boolean in DataStore). On later visits the app does a quiet, no-UI token check. If Google needs consent again (access removed, scope revoked), the user sees the Allow card; consent is never launched automatically.
- Access tokens are held in memory only. A 401 clears the token and retries once; a second 401 shows "session expired, authorize again".
- "Turn off My Google Drive on this phone" clears the token, the opt-in and cached previews. The app cannot revoke the grant at Google; users can remove it in their Google Account > Security > third-party access.
- Previews are written to the app's private cache and deleted when the preview closes or the screen is left. Thumbnails are cached in memory only and only fetched from Google https hosts.

## Google verification: what applies (not yet done)
`drive.readonly` is a **restricted** scope. Per Google's documentation (https://developers.google.com/identity/protocols/oauth2/production-readiness/restricted-scope-verification):
- Apps requesting restricted scopes need OAuth app verification (consent screen, privacy policy, homepage, a demo video showing the scope in use, justification for why a narrower scope is not enough) and must meet the Limited Use requirements of the Google API Services User Data Policy.
- A **security assessment** (CASA framework, by a Google-approved assessor, repeated every 12 months) is required for apps that store or transmit restricted-scope data on servers, or can access it from or through a third-party server. Talha Cloud reads Drive data directly on the device and has no backend of its own for this data, so the assessment may not apply, but that is Google's decision during review; confirm in the verification form. Adding a server later would change this.
- Verification can take several weeks.

**Status: this app is NOT verified by Google for `drive.readonly`.** Until verification is approved:
- Keep the OAuth consent screen in Testing and add the Google accounts that will use My Drive as test users; other users cannot complete consent, or will see an "unverified app" warning.
- Add `https://www.googleapis.com/auth/drive.readonly` to the scopes on the consent screen in Google Cloud Console (API & Services > OAuth consent screen > Data access).
- The Android OAuth client (package + SHA-1 of the signing certificate) already used for backups is reused.
- Do not describe the feature as approved or publicly available until Google confirms verification.
