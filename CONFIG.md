# CONFIG.md — Ferrum Hypernova Configuration Reference (`1.0.0`)

Configuration file path: `config/ferrum-hypernova.properties` (auto-generated on first launch, **schema v4**). Older schema v1, v2, and v3 files are **automatically migrated** in place on startup with all user-configured values preserved; transient `-Dferrum.*` system-property overrides are applied *after* migration and are never written back to disk.

You can edit settings in-game via `/ferrumclient config`, **Mod Menu** (Fabric), NeoForge's native **Mods → Config** button, or an optional keybinding under **Controls → Ferrum Hypernova** (unbound by default to prevent modpack conflicts). Options marked **(live)** apply immediately without restart; mixin gates (`opt.*`, `compat.strictDelegate`) and cache sizing (`profile`, `memory.cacheBudgetMiB`) apply on next restart for zero runtime overhead.

## Default Stable Configuration (Schema v4)

```properties
# Ferrum Hypernova Configuration (schema v4)
# Set any opt.* flag to false to revert that optimization to vanilla behavior.
# profile: CONSERVATIVE | BALANCED | AGGRESSIVE
# native.clientPolicy: AUTO | JAVA_PREFERRED | FORCE_NATIVE
# hud.f3Info: show compact Ferrum status line on the F3 debug screen (live)
# hud.pulseOverlay: show optional top-left Pulse mini-HUD pill (live, zero cost when false)
# hud.pulseSparkline: show frametime sparkline inside the Pulse mini-HUD pill (live)
schemaVersion=4
profile=BALANCED
native.clientPolicy=AUTO
hud.f3Info=true
hud.pulseOverlay=false
hud.pulseSparkline=true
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

## Option Descriptions

| Key | Type | Default | System Property Override | Effect |
|---|---|---:|---|---|
| `profile` | `CONSERVATIVE` \| `BALANCED` \| `AGGRESSIVE` | `BALANCED` | `-Dferrum.profile` | Selects upper cache/pool caps, retention window, adaptive switch hysteresis, and default `AUTO` client boost guard. |
| `native.clientPolicy` | `AUTO` \| `JAVA_PREFERRED` \| `FORCE_NATIVE` | `AUTO` | `-Dferrum.native.clientPolicy` | **(live)** Controls background AVX2 dispatch while a client is actively rendering 3D world frames (`renderLevel && level != null`). |
| `hud.f3Info` | boolean | `true` | `-Dferrum.hud.f3Info` | **(live)** Displays a revision-cached single-line Ferrum Hypernova status summary on the left column of F3 (standalone and alongside Sodium). Zero cost when F3 is closed. |
| `hud.pulseOverlay` | boolean | `false` | `-Dferrum.hud.pulseOverlay` | **(live)** Enables the sleek top-left **Pulse Mini-HUD** pill (`FPS | 1% Low | MSPT/P99`). Immediately returns on a single boolean check when `false` (zero overhead) and auto-hides whenever F1 or F3 is active. Also toggled via `/ferrumclient hud`. |
| `hud.pulseSparkline` | boolean | `true` | `-Dferrum.hud.pulseSparkline` | **(live)** Displays a real-time, zero-alloc peak-preserving frametime sparkline inside the Pulse Mini-HUD pill (cyan = calm, amber = elevated, coral = spike). |
| `telemetry.enabled` | boolean | `true` | `-Dferrum.telemetry.enabled` | **(live)** Enables lock-free frame, tick, and section-compile `PulseEngine` recording powering `/ferrumclient pulse`, `/ferrumclient doctor`, and the Pulse Mini-HUD. |
| `telemetry.periodicLog` | boolean | `false` | `-Dferrum.telemetry.periodicLog` | **(live)** Logs periodic Pulse summaries on a min-priority daemon thread. |
| `telemetry.logIntervalSeconds` | int (`5..3600`) | `30` | — | Reporting period when `telemetry.periodicLog=true`. |
| `native.enabled` | boolean | `true` | `-Dferrum.native` | Enables loading bundled `ferrum_bridge` native library (`ferrum_bridge.dll` / `libferrum_bridge.so` / `libferrum_bridge.dylib`) via Java 25 FFM (ABI v3, requires `--enable-native-access=ALL-UNNAMED`). Falls back to `JAVA_FAST` cleanly if disabled, unavailable, or unauthorized. |
| `adaptive.enabled` | boolean | `true` | `-Dferrum.adaptive` | **(live)** Enables runtime EMA strategy selection between `JAVA_FAST` and `NATIVE_SIMD` with hysteresis, cooldown, and 12% rollback. |
| `opt.renderCulling` | boolean | `true` | `-Dferrum.opt.renderCulling` | Enables direct primitive RenderPearl `prepareChunkRendersIndirect` GPU packing, collision-free per-layer draw-group matching, single-field volatile `ferrum$directMesh`, flattened inline `CompiledSectionMesh` slice cache, and GPU buffer pre-sizing (`2→4096`). Auto-disabled when **Sodium** or **Embeddium** is present. |
| `opt.shapeCache` | boolean | `true` | `-Dferrum.opt.shapeCache` | Enables single-probe thread-local reference-identity `VoxelShape` query cache. Auto-disabled when **Lithium** is present. |
| `opt.biome` | boolean | `true` | `-Dferrum.opt.biome` | Enables leak-free two-tier `BiomeManager` cache (split client/server epochs, cleared on disconnect), bit-exact `getFiddle`, and primitive 6-long `FerrumPrimitiveRTree` eliminating `Climate.TargetPoint` allocations. Remains active alongside **Lithium** unless `compat.strictDelegate=true`. |
| `opt.chunkLight` | boolean | `true` | `-Dferrum.opt.chunkLight` | Enables wait-free 256-shard column-atomic `ColumnShardedLightTable` and L0/L1 `DataLayerStorageMap` cache. Auto-disabled when **ScalableLux**, **Starlight**, or **Moonrise** is present. |
| `opt.memory` | boolean | `true` | `-Dferrum.opt.memory` | Enables safe Copy-on-Write `PalettedContainer.copy()` (cutting Sodium's `ClonedChunkSection` allocations by ~98%), 1-byte `BlockState` `RenderShape`/`ClassValue` `skipRendering` cache, zero-churn `reencodeContents`, and fast `PalettedContainer#get(int)`. |
| `opt.worldgenNoise` | boolean | `true` | `-Dferrum.opt.worldgenNoise` | Enables 0-ULP bit-exact `PerlinNoise`/`NoiseStack`/`SmearedPerlin` acceleration (Rust AVX2 + Java fast-path), compiled `MaterialRuleCompiler`, `PredicatePosScratch`, `BulkSectionAccessPool`, `OreFeature` interior air fast-path, `ScopedDensityBuffer` pool recycling, and zero-alloc `Xoroshiro` + `Aquifer` fast paths. |
| `compat.strictDelegate` | boolean | `false` | `-Dferrum.compat.strictDelegate` | Forces delegation of disjoint biome and `PalettedContainer` mixins whenever `lithium` or `ferritecore` is detected. |
| `scheduler.maxThreads` | int (`0..16`) | `0` | — | Upper worker cap for the lazy `EntropyScheduler` executor (`0` = auto). No threads are spawned until the first task is submitted. |
| `memory.cacheBudgetMiB` | int (`1..64`) | `8` | `-Dferrum.memory.cacheBudgetMiB` | Soft budget bounding cache tables, density pools, and per-thread off-heap FFM scratch. |

## Benchmarking Flags (JVM `-D` or Environment Variable)
- `-Dferrum.enableBenchCommand=true`: Opt-in guard required for OP 4 players to invoke `/ferrum bench <label> [trials]` (console always permitted).
- `-Dferrum.passthrough=true` / `FERRUM_PASSTHROUGH=true`: Suppresses all optimization mixins and native execution for clean A/B benchmarking.
- `-Dferrum.autoServerBench=<label>` / `-Dferrum.autoServerBenchTrials=<n>`: Automated deterministic server benchmark suite.
- `-Dferrum.autoStress=<label>`: Multi-dimension chunk/explosion/entity/save-reload stress suite.
- `-Dferrum.autoClientBench=<label>`: Automated client benchmark harness (`-Dferrum.benchScenario=sweep|flight|elytra`, `-Dferrum.benchWarmupSec`, `-Dferrum.benchMeasureSec`, `-Dferrum.benchScreenshot=<file.png>`).
