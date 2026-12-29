# Releasing Melofy

For the maintainer. **Nothing is published by itself:** there is no workflow that builds, signs or releases.

## Names

| What | Rule | First release |
|---|---|---|
| Version name and code (`app/build.gradle.kts`) | the code goes up by one with every APK given out | `1.0`, `1` |
| Tag | `v<version>`, on the very commit the APK was built from | `v1.0` |
| File | `Melofy-<version>.apk` | `Melofy-1.0.apk` |
| Checksum file | `<APK's name>.sha256` | `Melofy-1.0.apk.sha256` |

**Since 1.1 the app itself reads these names** (`data/update/ReleaseFeed`): it asks GitHub for the latest release, compares the tag with its own version, and fetches the first `.apk` attached to it. So:
- Attach the APK **before** publishing, and only one. A release without it is no update.
- Mark a release nobody should be offered as a pre-release or leave it a draft.
- Raise `versionCode` every time and sign with the same key, or the app refuses the file.
- Put what's new as `- ` points under a heading `## What's new`, short and plain: the app shows the first six.
- Add the same points to `ReleaseNotes.All` for About.

## Once, before the first release

1. **Signing key.** Made only with the maintainer's approval, on the maintainer's computer, outside the repository. Two copies in two safe places, the passwords in a password manager. If it is lost, no installed Melofy can ever be updated.
2. **Google sign-in** for that key: `supabase/README.md`, "The release key".
3. **Website address** (`MelofyLinks.WEBSITE`) and the licence link at the tag (`MelofyLinks.LICENCE`): done on 2026-12-29. The licence link opens only once the tag `v1.0` is on GitHub.
4. **Android developer verification** (https://developer.android.com/developer-verification): Google plans to require it worldwide from 2027 for apps from outside Google Play too. It ties `com.melofy.app` to a verified developer and this key.

## Each release

1. A clean checkout of the commit, with `local.properties` holding the three `melofy.*` lines. Without them the APK has no accounts.
2. If a dependency changed: `tools/licences/list.py` and `tools/licences/google_notices.py`, and `OpenSourceParts`.
3. Unit tests, lint, then the release build on its own (lint beside it can run out of memory):
   ```powershell
   .\gradlew.bat testDebugUnitTest lintDebug
   .\gradlew.bat assembleRelease "-Pmelofy.channel=Stable"
   ```
4. Align, then sign. `apksigner` asks for the passwords; never put them in a command or a file here.
   ```powershell
   zipalign -P 16 4 app\build\outputs\apk\release\app-release-unsigned.apk Melofy-1.0.apk
   apksigner sign --ks <path to the key> Melofy-1.0.apk
   apksigner verify --print-certs Melofy-1.0.apk
   ```
   The certificate must be the same as last time.
5. On a real phone: install it **over** the last release. Search, play, screen off, sign in, sync, download from a music server, and look at About.
6. Checksum:
   ```powershell
   "$((Get-FileHash .\Melofy-1.0.apk -Algorithm SHA256).Hash.ToLower())  Melofy-1.0.apk" | Out-File -Encoding ascii Melofy-1.0.apk.sha256
   ```
7. Tag that commit, push the tag, make the GitHub release from `RELEASE_NOTES_<version>.md`, attach the APK and its checksum. The tag must hold the complete source of the APK: the GPL asks for it.
8. Download the APK from GitHub again, compare its checksum, and only then set the website's download address.

## GitHub Actions

Recommended: a workflow that only **builds and tests** each push, with no key and no secrets.
Not recommended for now: signing there. The key would then lie with GitHub, and whoever can change a workflow or an account could sign an app that every phone accepts as Melofy. Signing by hand takes a minute.
No workflow exists. Either one needs the maintainer's approval.
