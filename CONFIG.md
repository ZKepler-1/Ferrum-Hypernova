# CONFIG.md — Ferrum Hypernova Configuration Reference (`0.2.0-beta.1`)

Configuration file path: `config/ferrum-hypernova.properties` (auto-generated on first launch, **schema v3**). Older schema v1 and v2 files are **automatically migrated** in place on startup with all user-configured values preserved; transient `-Dferrum.*` system-property overrides are applied *after* migration and are never written back to disk.
You can edit settings in-game via `/ferrumclient config` (or optionally **Mod Menu**) or directly in the file. Options marked **(live)** apply immediately without restart; mixin gates (`opt.*`, `compat.strictDelegate`) and cache sizing (`profile`, `memory.cacheBudgetMiB`) apply on next restart for zero runtime overhead.

## Default Stable Configuration

```properties
# Ferrum Hypernova Configuration (schema v3)
# Set any opt.* flag to false to revert that optimization to vanilla behavior.
# profile: CONSERVATIVE | BALANCED | AGGRESSIVE
# native.clientPolicy: AUTO | JAVA_PREFERRED | FORCE_NATIVE
# hud.f3Info: show compact Ferrum status line on the F3 debug screen (live)
schemaVersion=3
profile=BALANCED
native.clientPolicy=AUTO
hud.f3Info=true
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
compat.strictDelegate=false
scheduler.maxThreads=0
memory.cacheBudgetMiB=8
```

## Performance Profiles & Memory Budget Scaling

`profile` and `memory.cacheBudgetMiB` (`1..64`) deterministically bound per-thread lookup tables, pooled density buffers, native off-heap scratch segments, adaptive switching hysteresis, and default client render-thread AVX2 gating via `FerrumConfig#resolveCacheBudget(logicalProcessors)`:

| Profile | Max Biome Slots / Thread | Max Shape Slots / Thread | Max `DensityBufferPool` Buffers | Pool Retention (ticks) | Adaptive Switch Hysteresis | Default Client 3D Render AVX2 (`AUTO`) | Max Native Scratch / Thread |
|---|---:|---:|---:|---:|---:|---|---:|
| `CONSERVATIVE` | `256` | `256` | `48` | `60` | `0.85` (15% faster required) | Guarded (`JAVA_FAST`) | `64 KiB` |
| `BALANCED` *(default)* | `512` | `512` | `96` | `100` | `0.92` (8% faster required) | Guarded (`JAVA_FAST`) | `128 KiB` |
| `AGGRESSIVE` | `1024` | `1024` | `128` | `160` | `0.95` (5% faster required) | Enabled (`NATIVE_SIMD` eligible) | `256 KiB` |

Budget formula (`threads = max(4, logicalProcessors + 4)`):
- `threadLocalBytes = (cacheMemoryBudgetMiB * 1 MiB) / 4`, `perThreadBytes = max(8 KiB, threadLocalBytes / threads)`.
- `biomeSlots` = largest power of two `>= 64` at most `min(profile.maxBiomeTableSize, (perThreadBytes * 3 / 4) / 64)`.
- `shapeSlots` = largest power of two `>= 64` at most `min(profile.maxShapeTableSize, (perThreadBytes / 4) / 16)`.
- `densityPoolMaxBuffers` = `clamp((totalBytes * 3 / 4) / 64 KiB, 16, profile.maxDensityPoolBuffers)`.
- `nativeScratchMaxBytes` = `clamp(largestPow2AtMost(min(profile.maxNativeScratchBytes, perThreadBytes), 32 KiB), 32 KiB, 256 KiB)`.
- `MaterialDensityBufferPool` per-thread retained cap scales with `memory.cacheBudgetMiB`: `2` (`<= 2 MiB`), `8` (`3..15 MiB`, default), `12` (`>= 16 MiB`).
- At default `BALANCED` + `8 MiB` on a 12-logical-CPU machine (`threads = 16`): `biomeSlots=512`, `shapeSlots=512`, `densityPoolCap=96 (100t)`, `nativeScratch=128 KiB`, `materialPoolCap=8/thread`.

## Option Descriptions

