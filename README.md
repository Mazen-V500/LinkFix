# LinkFix

**Manage, repair, and test Android App Links without root — powered by [Shizuku](https://shizuku.rikka.app/).**

[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)
![Platform: Android 12+](https://img.shields.io/badge/Android-12%2B%20(API%2031)-3DDC84)
![Kotlin + Jetpack Compose](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF)

---

## Why LinkFix?

Modern Android OEM skins — such as **HONOR MagicOS 10 / 11** — sometimes restrict, hide, or break the system **"Opening links" / "Open by default"** settings page, leaving users unable to enable unverified domains (`1024`) or route links to sideloaded and patched apps (such as alternative or modified media/social clients).

**LinkFix** restores complete, transparent control over Android's `pm` App Links state using **Shizuku (ADB Shell permissions)** — no root and no PC required after starting Shizuku.

---

## Features

- **Smart Priority Sorting:** Automatically surfaces apps with **Conflicts** first, followed by **Unverified (`1024`)** apps, then alphabetically (prioritizing user apps over system apps when viewing **All**).
- **Conflict Detection & Same-Domain Lookup:** Identifies competing apps claiming the same domains, lets you inspect every app registered for any domain and assign it cleanly in one tap, or disable conflicting apps and approve your chosen app.
- **Full Per-App Control:** Master *Open supported links* switch, per-domain toggles, **Force Approve**, and **Enable All**, plus a segmented Material 3 Expressive overflow menu (with **drag-to-open scrubbing**) containing **Open App**, **System App Settings**, **System Open-by-Default Settings**, **Re-verify**, and **Reset**.
- **Broad App Discovery & Always-Accessible Search:** Finds any installed user app declaring `http`/`https` links (via `pm get-app-links` and `dumpsys package resolvers`), keeps search pinned beneath the collapsing top bar (or as an expandable inline bar in compact landscape), and supports direct package inspection — no hardcoded package lists.
- **Custom Link Tester:** Paste any HTTP/HTTPS URL to inspect which app Android will actually open (combining `PackageManager` and `pm resolve-activity`), view all matching handlers, jump straight into any handler's settings, or launch the link directly.
- **Unified Settings:** Configure theme mode (*System / Light / Dark*), toggle Dynamic Color, choose the in-app language (Android 12+), export/import lightweight JSON backups via SAF, opt in to in-memory **Shell Logs** (off by default), and jump straight to the **Shizuku** app or repository.
- **Official Material 3 Expressive Design (`1.5.0`):** `MaterialExpressiveTheme` with `MotionScheme.expressive()`, authentic Dynamic Color and baseline light/dark fallback tokens, official expressive loading and pull-to-refresh indicators, `DropdownMenuPopup` / `DropdownMenuGroup` menus, true edge-to-edge layout, predictive back gesture animations, adaptive layouts across phones, landscape, square foldables, and two-pane tablets, and automatic RTL/LTR mirroring.
- **8 Languages Included:** English, Simplified Chinese (`zh-CN`), Hindi (`hi`), Spanish (`es`), Arabic (`ar`), French (`fr`), Portuguese (`pt`), and Russian (`ru`).
- **Hardened Shizuku IPC:** All `pm` and `dumpsys` commands run strictly as allowlisted `argv` arrays (zero `sh -c` shell interpolation) with strict package, domain, and URL validation across both the app and the privileged `ShellUserService` boundary.

---

## Quick Setup & Usage

1. **Install [Shizuku](https://play.google.com/store/apps/details?id=moe.shizuku.privileged.api)** from Google Play or GitHub.
2. **Start Shizuku** using **Wireless debugging** (or ADB from a PC).
   - *Tip for HONOR / Huawei users:* Enable **Allow ADB debugging in charge only mode** in Developer options so Shizuku stays running reliably.
3. **Install the latest LinkFix APK** from the [Releases](https://github.com/Mazen-V500/LinkFix/releases) page.
4. **Open LinkFix** and grant Shizuku permission when prompted.
5. Tap any app to resolve conflicts, force-approve unverified links (`1024`), or toggle individual domains.

---

## Building from Source

```bash
git clone https://github.com/Mazen-V500/LinkFix.git
cd LinkFix
./gradlew assembleDebug
```

To build a signed release APK locally, provide your keystore via environment variables:

```bash
KEYSTORE_FILE=/path/to/release.keystore \
KEYSTORE_PASSWORD="..." \
KEY_ALIAS="..." \
KEY_PASSWORD="..." \
./gradlew assembleRelease
```

---

## Architecture & Security Notes

- **Android 12+ (API 31+, `compileSdk 37`)**, **Kotlin**, **Jetpack Compose**, and **Material 3 Expressive (`1.5.0`)**.
- **Pure Kotlin Core:** `AppLinksParser`, conflict graph computation, and versioned JSON backup (`org.json`) run in pure Kotlin shrunk by R8, keeping the release APK lean without bundling a custom Rust/C++ `.so` library.
- **No `sh -c`:** Shizuku commands are executed via direct `argv` invocation (`Shizuku.newProcess` with a lazy `ShellUserService` AIDL fallback) validated against a strict command allowlist in `InputValidator`.
- **No trackers, ads, or analytics.**

---

<div dir="rtl" align="right">

## نبذة سريعة (العربية)

**LinkFix** تطبيق أندرويد مفتوح المصدر لإدارة وإصلاح روابط التطبيقات (**App Links**) **بدون روت** عبر صلاحيات **Shizuku (ADB Shell)**.

صُمم التطبيق لحل مشكلة تقييد أو تعطل صفحة **«فتح الروابط / Opening links»** في بعض واجهات أندرويد مثل **HONOR MagicOS 10 / 11**، وتمكينك من تفعيل النطاقات غير الموثّقة (`1024`) وإدارة الروابط للتطبيقات المثبّتة يدوياً أو المعدّلة بسهولة وأمان.

### أبرز المزايا
- **ترتيب ذكي حسب الأولوية:** يعرض التطبيقات المتعارضة أولاً، ثم غير الموثّقة (`1024`)، ثم أبجدياً.
- **اكتشاف وحل التعارضات بضغطة واحدة:** تعطيل التطبيق المتعارض واعتماد تطبيقك المفضّل فوراً.
- **اختبار الروابط:** الصق أي رابط `HTTP/HTTPS` لمعرفة التطبيق الذي سيفتحه أندرويد مباشرة.
- **نسخ احتياطي واستعادة (JSON):** حفظ واستعادة إعدادات الروابط بعد تحديث أو إعادة تثبيت التطبيقات.
- **تصميم Material You 3 Expressive:** يدعم الألوان الديناميكية، الوضع الداكن، الإيماءة التنبؤية للرجوع، والواجهة العربية الكاملة (RTL) ضمن **8 لغات**.

### طريقة التشغيل
1. ثبّت تطبيق **Shizuku** وشغّله عبر **تصحيح الأخطاء اللاسلكي** (في أجهزة HONOR/Huawei فعّل خيار *السماح بتصحيح أخطاء ADB في وضع الشحن فقط* في خيارات المطوّر).
2. حمّل أحدث إصدار من صفحة [الإصدارات (Releases)](https://github.com/Mazen-V500/LinkFix/releases).
3. افتح **LinkFix** وامنحه إذن Shizuku، ثم اختر أي تطبيق لإدارة روابطه.

</div>

---

## Credits

**LinkFix was created through Vibe Coding using Gemini Neon.**

---

## License

This project is free software released under the **GNU General Public License v3.0 (GPLv3)** — see the [LICENSE](LICENSE) file for details.
