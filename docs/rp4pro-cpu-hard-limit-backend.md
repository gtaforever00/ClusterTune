# Retroid Pocket 4 Pro: CPU hard limit backend

How the host applies CPU limits on this device, and why. Each decision points at the test that
supports it. Test results are in [the lock tests](rp4pro-hard-limit-lock-tests.md) and
[the CPU mode quirks](rp4pro-cpu-mode-quirks.md). Code: `root/host/HostMediatekPpm.kt`, wired in
`ClusterTuneHostEntry.java` and `HostFilesystem.kt`.

## The problem

Upstream writes `scaling_max_freq` and `scaling_min_freq` and reads them back. On this device that
fails in three ways, all measured:

- Retroid raises `scaling_min_freq` through its own floor (`retro_min_cpu_freq`) and restores it
  within about a second after any write, so a cap below the floor is clamped up or fails
  verification (quirks 3 to 6).
- A mode change raises the floor again and can lift an existing cap (quirks 7 and 8).
- In Performance and High modes the UT policy pins the clusters at the top frequency (quirk 10).

## What the backend does

Each policy's `scaling_max_freq` and `scaling_min_freq` are presented to the apply engine as the PPM hard
user limit. The engine, its rollback and its verification are unchanged; they read and write the
same paths and get kHz values back.

| Engine action | What the host does |
|---|---|
| Write max below the hardware maximum | Write `<cluster> <kHz>` to `hard_userlimit_max_cpu_freq` |
| Write max at or above the hardware maximum (Stock) | Write `<cluster> -1`: clears the limit |
| Write min above the hardware minimum | Write `<cluster> <kHz>` to `hard_userlimit_min_cpu_freq` |
| Write min at or below the hardware minimum | Write `<cluster> -1` |
| Read max | The limit in force (see readback), or the hardware maximum when none is set |
| Read min | The hard minimum, or the hardware minimum when none is set |
| After a max write | Set the real `scaling_max_freq` to the hardware maximum if it differs, so a raw max that Retroid raised in another mode cannot stay behind ([quirk 15](rp4pro-cpu-mode-quirks.md)). Best effort: a refused write does not fail the apply |
| After wake, and when app detection connects | Set any stuck real `scaling_max_freq` back to the hardware maximum ([quirk 16](rp4pro-cpu-mode-quirks.md)). The hard limits are not touched |
| After any limit write | Turn the UT policy off while any limit is set, and on once none is |

## Why these decisions

**Hard user limit instead of `scaling_max_freq`.** It is the only lever that held below the floor in
every test, and it needs no fight with Retroid's code: nothing was seen rewriting it, and it
survived mode changes, a screen-off cycle and game launches. `scaling_max_freq` is left untouched, so
it stays at the hardware maximum.

**Min and max both go to the hard limit.** The two files share one state (a write to either shows in
both). Writing the same value to both gave a lock that ran at the capped speed (test 2 in the lock
tests). A profile minimum maps to the same mechanism.

**The minimum reads as the hardware minimum, hiding Retroid's floor.** The floor cannot be removed
(quirk 5), and the hard limit overrides it. If the engine saw 1350000 as the minimum it would try to
"repair" it by lowering it, which does nothing here and then fails verification (quirk 4). Reading the
hardware minimum means no repair is attempted, so minimum protection also has nothing to do.

**UT is turned off while any limit is set.** UT has priority 0 against the hard limit's 64, so with
UT on the limit did nothing in Performance and High (test 3). Disabling it made the limit work in
both modes. With UT off, Retroid's mode changes did not re-pin the clusters
(`ut_fix_freq_idx` stayed -1; test 5). UT is only left off while a limit is set, to keep the change to
what the device needs. When the last limit is cleared, UT is turned back on, so Stock restores the
original behaviour.

**Readback uses the hard limit node plus `Final limit`.** The hard limit node reports what was
requested. `Final limit` in `dump_policy_list` reports what is in force after all policies are
combined. A lower frequency index there means a higher frequency: something above us wins. When that
happens (for example UT came back on and pinned the cluster), the read reports the higher frequency,
so the engine's verification fails and the apply is rolled back or re-applied. A higher index (a
power-budget ceiling, which the tests saw briefly under load) is not an override and is ignored. The
no-limit case always reads as the hardware maximum, because `Final limit` varies under load.

**Clusters are matched to policies by frequency table, not by order.** The PPM clusters are numbered 0
to 2 and the policies are policy0, policy4 and policy7. Each policy's advertised frequencies must equal
exactly one `dump_cluster_N_dvfs_table`. If any policy has no match, or a needed node is missing, the
backend stays off and the device uses plain `scaling_max_freq`, as upstream does. This keeps it from
switching on for other MediaTek devices that have a `/proc/ppm` directory but different layouts.

**A new `WriteLine` mutation.** The existing writes accept digits only and read the value back, which
`<cluster> -1` and `<index> <1/0>` fail on both counts. `WriteLine` accepts one to four integers
separated by single spaces (a `-1` is allowed), at most 40 characters, and does no readback. The
wrapper verifies each write by reading the hard limit and the UT state back.

