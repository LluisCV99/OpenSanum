# Estat de la implementació

| Fase | Estat | Evidència i dependències |
|---|---|---|
| F1 | Verificat | Monòlit modular hexagonal (`:core:domain`, `:core:application`, `:core:anatomy3d`, `:core:designsystem`, `:app`). `architectureCheck`, `i18nParityCheck`, `secretScanCheck`, `qualityCheck`, `assembleOfflineDebug`, `assembleConnectedDebug` superats. |
| F2 | Verificat en dispositiu ARM64 (16 GB) | Extracció automàtica i verificació SHA-256 de `medgemma-2-e4b-it.litertlm` (4.692.606.976 bytes). `LiteRtInferenceEngine` executat amb èxit en backend **GPU** (`maxNumTokens = 8192`), streaming real (1.561 ms) i cancel·lació nativa `cancelProcess()`. |
| F3 | Verificat | Sistema de disseny **Quiet Clinical Editorial** (`docs/design-system.md`), Onboarding, Atles Anatòmic 3D (`Filament`) + Índex Ràpid desplegable, Xat amb branques/edició/cites/Markdown ric/Stop, Model Manager, Backup ZIP v2, i MCP local loopback `connected`. |
| F4 | Verificat | Importació individual, per regió anatòmica i per **paquet ZIP mèdic** (PDF, PNG, JPEG, TXT, DOCX, CSV, JSON), classificació anatòmica automàtica i assistida per xat, visor amb zoom, OCR ML Kit Latin, fragments `EvidenceSpan` i índex FTS4 privat. |
| F5 | Verificat | Agent d'ingesta ZIP amb MedGemma 2 E4B (`AgentIngestionUseCase`), auto-cerca d'imatges anatòmiques per visió (`anatomical_history_lookup`), autocompletat amb confirmació (`ProposalConfirmationService`), Health Connect, importador/explorador de wearables (**Whoop / OpenStrap Edge / Noop**), selecció intel·ligent de telemetria (`HealthTelemetrySelector`) i `HybridRetriever` RRF. |
| F6–F7 | Parcial (pendent validació clínica) | Paritat 100% dels 7 idiomes (`ca`, `es`, `en`, `fr`, `de`, `it`, `pt`). `OnDeviceE2ETest` (`5/5` passats en dispositiu físic ARM64). Pendent revisió clínica/reguladora abans de distribució pública. |

## Registre de verificació

- **Host:** `./gradlew.bat qualityCheck assembleOfflineDebug assembleConnectedDebug --no-daemon` -> `BUILD SUCCESSFUL` (0 errors).
- **Dispositiu físic ARM64 (Android 17, 16 GB RAM, wireless debugging):**
  - `./gradlew.bat :app:connectedConnectedDebugAndroidTest --no-daemon` -> `5/5` tests passats (`0` errors, `0` omesos).
  - `OpenSanumE2E`: `backend=GPU`, `maxTokens=8192`, `ttftMs=1561`, `E2E_ZIP_AGENT proposals=5`, zero crashes a `logcat`.
