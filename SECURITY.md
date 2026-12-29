# Security Policy

## Supported Versions

Security updates are maintained on the active `main` branch and current `1.0.x` builds.

| Version | Supported |
| ------- | --------- |
| `1.0.x` (`main`) | Yes |
| `< 1.0` | No |

## Reporting a Vulnerability

Please **do not** open a public GitHub issue for suspected security vulnerabilities.

Instead, report vulnerabilities privately via GitHub Security Advisories:

- **Private Advisory Form:** https://github.com/pasha01118/AISTUDGLE-MOB-OPTIMISER/security/advisories/new

When reporting, please include:
1. Affected file paths, Android API level, and build version.
2. Clear reproduction steps or a minimal proof-of-concept.
3. Expected vs. actual security impact.

### Response Expectations

- **Initial acknowledgement:** Within 5 business days.
- **Triage & status update:** Within 10 business days, including severity assessment and planned remediation timeline.
- **Coordinated disclosure:** Once a fix is merged and verified, we will coordinate public disclosure and credit reporters who wish to be acknowledged.

## Security Architecture Notes

- **Zero-Key Cloud AI:** The default AI backend uses Firebase AI Logic (`Firebase.ai`) backed by Firebase App Check rather than shipping an owner API key in the APK.
- **User-Supplied Provider Keys (BYOK):** Optional third-party API keys are encrypted at rest with Android Keystore-backed AES-256-GCM (`CryptoHelper`) and excluded from Android cloud backup and device transfer (`data_extraction_rules.xml`, `backup_rules.xml`).
- **Endpoint Validation:** Custom AI endpoints enforce HTTPS for remote hosts, block cloud metadata/link-local addresses, prohibit sending credentials over plain HTTP, and sanitize upstream error payloads.
- **Human-in-the-Loop AI Actions:** Model output is treated as untrusted text. Any action tag emitted by an AI model must match a strict allowlist (`AiActionGuard`) and requires explicit user confirmation before executing.
