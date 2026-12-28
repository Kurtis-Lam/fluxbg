# Instructions for AI assistants working on fluxbg

Do these in every change, without being asked:

1. Compare your result with the files you were given and work out what actually changed.
2. Raise the number in `VERSION.txt` (format `x.y.z`, no `v` prefix): patch for fixes, minor for new features, major for breaking changes.
3. Add a matching `## [x.y.z] - YYYY-MM-DD` section at the top of `CHANGELOG.md` with short, user-facing bullet points. It becomes the GitHub release notes.
4. Never change `applicationId` (`com.me.fluxbg`) in `app/build.gradle` or the APK signing setup, or installed apps can no longer update.
5. Never commit `*.jks`, `*.keystore`, `*.apk`, `local.properties`, or `keystore.properties`.
6. Commit each changed file separately with its own commit message (one file per commit), and include `VERSION.txt` and `CHANGELOG.md` when releasing.

## Release Workflow

- `.github/workflows/release.yml` reads `VERSION.txt` to compute `versionName`, `versionCode`, release tag (`v<version>`), release title (`fluxbg v<version>`), and APK asset filename (`fluxbg-v<version>.apk`).
- Release notes come from the matching `## [<version>]` section in `CHANGELOG.md`.
- Signing uses repository secrets: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.

## Build Command

```bash
./gradlew assembleRelease
```
