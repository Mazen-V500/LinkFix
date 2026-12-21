# Security Policy

## Supported Versions

Only the latest release of **LinkFix** receives security fixes.

| Version | Supported |
| ------- | --------- |
| Latest release | Yes |
| Older releases | No |

## Threat Model & Architectural Safeguards

LinkFix operates with Shizuku (ADB shell) privileges and is designed around least privilege:

- **Zero `sh -c` execution:** Every `pm` and `dumpsys` command is invoked strictly as a direct `argv` array.
- **Dual-boundary allowlisting:** [`InputValidator`](app/src/main/java/com/linkfix/app/security/InputValidator.kt) validates every command, package name, DNS domain, user ID, and `http`/`https` URL in both the app process and the privileged [`ShellUserService`](app/src/main/java/com/linkfix/app/shizuku/ShellUserService.kt) AIDL service.
- **No network permissions:** LinkFix declares no `INTERNET` permission, no telemetry, no analytics, and sets `android:allowBackup="false"` with explicit Android 12+ `data_extraction_rules`.
- **Optional local-only logs:** In-memory shell command logging is disabled by default and cleared immediately when turned off.

## Reporting a Vulnerability

If you discover a security vulnerability (for example, an argument-injection bypass, privilege escalation via Shizuku IPC, unsafe intent dispatch, or backup parser flaw):

1. **Do not open a public GitHub issue** with exploit details.
2. Report privately via [GitHub Security Advisories](https://github.com/Mazen-V500/LinkFix/security/advisories/new) (**Security → Report a vulnerability**).
3. Include:
   - Affected LinkFix version and Android version / OEM skin.
   - Minimal reproduction steps or proof-of-concept input.
   - Impact assessment and any suggested remediation.

Reports are reviewed and acknowledged as soon as possible, with fixes and advisories published promptly once verified.

Maintained by <picture><source media="(prefers-color-scheme: dark)" srcset="assets/mazen-logo-dark.svg" /><source media="(prefers-color-scheme: light)" srcset="assets/mazen-logo-light.svg" /><img src="assets/mazen-logo-light.svg" height="16" valign="middle" alt="Mazen logo" /></picture> **Mazen (`Mazen-V500`)**.
