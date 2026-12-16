# COMPATIBILITY_MATRIX.md — Ferrum Hypernova (`1.0.0`)

## Target Environment
- **Minecraft:** Java Edition `26.3` (official deobfuscated release)
- **Mod Loaders:**
  - **Fabric Loader `0.20.1+`** (`>=0.18.0`) + **Fabric API `>=0.168.0+26.3`** (optional Mod Menu `>=21.0.0`)
  - **NeoForge `26.3.0.119+`** (ModDevGradle `2.0.150`, native **Mods → Config** screen integration via `IConfigScreenFactory`)
- **Java:** `25` (verified on Eclipse Temurin `25.0.5.1+2-LTS`)
- **Native Acceleration:** Optional Rust FFM `ferrum_bridge` (ABI v3, built strictly from source in GitHub Actions for `windows-x86_64`, `linux-x86_64`, `linux-aarch64` with QEMU test execution; `macos-aarch64` / `macos-x86_64` cross-checked on every run). Standard clients without `--enable-native-access=ALL-UNNAMED` and `-purejava.jar` builds run the **100% pure-Java 0-ULP engine** cleanly.

## Verified-Disjoint Bytecode Audit (MC `26.3`)
- **`sodium 0.9.4+mc26.3` / `embeddium`:** All 9 `*ChunkRenderMixin` classes and `SectionCompilerTelemetryMixin` are automatically skipped; Ferrum's **Copy-on-Write `PalettedContainer.copy()`** (`98.3%` zero-copy inside Sodium's `ClonedChunkSection`), 1-byte `BlockState` render-shape / `skipRendering` cache, 256-shard wait-free light table, primitive `Climate$RTree`, and compiled `MaterialRuleCompiler` remain active cleanly alongside Sodium.
- **`lithium 0.26.6+mc26.3`:** `ShapesOptimizationMixin` delegates automatically; disjoint biome, `Climate$RTree`, `PalettedContainer` CoW/lookup/reencode, and light mixins stay active (reversible via `compat.strictDelegate=true`).
- **`ferritecore 9.0.0`:** Only hooks `PalettedContainer` threading-detector access; zero conflict with Ferrum's CoW/lookup/reencode mixins.
- **`iris 1.12.3+mc26.3` + `MakeUp-UltraFast-9.6b.zip`:** Tested live at `1080p` (`1920×1080`) in full 7-mod stack with visual screenshot inspection (`v100_shader_ferrum_qa.png`) confirming zero sky, cloud, water specular, shadow, or chunk artifacts.
- **`scalablelux` / `starlight` / `moonrise`:** All 3 `*LightMixin` classes auto-delegate (`CompatibilityLedgerTest` verified).

## Tested Configurations (Verified In-Game on MC `26.3`, Cold-JVM Trials)

