---
name: build-test
description: Build ClusterTune and run its unit tests and lint. Use before committing, after changing Kotlin/Java code in :app or :fusionhud, or when asked to build, test or produce a debug APK.
---

# Build and test

Needs Android SDK 34. Gradle provisions JDK 21 itself.

Run everything in one go from the repo root:

```bash
./gradlew :app:testDebugUnitTest :fusionhud:testDebugUnitTest :app:lintDebug :fusionhud:lintDebug :app:assembleDebug
```

- The debug APK is written to `app/build/outputs/apk/debug/`.
- Add unit tests for new detection and parsing code, using output captured from the
  device (raw captures are in `docs/rp4pro-probe.md` and `docs/rp4pro-pserver-read.md`).
- Report failures with their output; don't call a build good unless every task passed.
- To install the APK on the device, use the `device-adb` skill.
