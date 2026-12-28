# Retro Games — Lightweight PS1, PSP (PPSSPP) & Sega Game Launcher

An extremely lightweight Android game launcher designed for **1 GB – 2 GB RAM** Android TV boxes and devices.

- **Supported Platforms:** **PS1**, **PSP (PPSSPP)**, and **Sega** (Genesis / Mega Drive / Master System / Game Gear / Dreamcast / Saturn)
- **Pure native Kotlin + Android Framework** (zero heavy libraries, zero ads, zero internet permission, zero background services)
- **Strict local-only detection** via Storage Access Framework (SAF) — never shows preloaded games, fake covers, or cloud catalogs
- **Supported Formats:**
  - **PS1:** `.cue`, `.bin` (deduped against `.cue`), `.iso`, `.chd`, `.pbp`
  - **PSP (PPSSPP):** `.iso`, `.cso`, `.chd`, `.pbp`
  - **Sega:** `.md`, `.gen`, `.smd`, `.bin`, `.sms`, `.gg`, `.cue`, `.chd`, `.cdi`, `.gdi`, `.zip`
- **Auto-Detected Emulators:**
  - **PS1:** DuckStation (preferred), ePSXe, FPse / FPse64, RetroArch
  - **PSP:** PPSSPP / PPSSPP Gold, RetroArch
  - **Sega:** MD.emu, Lemuroid, Redream, Flycast, Reicast, Yaba Sanshiro 2, RetroArch

## Install via ADB
```powershell
adb install -r "D:\Github\RetroGames\app\build\outputs\apk\release\app-release.apk"
```

## Controller Controls
- **D-Pad / Left Analog Stick:** Navigate
- **L1 / R1:** Switch Platform (`All` / `PS1` / `PSP` / `Sega`)
- **A / OK / Enter:** Play / Select
- **X / Hold OK / Menu:** Game Options (Play / Remove from Library without deleting original file)
- **Y:** Rescan Library
- **Start:** Launch last played / selected game
- **Select:** Open Settings
- **B / Back:** Return to Library
