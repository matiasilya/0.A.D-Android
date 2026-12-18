# 0 A.D. for Android (ARM64 Native)

[![Release](https://img.shields.io/badge/0%20A.D.-0.28.0%20Boiorix-D4A84B?style=flat-square)](https://play0ad.com/)
[![Platform](https://img.shields.io/badge/Android-ARM64--v8a%20(API%2026%2B)-3DDC84?style=flat-square)](https://developer.android.com/)
[![License](https://img.shields.io/badge/License-GPL--2.0-blue?style=flat-square)](LICENSE)

An **unofficial, 100% native ARM64 Android launcher and mobile touch-control mod** for **0 A.D. Empires Ascendant (0.28.0 "Boiorix")** — running directly on Android hardware with **no emulator, no Winlator, and no Termux required**.

> **Disclaimer:** This is an independent community project and is not affiliated with or endorsed by Wildfire Games. Game data files (`public.zip` / `mod.zip`) are not included and must be downloaded from the official 0 A.D. release.

---

## Key Features

- **100% Native ARM64 Performance**: Runs the native `arm64-v8a` Pyrogenesis engine directly on Android (Snapdragon/Adreno, MediaTek/Mali, Exynos, Tensor).
- **Modern Mobile RTS Touch Controls**: Redesigned touch interface inspired by *Rusted Warfare* and *Siege Up!* with pixel-accurate selection and zero-lag camera movement.
- **True Immersive Fullscreen & Swipe Back**: Automatically hides Android status and navigation bars (with display cutout/notch support) and maps Android's **Swipe Back** gesture to `Escape` to close menus and dialogs cleanly.
- **Smart Dual UI Scaling**: Automatically uses a clean unclipped scale (`1.18x`) for Main Menu, Match Setup, Settings, and Structure Tree, then switches to your preferred match UI scale (`1.4x`–`2.0x`) inside gameplay.
- **Mobile GPU Optimization & 120 FPS Unlock**: Presets calibrated for mid-range mobile GPUs (Smooth, Balanced, High, and In-Game) with active `renderer.scale` + AMD FSR upscaling, smooth non-blocky single-cascade shadows, and `[adaptivefps]` unlocked up to 120 FPS for high-refresh displays.
- **Multi-Language Launcher (`locales/`)**: Built-in JSON localization with **English** (default), **Bahasa Indonesia**, and **Filipino** — easily extensible via pull requests.
- **Zero-Hassle Data Importer**: Built-in streaming extractor supporting `.tar.xz`, `.tar.gz`, `.zip`, `public.zip`, and `mod.zip` directly from your phone's storage.

---

## Touch Controls & Gestures

| Action | Gesture / Button |
| :--- | :--- |
| **Pan Camera** | Drag anywhere with **1 finger** (instant 1:1 yaw-aligned movement, also works during building placement) |
| **Zoom In / Out** | **2-finger pinch** (closer mobile zoom range `28–240`) |
| **Select Unit / Building** | **1× Tap** on your unit or building |
| **Move / Attack / Gather / Repair** | With units selected, **1× Tap** on ground, enemy, resource, or damaged building |
| **Box Select (Multi-Unit)** | Tap the **Box Select** icon (right-center) → drag **1 finger** to draw selection box (auto-returns to pan mode) |
| **Deselect All** | Tap the **✕** button below Box Select |
| **Rotate Camera / Reset North** | Top-right **↺ / Compass / ↻** buttons (tap for `25°` step, **press & hold** for smooth rotation, tap Compass to reset North) |
| **Place Building** | **1× Tap** to position preview → use the 3 obsidian-gold buttons above the unit panel: **Cancel (`✕`)**, **Rotate 45° (`↻`)**, **Confirm (`✓`)** |
| **Close Menu / Settings / Dialogs** | Android **Swipe Back** gesture (mapped to `Escape`) |

---

## Installation Guide

### Requirements
- Android 8.0+ (Android 11–15 recommended) with an **ARM64 (`arm64-v8a`)** processor
- At least **4 GB RAM** and **4 GB free storage** (for game data)

### Step-by-Step Setup
1. **Download the APK**: Go to the **[Releases](https://github.com/matiasilya/0.A.D-Android/releases)** tab of this repository and download **`0AD-Android-0.28.0-arm64.apk`**.
2. **Download Official 0 A.D. 0.28.0 Game Data**:
   - Visit the official Wildfire Games downloads page: **<https://play0ad.com/download/>** (or official 0.28.0 release mirror) and download **`0ad-0.28.0-unix-data.tar.xz`** (~1.4 GB compressed, ~3.3 GB extracted).
3. **Install & Grant Storage Permission**:
   - Install `0AD-Android-0.28.0-arm64.apk` and open the Launcher.
   - Tap **Storage Permission** and allow all-files access so the engine can read `/sdcard/0ad/`.
4. **Import Game Data**:
   - Tap **Select Game Data File** and pick the downloaded `0ad-0.28.0-unix-data.tar.xz` (or `public.zip` / `mod.zip`).
   - Wait for the extraction to finish (once **Game Data** and **Config & Fonts** show **Ready**, you never need to import again—future APK updates install cleanly in place).
5. **Configure & Play**:
   - Choose your preferred **Graphics** preset (`Smooth`, `Balanced`, `High`, or `In-Game`), **Renderer** (`OpenGL ES` recommended for stability; `Vulkan` optional), and **UI Scale**, keep **Optimization** enabled, and tap **Play**.

---

## Contributing Translations

Launcher languages live in `app/src/main/assets/locales/`:
- `en.json` — English (Default)
- `id.json` — Bahasa Indonesia
- `fil.json` — Filipino

To add a new language, copy `en.json`, translate the values, and open a Pull Request!

---

## License & Credits

- **License**: Distributed under the **GNU General Public License v2.0** — see [LICENSE](LICENSE).
- **Credits & Attributions**: See [NOTICE.md](NOTICE.md) for full credits to **Wildfire Games**, **Revers-BR**, and the **Tukaani Project**.
