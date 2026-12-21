# Contributing to LinkFix

Thank you for your interest in contributing to **LinkFix**!

## License & Developer Certificate of Origin

LinkFix is licensed under the **GNU General Public License v3.0 or later (`GPL-3.0-or-later`)** — see [LICENSE](LICENSE).

By submitting a pull request, you agree that:
- Your contributions are your own original work (or properly licensed under a GPLv3-compatible license) and are contributed under **`GPL-3.0-or-later`**.
- Every new Kotlin, Gradle, AIDL, or XML source file includes the project SPDX header:
  ```kotlin
  /*
   * SPDX-FileCopyrightText: Copyright (C) 2026 Mazen (Mazen-V500)
   * SPDX-License-Identifier: GPL-3.0-or-later
   */
  ```

## Development Setup

### Requirements
- **JDK 17**
- **Android SDK** (`compileSdk = 37`, `minSdk = 31`)
- An Android 12+ device running [Shizuku](https://github.com/RikkaApps/Shizuku) (or Sui) for on-device verification

### Build & Verification Commands

```bash
# Run JVM unit tests & Robolectric Compose UI tests
./gradlew testDebugUnitTest

# Run Kotlin static analysis (Detekt) and Android Lint
./gradlew detekt lintDebug

# Build Debug and minified Release APKs
./gradlew assembleDebug assembleRelease
```

## Coding & UI Guidelines

- **Material 3 Expressive First:** Always use official `androidx.compose.material3` Expressive APIs and semantic `MaterialTheme.colorScheme` / `typography` / `shapes` tokens. Never hardcode hex colors or raw `.sp` sizes in UI composables.
- **Security First:** Never introduce `sh -c` invocations, unvalidated shell arguments, or unnecessary Android permissions. All `pm` / `dumpsys` commands must pass [`InputValidator`](app/src/main/java/com/linkfix/app/security/InputValidator.kt) with accompanying unit and fuzz tests.
- **8-Language Parity:** Keep all user-facing strings externalized across all 8 `app/src/main/res/values*/strings.xml` files (`en`, `ar`, `zh-rCN`, `hi`, `es`, `fr`, `pt`, `ru`) with matching keys and format specifiers.
- **Keep PRs Focused:** Include unit or Robolectric UI tests for bug fixes and new behaviors, and ensure `./gradlew testDebugUnitTest detekt lintDebug assembleDebug assembleRelease` passes cleanly.

Maintained by <picture><source media="(prefers-color-scheme: dark)" srcset="assets/mazen-logo-dark.svg" /><source media="(prefers-color-scheme: light)" srcset="assets/mazen-logo-light.svg" /><img src="assets/mazen-logo-light.svg" height="15" valign="middle" alt="Mazen logo" /></picture> **Mazen (`Mazen-V500`)**.
