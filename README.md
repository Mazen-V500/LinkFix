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

I encountered issues with the **HONOR MagicOS 10 and 11** user interface, where the system's "Opening links" page was broken and non-functional. Consequently, this application was designed to restore full control over link routing in scenarios where manufacturer-specific interfaces (such as **HONOR MagicOS 10 / 11**) restrict or disable the system settings page for "Opening links." It also assists in managing unverified domains (status `1024`) or conflicting domains for apps installed from external sources (sideloaded apps) or modified applications.

---

## Key Features

- **1-Tap Exclusive Domain Priority & Conflict Resolution:** Automatically surfaces apps with active or stale `verified` / `approved` domain conflicts first, followed by unverified (`1024`) apps. Enabling a domain, force-approving, or picking a default app in the **Shared (N)** sheet automatically demotes competing packages cleanly (`0` + `user-selection false`, escalating to `3` only if Android retains a verified lock) — even when a competing app has *Open supported links* turned off.
- **Test Link:** Paste any URL or domain to see which app Android opens by default, spot conflicts, browse matching apps and web browsers, and launch it in one tap.
- **Guided Setup & Settings:** A quick walkthrough on first launch (replayable anytime), alongside controls for theme, 8 languages, backup & restore, optional logs, and Shizuku.
- **Modern Adaptive UI:** Material 3 Expressive design with Dynamic Color, light/dark themes, and layouts tailored for phones, foldables, and tablets.
- **8 Languages:** English, Simplified Chinese, Hindi, Spanish, Arabic (full RTL), French, Portuguese, and Russian — switchable directly in-app.

---

## Interface & Controls Guide

### Home Screen, Top Bar & Filter Chips

<p align="center">
  <img src="assets/guide-home-filters.png" alt="LinkFix Home Screen, Top Bar, and Filter Chips visual guide" width="100%" />
</p>

- **Top Bar Actions:** Tap **Test link** to inspect how Android routes any URL or bare domain, or **Settings** for appearance, language, JSON backups, optional shell logs, Shizuku shortcuts, and the replayable **User guide**.
- **Global Search & Pull-to-Refresh:** Search stays pinned while scrolling and matches across **all** loaded apps (even when a filter chip is active) by app label, package name, domain, or pasted URL. Pull down from the top to reload live `pm get-app-links` state.
- **Filter Chips:**
  - **`My apps`** *(default)* — third-party user-installed apps declaring web links.
  - **`All`** — both user apps and system apps with web links (user apps prioritized first).
  - **`Unverified`** — apps with domains stuck in unverified (`1024`) state that Android sends to a browser.
  - **`Conflicts`** — apps competing with another installed package over active or stale `verified` / `approved` domain claims.

### App Detail Controls & 3-State Smart Priority Layout

<p align="center">
  <img src="assets/guide-detail-controls.png" alt="LinkFix App Detail Controls and 3-State Smart Priority visual guide" width="100%" />
</p>

- **Clean App Controls:** Toggle link handling on or off, resolve conflicts or stuck domains with smart prompts, switch all domains at once, and access quick system or reset actions from the `⋮` menu.
- **One-Tap Default Switcher:** Tap any domain, tap a **Shared** badge, or search a domain on Home to see all apps claiming it and set your default in one tap.

---

## Requirements & Installation

### Requirements
- **Android 12 or higher** (API 31+)
- **[Shizuku](https://github.com/RikkaApps/Shizuku)** (or **Sui** / compatible Shizuku forks) running via Wireless Debugging or ADB

### Installation
1. Download and install the latest signed APK from [**GitHub Releases**](https://github.com/Mazen-V500/LinkFix/releases/latest).
2. Install and start **Shizuku**.
3. Launch **LinkFix** and grant Shizuku permission when prompted.
4. Select any app to enable domains, resolve conflicts, or force-approve unverified (`1024`) hosts.

---

## Building from Source

```bash
git clone https://github.com/Mazen-V500/LinkFix.git
cd LinkFix
./gradlew assembleDebug
```

To run the full unit test, Robolectric Compose UI test, static analysis, and lint suite:

```bash
./gradlew testDebugUnitTest detekt lintDebug
```

To build a signed Release APK locally, supply keystore credentials via environment variables:

```bash
KEYSTORE_FILE=/path/to/release.keystore \
KEYSTORE_PASSWORD="..." \
KEY_ALIAS="..." \
KEY_PASSWORD="..." \
./gradlew assembleRelease
```

### Verifying Release Checksums (SHA-256)

Every official GitHub Release ships a matching `.sha256` checksum file alongside the signed Release APK. Verify integrity before installing:

```bash
sha256sum -c LinkFix-*-release.apk.sha256
```

---

## Security & Architecture

- **Strict `argv` Allowlist (Zero `sh -c`):** Every `pm` and `dumpsys` invocation is executed directly as an `argv` array and verified against strict package, domain, user ID, and URL allowlists in `InputValidator` across both the app process and the privileged `ShellUserService` AIDL boundary.
- **Privacy First:** Zero `INTERNET` permission, zero trackers, zero ads, zero analytics, `allowBackup="false"` with explicit Android 12+ `data_extraction_rules`, and optional in-memory shell command logging disabled by default.
- **Lean Pure-Kotlin Core:** Built with Kotlin, Jetpack Compose, and R8 minification/resource shrinking with no unnecessary native `.so` bloat.
- **Security Reporting & Contributing:** See [SECURITY.md](SECURITY.md) for responsible disclosure, [CONTRIBUTING.md](CONTRIBUTING.md) for contributor guidelines, and [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) for third-party dependency licenses.

---

## Credits

- Created by <picture><source media="(prefers-color-scheme: dark)" srcset="assets/mazen-logo-dark.svg" /><source media="(prefers-color-scheme: light)" srcset="assets/mazen-logo-light.svg" /><img src="assets/mazen-logo-light.svg" height="16" valign="middle" alt="Mazen logo" /></picture> **Mazen (`Mazen-V500`)**.
- Built with **Gemini 4 Neon** and **Gemini 4 Carbon**.
- Powered by **[Shizuku](https://github.com/RikkaApps/Shizuku)** by **RikkaApps**.

---

## License

Copyright (C) 2026 <picture><source media="(prefers-color-scheme: dark)" srcset="assets/mazen-logo-dark.svg" /><source media="(prefers-color-scheme: light)" srcset="assets/mazen-logo-light.svg" /><img src="assets/mazen-logo-light.svg" height="15" valign="middle" alt="Mazen logo" /></picture> **Mazen (`Mazen-V500`)**

LinkFix is free software licensed under the **GNU General Public License v3.0 or later (`GPL-3.0-or-later`)** — see [LICENSE](LICENSE) for full terms and [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) for dependency licenses.
