# ADR-003: Embedded Split-APK Model Distribution

- **Status:** Accepted
- **Context:** The user requires MedGemma 2 E4B weights to be included with the app installation without manual file selection.
- **Decision:** `scripts/build-embedded-debug.ps1` splits `medgemma-2-e4b-it.litertlm` into 5 uncompressed asset APKs (`medgemma_00..04.apk`) signed with the same debug certificate and verified by SHA-256 reassembly. On startup/onboarding, `AndroidModelRepository` streams and verifies the weights atomically into `noBackupFilesDir`.
- **Consequences:** Offline-ready installation via `adb install-multiple -r`; SAF import remains available as a fallback.
