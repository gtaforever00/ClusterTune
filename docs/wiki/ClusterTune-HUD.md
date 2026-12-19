# ClusterTune HUD

A small panel that shows frame rate, CPU and GPU load, memory and battery over your game. It only reads values: it never changes clocks or device modes.

The HUD is based on [FusionHUD](https://github.com/The412Banner/FusionHUD) by The412Banner.

![The HUD in Mega size over a game](../screenshots/hud-mega.png)

## Turning it on

1. In **Settings → Quick access**, tap **Add ClusterTune HUD tile**.
2. Tap the **ClusterTune HUD** tile in Quick Settings to show or hide the HUD. The tile is lit while the HUD is on.

ClusterTune needs **Overlay access** to draw over games, and the tile opens that setting if it is missing. The HUD doesn't need Auto Tune or the **Experimental** setting.

The HUD hides when the screen turns off and returns after you unlock the device. It starts off after a reboot.

## Using it

| Gesture | What it does |
| --- | --- |
| Tap | Changes to the next size |
| Drag | Moves the HUD (not in Strip size) |
| Long press | Locks or unlocks it. A locked HUD ignores taps and drags |

The size, position and lock are saved. Touches on the HUD don't reach the game, even while it is locked.

## Sizes

| Size | Shows |
| --- | --- |
| **Full** | FPS, average and lows, GPU, CPU, memory, battery |
| **Tiles** | FPS, average and 1% low, frame time, GPU, CPU, memory, battery, each in its own tile |
| **Pill** | FPS, GPU, CPU, battery |
| **Minimal** | FPS and lows |
| **Mega** | Everything in Full, plus every CPU core, swap, and the device's performance mode |
| **Bar** | One line: FPS, GPU, CPU, memory, battery |
| **Strip** | A band across the whole top or bottom of the screen: FPS, frame time and lows on the left, GPU, CPU and memory in the centre, battery and the time on the right |

Every size can also show the time. **Settings → ClusterTune HUD** has the size, scale, background opacity and outline, plus a switch for each readout the chosen size can show. The frame rate graph starts switched off. Battery temperature starts on in Full, Tiles, Mega and Strip, and off in Pill and Bar, which are tight on room; once you flip its switch, your choice applies to every size.

### Strip

![The HUD in Strip size over a game](../screenshots/hud-strip.png)

Strip sits flush with the top or bottom edge of the screen. Choose the edge under **Settings → ClusterTune HUD → Strip edge**; that choice appears while Strip is the selected size. When the status bar or navigation bar is shown, for example on the home screen, Strip sits next to it instead of covering it. In a fullscreen game it sits on the screen edge. Strip can't be dragged. A tap still changes the size, and the other sizes go back to where you left them. A long press still locks it. If a side of the strip has all its readouts switched off, that side is left out.

## What the numbers mean

* **FPS** counts the frames the game puts on screen. It can read a little below an emulator's own counter: about 3 FPS lower on average in Eden, and within 1 in Dolphin. When an emulator shows each frame twice (ARMSX2 can), the second copy is not counted, so a 30 FPS game reads 30, not 60.
* **AVG** is the average of the last minute. It starts again when you switch apps.
* **1% and 0.1%** are the lows: the frame rate during the slowest frames of the last minute. One loading pause can pull them far down until it is a minute old.
* **CPU** is the load of the busiest CPU cluster and the highest cluster clock. In Mega, each core has its own load and shows its cluster's clock.
* **Watts** is the power drawn from the battery. It is hidden while charging, because the battery doesn't report a usable value then.
* **PERF** (Mega, on AYN and Retroid devices) is the performance mode chosen in the device's own Quick Settings. AYN devices also show the fan mode.

## When a value is missing

* **A dash for the lows:** they need frames to work with. At 60 FPS, 1% takes about 2 seconds and 0.1% about 17 seconds. If the HUD was on before the game started, allow 10 to 20 seconds more. Lows also stay blank while Auto Tune is tuning the game.
* **Mega shows clusters instead of cores:** this is normal while Auto Tune is tuning.
* **No GPU temperature:** the device has no GPU sensor that ClusterTune can read. The Retroid Pocket 4 Pro has none.
* **No GPU name:** ClusterTune doesn't fill this in yet, so its switch has no effect.
* **The HUD disappears in Android's Settings app:** Android hides overlays there.

## What it costs

The HUD updates once a second, and only while it is on. On a Retroid Pocket 4 Pro running a game at 60 FPS in Full size, it used about 1.5% of the whole CPU, and the game's average frame rate changed by 0.1 FPS. Strip, which redraws the whole screen width, used about 1% of one core more than Bar.