| Key | Type | Default | System Property Override | Effect |
|---|---|---:|---|---|
| `profile` | `CONSERVATIVE` \| `BALANCED` \| `AGGRESSIVE` | `BALANCED` | `-Dferrum.profile` | Selects upper cache/pool caps, retention window, adaptive switch hysteresis, and default `AUTO` client boost guard (see table above). |
| `native.clientPolicy` | `AUTO` \| `JAVA_PREFERRED` \| `FORCE_NATIVE` | `AUTO` | `-Dferrum.native.clientPolicy` | **(live)** Controls background AVX2 dispatch while a client is actively rendering 3D world frames (`renderLevel && level != null`). `AUTO` defers to `JAVA_FAST` under `CONSERVATIVE`/`BALANCED` (keeping AVX2 active during world spawn generation and always on dedicated servers); `JAVA_PREFERRED` always guards client rendering; `FORCE_NATIVE` allows AVX2 during client rendering regardless of profile. |
| `hud.f3Info` | boolean | `true` | `-Dferrum.hud.f3Info` | **(live)** Displays a revision-cached single-line Ferrum Hypernova status summary on the left column of the F3 debug screen (both standalone and alongside Sodium). Zero cost when F3 is closed or disabled. |
| `telemetry.enabled` | boolean | `true` | `-Dferrum.telemetry.enabled` | **(live)** Enables lock-free frame, tick, and section-compile `PulseEngine` recording. |
| `telemetry.periodicLog` | boolean | `false` | `-Dferrum.telemetry.periodicLog` | **(live)** Logs periodic Pulse summaries on a min-priority daemon thread. |
| `telemetry.logIntervalSeconds` | int (`5..3600`) | `30` | — | Reporting period when `telemetry.periodicLog=true`. |
| `native.enabled` | boolean | `true` | `-Dferrum.native` | Enables loading bundled `ferrum_bridge` native library (`ferrum_bridge.dll` / `libferrum_bridge.so` / `libferrum_bridge.dylib`) via Java 25 FFM (ABI v3, requires `--enable-native-access=ALL-UNNAMED`). Falls back to `JAVA_FAST` cleanly if disabled, unavailable, or unauthorized. |
| `adaptive.enabled` | boolean | `true` | `-Dferrum.adaptive` | **(live)** Enables runtime EMA strategy selection between `JAVA_FAST` and `NATIVE_SIMD` with profile hysteresis, cooldown, and 12% rollback. |
| `opt.renderCulling` | boolean | `true` | `-Dferrum.opt.renderCulling` | Enables direct primitive RenderPearl `prepareChunkRendersIndirect` GPU packing (reusable flat `int[]` + `MemorySegment.copy` + forward write-combining translucent staging), collision-free per-layer reference-identity draw-group matching, single-field volatile `ferrum$directMesh` mirror on `RenderSection`, flattened inline `CompiledSectionMesh` slice cache, and GPU buffer pre-sizing (`2→4096`). Auto-disabled when **Sodium** is present. |
| `opt.shapeCache` | boolean | `true` | `-Dferrum.opt.shapeCache` | Enables single-probe thread-local reference-identity `VoxelShape` query cache with zero-boxing trivial fast paths and pure `@Overwrite` `faceShapeOccludes`. Auto-disabled when **Lithium** is present. |
| `opt.biome` | boolean | `true` | `-Dferrum.opt.biome` | Enables leak-free two-tier (block + quart) `BiomeManager` cache with split client/server invalidation epochs (disconnect-cleared on client leave), bit-exact `getFiddle`, and zero-alloc `Climate.RTree` scratch buffer. Remains active alongside **Lithium** on MC `26.3` (verified disjoint) unless `compat.strictDelegate=true`. |
| `opt.chunkLight` | boolean | `true` | `-Dferrum.opt.chunkLight` | Enables wait-free 256-shard column-atomic `ColumnShardedLightTable` (eliminating `LayerLightSectionStorage#swapSectionMap()` full-map `clone()` churn) and L0 MRU + L1 8-slot direct-mapped `DataLayerStorageMap` lookup cache. Auto-disabled when **ScalableLux** or **Starlight** is present. |
| `opt.memory` | boolean | `true` | `-Dferrum.opt.memory` | Enables thread-local scratch unpack buffers + remap tables in `PalettedContainer#reencodeContents` and zero-field ordered `instanceof` devirtualization in `PalettedContainer#get(int)`. Both remain active alongside **Lithium** and **FerriteCore** on MC `26.3` (verified disjoint) unless `compat.strictDelegate=true`. |
| `opt.worldgenNoise` | boolean | `true` | `-Dferrum.opt.worldgenNoise` | Enables 0-ULP bit-exact `PerlinNoise`, `NoiseStack$Perlin`, and `SmearedPerlinNoise` acceleration (Rust AVX2 ABI v3 + Java fast-path), primitive tri-state `LazyY/XZCondition`, `SamplerContext`/`NoiseChunk`/`ChunkGenerator.doCreateBiomes` `ScopedDensityBuffer` pool recycling, scoped best-fit resizable `MaterialDensityBufferPool` + unit-step `MaterialRuleContext#getDensitiesInChunk` indexing, allocation-free indexed `Beardifier` iteration, bounded thread-local scratch in `OreFeature`, lazy `MarsagliaPolarGaussian`, zero-alloc positional `XoroshiroRandomSource` fast paths, and `Aquifer` `MutableDouble` reuse. |
| `compat.strictDelegate` | boolean | `false` | `-Dferrum.compat.strictDelegate` | When `true`, reverts to `0.1.0-alpha.1` coarse delegation by also skipping `BiomeManagerOptimizationMixin`, `ClimateRTreeBiomeMixin`, `PalettedContainerMemoryMixin`, and `PalettedContainerLookupMixin` whenever `lithium` or `ferritecore` is loaded. |
| `scheduler.maxThreads` | int (`0..16`) | `0` | — | Upper worker cap for the lazy `EntropyScheduler` executor (`0` = auto: `min(4, max(2, cores / 4))`). No threads are spawned until the first task is submitted. |
| `memory.cacheBudgetMiB` | int (`1..64`) | `8` | `-Dferrum.memory.cacheBudgetMiB` | Hard cap feeding `resolveCacheBudget(...)` and `MaterialDensityBufferPool.configureFromBudgetMiB(...)` (see scaling table above). |

