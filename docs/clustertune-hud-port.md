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
- The host now drops copies (`HostTelemetryParsers.repeatedFrames`): a frame whose ready gap is under 60% of the
  gaps on both sides, counted only when such frames are at least 40% of the window and never two in a row. FPS,
  P95, slow ratio and lows use the remaining frames, for the HUD and Auto Tune alike; staleness counts every frame.
- Why it matters for Auto Tune: at a target of 30 it read 35 while the game ran at 17, so it saw the game as
  healthy. In that test the GPU was already at 836 MHz and 99% busy and all limits were at maximum, so nothing
  changed, but in a CPU-bound scene it could keep a limit that holds the game back.
- Device result with the change: HUD and Auto Tune read 18 (average 17.5) against ARMSX2's 17.74; all limits stayed
  at maximum with a target of 30.
- Not yet checked on the device: ARMSX2 at 30 with copies, and games that really run at 60 (Dolphin, RetroArch,
  Eden), which must keep every frame. The 60 fps cases are only unit-tested with made-up timings.

## Open items

- The host does not report the frame range, so `minFrameMs` and `maxFrameMs` stay null and Full and Tiles show
  nothing for it. It would need adding to the host protocol.
- The mode row shows only in Mega.
- Lows are blank while Auto Tune is active (its runtime does not carry them). GPU name is never filled in.
- Merge `feat/fusion-hud` into `feat/rp4pro-support` only when asked: pushing that branch publishes the public beta.

## Testing on the device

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
