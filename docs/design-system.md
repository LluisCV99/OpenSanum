# OpenSanum Design System — "Quiet Clinical Editorial"

This document is the design constitution for OpenSanum (`core/designsystem` and `app/feature/*`). It codifies the visual tokens, component inventory, and anti-AI-slop constraints that keep the interface calm, legible, and bespoke.

---

## 1. Visual Identity & Palettes

OpenSanum uses two restrained, high-contrast palettes defined in [`OpenSanumTheme.kt`](../core/designsystem/src/main/kotlin/org/opensanum/designsystem/theme/OpenSanumTheme.kt):

### Dark — **Obsidian Slate**
- **Canvas (`background`)**: `#0B0D0E` (warm-neutral obsidian, never pure `#000000`)
- **Surface (`surface`)**: `#131618`
- **Elevated Container (`surfaceContainerHigh`)**: `#1E2326`
- **Hairline Border (`subtleBorder`)**: `#252A2E` (`0.75.dp` or `0.5.dp`)
- **Primary Ink (`onSurface`)**: `#F2F0EB` (bone-white, never harsh `#FFFFFF`)
- **Muted Ink (`onSurfaceVariant`)**: `#8D9491`
- **Primary Accent (`primary`)**: `#68C7B0` (botanical clinical sage)
- **Secondary Warm Accent (`tertiary`)**: `#D98A6C` (terracotta)
- **User Chat Bubble**: `#192724` with `#273D38` hairline border and `#EDF3F1` text

### Light — **Warm Clinical Linen**
- **Canvas (`background`)**: `#F6F4EF` (warm alabaster paper)
- **Surface (`surface`)**: `#FFFFFF`
- **Recess Container (`surfaceContainer`)**: `#ECE9E1`
- **Hairline Border (`subtleBorder`)**: `#E2DFD7`
- **Primary Ink (`onSurface`)**: `#161A19` (deep charcoal, never pure `#000000`)
- **Muted Ink (`onSurfaceVariant`)**: `#5E6663`
- **Primary Accent (`primary`)**: `#0F5C4E` (deep clinical pine)
- **Secondary Warm Accent (`tertiary`)**: `#B85D43` (warm terracotta)
- **User Chat Bubble**: `#162C27` with `#213F38` hairline border and `#F6F4EF` text

---

## 2. Typography Pairing (100% Offline Bundled)

All typefaces are bundled locally as variable `.ttf` assets in `core/designsystem/src/main/res/font/` (zero network font requests):

| Role | Font Family | Asset | Usage |
| :--- | :--- | :--- | :--- |
| **Editorial Serif** | `Lora` | `lora.ttf` | Screen headers (`headlineMedium`), empty-state headlines (`displaySmall`), chart/sheet titles (`headlineSmall`), `#` / `##` Markdown headings |
| **UI & Reading Sans** | `Plus Jakarta Sans` | `plus_jakarta_sans.ttf` | Navigation labels, buttons, form inputs, body prose (`15.5.sp` / `24.sp` line height), prompt rows |
| **Clinical Monospace** | `JetBrains Mono` | `jetbrains_mono.ttf` | Tabular vitals, units, timestamps, `[E#]` citation codes, branch counters (`1/2`), diagnostics, format badges (`PDF`, `IMG`) |

### Style Helpers
- `TextStyle.tabular()` — enables `tnum` tabular numerals
- `TextStyle.mono()` — applies `ClinicalMono` + `tnum`
- `TextStyle.eyebrow()` — `11.sp` uppercase, `SemiBold`, `letterSpacing = 1.1.sp`

---

## 3. Spatial Rhythm & Surface Hierarchy

Formalized via `OpenSanumTheme.spacing` (`OpenSanumSpacingTokens`):
- `xs = 4.dp`, `sm = 8.dp`, `md = 12.dp`, `lg = 16.dp`, `xl = 24.dp`, `xxl = 32.dp`

**Grouped List Pattern**: Prefer `OpenSanumSectionEyebrow` + `OpenSanumGroupedCard` + `OpenSanumHairlineDivider` (`0.5.dp`) over wrapping every individual list row in its own bordered card.

---

## 4. Component Inventory (`core/designsystem`)

- `OpenSanumEditorialHeader`: Left-aligned serif screen header with optional monospace subtitle and trailing actions.
- `OpenSanumSectionEyebrow`: Uppercase tracked section label (`11.sp`, `1.1.sp` tracking).
- `OpenSanumGroupedCard`: `20.dp` rounded surface with `0.75.dp` `subtleBorder`.
- `OpenSanumHairlineDivider`: `0.5.dp` inset divider in `subtleBorder`.
- `OpenSanumChoiceChip`: High-contrast monochrome/inverted pill chip with haptic feedback (replaces stock M3 `FilterChip`).
- `ThinkingShimmerPlaceholder`: 3-line staggered shimmer skeleton for pre-first-token streaming.
- `MetricBentoCard`: Compact metric tile with unboxed inline icon, `24.sp` mono value, and optional 12-point Canvas sparkline.
- `HealthTrendChart`: Smooth cubic-bezier trend chart with average baseline, tap + horizontal drag scrubbing with haptics, and hairline-divided `MIN / AVG / MAX` strip.
- `ProposalConfirmCard`: Left-accented clinical verification card (`Icons.Rounded.FactCheck`).
- `OpenSanumBottomBar` (`MainActivity.kt`): Low-profile `62.dp` bottom dock with `0.5.dp` top hairline and animated spring top indicator pill.

---

## 5. Anti-Slop Checklist

1. **No system Roboto** on primary UI, headers, or telemetry.
2. **No pulsing neon glow orbs** or centered "AI hero + pill badge + 3 identical cards" empty states.
3. **No `Icons.Rounded.AutoAwesome` sparkles** — use clinical/purposeful icons (`Biotech`, `FactCheck`, `DocumentScanner`).
4. **No card-per-row soup** — group related rows inside `OpenSanumGroupedCard` with `OpenSanumHairlineDivider`.
5. **No stock Material 3 `FilterChip` or `NavigationBar`** — use `OpenSanumChoiceChip` and `OpenSanumBottomBar`.
6. **No ASCII navigation controls** (`<` / `>`) — use vector chevrons + `mono()` counters.