## Benchmarking Flags (JVM `-D` or Environment Variable)
- `-Dferrum.enableBenchCommand=true`: Opt-in guard required for players with Owner (OP 4) permission to invoke `/ferrum bench <label> [trials]` (server console is always allowed at Owner level). Only enable on disposable test worlds because the suite synchronously mutates blocks and stalls the server tick thread.
- `-Dferrum.passthrough=true` / `FERRUM_PASSTHROUGH=true`: Suppresses all optimization mixins and native execution while keeping only telemetry, `SystemReport` diagnostics, and benchmark hooks active for clean A/B comparisons.
- `-Dferrum.autoServerBench=<label>` / `FERRUM_AUTO_SERVER_BENCH`: Runs deterministic server benchmark automatically on `SERVER_STARTED`, writes CSV/JSON to `reports/`, and halts cleanly.
- `-Dferrum.autoServerBenchTrials=<n>` / `FERRUM_AUTO_SERVER_BENCH_TRIALS`: Number of measured trials after 2 warmups (default `5`).
- `-Dferrum.autoStress=<label>` / `FERRUM_AUTO_STRESS`: Runs the multi-dimension stress & persistence suite (`100` Overworld + `25` Nether + `25` End chunks, cross-dimension biome cache isolation, `2,048` cascading block updates + `16` TNT explosions, `500` entities × `40` ticks, and 3-dimension sentinel save/reload check when label ends with `_reload`), writes JSON to `reports/`, and halts cleanly.
- `-Dferrum.autoClientBench=<label>` / `FERRUM_AUTO_CLIENT_BENCH`: Opens `ferrum_bench`, signals `FramerateLimitTracker.onInputReceived()` every frame to prevent AFK throttling, runs scripted scenario, exports JSON + per-frame CSV, and exits.
- `-Dferrum.benchScenario=sweep|flight` (default `sweep`), `-Dferrum.benchWarmupSec=10`, `-Dferrum.benchMeasureSec=30`, `-Dferrum.benchWorld=ferrum_bench`.
