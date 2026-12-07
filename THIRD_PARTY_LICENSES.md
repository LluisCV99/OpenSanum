# Third-Party Licenses & Notices

## Bundled Typography (SIL Open Font License 1.1)
The following open-source variable font files are bundled locally in `core/designsystem/src/main/res/font/` for 100% offline rendering under the **SIL Open Font License, Version 1.1**:
- **Lora** (`lora.ttf`) — Copyright 2011 The Lora Project Authors
- **Plus Jakarta Sans** (`plus_jakarta_sans.ttf`) — Copyright 2020 The Plus Jakarta Sans Project Authors
- **JetBrains Mono** (`jetbrains_mono.ttf`) — Copyright 2020 JetBrains s.r.o.

## Model Weights Notice (Not Redistributed)
OpenSanum is designed to run **MedGemma 2 E4B** (`medgemma-2-e4b-it.litertlm`) locally on-device via LiteRT-LM. Model weights are **not** included in this repository and are subject to Google's **Health AI Developer Foundations (HAI-DEF)** Terms of Use.

## Core Open-Source Dependencies
- **Jetpack Compose & AndroidX** (Apache License 2.0)
- **LiteRT-LM Android** (`com.google.ai.edge.litertlm:litertlm-android`, Apache License 2.0)
- **Google ML Kit Text Recognition** (Google APIs Terms of Service)
- **AndroidX Health Connect Client** (Apache License 2.0)
- **NanoHTTPD** (`org.nanohttpd:nanohttpd`, BSD 3-Clause License — `connected` flavor only)
- **JSON-java** (`org.json:json`, Public Domain / JSON License)
- **Google Filament & gltfio** (`com.google.android.filament:*`, Apache License 2.0)

## Bundled 3D Anatomical Meshes
- **MakeHuman Base Mesh & Macrodetail Targets** (`makehumancommunity/makehuman`, **CC0 1.0 Public Domain**): Used for the sculpted schematic outer body shells (`body_shell_*`, `body_ghost_*`).
- **OpenSanum Parametric Schematic Organs** (Original OpenSanum geometry): Used for the internal anatomical organs (`organs_internal_*`).
- Reproducible asset pipeline: `scripts/generate_anatomy_glb.py`.
