# ClusterTune HUD: port notes and device tests

Developer notes for the HUD in the `:fusionhud` module. The user guide is `docs/wiki/ClusterTune-HUD.md`.

## Source

Ported from [FusionHUD](https://github.com/The412Banner/FusionHUD) at commit `0d05bb9` (release 1.2), on
2026-12-17. The view was converted once with a script; since then every change goes straight into the files in
`fusionhud/`. To compare with upstream, clone FusionHUD and check out `0d05bb9`. Licence rules are in `CLAUDE.md`.

## What was taken and what was left out

- Taken, with headers kept: `FusionHudView.kt`, `FusionHudModels.kt` (it had no header, so one was added),
  `HudLockController.java`.
- Left out: `HudMetrics` and everything else that reads the device. The HUD is fed by ClusterTune's host telemetry,
  which already avoids the thermal zones that must not be read (quirk 16 in `docs/rp4pro-cpu-mode-quirks.md`).
  FusionHUD's collector would be a second, unprivileged reader. Also left out: Winlator container code, GPU
  information and counters, NeuralScale, its FPS counter, diagnostics export, the demo and the Decky plugin.
- Readouts removed: API and engine, DXVK, VKD3D, DirectX version, Wine or Proton, wrapper, X11 or Wayland, HDR,
  GPU spoof name, frame generation, NeuralScale, game core mask, VRAM, network, 0.01% low (no Mali source, not
  about tuning, or too few frames to mean anything), resolution and session time.
- Changed: the view runs no loop and reads nothing; `setData` is called once a second. Dragging moves the window
  through its `LayoutParams` (`HudLockController` reports deltas), because `setX`/`setY` does nothing in a
  WindowManager window. Temperatures are degrees C with fixed amber and red limits (CPU and GPU 90, battery 48).
- Added in ClusterTune: per-core rows in Mega (host protocol 19), GPU load from `/sys/kernel/ged/hal/gpu_utilization`,
  watts beside the battery, the Retroid or AYN performance mode row in Mega, and the docked Strip size.
- Strip window: the docked window sets `fitInsetsTypes` to the status and navigation bars. `FLAG_LAYOUT_IN_SCREEN`
  otherwise drops the status bar from the fitted insets, and the top Strip lay under a shown status bar.

## Device test results (RP4 Pro, 2026-12-17)

- All sizes over Eden (Cuphead), Dolphin, RetroArch and Megabonk; drag, clamping, lock, rotation, sleep and wake,
  reboot (starts off), and Auto Tune on and off. CPU maximums stayed at 2000000, 2600000 and 2600000 with the HUD open.
- FPS was within 1 of Dolphin's counter, within 2.2 of RetroArch's, and read about 3 lower than Eden's (up to 7 in
  busy scenes). Cause not found.
- Cost in Cuphead, Full size, 4 blocks of 40 s each with the HUD on and off: app 2.7% and host 6.2% of one core,
  about 1.5% of the whole CPU; game FPS 59.47 off, 59.35 on.
- Strip against Bar in Megabonk, 2 blocks of 40 s each: app about 2.1% and 1.2% of one core, host 5.5% and 4.8%.
- Strip: both edges, the status and navigation bars shown and hidden, `wm density` and `wm size` changes, portrait,
  scale 0.5 to 2, lock, and tap between Strip and the floating sizes (they return to their saved place).
- Not checked: watts during a game on battery, the mode row in Performance and High Performance, Retroid's own
  overlays over the Strip, and outline 0 on the device (unit-tested).

## Frames presented twice (2026-12-18)

ARMSX2 (Silent Hill 3) sent each game frame to the screen twice, so the HUD and Auto Tune read 60 while ARMSX2's
counter read 29.97, and 35 when it read 17.35. On 2026-12-17 the same game had measured 30 without copies, so
something in ARMSX2 changed in between (not found; ARMSX2 has PCSX2's "Skip Presenting Duplicate Frames").

- Presented times can't show copies: they are one per refresh either way. Ready times (the third `--latency`
  column) can: at 30 fps each copy was ready 2-6 ms after the original and the next game frame 26-32 ms later; at
  17 fps the gaps were 12-20 ms and 40-48 ms. A fixed cut-off such as half a refresh misses the second case.
- The host now drops copies (`HostTelemetryParsers.repeatedFrames`): a frame whose ready gap is under 45% of the
  gaps on both sides, counted only when such frames are at least 30% of the window, never two in a row, and at most
  6% of the gaps fall in between (from 45% to 80% of their shorter neighbour). FPS, P95, slow ratio and lows use the
  remaining frames, for the HUD and Auto Tune alike; staleness counts every frame. (First version: 60% and 40%,
  without the in-between check; see the device run below.)
- Why it matters for Auto Tune: at a target of 30 it read 35 while the game ran at 17, so it saw the game as
  healthy. In that test the GPU was already at 836 MHz and 99% busy and all limits were at maximum, so nothing
  changed, but in a CPU-bound scene it could keep a limit that holds the game back.
- Device result with the change: HUD and Auto Tune read 18 (average 17.5) against ARMSX2's 17.74; all limits stayed
  at maximum with a target of 30.

