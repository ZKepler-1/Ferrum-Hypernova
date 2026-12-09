# CONFIG.md — Ferrum Hypernova Configuration Reference

Configuration file path: `config/ferrum-hypernova.properties` (auto-generated on first launch).
Every optimization is independently reversible. Changes to `opt.*` flags take effect on next game restart because mixins are gated at class-load time (`IMixinConfigPlugin`) for zero runtime overhead.

## Default Stable Configuration

```properties
# Ferrum Hypernova Configuration (schema v1)
# Set any opt.* flag to false to revert that optimization to vanilla behavior.
schemaVersion=1
profile=BALANCED
telemetry.enabled=true
telemetry.periodicLog=false
telemetry.logIntervalSeconds=30
native.enabled=true
adaptive.enabled=true
opt.shapeCache=true
opt.biome=true
opt.chunkLight=true
opt.renderCulling=true
opt.memory=true
opt.worldgenNoise=true
scheduler.maxThreads=0
memory.cacheBudgetMiB=8
```

## Option Descriptions

| Key | Type | Default | System Property Override | Effect |
|---|---|---:|---|---|
| `profile` | `CONSERVATIVE` \| `BALANCED` \| `AGGRESSIVE` | `BALANCED` | — | Recorded performance profile identifier. |
| `telemetry.enabled` | boolean | `true` | — | Enables lock-free frame, tick, and section-compile `PulseEngine` recording. |
| `telemetry.periodicLog` | boolean | `false` | `-Dferrum.telemetry.periodicLog` | Logs periodic Pulse summaries on a min-priority daemon thread. |
| `telemetry.logIntervalSeconds` | int (`5..3600`) | `30` | — | Reporting period when `telemetry.periodicLog=true`. |
| `native.enabled` | boolean | `true` | `-Dferrum.native` | Enables loading bundled `ferrum_bridge.dll` via Java 25 FFM (when `--enable-native-access=ALL-UNNAMED` is supplied). Recommended `true` for dedicated servers, chunk pre-generation, and tightest client 1% low variance; set `false` (or omit the JVM flag) for maximum peak client FPS on 65W-class laptops/APUs (see [BENCHMARK_RESULTS.md](BENCHMARK_RESULTS.md)). |
| `adaptive.enabled` | boolean | `true` | `-Dferrum.adaptive` | Enables runtime EMA strategy selection between Java fast-path and Rust AVX2 SIMD with hysteresis, cooldown, and rollback. |
| `opt.renderCulling` | boolean | `true` | `-Dferrum.opt.renderCulling` | Enables RenderPearl flattened inline `CompiledSectionMesh` slice cache (-228 B/mesh), unrolled 3-layer MRU draw-group extraction, pooled `ArrayList<IndexedDraw>`, `ChunkSectionInfo`/`IndexedDraw` reuse, and GPU buffer pre-sizing (`2→4096`). Auto-disabled when **Sodium** is present. |
| `opt.shapeCache` | boolean | `true` | `-Dferrum.opt.shapeCache` | Enables single-probe 512-slot thread-local reference-identity `VoxelShape` query cache (~7 KiB/thread) with zero-boxing trivial fast paths and pure `@Overwrite` `faceShapeOccludes`. Auto-disabled when **Lithium** is present. |
| `opt.biome` | boolean | `true` | `-Dferrum.opt.biome` | Enables leak-free two-tier (block + quart) `BiomeManager` cache, bit-exact `getFiddle`, and zero-alloc `Climate.RTree` scratch buffer. Auto-disabled when **Lithium** is present. |
| `opt.chunkLight` | boolean | `true` | `-Dferrum.opt.chunkLight` | Enables L0 MRU + L1 8-slot direct-mapped `DataLayerStorageMap` cache. Auto-disabled when **ScalableLux** or **Starlight** is present. |
| `opt.memory` | boolean | `true` | `-Dferrum.opt.memory` | Enables thread-local scratch unpack buffers + remap tables in `PalettedContainer#reencodeContents` (auto-disabled when **FerriteCore** is present) and zero-field ordered `instanceof` devirtualization in `PalettedContainer#get(int)` (auto-disabled when **Lithium** or **FerriteCore** is present). |
| `opt.worldgenNoise` | boolean | `true` | `-Dferrum.opt.worldgenNoise` | Enables 0-ULP bit-exact `PerlinNoise`/`NoiseStack$Perlin` (Rust AVX2 + Java fast-path) and `SmearedPerlinNoise` acceleration, primitive tri-state `LazyY/XZCondition`, `SamplerContext`/`NoiseChunk`/`ChunkGenerator.doCreateBiomes` `ScopedDensityBuffer` pool recycling, 100-tick pool retention, lazy `MarsagliaPolarGaussian`, zero-alloc positional `XoroshiroRandomSource` fast paths (`VerticalGradientCondition`, `MaterialSystem`, `Aquifer`), and `Aquifer` `MutableDouble` reuse. |
| `scheduler.maxThreads` | int (`0..16`) | `0` | — | Worker cap for `EntropyScheduler` (`0` = auto: `min(4, max(2, cores / 4))`). |
| `memory.cacheBudgetMiB` | int (`1..64`) | `8` | — | Soft cache memory budget setting. |

## Benchmarking Flags (JVM `-D` or Environment Variable)
- `-Dferrum.passthrough=true` / `FERRUM_PASSTHROUGH=true`: Suppresses all optimization mixins and native execution while keeping only telemetry + benchmark hooks active for clean A/B comparisons.
- `-Dferrum.autoServerBench=<label>` / `FERRUM_AUTO_SERVER_BENCH`: Runs deterministic server benchmark automatically on `SERVER_STARTED`, writes CSV/JSON to `reports/`, and halts cleanly.
- `-Dferrum.autoServerBenchTrials=<n>` / `FERRUM_AUTO_SERVER_BENCH_TRIALS`: Number of measured trials after 2 warmups (default `5`).
- `-Dferrum.autoStress=<label>` / `FERRUM_AUTO_STRESS`: Runs the multi-dimension stress & persistence suite (`100` Overworld + `25` Nether + `25` End chunks, cross-dimension biome cache isolation, `2,048` cascading block updates + `16` TNT explosions, `500` entities × `40` ticks, and 3-dimension sentinel save/reload check when label ends with `_reload`), writes JSON to `reports/`, and halts cleanly.
- `-Dferrum.autoClientBench=<label>` / `FERRUM_AUTO_CLIENT_BENCH`: Opens `ferrum_bench`, signals `FramerateLimitTracker.onInputReceived()` to avoid AFK throttling, runs scripted scenario, exports JSON + per-frame CSV, and exits.
- `-Dferrum.benchScenario=sweep|flight` (default `sweep`), `-Dferrum.benchWarmupSec=10`, `-Dferrum.benchMeasureSec=25`, `-Dferrum.benchWorld=ferrum_bench`.
