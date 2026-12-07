# OpenSanum

[![CI](https://github.com/LluisCV99/OpenSanum/actions/workflows/ci.yml/badge.svg)](https://github.com/LluisCV99/OpenSanum/actions/workflows/ci.yml)
[![Release](https://img.shields.io/github/v/release/LluisCV99/OpenSanum?include_prereleases&label=Release)](https://github.com/LluisCV99/OpenSanum/releases)
[![License](https://img.shields.io/badge/License-Apache_2.0-blue.svg)](LICENSE)
[![Get it on Obtainium](https://img.shields.io/badge/Get%20it%20on-Obtainium-6A5ACD?logo=android&logoColor=white)](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22org.opensanum.app%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FLluisCV99%2FOpenSanum%22%2C%22author%22%3A%22LluisCV99%22%2C%22name%22%3A%22OpenSanum%22%7D)
[![Support on PayPal](https://img.shields.io/badge/Support-PayPal-00457C?logo=paypal&logoColor=white)](https://paypal.me/yuisuschrist)

**OpenSanum** is a local-first, privacy-focused personal health vault, 3D anatomical explorer, and wearable analytics assistant for Android — powered completely on-device by **MedGemma 2 E4B** via **LiteRT-LM**.

No cloud accounts, no telemetry, and no medical data ever leaves your phone.

## Highlights
- **3D Anatomical Atlas & Fast Index:** Interactive Google Filament 3D body (`neutral` / `male` / `female` shells + 14 internal organs) with crisp region boundaries, dynamic clinical status colors (*Injury*, *Condition*, *Discomfort*, *Documented*), and a collapsible non-3D Fast Index.
- **On-Device Multimodal AI (Text + Vision):** Runs **MedGemma 2 E4B** locally on mobile GPU/CPU (`maxNumTokens = 8192`) with streaming, Markdown rendering, chat-driven anatomical filing, and automatic region image lookup when you ask about a body area.
- **Wearable Importer & Smart Telemetry:** Import **Whoop**, **OpenStrap Edge**, and **Noop** exports (`.json`, `.csv`, `.tsv`, `.zip`, `.noopbak`) with interactive `7D` / `30D` / `90D` / `All` charts, an in-app format guide, and query-driven selective pulling (`HealthTelemetrySelector`) so unrelated chats never bloat the context window.
- **Private Medical Document Vault:** Import PDFs, medical images, or ZIP archives with on-device ML Kit OCR, FTS4 + vector hybrid retrieval (`[E1]`, `[E2]` citations), and encrypted/checksummed ZIP v2 backups.
- **Verifiable Air-Gapped Privacy:** The `offline` flavor physically strips `android.permission.INTERNET` from its manifest.
- **7-Language UI:** English, Catalan, Spanish, French, German, Italian, and Portuguese.

## Downloads & Quick Start

Prebuilt `arm64-v8a` APKs and `SHA256SUMS.txt` are published on [GitHub Releases](https://github.com/LluisCV99/OpenSanum/releases) (also compatible with **Obtainium** for automatic updates):

| Flavor | Package ID | `INTERNET` Permission | Local MCP Server | Best For |
|---|---|---|---|---|
| **`offline`** *(Recommended)* | `org.opensanum.app` | **Removed** | Not included | Strict air-gapped privacy |
| **`connected`** | `org.opensanum.app.connected` | Included *(required by Android for loopback)* | Optional `127.0.0.1` only (off by default) | Connecting local MCP tools |

### Setting up MedGemma 2 E4B (3 Steps)
Model weights (`4.69 GB`) are not bundled in the APKs due to Google HAI-DEF redistribution terms:
1. Download and install **`OpenSanum-*-offline.apk`** (or `connected`) from [Releases](https://github.com/LluisCV99/OpenSanum/releases).
2. Accept Google's **HAI-DEF** terms on Hugging Face and download `medgemma-2-e4b-it.litertlm` from [`litert-community/medgemma-2-e4b-it-litert-lm`](https://huggingface.co/litert-community/medgemma-2-e4b-it-litert-lm).
3. Open OpenSanum → **Settings → Model Manager** and select the downloaded `.litertlm` file (verified automatically via SHA-256; works 100% offline afterward).

## System Requirements

### Android Device (On-Device Inference & 3D Atlas)
- **OS:** Android 9.0+ (`minSdk 28`, targeted at `targetSdk 36`).
- **CPU Architecture:** 64-bit ARM (`arm64-v8a`) required for LiteRT-LM native inference and Google Filament.
- **RAM:** **8 GB minimum** (CPU fallback / shorter context); **12 GB–16 GB+ recommended** for smooth **GPU** inference (`maxNumTokens = 8192`), multimodal medical imaging vision, and simultaneous 3D Anatomical Atlas rendering.
- **GPU:** Modern mobile GPU with OpenCL / Vulkan / OpenGL ES 3.0+ support recommended for hardware-accelerated LiteRT-LM GPU inference (automatic CPU fallback included) and Filament 3D rendering (a non-3D *Fast Index* mode is also available in Settings for lower-end devices).
- **Storage:** **~5.5 GB free** for manual model import (`medgemma-2-e4b-it.litertlm` is `4.69 GB` + SQLite vault and documents), or **~10 GB free** when installing via embedded split APKs (split APKs + extracted `no_backup/` model copy).
- **Network:** **None required** after installation (`offline` flavor removes `INTERNET` permission completely; `connected` flavor only enables optional `127.0.0.1` loopback MCP).

### Build Host (From Source)
- **JDK 17** (`temurin` / OpenJDK 17), **Android SDK 36** (`build-tools;36.0.0`), and the included Gradle 8.14 wrapper (`./gradlew` / `.\gradlew.bat`).
- Optional: **Python 3.10+** only if regenerating the bundled 3D `.glb` meshes via `scripts/generate_anatomy_glb.py`.

## Architecture
- `:core:domain` — Pure Kotlin domain entities, hierarchical anatomical taxonomy (40 nodes), state machines, safety policies (`InputSafetyPolicy`, `ContextSecurityPolicy`, `OutputSafetyPolicy`), and repository/engine ports.
- `:core:application` — Pure Kotlin orchestration (`GenerationCoordinator`, `HealthTelemetrySelector` for query-driven selective telemetry pulling, `DocumentClassificationUseCase`, `HybridRetriever` with RRF + `LocalTextVectorizer`, `EvidenceResolver`, `ToolInvoker`, `WearableExportParser`, `AuthorizationService`, `McpRequestHandler`, `BackupMergeEngine`).
- `:core:anatomy3d` — Google Filament (`1.69.5`) 3D Anatomical Atlas with matte, faceless, sex-specific sculptural body shells (`neutral` / `male` / `female`), 14 watertight parametric internal organs, dynamic clinical status highlighting, and precision touch picking.
- `:core:designsystem` — **Quiet Clinical Editorial** design system ([docs/design-system.md](docs/design-system.md)) with Dark (*Obsidian Slate*) and Light (*Warm Clinical Linen*) themes, offline-bundled `Lora` / `Plus Jakarta Sans` / `JetBrains Mono` typography, rich Markdown renderer, interactive Canvas trend charts with drag-scrubbing and sparklines, and safety/proposal primitives.
- `:app` — Android composition root (`OpenSanumContainer`), WAL SQLite persistence (schema v3), LiteRT-LM GPU/CPU adapter with multimodal vision auto-lookup, ML Kit Latin OCR, 3D Anatomical Atlas & collapsible Fast Index, Health Connect importer, **Wearable Importer & Explorer** (Whoop CSV/ZIP/JSON, OpenStrap Edge & Noop `.json`/`.csv`/`.tsv`/`.zip`/`.noopbak` with in-app format guide), ZIP v2 backup/restore, local loopback MCP server (`connected` flavor only), and 7-language Compose UI (`ca`, `es`, `en`, `fr`, `de`, `it`, `pt`).

## Build & Verification
Windows (PowerShell):
```powershell
.\scripts\check.ps1
```
macOS / Linux:
```bash
./gradlew qualityCheck assembleOfflineDebug assembleConnectedDebug --no-daemon
```
This runs `architectureCheck`, `i18nParityCheck`, `secretScanCheck`, all unit tests, Android Lint, and builds `offlineDebug` and `connectedDebug`.

## Packaging & Installing with Embedded MedGemma 2 E4B
1. Obtain `medgemma-2-e4b-it.litertlm` under HAI-DEF terms and place it at the repository root.
2. Build the base APK and package the weights into signed split APKs:
```powershell
.\scripts\build-embedded-debug.ps1 -BaseApk app\build\outputs\apk\connected\debug\app-connected-debug.apk -Sdk "$env:LOCALAPPDATA\Android\Sdk"
```
3. Connect an ARM64 Android device via ADB / Wireless Debugging and run:
```powershell
.\scripts\install-embedded.ps1
```

## Safety, Privacy & Licenses
OpenSanum is an **informational** assistant only. It is not a medical device, does not provide definitive diagnoses, and does not replace professional healthcare. External MCP integrations are disabled by default and never expose data without explicit user-granted scopes. Licensed under the [Apache License 2.0](LICENSE); see [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md) for font, 3D mesh, model, and dependency notices.

## Support OpenSanum
OpenSanum is free and open source. If it is useful to you and you would like to support ongoing development, voluntary contributions are welcome at [paypal.me/yuisuschrist](https://paypal.me/yuisuschrist).
