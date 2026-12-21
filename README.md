<div align="center">

<img src="assets/logo.png" width="128" height="128" alt="LinkFix logo" />

# LinkFix

**Manage, fix, and route Android App Links without root — powered by [Shizuku](https://github.com/RikkaApps/Shizuku).**

[![License: GPLv3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)
[![Android 12+](https://img.shields.io/badge/Android-12%2B%20(API%2031)-3DDC84.svg)](https://developer.android.com/training/app-links)
[![Latest Release](https://img.shields.io/github/v/release/Mazen-V500/LinkFix?label=Latest%20Release)](https://github.com/Mazen-V500/LinkFix/releases/latest)

</div>

---

## Overview

**LinkFix** gives you direct, transparent control over Android's App Links domain verification and user-selection state using **Shizuku (ADB Shell permissions)** — no root and no PC needed once Shizuku is running.

It is designed to restore full link-routing control when OEM skins (such as **HONOR MagicOS 10 / 11**) restrict or break the system *"Opening links"* settings page, and to help manage unverified (`1024`) or competing domains for sideloaded, third-party, and patched apps.

---

## Key Features

- **Per-Domain Toggles & App Controls:** Master *Open supported links* switch, per-domain enable/disable switches, **Force Approve**, **Enable All**, plus a Material 3 Expressive segmented overflow menu (with drag-to-open scrubbing) for **Open App**, **System App Settings**, **System Open-by-Default**, **Re-verify**, and **Reset**.
- **Conflict Detection & Resolution:** Surfaces apps with active domain conflicts first, followed by unverified (`1024`) apps, and lets you disable competing handlers and approve your chosen app in one tap.
- **Same-Domain App Lookup:** Tap any domain row (or search a domain on the Home screen) to view every installed app claiming that host and assign the domain cleanly to your preferred handler.
- **URL Routing Tester:** Paste any `http`/`https` link to check which app and component Android resolves via `PackageManager` and `pm resolve-activity`, inspect all matching handlers, or launch the full URL directly.
- **JSON Backup & Restore:** Export and restore your App Links configuration as a lightweight, versioned JSON file using Android's Storage Access Framework (SAF).
- **Material 3 Expressive UI:** Built with official `androidx.compose.material3` Expressive APIs (`MaterialExpressiveTheme`, `MotionScheme.expressive()`, Dynamic Color with light/dark fallbacks, expressive loading and pull-to-refresh indicators, `DropdownMenuPopup` / `DropdownMenuGroup`, true edge-to-edge, and predictive back).
- **Adaptive Multi-Screen Layouts:** Scales cleanly across phones, compact landscape, square/unfolded foldables, and two-pane tablets.
- **8 Languages:** English, Simplified Chinese (`zh-CN`), Hindi (`hi`), Spanish (`es`), Arabic (`ar` with full RTL mirroring), French (`fr`), Portuguese (`pt`), and Russian (`ru`), selectable in-app on Android 12+.

---

## Requirements & Installation

### Requirements
- **Android 12 or higher** (API 31+)
- **[Shizuku](https://github.com/RikkaApps/Shizuku)** (or **Sui** / compatible Shizuku forks) running via Wireless Debugging or ADB

### Installation
1. Download and install the latest signed APK from [**GitHub Releases**](https://github.com/Mazen-V500/LinkFix/releases/latest).
2. Install and start **Shizuku** (on HONOR / Huawei devices, enable *Allow ADB debugging in charge only mode* in Developer options so Shizuku stays active).
3. Launch **LinkFix** and grant Shizuku permission when prompted.
4. Select any app to enable domains, resolve conflicts, or force-approve unverified (`1024`) hosts.

---

## Building from Source

```bash
git clone https://github.com/Mazen-V500/LinkFix.git
cd LinkFix
./gradlew assembleDebug
```

To build a signed Release APK locally, supply keystore credentials via environment variables:

```bash
KEYSTORE_FILE=/path/to/release.keystore \
KEYSTORE_PASSWORD="..." \
KEY_ALIAS="..." \
KEY_PASSWORD="..." \
./gradlew assembleRelease
```

---

## Security & Architecture

- **Strict `argv` Allowlist (Zero `sh -c`):** Every `pm` and `dumpsys` invocation is executed directly as an `argv` array and verified against strict package, domain, user ID, and URL allowlists in `InputValidator` across both the app process and the privileged `ShellUserService` AIDL boundary.
- **Privacy First:** Zero `INTERNET` permission, zero trackers, zero ads, and zero analytics. Optional in-memory shell command logging is disabled by default.
- **Lean Pure-Kotlin Core:** Built with Kotlin, Jetpack Compose, and R8 minification/resource shrinking with no unnecessary native `.so` bloat.

---

## Credits

- Powered by **[Shizuku](https://github.com/RikkaApps/Shizuku)** by **RikkaApps**.
- Created through **Vibe Coding** with **Gemini Neon**.

---

## License

LinkFix is free software licensed under the **GNU General Public License v3.0 (GPLv3)** — see [LICENSE](LICENSE) for full terms.
