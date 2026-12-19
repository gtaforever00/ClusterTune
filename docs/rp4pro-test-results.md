# RP4 Pro test results

Summary of the 2026-12-15 device tests and what is still unverified. Each section
links to its detailed log.

## Limit test results (`performance_mode=0`)

Synthetic load over adb, all values restored afterwards. Log: `docs/rp4pro-limit-test.md`.

- GPU: writing `22` to `custom_upbound_gpu_freq` held the GPU at 553 MHz for all 32
  samples (uncapped: 836 MHz). Draw rate fell from about 50/s to 34/s. Writing `0`
  restores it.
- CPU: writing `1335000` to policy4 `scaling_max_freq` held for all 45 samples, with and
  without GPU load.
- Unexplained: in the first run the same CPU write read back as `2600000` and never took
  effect. That run had heavier load (three CPU loops plus GPU) and wrote the GPU cap just
  before. PPM's user limit later showed minimum index 0 on every cluster, so a MediaTek
  performance boost is a suspect, but that isn't proven.
- Heavy load reached 85 C in about 45 s. Keep a temperature cutoff in load tests. Toybox
  `timeout` doesn't kill its child when it is killed: check for leftover load processes.

## Profile and performance-mode tests

Details: `docs/rp4pro-profile-tests.md`.

- Profiles and the GPU cap hold under load in Standard mode. The host launches from the
  installed app.
- Raised CPU minimums are Retroid's quick-tile performance modes (`retro_min_cpu_freq`),
  not hardware. A cap below that floor is clamped, fails to apply or is overridden on a
  mode change. The GPU cap survived all modes.
- Lowering the floor is futile: Retroid's kernel code restores it within about a second in
  every mode, and `chmod` does not stop it. Upstream already lowers minimums first. Caps
  through `scaling_max_freq` must be at or above the floor in Standard mode (policy0 1350000,
  policy4 1335000, policy7 1370000).
- The PPM `hard_userlimit_max_cpu_freq` node (`<cluster> <kHz>`) caps below the floor. In
  Performance and High modes it works only with the UT policy disabled (`echo 1 0 >
  /proc/ppm/policy_status`). Full list of quirks: `docs/rp4pro-cpu-mode-quirks.md`.

## Hard limit lock tests

Details: `docs/rp4pro-hard-limit-lock-tests.md`. Backend design: `docs/rp4pro-cpu-hard-limit-backend.md`.

- Writing the same `<cluster> <kHz>` to `hard_userlimit_min_cpu_freq` and
  `hard_userlimit_max_cpu_freq` locks a cluster below Retroid's floor in all three modes.
  The two files share one state. `Final limit` in `/proc/ppm/dump_policy_list` reads it back.
- Disabling UT (index 1 in `policy_status`) is what lets the limit work in Performance and
  High. UT stayed off through mode changes and app launches in the tests.
- CPUs 6 and 7 are isolated by the scheduler most of the time (`sched_isolated`), so
  `taskset` fails for them unless there is load. CPU 7's cause and a tested switch
  (`cpu7/core_ctl/min_cpus` 1): `docs/rp4pro-cpu7-parking.md`.

## App tests (2026-12-17)

Details: `docs/rp4pro-app-tests.md`.

- The hard limit backend held through sleep and wake, a killed host, 16 minutes of a real game, Auto
  Tune and a reboot with boot restore on. Retroid's floors stayed up in the game and the caps below them
  held on all three clusters.
- Auto Tune lowered CPU 4-6 to 700000 kHz and the GPU to 593 MHz at 30 FPS in ArmSX2.
- Tuned held in Standard, Performance and High, and Stock restored everything.
- Problems: headroom (`bhr_opp`) was reset to 1 on every app switch and on wake, and the tuning was
  not reapplied after a host restart or app update. Both are fixed: the host repairs the tuning after
  these events. The cause of the reset is PowerHAL's launch boost, which also comes inside one app, so
  the host also checks the tuning every 2 s; resets now last under 2 s. Still open: Auto Tune reads about 2.5 FPS for Eden.

## Still unverified

- Battery drain with Tuned, and sessions over 20 minutes.
- The GPU floor through the app (no slider).
- What the three `gpu_utilization` numbers mean.
