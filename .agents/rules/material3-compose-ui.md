---
trigger: always_on
description: Strict Material 3 Expressive and clean Jetpack Compose UI rules for all Kotlin/Compose work in LinkFix
---

# Strict Material 3 Expressive & Clean Jetpack Compose Rules

Apply these rules strictly to all Kotlin and Jetpack Compose UI work (`**/*.kt` under `app/src/main/java/com/linkfix/app/`).

1. **Official Google Components First (No Hand-Rolled UI):**
   - Always use official `androidx.compose.material3` and Material 3 Expressive APIs (e.g., `DropdownMenuPopup`, `DropdownMenuGroup`, `MenuDefaults`, `LoadingIndicator`, `ButtonGroup`, `SplitButtonLayout`, `MotionScheme.expressive()`).
   - Never build custom substitutes using raw `Box`, `Surface`, or manual `RoundedCornerShape` hacks when an official Material 3 component exists.

2. **Verify Dependencies Before Writing Fallbacks:**
   - Before implementing UI, inspect `libs.versions.toml` and `build.gradle.kts` to check the exact `androidx.compose.material3` version.
   - If the installed version lacks an official Material 3 Expressive API, STOP and tell the user the exact dependency version upgrade required instead of faking the component manually.

3. **Strict Design Tokens Only:**
   - Never hardcode hex colors (e.g., `Color(0xFF...)`) or arbitrary typography sizes in UI composables.
   - Exclusively use `MaterialTheme.colorScheme`, `MaterialTheme.typography`, `MaterialTheme.shapes`, and official defaults (`MenuDefaults`, `ButtonDefaults`, `TopAppBarDefaults`, `ListItemDefaults`) so Light, Dark, and Dynamic Color themes work natively.

4. **Clean Compose Architecture:**
   - Keep UI composables clean, minimal, and stateless (state hoisting), separating business logic from UI layout.
   - Pass `modifier: Modifier = Modifier` as the first optional parameter on reusable composables.
   - Avoid redundant wrapper layouts, deeply nested lambdas, duplicate actions, and dead code.
   - If a custom `Modifier` or layout is genuinely unavoidable (e.g., a gesture Compose does not provide natively), briefly explain why no official API covers it.
