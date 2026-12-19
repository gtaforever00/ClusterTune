# Fork releases

The fork publishes two kinds of GitHub release, both built and signed by Actions. The steps
to cut one are in the `release` skill (`.claude/skills/release/SKILL.md`).

## Retroid Pocket 4 Pro beta

- Workflow: `.github/workflows/beta.yml`. Every push to `develop` rebuilds it. `feat/rp4pro-support` and
  feature branches build nothing.
- There is one static `beta` prerelease. The workflow moves the `beta` tag to the pushed
  commit and replaces the APK.
- The app version is `<versionName>-<short sha>`, e.g. `0.1.0-6ddfbf0`.
- The in-app updater ignores it, because the tag is not a version.

## Retroid Pocket 4 Pro release

- Workflow: `.github/workflows/release.yml`. Pushing a tag that matches `v*` starts it.
- The tag must match `versionName` in `app/build.gradle.kts` and point at a commit on
  `develop`.
- Each release gets a new tag. The in-app updater reads these.
- `scripts/release.sh` comes from upstream. It writes its own versionCode scheme
  (major×10000 + minor×100 + patch), not the fork's, so the fork tags by hand.

## Version codes

- `versionCode` is 316 (upstream v1.5.0) plus the commits since upstream `eaa4f55`. CI sets
  it through `APP_VERSION_CODE`, so it always rises and a release installs over a beta.
- Local builds without `APP_VERSION_CODE` fall back to the value in `app/build.gradle.kts`.

## Signing

- Secrets: `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`,
  `ANDROID_KEY_PASSWORD`. `scripts/upload-github-release-secrets.sh` uploads them with `gh`.
- The key stays outside the repo. Losing it means users must uninstall to update.

## Application ID

- The fork keeps `com.aure.clustertune`. An APK signed with a different key can't install
  over the official one: users must uninstall the official app first, which erases its
  profiles and settings.
- The updater must not offer the original project's releases to fork users.
