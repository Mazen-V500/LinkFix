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
- **Conflict Detection & One-Tap Resolution:** Identifies competing apps claiming the same domains and lets you disable the conflicting app(s) and approve your chosen app in one tap.
- **Full Per-App Control:** Master *Open supported links* switch, per-domain toggles, **Force Approve**, **Enable All**, **Open App** launcher button, plus **Re-verify**, **Reset**, **System App Settings**, **System Open-by-Default Settings**, and **Shell Logs**.
- **Broad App Discovery:** Finds any installed user app declaring `http`/`https` links (via `pm get-app-links` and `dumpsys package resolvers`), plus direct search-and-inspect by app name or package ID — no hardcoded package lists.
- **Custom Link Tester:** Paste any HTTP/HTTPS URL to inspect which app Android will actually open (combining `PackageManager` and `pm resolve-activity`), view all matching handlers, jump straight into any handler's settings, or launch the link directly.
- **Lightweight JSON Backup & Restore:** Export and import your link-handling states and domain selections using Android's Storage Access Framework (SAF) — ideal after updating or reinstalling apps.
- **Material You 3 Expressive Design:** Dynamic Color (Android 12+ wallpaper Monet theming with full light/dark fallback palettes), edge-to-edge layout, predictive back gesture animations, segmented grouped lists, and automatic RTL/LTR mirroring.
- **8 Languages Included:** English, Simplified Chinese (`zh-CN`), Hindi (`hi`), Spanish (`es`), Arabic (`ar`), French (`fr`), Portuguese (`pt`), and Russian (`ru`), with Android 13+ per-app language picker support.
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

- **Android 12+ (API 31–35)**, **Kotlin**, **Jetpack Compose**, and **Material 3**.
- **Pure Kotlin Core:** `AppLinksParser`, conflict graph computation, and versioned JSON backup (`org.json`) run in pure Kotlin shrunk by R8, keeping the release APK lean without bundling native `.so` binaries.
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
