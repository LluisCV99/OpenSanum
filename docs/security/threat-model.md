# OpenSanum Threat Model (v1.2)

1. **Local Storage & Biometric Privacy:**
   - All SQLite databases (`opensanum.db`), documents, and extracted model weights reside inside Android private storage (`noBackupFilesDir` / private app database).
   - `android:allowBackup="false"` and `data_extraction_rules.xml` exclude all app files, databases, and shared preferences from cloud backup and device transfer.
   - Optional `BiometricPrompt` lock and `FLAG_SECURE` screen-capture protection in app switcher.

2. **Connectivity Isolation (`offline` vs `connected`):**
   - `offline` flavor explicitly removes `android.permission.INTERNET` via `tools:node="remove"` and omits `NanoHTTPD` (`createMcpEndpoint` returns `null`).
   - `connected` flavor binds the optional MCP server exclusively to `127.0.0.1` on an ephemeral port, rejects any `Origin` header, validates `Host`, enforces constant-time Bearer token auth with 15-minute expiry, rate-limits to 30 req/min, denies all scopes except `status:read` by default, and stops immediately when the app locks in `onStop()`.

3. **Hostile Input & Prompt Injection:**
   - Document imports validate magic bytes (`%PDF-`, JPEG, PNG), enforce a 32 MB limit, and stage atomically.
   - Backup ZIP restore rejects path traversal (`..`, `/`, `\`), enforces per-entry and total size bounds, and verifies SHA-256 digests before staging preview or commit.
   - `ContextSecurityPolicy` strips control tokens and wraps OCR/document text in `[UNTRUSTED_DOCUMENT_DATA]` delimiters.

4. **Zero PHI in Logs & Audit:**
   - `DiagnosticsCollector` and `AccessAuditEntry` record only categories, action names, scope names, outcomes, and timings—never prompts, responses, health values, filenames, or tokens.
