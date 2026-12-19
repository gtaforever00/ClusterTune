---
name: release
description: Cut a Retroid Pocket 4 Pro release or check the beta build of the ClusterTune fork. Use when asked to release, tag a version, bump versionName, or look at the beta/release GitHub Actions.
---

# Release the fork

Background (workflows, version codes, signing, updater): `docs/fork-releases.md`.

## Beta

Nothing to do by hand: every push to `feat/rp4pro-support` rebuilds the static `beta`
prerelease. Check the run with `gh run list --workflow beta.yml`.

## Release

Ask the user before tagging or pushing; a pushed tag publishes a release.

1. Make sure the commit is on `feat/rp4pro-support` and pushed.
2. Set `versionName` in `app/build.gradle.kts` to the new version (no leading `v`),
   commit it, and push.
3. Tag that commit and push the tag; this starts `.github/workflows/release.yml`:

   ```bash
   git tag -a v0.1.0 -m "Release v0.1.0" && git push origin v0.1.0
   ```

4. Check the run with `gh run list --workflow release.yml`.

Don't use `scripts/release.sh`: it is upstream's and writes a different versionCode scheme.
Don't set `versionCode` by hand; CI derives it.
