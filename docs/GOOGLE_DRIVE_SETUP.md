# Google Drive setup (Part 3)

Talha Cloud connects to **your own** Google Drive with the Google Identity Services
`AuthorizationClient` and the Drive API v3. There is no Firebase, no server and no client
secret in the app. Google identifies the app by its **package name + signing certificate
SHA-1**, so a one-time setup in Google Cloud Console is required. The app cannot connect
until you finish it. Nothing in this guide is a real credential; you create your own.

Requested permission: `https://www.googleapis.com/auth/drive.file` only. With it the app can
see and manage **only files and folders it created itself**, not the rest of your Drive.

---

## 1. Open Google Cloud Console
Go to <https://console.cloud.google.com/> and sign in with the Google account you want to use
for this project (it can be your personal account).

## 2. Create or select a project
Top bar → project picker → **New project** → name it e.g. `Talha Cloud` → **Create**. Make sure
it is selected in the project picker afterwards.

## 3. Enable the Google Drive API (v3)
**APIs & Services → Library** → search **Google Drive API** → **Enable**.
(If this is skipped, Drive calls fail with "API not enabled"; the app shows a matching message.)

## 4. Configure the OAuth consent screen
**APIs & Services → OAuth consent screen** (newer consoles call this **Google Auth Platform**).
1. User type / audience: choose **External** (a personal Gmail account cannot use Internal).
2. App name: `Talha Cloud`. User support email and developer contact email: your email.
3. Scopes: add `.../auth/drive.file` (listed as "See, edit, create and delete only the specific
   Google Drive files you use with this app"). It is a non-sensitive scope.
4. Save.

## 5. Audience and test users
While the app's publishing status is **Testing**, only listed **test users** can authorize.
**Audience → Test users → Add users →** add the Google account(s) you will connect (your own
email). Save.

Notes about *Testing* status: Google may expire authorizations for testing apps after about 7 days,
so you may be asked to authorize again. That is expected. Moving to **In production** removes
this limit; because `drive.file` is non-sensitive it normally needs no verification review for
personal use, but check Google's current rules for your case.

## 6. Create an Android OAuth client
**APIs & Services → Credentials → Create credentials → OAuth client ID**
- Application type: **Android**
- Name: `Talha Cloud Android (debug)`
- Package name: `com.talhacloud`
- SHA-1 certificate fingerprint: from step 8 (debug) or step 9 (release)

Click **Create**. **You do not copy any client ID or secret into the app.** The Android client is
only a record on Google's side that says "this package signed with this key may ask for consent".

## 7. Application ID
Must be exactly `com.talhacloud` (it is `applicationId` in `app/build.gradle.kts`). A single typo
causes the DEVELOPER_ERROR described below.

## 8. Get the debug SHA-1

**Option A: Gradle (works anywhere)**
```bash
./gradlew :app:signingReport
```
(or `gradle :app:signingReport` if you have no wrapper). In the output find the **debug** variant:
```
Variant: debug
Config: debug
Store: /home/you/.android/debug.keystore
Alias: AndroidDebugKey
SHA1: AA:BB:CC:...        <-- copy this
```

**Option B: keytool**
```bash
keytool -list -v -keystore ~/.android/debug.keystore -alias androiddebugkey -storepass android -keypass android
```

**Option C: GitHub Actions only (no PC)**
Follow `docs/SIGNING_SETUP.md`: it creates one permanent keystore on your phone with Termux,
stores it as GitHub Secrets, and makes every CI APK use it. Use that keystore's SHA-1 here.

Paste the SHA-1 into the Android OAuth client. Changes can take a few minutes (occasionally
longer) to take effect.

## 9. Release SHA-1 (later)
When you create a release keystore (Part 8), get its SHA-1 with `keytool -list -v -keystore <release.jks>`
and add **a second Android OAuth client** (same package name, release SHA-1). If you publish
through Google Play with **Play App Signing**, also add the **App signing key** SHA-1 shown in
Play Console → Setup → App signing. Debug and release clients can coexist.

## 10. Verify the configuration
1. Install the debug APK on your phone (must have Google Play services and a signed-in Google account).
2. Open Talha Cloud → **Settings → Connect Google Drive**.
3. Google's consent sheet should show **Talha Cloud** asking for access to files it creates.
   If you see an error toast instead, see the table below.
4. After you tap **Allow** the app shows your email, status **Connected**, and
   **"Talha Cloud Backups" is ready in your Drive**. Open the Drive app: the folder is visible in My Drive.
5. Home shows used / available / total storage taken from Google.

Authorization is only real when step 4 completes. The app never shows "Connected" before Google
returns an access token and Drive answers.

## 11. Common errors

| What you see | Cause | Fix |
|---|---|---|
| "Google rejected this app's setup (OAuth client mismatch)" (Google status `DEVELOPER_ERROR`, code 10) | Package name or SHA-1 in the Android OAuth client does not match the installed APK | Re-check `com.talhacloud` and the SHA-1 of **the key that signed this APK**; wait a few minutes after saving |
| Consent screen says "Access blocked: app has not completed verification" / "has not completed the Google verification process" | Account is not a test user while status is *Testing* | Audience → Test users → add the account |
| "The Google Drive API is not enabled for the project" (HTTP 403 `accessNotConfigured`) | Drive API not enabled in the same project as the OAuth client | Step 3 |
| Consent never appears, immediate failure | Google Play services missing/outdated, or no Google account on the phone | Update Play services, add an account |
| "No internet connection" | Offline / DNS | Reconnect and retry |
| Works, then "Authorization needed" later | Short-lived token expired or authorization expired (Testing apps ~7 days) or you revoked access | Tap **Authorize again** |
| Works with debug APK from your PC but fails with CI APK | Different signing key | See step 8 option C |
| "Permission was not granted" | You unticked the Drive permission on the consent sheet | Connect again and leave it ticked |
| Storage shows "unavailable" | Google did not return quota with the granted permission | Honest limitation; the app never asks for broader scopes |

## 12. What the app stores (security)
- **Access token: memory only.** It is short-lived (~1 hour), is never logged, never written to
  Room/DataStore/files and never in source control.
- **DataStore** (`talha_cloud_settings`): Google account email/name and the backup folder id and name.
- **Room**: no account or token data.
- There is no refresh-token or client secret in the app. When the token is missing or expired,
  the app asks Google Identity Services again (silent if consent already exists, otherwise the consent screen).

### Limits for future background backup (Parts 4-5)
The Identity authorization API returns access tokens only; there is no long-lived refresh token on
the device. A background `WorkManager` job can obtain a token silently **while the earlier consent
still holds**. If Google needs the user again (expired consent, Testing-status expiry, revoked
access, changed password/security events) the job cannot show UI: it must stop, mark the state
as "Authorization needed" and notify the user to open the app. Part 5 must be designed for that.
Getting an offline refresh token would require your own backend; this project intentionally has none.

### Disconnecting
Settings → **Disconnect**: asks Google to revoke the current access token (`oauth2.googleapis.com/revoke`),
then clears the saved account and folder from this phone. **Your files in Google Drive,
including the "Talha Cloud Backups" folder, are never deleted.** If Google cannot be reached,
local data is still cleared and you can remove access at <https://myaccount.google.com/permissions>.
Reconnecting later reuses the existing folder instead of creating a second one.
