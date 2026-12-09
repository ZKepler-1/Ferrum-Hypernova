# BENCHMARK_RESULTS.md

*All results below are clean, unattended measurements captured on AMD Ryzen 5 5600G (6C/12T @ 3.90 GHz), 15.89 GiB RAM, NVIDIA GeForce GTX 1660 SUPER (driver `32.0.16.1088`), Windows 11 x86-64, Temurin JDK `25.0.5.1+2-LTS`, Rust `1.100.1`. JVM flags fixed across all runs: `-Xms2G -Xmx3G -XX:+UseG1GC --enable-native-access=ALL-UNNAMED`. Client options fixed from `run/options.template.txt`: `1280×720`, `enableVsync:false`, `maxFps:260` (unlimited), `renderDistance:16`, `simulationDistance:12`, `graphicsPreset:"fancy"`, `biomeBlendRadius:2`, `pauseOnLostFocus:false`, `inactivityFpsLimit:"minimized"`, `throttle=NONE`. World seed: `20260401`, byte-identical template reset before every trial.*

*Note: An earlier diagnostic run executed while Roblox was open was discarded and excluded from this document.*

## 1. Server Benchmarks (2 Warmups + 5 Measured Trials, Medians)

| Config | ChunkGen (25ch) | ChunkLookup (100k) | BlockUpdates (8192) | Shapes (120k×4) | BiomeLocal (120k) | BiomeSweep (65k) | Entity (200×20) | Alloc/Trial | WorldGen Hash |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---|
| `vanilla_base` (passthrough) | `700.6 ms` | `7.54 ms` | `77.9 ms` | `208.43 ms` (`895000`) | `20.50 ms` (`1640186`) | `13.89 ms` (`799536`) | `101.9 ms` | `639 MiB` | `5b254533ff2f0012` |

## 2. Client Benchmarks — Fixed 360° Sweep (`sweep`, 10s warmup + 20s measure, n=5 trials, Medians)

| Config | Avg FPS (range) | Med FPS | 1% Low | 0.1% Low | P95 (ms) | P99 (ms) | MSPT (ms) | Sections (avg ms) | Alloc (MiB/s) | GC (ms) | Heap (MiB) |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| `vanilla_sweep` (passthrough) | `893.8` `[889.5..905.2]` | `1040.6` | `172.7` | `50.3` | `2.10` | `3.19` | `4.85` | `1758` (`5.16`) | `379.5` | `9` (`137`) | `1253` |

## 3. Client Benchmarks — Continuous Chunk-Streaming Flight (`flight`, 10s warmup + 25s measure, n=5 trials, Medians)

| Config | Avg FPS (range) | Med FPS | 1% Low | 0.1% Low | P95 (ms) | P99 (ms) | MSPT (ms) | Sections (avg ms) | Alloc (MiB/s) | GC (ms) | Heap (MiB) |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| `vanilla_flight` (passthrough) | `510.8` `[465.2..526.4]` | `591.6` | `93.9` | `29.3` | `3.89` | `5.73` | `8.91` | `11904` (`2.57`) | `660.3` | `22` (`375`) | `1277` |

## 4. Clean Client JFR Top Hotspots (`vanilla_client_flight_clean.jfr`)
- **CPU:** `PalettedContainer.get(int)` (`12.59%`), `GradientNoise.permute(int)` (`4.40%`), `HashMap.getNode` (`4.35%`), `LevelRenderer.extractSectionDrawGroups` (`2.31%`), `Aquifer$NoiseBasedAquifer.computeSubstance` (`2.14%`), `ConditionRule` (`1.78%`), `Climate$RTree$SubTree.search` (`1.73%`), `NoiseBasedChunkGenerator.doFill` (`1.60%`), `FluidState.isEmpty` (`1.55%`), `DataLayerStorageMap.getLayer` (`1.28%`), `SectionOcclusionGraph.runUpdates` (`0.92%`).
- **Allocation Pressure:** `DensityBuffer.<init>` (`11.42%`), `PalettedContainer.reencodeContents` (`7.69%`), `XoroshiroRandomSource.<init>` + `.at` (`7.41%`), `LevelRenderer.extractSectionDrawGroups` (`3.40%`), `SectionRenderDispatcher.getRenderSectionSlice` (`3.39%`), `Long2ObjectOpenHashMap.clone` (`3.17%`), `SimpleBitStorage.copy` (`1.71%`), `BlockPos.relative` (`1.61%`), `Climate$TargetPoint.toParameterArray` (`1.45%`), `ChunkSectionLayer.values` (`1.09%`).