| Configuration | Companion Mods & Exact Versions | Loader / Side | Status | Delegated Mixins | Verified Medians |
|---|---|---|---|---|---|
| **A. Vanilla** (`passthrough=true`) | None | Fabric Client + Server | **PASS** | All opt mixins suppressed | `1080p` Elytra: `477.9 FPS`, `1% 83.9`, `687.3 MiB/s`; `1080p -Xmx2G`: `468.4 FPS`, `93 GCs (677 ms)`; `720p` flight: `523.2 FPS`; server: `gen 705.1 ms`, `589 MiB` |
| **B1. Ferrum `1.0.0` Standalone** | None | Fabric Client + Server | **PASS** | None | `1080p` Elytra: **`571.3 FPS` (+19.5%)**, **`1% 105.7` (+26.0%)**, **`316.9 MiB/s` (-53.9%)**; `1080p -Xmx2G`: **`545.1 FPS` (+16.4%)**, **`49 GCs` (-47.3%)**; `720p` flight: **`737.8 FPS` (+41.0%)**; server AVX2: **`gen 675.3 ms`**, **`Shapes 9.20 ms` (22.7×)**, **`151 MiB` (-74.4%)** |
| **B2. Ferrum `1.0.0` NeoForge** | None (`NeoForge 26.3.0.119`) | NeoForge Client + Server | **PASS** | None | Live client flight + Pulse HUD + keybinds (`0` mixin errors); live server bench exact checksums (`895000`, `1640186`, `799536`), Rust AVX2 loaded (`0` rollbacks) |
| **B3. Pure-Java Fallback** | None (`-purejava.jar` / `--illegal-native-access=deny`) | Fabric + NeoForge (Windows + Linux CI) | **PASS** | None (`JAVA_FAST` active) | `loaded=false` clean fallback verified on both Windows and Ubuntu 22.04 JDK 25 CI |
| **C/D. Sodium `0.9.4` + Ferrum** | `sodium 0.9.4+mc26.3` | Fabric Client | **PASS** | 9 `*ChunkRenderMixin` + `SectionCompilerTelemetryMixin` | `720p` flight (`n=5`): **`600.4 FPS` (+6.7%)**, **`357.7 MiB/s` (-43.2%)**; `1080p` Elytra (`n=3`): **`1% 100.5` (+4.3%)**, **`367.9 MiB/s` (-45.5%)**, **`13 GCs` (-35%)**, **`+133` chunks streamed**, `704,776` CoW shares |
| **E. Full 7-Mod Ecosystem Stack** | `sodium 0.9.4`, `lithium 0.26.6`, `ferritecore 9.0.0`, `iris 1.12.3`, `immediatelyfast 1.17.1`, `entityculling 1.12.3` *(64 mods)* | Fabric Client | **PASS** | ChunkRender + Shapes | `720p` flight (`n=5` interleaved): **`572.6 FPS` (+0.4%)**, **`1% 129.0` (+9.0%)**, **`340.3 MiB/s` (-39.1%)**, **`13 GCs` (-35%)**; `1080p` Elytra: **`1% 104.1` (+6.0%)**, **`365.0 MiB/s` (-39.8%)**; `1080p -Xmx2G`: **`P99 5.85 ms` (-6.4%)**, **`53 GCs` (-37.6%)** |
| **E2. 7-Mod Stack + Iris Shaders** | Full 7-Mod Stack + `MakeUp-UltraFast-9.6b.zip` | Fabric Client (`1080p`) | **PASS** | ChunkRender + Shapes | `124.9` vs `125.5 FPS` (GPU-bound parity), **`1% 40.2` (+3.6%)**, **`P99 13.02 ms` (-5.5%)**, **`355.9 MiB/s` (-39.0%)**, **`13 GCs` (-18.8%)**, `729,714` CoW shares, visual QA clean |
| **F. Dedicated Server SMP Stack** | `lithium 0.26.6+mc26.3`, `ferritecore 9.0.0` | Fabric Server (`n=5`) | **PASS** | `ShapesOptimizationMixin` | vs Lithium+FerriteCore: **`ChunkGen 684.9 ms` (-8.7%)**, **`BlkUpd 70.8 ms` (-16.9%)**, **`BiomeL 8.04 ms` (2.54×)**, **`BiomeS 7.13 ms` (1.92×)**, **`Alloc 340 MiB` (-27.0%)**, exact checksums |
| **G. Multi-Dim Stress & Native Soak** | Overworld + Nether + End + 64-thread FFM soak | Server + JUnit + NMT | **PASS** | None | Stress: `150` chunks + `2048` updates + `16` explosions + `500` entities × `40` ticks = **`GC=+0 (+0ms)`**, `Save=true`, `DimBiomeIso=true`; FFM Soak: `3,904` calls = **`0 KiB` direct delta**; NMT 10k calls = **`+0 KB` Other** |

## Known Version Notes
- Use **Iris `1.12.3+mc26.3` or newer** with **Sodium `0.9.4+mc26.3`**.
- Zero mixin conflicts, crashes, or visual regressions observed across all tested Fabric and NeoForge configurations.
