<h1>
  <img src="docs/app-icon.svg" alt="" width="48" align="left">
  ClusterTune
</h1>

![GitHub Downloads (all assets, all releases)](https://img.shields.io/github/downloads/gtaforever00/ClusterTune/total)
![GitHub Release](https://img.shields.io/github/v/release/gtaforever00/ClusterTune)

[![Support me on Ko-fi](https://img.shields.io/badge/Support_me_on_Ko--fi-FF5E5B?style=for-the-badge&logo=ko-fi&logoColor=white)](https://ko-fi.com/J3J518XVKR)

ClusterTune underclocks Android gaming handhelds so they run cooler, quieter, and longer on a charge. Apply a ready-made profile or tune the CPU and GPU yourself, and let ClusterTune switch profiles for each game automatically.

> [!WARNING]
> Changing CPU or GPU limits can affect stability, performance, temperature, and battery life. Start with tested values and use **Stock** to restore normal limits.

> [!NOTE]
> **AYN Thor performance overlay:** it can show **3.19 GHz** while the CPU is actually running below **1 GHz**. ClusterTune keeps low frequencies available under light load, so this firmware bug shows up often. Check CPU-Z's per-core readings before assuming underclocking has failed. See [issue #32](https://github.com/AurelioB/ClusterTune/issues/32).

## Why underclock?

Many games don't need the full speed of a handheld's processor. Lowering the limits can reduce heat, fan noise, and battery drain, and games limited by the GPU may also gain thermal headroom. Underclocking doesn't undervolt the processor, and **Stock** puts everything back.

## What you can do

* **Apply a profile:** start from the bundled Small, Medium, or Large Underclock profiles, or make your own.
* **Set CPU speed ranges:** a two-handle slider for each CPU cluster (a group of cores) sets its lowest and highest speed.
* **Cap the GPU** on supported devices.
* **Choose governors,** which decide how the processor picks a speed within its range, wherever your device offers a choice.
* **Switch automatically:** a profile for each game, a separate profile while the screen is off, and your last profile restored after a reboot.
* **Change profiles mid-game** from a Quick Settings tile or by swiping in from the left edge.
* **Try Auto Tune** (experimental): give a game a target frame rate, and ClusterTune keeps its clocks as low as that allows.
* **Watch performance** on a HUD over your game: frame rate, CPU and GPU load, memory, and battery.
* **Automate it** with Tasker, MacroDroid, Automate, or ADB commands.

## Does it work on my device?

You need Android 12 or later, and either:

* **An AYN or Retroid handheld.** ClusterTune uses the PServer service built into their firmware, so no root is needed. The exception is the Odin 2 Mini, which needs root.
* **A rooted device.** Any root manager that provides `su` works.

ClusterTune doesn't need Accessibility or Usage Access.

Ready-made Small, Medium, and Large Underclock profiles (plus **Tuned** on the Retroid Pocket 4 Pro) are included for:

| Device | Processor |
| --- | --- |
| AYN Thor | QCS8550 (Snapdragon 8 Gen 2) |
| AYN Odin 3 | CQ8725S (Snapdragon 8 Elite) |
| Retroid Pocket Duo | CQ7790S |
| Retroid Pocket 4 Pro | MediaTek Dimensity 1100 (MT8797Z) |

The Retroid Pocket 4 Pro uses PServer, like the other Retroid devices, so no root is needed.

Other devices with the same processor usually get them too. On any other device, start from **Stock** and create your own profiles.

## Install

1. Download `ClusterTune-vX.Y.Z.apk` from the [latest release](https://github.com/gtaforever00/ClusterTune/releases/latest).
2. Open it. Android may ask your browser or file manager for permission to install apps.

Updating keeps your profiles and settings. ClusterTune can check for new versions itself: see **Settings → Updates**. To install them from the app, turn on **Install downloaded updates** there.

## Getting started

1. **Open ClusterTune.** It looks for PServer, then root. Approve the `su` request if your root manager asks.
2. **Allow the access it asks for:**
   * **Overlay access** lets the Quick Settings controls, the edge picker, and the Performance HUD appear over games.
   * **Notifications** show a status notification while automation runs in the background.
3. **Apply a profile** by tapping its circle, or tap **New profile** to make your own.

To edit a profile, tap its sliders icon:

* **Maximum handle:** caps the cluster's speed. All the way right is **Stock**.
* **Minimum handle:** sets a speed floor. All the way left is **Stock**, which keeps the system's automatic minimum. Most profiles leave it there.
* **Governor:** keep **Default** unless you know you want a different one.
* **GPU:** has its own maximum slider.

Not sure what to pick? If your device has the bundled profiles, start with **Medium Underclock**, play for a while, and adjust from there. **Stock** always undoes everything.

On the Retroid Pocket 4 Pro, every profile except **Stock** also lets the clocks rise sooner under load in Standard mode, up to the profile's limits. **Tuned** does this at full speed, with no underclock. [How it works and test results](docs/rp4pro-tuned-profile.md).

## Automatic switching

* **A profile for each game:** in **Apps**, choose a game and give it a profile or custom values. ClusterTune applies them while the game is on screen and switches back when you leave. On dual-screen devices, it follows the apps on both screens.
* **Sleep profile:** in **Settings → Automation**, turn on **Use sleep profile** to save battery while the screen is off.
* **After a reboot:** **Apply last profile after boot**, also in **Settings → Automation**.
* **Quick Settings tile:** add it from **Settings → Quick access**, and choose what a tap does: open the quick tuner, pick a profile, cycle through profiles, or open the app.
* **Left-edge picker:** turn on **Left-edge profile picker** in Settings, then swipe in from the left edge during a game. You can adjust the handle's size, position, and visibility.

### Auto Tune (experimental)

Turn on **Enable autotune settings (experimental)** in Settings, then set a target FPS for a game in its **Auto Tune** tab. ClusterTune lowers CPU and GPU limits while the game keeps that frame rate, and raises them as soon as it falls short. For the best results, also cap the game's frame rate at the same value. See [Auto Tune](https://github.com/gtaforever00/ClusterTune/wiki/Auto-Tune) for details and limits.

## Performance HUD

The HUD shows frame rate, CPU and GPU load, memory, and battery over any game. Tap **Add Performance HUD tile** in **Settings → Quick access**, then use that Quick Settings tile to turn the HUD on and off.

* **Tap** it to switch between six sizes, from a small FPS counter to a view of every CPU core.
* **Drag** it to move it.
* **Long press** to lock or unlock it.

Choose its look and readouts in **Settings → Performance HUD**. [What each number means, and why one can be missing](docs/wiki/Performance-HUD.md).

## Automation apps and ADB

ClusterTune works with automation apps such as Tasker, MacroDroid, and Automate, and with ADB commands from a computer. For example, you can apply a lighter profile when the battery runs low, or cap the GPU while charging.

Nothing can control ClusterTune without your approval. The first time an app or ADB tries, ClusterTune asks *Allow … to control ClusterTune?*. You can change your answers any time in **Settings → App access**.

Guides: [Tasker plugin](https://github.com/gtaforever00/ClusterTune/wiki/Tasker-Plugin) · [ADB command line](https://github.com/gtaforever00/ClusterTune/wiki/Command-Line) · [all guides](https://github.com/gtaforever00/ClusterTune/wiki)

## Screenshots

The app, on an AYN Odin 3:

| Profiles | Profile editor |
| --- | --- |
| <img src="docs/screenshots/main-app.png" alt="Profiles list with the live frequencies" width="420"> | <img src="docs/screenshots/profile-editor.png" alt="Profile editor with CPU range sliders and governor menus" width="420"> |

| Quick tuner over the home screen | Settings |
| --- | --- |
| <img src="docs/screenshots/quick-tuner-overlay.png" alt="Quick tuner overlay opened from Quick Settings over the home screen" width="420"> | <img src="docs/screenshots/settings.png" alt="Settings" width="420"> |

The Performance HUD over a game, on a Retroid Pocket 4 Pro:

| Mega | Tiles |
| --- | --- |
| <img src="docs/screenshots/hud-mega.png" alt="Mega size: GPU, every CPU core, memory, swap, performance mode, battery, FPS and lows" width="420"> | <img src="docs/screenshots/hud-tiles.png" alt="Tiles size: FPS, frame time, GPU, CPU, memory and battery in separate tiles" width="270"> |

| Full | Pill | Minimal |
| --- | --- | --- |
| <img src="docs/screenshots/hud-full.png" alt="Full size: GPU, CPU, memory, battery, FPS and lows" width="270"> | <img src="docs/screenshots/hud-pill.png" alt="Pill size: FPS, GPU, CPU and battery" width="320"> | <img src="docs/screenshots/hud-minimal.png" alt="Minimal size: FPS and lows" width="210"> |

| Bar |
| --- |
| <img src="docs/screenshots/hud-bar.png" alt="Bar size: FPS, GPU, CPU, memory and battery on one line" width="690"> |

## Troubleshooting

* **"No execution method found":** check that your device has PServer, or that your root manager grants `su` to ClusterTune. Then tap **Auto detect** in **Settings → Execution**.
* **The controls or the HUD don't appear over games:** allow **Overlay access** in **Settings → Permissions & access**.
* **A game doesn't switch profiles:** check its assignment in **Apps**, and make sure notifications for ClusterTune are allowed.
* **"App automation needs attention":** ClusterTune lost its connection for detecting apps. It retries on its own. If the message keeps coming back, check **Settings → Execution** and your device's battery or background restrictions for ClusterTune.
* **Auto Tune stops while a game is open:** check its status card. Some firmware doesn't provide the frame-rate or GPU readings Auto Tune needs.
* **The HUD shows a dash instead of a number:** see [when a value is missing](docs/wiki/Performance-HUD.md#when-a-value-is-missing).
* **Clocks look wrong in the device's own performance overlay:** see the AYN Thor note above, and compare with CPU-Z.

Still stuck? Open a [GitHub issue](https://github.com/gtaforever00/ClusterTune/issues) with your device model, Android version, and whether you use PServer or root. **History → Share** creates a text file of recent changes and errors that you can attach. Please leave out private data.

Curious about what happens behind the scenes? [How ClusterTune works](https://github.com/gtaforever00/ClusterTune/wiki/How-It-Works).

## License and credits

ClusterTune's own source code is free and open source under the [MIT License](LICENSE). Version 1.4.0 and earlier were released under GPLv2 and keep that license.

**This fork's APK is licensed under GPL-3.0.** It includes the Performance HUD from FusionHUD, which is GPL-3.0, so the APK as a whole is distributed under [GPL-3.0](licenses/GPL-3.0.txt). Source files outside the `fusionhud` module stay MIT. The source for every release is in this repository.

FusionHUD © The412Banner — https://github.com/The412Banner/FusionHUD
Licensed under GPL-3.0 with an additional §7(b) attribution requirement. See [the attribution terms](licenses/FusionHUD-ATTRIBUTION.md).

Third-party components and earlier contributions are credited in the [third-party notices](THIRD_PARTY_NOTICES).

Thanks to [Mau0x80](https://github.com/Mau0x80) for contributing and testing the QCS8550 Small Underclock frequency values.

The project was inspired by the [Odin 3 CPU Underclock](https://github.com/TheOldTaylor/Odin3-CPU-Underclock) scripts and the original idea shared by Reddit users [u/twoohfive205](https://www.reddit.com/user/twoohfive205/) and [u/JoaozaoS](https://www.reddit.com/user/JoaozaoS/).

Want to build ClusterTune or contribute? See [CONTRIBUTING.md](CONTRIBUTING.md).

## Contributions

This fork is maintained at [gtaforever00/ClusterTune](https://github.com/gtaforever00/ClusterTune). It adds Retroid Pocket 4 Pro support on the `feat/rp4pro-support` branch.

ClusterTune was created by AurelioB and is developed in the [original repository](https://github.com/AurelioB/ClusterTune). Changes that apply to all devices, such as bug fixes and general features, are best proposed there so every fork can benefit. Please report issues with the original app there too. Fork-specific changes belong in this repository.

If you want to support ClusterTune, the original developer's [Ko-fi](https://ko-fi.com/J3J518XVKR) link stays the same so donations go to the original project. Thank you for creating an awesome app.

## AI assistance disclosure

AI assistance was used while building this project. I reviewed the code throughout development and understand how the app works and what it does.
