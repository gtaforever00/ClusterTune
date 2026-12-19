# RP4 Pro port overview

What the Retroid Pocket 4 Pro port has to solve, how it does it, and where it stands.

## Repository and status

- Remotes: `origin` is the fork (`gtaforever00/ClusterTune`, SSH); `upstream` is the
  original project, fetch only.
- RP4 Pro work goes on branch `feat/rp4pro-support`, based on upstream commit `eaa4f55`
  (v1.5.0). The HUD is on `feat/fusion-hud`. Both are merged into `develop`, the only
  branch that publishes betas and releases.
- App code has MediaTek CPU and GPU support and bundled profiles; see `git log`.
- The device was probed read-only as the adb shell user on 2026-12-15. Full output:
  `docs/rp4pro-probe.md`. Facts drawn from it: `docs/rp4pro-device-facts.md`. Raw root
  output: `docs/rp4pro-pserver-read.md`. To repeat the probe, use the `device-adb` skill.

## CPU

- `scaling_max_freq` alone is not enough: the kernel clamps a cap up to Retroid's floor,
  Retroid restores its floor within about a second, and a mode change overrides caps. See
  `docs/rp4pro-cpu-mode-quirks.md` (quirks 3, 5, 7 and 15).
- The host routes each policy's `scaling_max_freq` and `scaling_min_freq` through the PPM
  hard user limit (`root/host/HostMediatekPpm.kt`). Design:
  `docs/rp4pro-cpu-hard-limit-backend.md`. Lock tests: `docs/rp4pro-hard-limit-lock-tests.md`.
- Limits are always read back and may need reapplying.
- What each CPU governor does with the limits: `docs/rp4pro-cpu-governors.md`.

## GPU

- A separate backend converts frequencies to level indexes and writes
  `custom_upbound_gpu_freq`.
- `gpufreq_opp_freq` fixes the frequency rather than capping it, so it isn't used for caps.
- `gpufreq_fixed_freq_volt` sets voltage and is never written.
- Governor and mode tests: `docs/rp4pro-gpu-governor.md`, `docs/rp4pro-gpu-mode-tests.md`.

## Standard mode

- Every profile except Stock also sets three scheduler nodes: headroom, awake cores and
  GPU margin. Values and measurements: `docs/rp4pro-standard-mode-tuning.md`.

## Retroid's background writes

- Retroid's own software writes through PServer in the background and may fight with
  ours, especially in its performance modes. Details: `docs/rp4pro-device-facts.md`
  ("Retroid's background writes") and `docs/rp4pro-cpu-mode-quirks.md` (quirk 6a).

## Tests and open questions

- Limit, profile and performance-mode results from 2026-12-15, and what is still
  unverified: `docs/rp4pro-test-results.md`.
- Other test write-ups: `docs/rp4pro-limit-test.md`, `docs/rp4pro-profile-tests.md`,
  `docs/rp4pro-app-tests.md`, `docs/rp4pro-tuned-profile.md`, `docs/rp4pro-cpu7-parking.md`.
