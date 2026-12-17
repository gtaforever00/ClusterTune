# Contributing to ClusterTune

## Build and test

Gradle provisions JDK 21 for its daemon; you need Android SDK 34. The app compiles to Java 17 bytecode.

```bash
./gradlew :app:testDebugUnitTest :fusionhud:testDebugUnitTest :app:lintDebug :fusionhud:lintDebug :app:assembleDebug
./gradlew :app:connectedDebugAndroidTest   # device tests; CI runs them on an API 31 emulator
```

The debug APK is written to `app/build/outputs/apk/debug/`.

| Module | Contents |
| --- | --- |
| `app` | ClusterTune |
| `fusionhud` | The Performance HUD's view, based on FusionHUD. GPL-3.0, unlike the rest of the source |
| `api-contract` | The external API's dependency-free Java contract |
| `test-apps` | [Letter apps and an API test client](test-apps/README.md) for repeatable app-switching, dual-screen, and API tests; not part of ClusterTune |

## Documentation

* [How ClusterTune works](https://github.com/AurelioB/ClusterTune/wiki/How-It-Works): privileged access, app detection, minimum-frequency protection, and background activity, with links to the research notes in [`docs/`](docs).
* [External API](https://github.com/AurelioB/ClusterTune/wiki/API): the API, its command line, Tasker plugin, and Java library. The wiki's source is in [`docs/wiki/`](docs/wiki).

## Licensing

ClusterTune's own source is under the [MIT License](LICENSE). The `fusionhud` module is
based on [FusionHUD](https://github.com/The412Banner/FusionHUD) and is under
[GPL-3.0](licenses/GPL-3.0.txt) with [attribution terms](licenses/FusionHUD-ATTRIBUTION.md),
so this fork's APK as a whole is GPL-3.0. Keep FusionHUD code inside that module. Third-party libraries,
the bundled Material Symbols font, and the Gradle wrapper retain their own licenses;
see [third-party notices](THIRD_PARTY_NOTICES). License texts and notices are also
included in the APK under `assets/licenses/`. Dependency notice resources, when
supplied, are retained in `META-INF/`.

Earlier revisions were distributed under GPLv2 and used RootExec code from
[O2P Tweaks](https://github.com/FeralAI/o2ptweaks.app) by FeralAI, originally from
[jdsp4rp5](https://github.com/kokoko3k/jdsp4rp5.app) by kokoko3k. That implementation
has been replaced with a launch-only PServer client using the documented
[firmware protocol](docs/execution-methods-plan.md#pserver-protocol-and-implementation-provenance).
The license change applies to this revision onward; earlier releases and historical
source revisions retain their original licensing.

Unless explicitly stated otherwise, contributions submitted for inclusion in
ClusterTune are offered under the project's MIT License, or under GPL-3.0 for changes to
the `fusionhud` module. Preserve the license and
attribution of any third-party material included in a contribution.