**Frequencies outside the table are refused.** The kernel rounds to an index, so an unlisted value
would read back differently. The wrapper checks the table first and fails without writing.

## Assumptions and risks

- **UT is assumed to be enabled on a stock device** (it was in every probe). The backend turns it
  back on whenever no limit remains and it is off, including after a host restart, since the state
  is not stored. If someone disabled UT on purpose, a Stock apply re-enables it.
- **A crash leaves the limit and UT-off state in place until the next Stock apply or a reboot.** This
  matches the other limits, which also stay until restored. Recovery code reads and writes through the
  same filesystem, so it should see these limits as ordinary maximums, but that path was not exercised on
  the device.
- **Retroid may re-enable UT** at times the tests did not cover (a reboot, sleep and wake, a long
  game). The readback check above catches it on the next verification, but a periodic re-check is
  not built, so a silent re-enable between applies would go unnoticed until then.
- **What UT does besides the pin is unknown**, so disabling it may have effects that were not seen.
- **CPUs 6 and 7 are isolated by the scheduler** most of the time, so a cluster with a limit may have
  one CPU idle. This is normal operation, not a fault (lock tests, test 6).
- **Tested on one device and firmware.** The unit tests use captures from it; the app has not yet
  been run on the device.

## Not changed

- The GPU path, and everything that does not go through a CPU `scaling_*_freq` path.
- Telemetry, which still reads `scaling_cur_freq` and the other real nodes.
- App-side detection (`CpuPolicyDetector`), which reads the hardware range from sysfs and needs no
  change.

## Device results (2026-12-15)

The debug build was installed over the fork's own APK with `adb install -r` (same signing key, data kept).
Profiles were applied through the app's ADB API (`profile.apply`), so the whole path ran: the app, the
PServer host, the engine and the wrapper. Speed is a spin loop for 3 s on CPU 0, CPU 4 and CPU 7 (CPU 7
under background load, see the lock tests). State was read as root.

| Mode | Step | Hard limit indexes | UT | Spin loop, CPU 0 / 4 / 7 (iterations) |
|---|---|---|---|---|
| Standard | Stock | -1, -1, -1 | enabled | 324k / 1.48M / 1.55M |
| Standard | Large (policy0 1250000, below the 1350000 floor) | 7, 8, 9 | disabled | 203k / 884k / 996k (63%, 60%, 64% of stock) |
| Performance | Large still applied after a mode change | 7, 8, 9 | disabled | 209k / 958k / 994k |
| High | Large still applied after a mode change | 7, 8, 9 | disabled | 209k / 836k / 987k |
| High | Stock | -1, -1, -1 | enabled, pin back (`ut_fix` 0,0,0) | 348k / 1.60M / 1.58M |
| High | Large from Stock with the pin active | 7, 8, 9 | disabled | 215k / 981k / 1.05M (62%, 61%, 66% of stock) |
| Performance | Stock, then Medium | 4, 5, 6 | disabled | 266k / 1.06M / 1.17M |

- **Large now applies in Standard mode.** It failed before with `expected=1250000 actual=1350000`
  (the floor). The speeds match the caps (1250000/2000000 is 62.5%, 1537000/2600000 is 59%,
  1632000/2600000 is 63%).
- **A mode change no longer lifts the caps.** Before, switching modes with a profile applied raised
  policy4 or policy7. Now the limits, `Final limit` and the speeds stayed the same across Standard,
  Performance and High, even though `retro_min_cpu_freq` changed to `6 6 0` and the floors rose.
- **Applying from Stock with the UT pin active works.** In High mode the pin is back after Stock
  (`Final limit` `(0)(0)` on every cluster, full speed). Large then turns UT off and takes effect.
- **Stock restores everything.** Hard limits read -1, UT reads enabled, and `Final limit` returns to
  `(15)(0)`. Standard mode at the end: maxes 2000000, 2600000, 2600000, floors as Retroid sets them.
- **The app reports the limit.** `state` and `tuning.get` returned the applied profile's maxes, for
  example 1525000 for policy0 with Medium. The hidden-floor read (hardware minimum while Retroid's floor
  is up) was not checked through the app; the one `state` call that showed 500000 ran while the screen
  was asleep and the floors were already released.
- **Held for 60 s** in Performance mode with Medium applied, with nothing changing.
- **Re-apply repairs UT.** UT was turned on by hand with a limit set. The pin was not active at the time
  (the screen had slept, which releases the floors and the pin), so the override check was not
  exercised. Re-applying Medium put UT off and the limits back. The override check itself is covered by a
  unit test only.
- **Temperature:** under 45 C throughout.

On 2026-12-17 the limits also held with a real game for 16 minutes, sleep and wake, a reboot with boot
restore, Auto Tune and a killed host ([app tests](rp4pro-app-tests.md)).

## How to check it on the device

1. Install the debug build over the fork's own APK (same application ID and signing key).
2. Apply a bundled profile with a CPU cap below the floor (for example Large, policy0 1250000) in
   Standard mode, then in Performance and High.
3. Read the state as root: `hard_userlimit_max_cpu_freq`, the `Final limit` block of
   `dump_policy_list` and the UT line of `policy_status`.
4. Apply Stock. All hard limits should read -1 and UT should read enabled.
