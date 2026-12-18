# 0 A.D. for Android (ARM64)

Unofficial native ARM64 Android port and launcher for 0 A.D. 0.28.0 ("Boiorix"). Runs directly on Android without an emulator.

This is a community project and is not affiliated with Wildfire Games. Game data files are not included and must be downloaded from the official 0 A.D. website.

## Features

- Native `arm64-v8a` build for Android devices
- Mobile touch controls (1-finger pan, pinch zoom, tap commands, box select, and building placement buttons)
- Launcher with built-in archive extractor (`.tar.xz`, `.tar.gz`, `.zip`, `public.zip`, `mod.zip`)
- Graphics presets, OpenGL ES / Vulkan toggle, and UI scale options
- Launcher translations in English, Indonesian, and Filipino
- Fullscreen mode with Android back gesture mapped to `Escape`

## Controls

| Action | Input |
| :--- | :--- |
| Pan camera | Drag with 1 finger |
| Zoom in / out | 2-finger pinch |
| Select unit or building | Tap once |
| Move / Attack / Gather / Repair | Select unit, then tap target |
| Box select | Tap the box select button on the right, then drag with 1 finger |
| Deselect all | Tap `✕` below the box select button |
| Rotate camera | Tap or hold the top-right rotate buttons (center button resets north) |
| Place building | Tap to place preview, then tap `✕` (cancel), `↻` (rotate), or `✓` (confirm) |
| Close menus / dialogs | Android back gesture |

## Installation

**Requirements:** Android 8.0+ (ARM64 / `arm64-v8a`), at least 4 GB RAM, and ~4 GB free storage.

1. Download **`0AD-Android-0.28.0-arm64.apk`** from the [Releases](https://github.com/matiasilya/0.A.D-Android/releases) page.
2. Download the official 0 A.D. 0.28.0 game data from [play0ad.com/download/source/](https://play0ad.com/download/source/) (or [releases.wildfiregames.com](https://releases.wildfiregames.com/)):
   - Under **XZ format tarballs**, download **`0ad-0.28.0-unix-data.tar.xz`** (~1.35 GB). Click **Try the direct download instead** to download directly in your browser without BitTorrent.
   - Do not download the Windows `.exe`, macOS `.dmg`, Linux `.AppImage`, or `unix-build` archives.
   - (`0ad-0.28.0-unix-data.tar.gz` also works, though the file size is larger.)
3. Install the APK, open the launcher, and grant storage permission when prompted.
4. Tap **Select Game Data File** and pick the downloaded `0ad-0.28.0-unix-data.tar.xz` file (or `public.zip` / `mod.zip`), then wait for extraction to finish.
5. Choose your graphics preset, renderer (`OpenGL ES` is recommended for stability; `Vulkan` is optional), and UI scale, then tap **Play**.

## Translations

Launcher language files are located in `app/src/main/assets/locales/` (`en.json`, `id.json`, `fil.json`). To add a language, copy `en.json`, translate the strings, and open a pull request.

## License & Credits

Licensed under GNU GPL v2.0. See [LICENSE](LICENSE) and [NOTICE.md](NOTICE.md) for full attributions (Wildfire Games, Revers-BR, and the Tukaani Project).
