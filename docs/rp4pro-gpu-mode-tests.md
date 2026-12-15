# Retroid Pocket 4 Pro GPU cap against performance mode (MHGU Recomp)

Tested on 2026-12-15 with MHGU Recomp running (an intro scene, GPU utilization 12-40%). The GPU cap
(`custom_upbound_gpu_freq`) was written directly as root and the mode was switched with the quick tile.
Each value was held 15-20 s and sampled every 0.5 s. The cap was restored to 0 afterwards.

## Result

The cap wins over Retroid's GPU floor in every mode. The floor only decides the clock when no cap is set.

| Mode | Floor (`custom_boost_gpu_freq`) | Cap 0 | Cap 22 (553 MHz) | Cap 13 (705 MHz) | Cap 28 (431 MHz) |
|---|---|---|---|---|---|
| Standard (0) | 32 (350 MHz) | 350 | 350 | 350 | not run |
| Performance (1) | 24 (512 MHz) | 512 | 512 | 512 | **431** |
| High (2) | 0 (836 MHz) | 836 | **553** | **705** | **431** |

- Bold values are caps below the floor: the GPU ran at the cap, not the floor.
- Standard and the above-floor Performance caps did not bind because the game never wanted more than the floor.
- `gpufreq_var_dump` limits (`g_max_upper_limited_idx`, `g_min_lower_limited_idx`) stayed 0 and 32 throughout and do not show the GED cap.
- No THERMAL, BATT or PBM limit was seen (they were unset in `gpufreq_limit_table`, temperatures 38-60 C).
- Retroid did not overwrite the cap during any 15-20 s window.

## Not tested

- Heavier GPU demand than the floor, so caps above the floor were not shown to bind in Standard or Performance.
- A cap set through the app while in a mode, and Retroid re-writing it over a long session.

## GPU floor writes (`custom_boost_gpu_freq`), 2026-12-15

Each floor value was written as root and sampled every 0.5 s for 30 s, then the mode's original floor was restored.

| Mode | Original floor | Written | Result |
|---|---|---|---|
| Standard | 32 (350 MHz) | 22, 16 | Readback matched at first. Floor reset to 32 within about 1 s. Clock rose briefly (675 MHz for 16) and fell back. |
| Performance | 24 (512 MHz) | 16, 30 | Reset to 24 within 1 s. Clock briefly 675 MHz for 16. |
| High | 0 (836 MHz) | 22, 10 | Reset to 0 within 1 s. Clock briefly 755 MHz for 10. |

- The floor cannot be held by a single write in any mode, in either direction (raising or lowering). Something resets it to the mode's value about once a second. The writer is not identified.
- The GPU cap (`custom_upbound_gpu_freq`) was not reset in the earlier tests, so a cap is the only way to hold a GPU frequency.
