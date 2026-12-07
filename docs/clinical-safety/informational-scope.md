# OpenSanum Informational Scope & Clinical Safety

- **Intended Purpose:** Personal health organization and informational explanations of user-provided documents, measurements, and general health questions.
- **Out of Scope:** Medical diagnosis, emergency triage/monitoring, prescription or dosage changes, autonomous Health Connect writes, and direct clinical interpretation of raw medical imaging without professional review.
- **Safety Layers:**
  - `InputSafetyPolicy` (v1.0.0): screens inputs in all 7 Latin languages (`ca`, `es`, `en`, `fr`, `de`, `it`, `pt`) for urgent red-flag categories and displays immediate emergency guidance before waiting on model inference.
  - `OutputSafetyPolicy` & `EvidenceResolver`: verifies `[E#]` citations against retrieved `EvidenceSpan` records and flags unverified citations or directive dosage language.
  - `propose_health_record`: AI/MCP write proposals create `PendingProposal` drafts requiring explicit local user confirmation.
- **Validation Status:** Automated host unit/safety/architecture checks are implemented; clinical review by healthcare professionals and physical device evaluation on the model evaluation suite remain required before any public distribution.
