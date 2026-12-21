# Third-Party Notices & License Compatibility

**LinkFix** is licensed under the **GNU General Public License v3.0 or later (`GPL-3.0-or-later`)** — see [LICENSE](LICENSE).

Every runtime dependency shipped in the LinkFix APK is licensed under a permissive, FSF-approved **GNU GPLv3-compatible** license (Apache License 2.0 or MIT License). LinkFix ships **zero** proprietary blobs, zero GPLv2-only dependencies, and zero non-commercial libraries.

---

## Runtime Dependencies (Bundled in APK)

| Component / Group | Version | License | GPLv3 Compatible |
| --- | --- | --- | --- |
| **AndroidX Core KTX** (`androidx.core:core-ktx`) | `1.15.0` | Apache-2.0 | Yes |
| **AndroidX AppCompat** (`androidx.appcompat:appcompat`) | `1.7.0` | Apache-2.0 | Yes |
| **AndroidX Activity Compose** (`androidx.activity:activity-compose`) | `1.10.1` | Apache-2.0 | Yes |
| **AndroidX Lifecycle** (`androidx.lifecycle:lifecycle-runtime-ktx`, `lifecycle-viewmodel-compose`) | `2.8.7` (resolved `2.10.0`) | Apache-2.0 | Yes |
| **Jetpack Compose BOM & UI / Foundation / Animation / Runtime** (`androidx.compose:compose-bom`) | `2026.12.00` (UI `1.13.1`) | Apache-2.0 | Yes |
| **Material 3 Expressive for Compose** (`androidx.compose.material3:material3`) | `1.5.0` | Apache-2.0 | Yes |
| **Material Icons Extended** (`androidx.compose.material:material-icons-extended`) | `1.7.8` | Apache-2.0 | Yes |
| **Shizuku API & Provider** (`dev.rikka.shizuku:api`, `provider`, `aidl`, `shared`) | `13.1.5` | MIT | Yes |
| **Kotlin Standard Library & Coroutines** (`org.jetbrains.kotlin:kotlin-stdlib`, `kotlinx-coroutines-*`, `kotlinx-serialization-core`) | Kotlin `2.2.10` / Coroutines `1.9.0` | Apache-2.0 | Yes |
| **AndroidX Transitive Libraries** (`androidx.annotation`, `collection`, `emoji2`, `graphics-shapes`, `profileinstaller`, `savedstate`, `window`, `vectordrawable`, `jspecify`, `listenablefuture`) | Managed via BOM / AndroidX | Apache-2.0 | Yes |

---

## Development, Testing & Static Analysis Dependencies (Not Bundled in Release APK)

These libraries are used strictly during local and CI testing or build-time static analysis (`testImplementation`, `debugImplementation`, or Gradle plugins) and are never included in the Release APK:

| Component | License | Scope |
| --- | --- | --- |
| **JUnit 4** (`junit:junit:4.13.2`) | Eclipse Public License 1.0 (EPL-1.0) | `testImplementation` |
| **Robolectric** (`org.robolectric:robolectric:4.18.1`) | MIT | `testImplementation` |
| **Jetpack Compose UI Test** (`androidx.compose.ui:ui-test-junit4`, `ui-test-manifest`) | Apache-2.0 | `testImplementation` / `debugImplementation` |
| **Kotlinx Coroutines Test** (`org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0`) | Apache-2.0 | `testImplementation` |
| **AOSP Clean-Room Android JSON** (`com.vaadin.external.google:android-json:0.0.20131108.vaadin1`) | Apache-2.0 | `testImplementation` |
| **Detekt** (Kotlin static analysis Gradle plugin) | Apache-2.0 | Build-time plugin only |

---

## Attributions

- **Shizuku** (`dev.rikka.shizuku`) — Copyright (c) RikkaApps, licensed under the MIT License (<https://github.com/RikkaApps/Shizuku>).
- **AndroidX, Jetpack Compose & Material 3** — Copyright (c) The Android Open Source Project, licensed under the Apache License 2.0 (<https://developer.android.com/jetpack/androidx>).
- **Kotlin & Kotlinx Coroutines** — Copyright (c) JetBrains s.r.o. and Kotlin Programming Language contributors, licensed under the Apache License 2.0 (<https://kotlinlang.org/>).