### Device run (2026-12-18)

Games were started over adb (launch commands below). Each was judged on every 2 s window, as the host does.

- Every frame kept, HUD matching the emulator: Dolphin (F-Zero GX, 60 against 59.97), RetroArch (ActRaiser, 60),
  Eden (Cuphead, 60 against 60.6; Breath of the Wild, 19 against 19.3, closer than the 3 fps gap seen before).
- ARMSX2, Silent Hill 3 at native resolution, broke the first version in two ways:
  - At 30 fps (Konami logo, title menu) ARMSX2 sends 2 of every 3 frames twice: 50 presents a second, copies
    exactly 40% of the gaps. The HUD flipped between 30 and 50.
  - The intro movie runs at 60 by ARMSX2's counter, but its frames are ready in pairs (6-9 ms, then 14-34 ms).
    Up to 47% of the gaps looked like copies, and the HUD dipped to about 34 in 54 of 94 samples. It is probably
    30 fps video that the game itself shows twice; ARMSX2 counts both.
- What separates them: copies leave almost no gaps between the short and long ones (at most 5.7%, in the GPU-bound
  17 fps case; none at 30), while the movie has 5-21%. With the current rule, over every saved window: 0 of 704
  copy windows missed, 2 of 1737 real windows halved. On the device over 160 s from a fresh start: the logo read 30
  in 12 of 12 samples (ARMSX2 30.00) and the movie 60 in 87 of 87 (ARMSX2 58.72).
- The movie only settles at 60 a few seconds in, and the HUD does not smooth its 1 s samples: judge ARMSX2 on
  long runs, not single dumps.
- ARMSX2 has `SkipDuplicateFrames = true`: it skips rendering a frame it thinks repeats the last one, then
  presents the old image again, which is the cheap copy. Its own counter decides "new frame" from register
  writes, so it is a heuristic too, not ground truth.
- Not yet checked: real ARMSX2 gameplay at 30 with copies, and Auto Tune in ARMSX2 with the current rule.

## Open items

- The host does not report the frame range, so `minFrameMs` and `maxFrameMs` stay null and Full and Tiles show
  nothing for it. It would need adding to the host protocol.
- The mode row shows only in Mega.
- Lows are blank while Auto Tune is active (its runtime does not carry them). GPU name is never filled in.
- Merge `feat/fusion-hud` into `feat/rp4pro-support` only when asked: pushing that branch publishes the public beta.

## Testing on the device

- Starting games over adb (the Pegasus launch commands): Dolphin `am start -n org.dolphinemu.dolphinemu/.ui.main.MainActivity
  -a android.intent.action.VIEW -e AutoStartFile <path>`; RetroArch `-n com.retroarch.aarch64/com.retroarch.browser.retroactivity.RetroActivityFuture
  -e ROM <path> -e LIBRETRO <core .so> -e CONFIGFILE <retroarch.cfg>` (force-stop it first, or it stays black); Eden
  `-n dev.eden.eden_emulator/org.yuzu.yuzu_emu.activities.EmulationActivity -a android.intent.action.VIEW -d <content://
  tree document URI>` (no `--grant-read-uri-permission`); ARMSX2 `-n com.armsx2/.MainActivity -a android.intent.action.VIEW
  -t application/octet-stream -d file:///<path>`. ARMSX2 takes buttons only as `input gamepad keyevent KEYCODE_BUTTON_START`.
- For frame dumps use the game's `(BLAST)` layer: Eden also keeps a stale activity layer with old frames.
- Toggle the HUD without the screen:
  `adb shell cmd statusbar click-tile com.aure.clustertune/com.aure.clustertune.tile.HudTileService`.
  Screenshots: `adb exec-out screencap -p > file.png`. `wm dismiss-keyguard` unlocks.
- Saved HUD settings (debug build): `adb exec-out run-as com.aure.clustertune cat files/datastore/performance_hud_settings.preferences_pb`.
- Android's Settings app hides overlays, so test the HUD over another app.
- Do not run `connectedAndroidTest`: it uninstalls the app and erases its data. Build `:app:assembleDebugAndroidTest`,
  `adb install -r -t` it, run `am instrument -w -r com.aure.clustertune.test/androidx.test.runner.AndroidJUnitRunner`,
  then uninstall only `com.aure.clustertune.test`.
- Rotation needs Retroid's "Force landscape" tile off (`settings put system force_landscape 0`); set it back to 1.
- The screen turns off after 60 s and games may not keep it on. For long tests raise `screen_off_timeout` and set
  it back to 60000. Screen off hides the HUD; it returns after unlock.
- `dumpsys battery` often reports "UPDATES STOPPED". To fake an unplug: `dumpsys battery unplug; dumpsys battery set status 3`,
  then `dumpsys battery reset`. On USB the battery current is not usable, so watts are hidden while charging.
- `USER_PRESENT` comes from SystemUI, so its receiver must be `RECEIVER_EXPORTED`. Check other system broadcasts the same way.
- Frame data: `dumpsys SurfaceFlinger --latency` needs the layer name with its `#id` suffix. RetroArch draws into its
  activity layer; Dolphin has two SurfaceViews, one live; in Eden the BLAST layer is the game.
