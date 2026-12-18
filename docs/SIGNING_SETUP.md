# Permanent signing setup (phone + GitHub Actions)

Goal: every APK GitHub builds is signed with **one permanent key**, so your Google OAuth SHA-1
never changes and app updates install over each other.

**The keystore is the app's identity. If you lose it you can never update the same app or reuse
the OAuth setup. Back it up (step 5) and NEVER commit it.**

How it works here: `app/build.gradle.kts` reads four environment variables
(`TALHA_KEYSTORE_PATH`, `TALHA_KEYSTORE_PASSWORD`, `TALHA_KEY_ALIAS`, `TALHA_KEY_PASSWORD`).
The workflow fills them from GitHub Secrets. Debug and release builds use the same key.
Without the secrets, builds still work but use a temporary key (and the workflow warns you).

## 1. Install Termux on your phone
Install **Termux from F-Droid** (<https://f-droid.org/packages/com.termux/>); the Play Store version is outdated.

## 2. Create the keystore (once)
In Termux:
```bash
pkg update -y && pkg install -y openjdk-17
cd ~
keytool -genkeypair -v -keystore talha-cloud.jks -alias talhacloud \
  -keyalg RSA -keysize 2048 -validity 10000
```
keytool asks you (type them yourself; nothing is stored on the command line):
- keystore password (choose a strong one, write it down)
- your name / organisation (anything)
- key password (press Enter to reuse the keystore password; simplest)

Alias used above: `talhacloud`.

## 3. Get the fingerprints (public values, safe to share)
```bash
keytool -list -v -keystore talha-cloud.jks -alias talhacloud | grep -E "SHA1:|SHA256:"
```
Enter the keystore password. Copy the **SHA1** into your Google Cloud Android OAuth client
(package `com.talhacloud`). Keep the SHA256 for later (Play Console / App Links).
These come from your real key; the project never contains made-up values.

## 4. Put the secrets in GitHub
Convert the keystore to text:
```bash
base64 -w0 talha-cloud.jks
```
Long-press the output, select all, copy. Then on GitHub (mobile browser, "Desktop site" helps):
repo → **Settings → Secrets and variables → Actions → New repository secret**. Create four:

| Secret name | Value |
|---|---|
| `KEYSTORE_BASE64` | the base64 text you copied |
| `KEYSTORE_PASSWORD` | keystore password |
| `KEY_ALIAS` | `talhacloud` |
| `KEY_PASSWORD` | key password (same as keystore password if you pressed Enter) |

Then clear the base64 from your clipboard/Termux history (`history -c`).

## 5. Back up the keystore
Copy `talha-cloud.jks` somewhere safe that is not GitHub (`termux-setup-storage`, then
`cp ~/talha-cloud.jks ~/storage/downloads/`, and move it to a password manager or private cloud folder).
Store the passwords separately.

## 6. Build
Push to GitHub or run **Actions → Android CI → Run workflow**. In the job log the step
"Show certificate fingerprints" prints SHA1/SHA256 (no passwords). It must match step 3.
Download `talha-cloud-debug-apk` (use this for testing) or `talha-cloud-release-apk` from the run's Artifacts.

## 7. Install and test
Uninstall any older Talha Cloud first (it was signed with a different key), install the new APK,
and connect Google Drive (see `GOOGLE_DRIVE_SETUP.md`).

## Security notes
- Secrets are masked by GitHub; the workflow never echoes passwords and passes the store password to keytool via an environment variable.
- The keystore is decoded to the runner's temp folder, deleted at the end of the job, and never uploaded as an artifact.
- `.gitignore` blocks `*.jks`, `*.keystore`, `keystore.properties`.
- Secrets are not available to workflows from forks; those builds fall back to the temporary key.
- If a password or the keystore leaks: create a new keystore, update the secrets and the OAuth SHA-1. (Play Store apps can use Play App Signing to rotate.)
