# OpenSanum Compatibility & Verified Versions

## Toolchain & Dependencies
- **JDK:** 17.0.12 LTS
- **Gradle Wrapper:** 8.14
- **Android Gradle Plugin (AGP):** 8.11.1
- **Kotlin:** 2.4.0 (`jvmTarget = 17`)
- **compileSdk / targetSdk:** 36 · **minSdk:** 28
- **LiteRT-LM Android:** `com.google.ai.edge.litertlm:litertlm-android:0.20.1`
- **ML Kit Text Recognition (Latin):** `com.google.mlkit:text-recognition:16.0.1`
- **Health Connect Client:** `androidx.health.connect:connect-client:1.1.0`
- **NanoHTTPD (`connected` flavor only):** `org.nanohttpd:nanohttpd:2.3.1`
- **Google Filament & gltfio:** `com.google.android.filament:filament-android:1.69.5`, `com.google.android.filament:gltfio-android:1.69.5`

## MedGemma 2 E4B Checkpoint
- **File:** `medgemma-2-e4b-it.litertlm`
- **Exact size:** 4,692,606,976 bytes
- **SHA-256:** `559F7104CF562B26D201019879AB3F122B5566817915BDB3B86099C3E6F4D793`
- **Packaging:** Split into 5 uncompressed asset APKs (`medgemma_00.apk`..`medgemma_04.apk`) signed with the matching debug certificate and verified by SHA-256 reassembly.

## Physical Reference Device Results (Verified)
- **Reference Profile:** ARM64 flagship device (`arm64-v8a`, Android 17, 16 GB RAM)
- **Cold App Launch (`am start -W`):** `379 ms`
- **Bundled Model Extraction:** `4,692,606,976` bytes extracted to `no_backup/medgemma-2-e4b-it.litertlm` with SHA-256 verified.
- **LiteRT-LM Backend:** `GPU` (`maxNumTokens = 8192`)
- **Measured Latency (short prompt, `OnDeviceE2ETest`):** `1,561 ms`
- **Instrumented E2E Suite (`connectedConnectedDebugAndroidTest`):** `5/5` passed (`0` skipped, `0` failed):
  1. Model weights installed & SHA-256 verified
  2. Real MedGemma 2 E4B GPU streaming inference & native `cancelProcess()`
  3. Agentic ZIP medical package import (PNG OCR + TXT) -> MedGemma extraction (`5` proposals) -> 1-tap health/medication/memory autocomplete
  4. Local MCP loopback (`127.0.0.1`) 401/200 auth & `tools/list`
  5. Clean synthetic data teardown
