---
name: device-adb
description: Talk to the Retroid Pocket 4 Pro over adb from WSL - install an APK, read logs, run the read-only device probe, or read frequency nodes. Use whenever a task touches the physical device.
---

# Device access over adb

Follow the device rules in `CLAUDE.md` (read-only first, ask before the first frequency
write, the thermal zones never to read). Device facts: `docs/rp4pro-device-facts.md`.

## adb

Always use the Windows build from WSL, never a Linux `adb`:

```bash
/mnt/d/Android/Sdk/platform-tools/adb.exe devices
```

Its output has Windows line endings; pipe through `tr -d '\r'` before parsing.

## Repeat the read-only probe

Write the capture to a scratch file, then paste it into the raw sections of
`docs/rp4pro-probe.md`:

```bash
/mnt/d/Android/Sdk/platform-tools/adb.exe shell sh < scripts/probe-device.sh | tr -d '\r' > rp4pro-probe.txt
```

Don't commit `rp4pro-probe.txt`.

## Temperatures

- `thermal_zone4` is the CPU temperature.
- Never read `temp` on `tzimgs*`, `mtktspa` or `mtktscharger`, and never loop over every
  thermal zone (quirk 16 in `docs/rp4pro-cpu-mode-quirks.md`).

## HUD testing

Device-testing tips for the HUD are in `docs/clustertune-hud-port.md`.
