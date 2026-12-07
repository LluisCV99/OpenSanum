# ADR-001: Hexagonal Modularity and Private SQLite Persistence

- **Status:** Accepted
- **Context:** OpenSanum requires strict separation between pure business/safety logic, Android platform adapters, and Compose UI, while keeping Kotlin 2.4.0 toolchain compatibility without KSP/Room annotation-processor conflicts.
- **Decision:** Split into `:core:domain` (pure Kotlin), `:core:application` (pure Kotlin + coroutines + org.json), `:core:designsystem` (Compose Material 3), and `:app` (manual DI `OpenSanumContainer` + WAL `SQLiteOpenHelper` with `PRAGMA foreign_keys = ON` and FTS4). Enforce boundaries with Gradle `architectureCheck`.
- **Consequences:** Core domain and application logic run fast JVM unit tests with zero Android dependencies; schema migrations remain explicit and deterministic.
