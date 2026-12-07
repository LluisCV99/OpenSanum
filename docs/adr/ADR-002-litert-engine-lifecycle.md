# ADR-002: Single-Owner LiteRT-LM Engine Lifecycle

- **Status:** Accepted
- **Context:** MedGemma 2 E4B requires ~4.7 GB weights and significant RAM/GPU resources. Reinitializing per turn causes multi-second delays, while concurrent native sessions risk OOM or JNI faults.
- **Decision:** `LiteRtInferenceEngine` owns a single `Engine` instance serialized on a dedicated single-thread dispatcher (`litert-engine`), adapts context budget (`8192` on >=12 GB RAM, `4096` on 8-12 GB), prefers `Backend.GPU()` with a single clean fallback to `Backend.CPU()`, supports `cancelProcess()`, and unloads on 5-minute idle or `onTrimMemory`.
- **Consequences:** Fast warm turns on 12–16 GB ARM64 devices while protecting system memory. Physical GPU/CPU benchmarks remain to be measured per device class.
