<div align="center">

# JORDAN HUD

### A holographic, sci‑fi HUD launcher for Android — rendered from scratch, zero tracking.

[![Platform](https://img.shields.io/badge/platform-Android-3DDC84?logo=android&logoColor=white)](#)
[![minSdk](https://img.shields.io/badge/minSdk-26-blue)](#)
[![Language](https://img.shields.io/badge/Kotlin-100%25-7F52FF?logo=kotlin&logoColor=white)](#)
[![UI](https://img.shields.io/badge/UI-Canvas%20(no%20Compose)-orange)](#)
[![Network](https://img.shields.io/badge/INTERNET%20permission-none-success)](#privacy)
[![License](https://img.shields.io/badge/license-GPL--3.0-black)](LICENSE)

Turn your Android home screen into the control panel of a fictional machine:
a live **3‑D holographic orb**, a **rotary app selector** you spin with your
thumb, and a clock/telemetry overlay — all drawn by hand on a `Canvas`, with
**no game engine, no image assets, and no network access.**

<img src="docs/screenshots/home.jpg" alt="JORDAN HUD home screen" width="300">
&nbsp;&nbsp;
<img src="docs/screenshots/app-selector.jpg" alt="Rotary app selector" width="300">

</div>

---

## Why this project is interesting

Most custom launchers are layouts of pre-made widgets. JORDAN HUD is closer to a
**real-time graphics demo that happens to be your home screen**:

- **Everything is procedural.** The orb, rings, particles, glow, scan lines and
  the app wheel are generated and animated in code — there is not a single image
  asset for the visuals. Change a number, get a different machine.
- **A hand-written 3‑D projection.** The home-screen orb is a cloud of points and
  fragmented rings rotated with a small **3×3 rotation-matrix pipeline** and a
  cheap perspective projection — no OpenGL, no Compose, just `Canvas`.
- **Built for a mid-range phone.** The geometry is generated **once**; each frame
  only rotates points and **batches draw calls by depth** (`drawLines` /
  `drawPoints` per brightness level) instead of issuing thousands of calls.
- **Battery-aware by design.** A custom ~20 fps loop runs only while the launcher
  is visible and is **fully paused** the moment you open another app.
- **Private by construction.** No `INTERNET` permission. Nothing leaves the
  device. (See [Privacy](#privacy).)

> Built as a personal engineering project to explore real-time rendering,
> Android internals and interaction design on constrained hardware.

---

## Features

**Home screen**
- Animated 3‑D holographic orb (fragmented rings, particle cloud, pulsing core).
- Live clock, date and time-aware greeting.
- Battery ring (turns amber while charging) and live Wi‑Fi / mobile / ethernet status.
- Tactical corner brackets, hex-grid backdrop and animated side telemetry.
- Built-in flashlight toggle.

**App selector — a rotary "glass dial"**
- A full ring of apps around a central core; **spin it with your thumb**, with
  inertia and a magnetic snap so an app always lands exactly on top.
- The selected app pops up large in the core — tap to open.
- **Accent-insensitive, ranked fuzzy search** (`camara` finds `Cámara`; `whats`
  finds WhatsApp by package name).
- **Usage-based prediction**: the wheel opens on the app you use most.
- **Favorites dock** (long-press any app) and **live refresh** when apps are
  installed or removed — no force-stop needed.

---

## Build it yourself

**Requirements:** Android Studio (or just the Android SDK + JDK 17). No extra setup.

```bash
git clone https://github.com/<your-username>/jordan-hud.git
cd jordan-hud

# Debug APK (installable immediately):
./gradlew assembleDebug
# -> app/build/outputs/apk/debug/app-debug.apk

# Obfuscated release APK (R8), signed with the debug key for local testing:
./gradlew assembleRelease
# -> app/build/outputs/apk/release/app-release.apk
```

Install the APK, press **Home**, and pick **JORDAN HUD** as your launcher.

> Sideloaded builds trigger a normal Play Protect warning — that's expected for
> any app installed outside the Play Store.

### Make it yours
- **Set your name:** long-press anywhere on the home screen and type the name to
  show in the greeting and system labels (defaults to `OPERATOR`).
- **Favorites:** long-press an app in the selector to add/remove it from the dock.

### Release builds (your own signing key)
`assembleRelease` is pre-wired to the debug keystore so you get an installable,
**R8‑obfuscated** APK out of the box. For public distribution, generate your own
keystore and wire it through an **uncommitted** `keystore.properties` file — never
commit a private key. See `app/build.gradle.kts` for where to plug it in.

---

## Architecture

Pure Android Views on a `Canvas` — no Jetpack Compose, no third-party UI or
graphics libraries. Four AndroidX support libs only.

| File | Responsibility |
|------|----------------|
| `MainActivity.kt`     | Launcher host: battery, network, flashlight, favorites, usage-based prediction, live app refresh. |
| `HudView.kt`          | The home-screen HUD: 3‑D orb pipeline, rings, particles, core, clock and telemetry. |
| `CircularAppDial.kt`  | The rotary app selector: ring layout, physics (inertia + snap), infinite-list wrapping, pop-up core. |
| `AppInfo.kt` / `AppAdapter.kt` | App model and helpers. |

**Design highlights**
- *Infinite ring model:* a fixed angular step with cyclic indexing lets the wheel
  hold 150+ apps without shrinking icons — continued rotation reveals more, like
  an odometer, and the "seam" where the list wraps is faded out at the bottom.
- *Manual glow:* a wide low-alpha stroke behind a sharp one, because
  `setShadowLayer` doesn't work on hardware-accelerated stroked paths.

---

## Privacy

JORDAN HUD is designed to be trustworthy as your always-on home screen:

- **No `INTERNET` permission.** The app cannot phone home, by construction.
- **No analytics, no ads, no third-party SDKs.**
- Favorites, usage counts and your display name live only in local
  `SharedPreferences` on your device.

Permissions requested: `ACCESS_NETWORK_STATE` (to show the Wi‑Fi/data label),
`EXPAND_STATUS_BAR`, and the camera flash feature (flashlight) — nothing else.

---

## Roadmap

- [ ] In-app settings screen (accent color, animation density, orb style).
- [ ] Optional light/alternate HUD themes.
- [ ] Gesture shortcuts and widget slots.
- [ ] Companion voice-assistant module.

---

## Contributing

Issues and pull requests are welcome — see [`CONTRIBUTING.md`](CONTRIBUTING.md).

## License & attribution

Source code: **GNU GPL‑3.0** (see [`LICENSE`](LICENSE)). Derivatives that are
distributed must stay open under the GPL and keep the attribution notices.

The **name, brand and logo** are reserved and are **not** covered by the code
license — see [`TRADEMARK.md`](TRADEMARK.md). Please build under your own name.

> **JORDAN HUD** — created and maintained by **Jordan Raúl Breña Bautista** (2026).
