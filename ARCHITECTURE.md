# ARCHITECTURE.md — Ferrum Hypernova

*Documents implemented reality for release `0.2.0-beta.1` (Minecraft `26.3`, Fabric Loader `0.20.1`, Java `25`, Rust `1.100.1`).*

## Core Design Principle
**Process Less. Render More.** Eliminate redundant allocations, full-map clones, boxing, and indirect GPU serialization overhead first; delegate only genuinely conflicting capabilities to companion mods at class-load time (`IMixinConfigPlugin`); keep every cache/pool strictly bounded and leak-free under explicit budget configuration; and invoke Rust FFM AVX2 only on batched primitive workloads via safepoint-safe off-heap scratch buffers with automatic client render-thread boost protection.

## Implemented Subsystems

| Subsystem / Package | Responsibility | Key Classes |
|---|---|---|
| **Core & Diagnostics** (`dev.ferrum.core`) | Idempotent lifecycle container, fault-isolated module registry, live config propagation (`stateRevision`), permission-gated `/ferrum` command registration (`LEVEL_GAMEMASTERS` / `LEVEL_OWNERS` + `-Dferrum.enableBenchCommand=true`), crash-safe `SystemReport` formatter, and color-formatted click-to-copy command components | `FerrumKernel`, `ModuleRegistry`, `FerrumModule`, `FerrumMod`, `FerrumDiagnostics`, `FerrumCommandComponents` |
| **Config** (`dev.ferrum.config`) | Auto-migrating schema-v3 `.properties` persistence (upgrades v1/v2 before applying overrides), `hud.f3Info` toggle, volatile live setters, profile sizing presets, `resolveCacheBudget(int)`, client native boost policy, system overrides, passthrough A/B mode | `FerrumConfig`, `PerformanceProfile`, `ClientNativePolicy` |
| **Client UI, HUD & Mod Menu** (`dev.ferrum.client.gui`, `hud`, `compat`) | Zero-dependency two-tab scrollable native MC `26.3` config & compatibility ledger screen, revision-cached single-line F3 debug formatter, and strictly optional compile-only Mod Menu `21.0.2` entrypoint | `FerrumConfigScreen`, `FerrumF3Hud`, `FerrumModMenuIntegration` |
| **Hardware** (`dev.ferrum.hardware`) | OS/arch triple, logical CPU count, heap budget, recommended worker count | `HardwareCapabilities` |
| **Compatibility** (`dev.ferrum.compatibility`) | Authoritative capability ledger (`FERRUM_ACTIVE`, `DELEGATED`, `DISABLED_BY_CONFIG`) with disjoint coexistence defaults + `compat.strictDelegate` opt-out | `CompatibilityLedger`, `Capability` |
| **Telemetry** (`dev.ferrum.profiler`) | Lock-free `VarHandle` release/acquire ring buffers, nearest-rank percentiles, true slowest-tail 1%/0.1% lows, GC/heap/direct/thread-alloc tracking | `PulseEngine`, `SampleRingBuffer`, `LatencyStats`, `MemoryTelemetry` |
| **Memory & Query Caches** (`dev.ferrum.cache`) | Budget-sized lock-free per-thread caches (zero world/level strong references) | `ShapeQueryCache`, `BiomeQueryCache` (monotonic ID + separate client/server epochs + `clearAll()`) |
| **Light Snapshot Engine** (`dev.ferrum.light`) | Wait-free 256-shard column-atomic visible light snapshot map keyed by `sectionPos & ~0xFFFFFL` (explicit `key == 0L` slot, `VarHandle` acquire/release immutable `Shard` arrays storing both light `DataLayer` arrays and sky `topSections` atomically per column) | `ColumnShardedLightTable`, `FerrumVisibleLightMap` |
| **Worldgen Noise & Memory** (`dev.ferrum.worldgen`) | 0-ULP bit-exact 3D `PerlinNoise`, multi-octave `NoiseStack$Perlin`, and `SmearedPerlinNoise` volume engine with precomputed X/Y axis tables and `Arena.ofAuto()` packed octave storage; `DensityPoolBudget`; scoped best-fit resizable `MaterialDensityBufferPool` (zero-filled on reuse, weak-ref registry cleared on `SERVER_STOPPED`); `SamplerContext` cached `ScopedDensityBuffer` reclamation; stateless bit-exact `XoroshiroFastMath` positional helpers | `PerlinNoiseEngine`, `PackedPerlinStack`, `DensityPoolBudget`, `MaterialDensityBufferPool`, `FerrumSamplerContextAccess`, `XoroshiroFastMath` |
| **Adaptive Execution** (`dev.ferrum.adaptive`) | Contention-free (`ThreadLocal` counters) runtime selector between `JAVA_FAST` and `NATIVE_SIMD` across 3 work-unit buckets (`SMALL`, `MED`, `LARGE`), with warmup, outlier-clamped EMA, profile-driven hysteresis, 512-call cooldown, 2048-call periodic probing, 12% rollback, and volatile `clientBoostGuard` override during active 3D client rendering | `AdaptiveExecutionEngine` |
| **Entropy Scheduler** (`dev.ferrum.scheduler`) | Lazy-initialized bounded (`256`), priority-aware (`HIGH`/`NORMAL`/`LOW`) daemon executor (zero threads allocated until first `submit(...)`), backpressure rejection, cancellation, and clean 2s shutdown | `EntropyScheduler` |
| **Native Acceleration** (`dev.ferrum.nativebridge` + `native/`) | Optional Java 25 FFM bridge to `ferrum_bridge.dll` (`v0.2.0`, ABI v3, SHA-256 cached extraction, runtime `avx2` detection, strict non-FMA IEEE-754 rounding, 4-wide 128-bit VEX SIMD tail step, budget-capped safepoint-safe off-heap thread-local scratch buffers `32–256 KiB/thread`) + full Java fallback | `NativeBridge`, `native/src/lib.rs` |
| **Rendering Intelligence** (`dev.ferrum.client.render`, `dev.ferrum.client.mixin`) | Direct primitive RenderPearl `prepareChunkRendersIndirect` packing into reusable flat `int[]` staging buffers copied via `MemorySegment.copy` (forward write-combining staging for reversed translucent groups), collision-free per-layer reference-identity `PrimitiveDrawGroup` matching (eliminating the `0.1.0-alpha.1` 32-bit `ferrum$groupMap` hash collision risk), single-field volatile `ferrum$directMesh` mirror on `RenderSection`, direct `ChunkSectionInfo` writer hooks for mapped and non-mapped `DynamicGpuData` storage, flattened inline `CompiledSectionMesh` slice cache (-228 B/mesh, lazy custom index slice cache), and GPU buffer pre-sizing (`2→4096`, transforms `2→64`) | `PrimitiveDrawGroup`, `FerrumDynamicGpuDataAccess`, `FerrumMappedStorageAccess`, `FerrumNonMappedStorageAccess`, `FerrumMeshSliceCache`, plus 9 `*ChunkRenderMixin` classes |
| **Benchmarking & Stress** (`dev.ferrum.benchmark`, `dev.ferrum.client.benchmark`) | Deterministic multi-trial server suite (warmup + checksums + alloc/GC + CSV/JSON), multi-dimension stress & reload suite (`Overworld`/`Nether`/`End`, cascading updates + TNT, 500 entities), and automated client `sweep`/`flight` runner with AFK-throttle suppression | `ServerBenchmarkSuite`, `ServerStressSuite`, `ClientBenchmarkRunner` |

## Class-Load-Time Mixin Gating Map (27 Common + 12 Client)

| Mixin | Side | Target Class | Skipped When |
|---|---|---|---|
| `SystemReportMixin` | Common | `SystemReport` | Never (crash-safe diagnostics line in crash reports) |
| `MinecraftServerTickMixin` | Common | `MinecraftServer` | Never (zero-alloc tick telemetry) |
| `ShapesOptimizationMixin` | Common | `Shapes` | `passthrough`, `lithium`, or `!opt.shapeCache` |
| `BiomeManagerOptimizationMixin` | Common | `BiomeManager` | `passthrough`, `!opt.biome`, or (`compat.strictDelegate && lithium`) |
| `ClimateRTreeBiomeMixin` | Common | `Climate$RTree` | `passthrough`, `!opt.biome`, or (`compat.strictDelegate && lithium`) |
| `DataLayerStorageMapLightMixin` | Common | `DataLayerStorageMap` | `passthrough`, `scalablelux`/`starlight`, or `!opt.chunkLight` |
| `LayerLightSectionStorageLightMixin` | Common | `LayerLightSectionStorage` | `passthrough`, `scalablelux`/`starlight`, or `!opt.chunkLight` |
| `SkyLightSectionStorageLightMixin` | Common | `SkyLightSectionStorage` | `passthrough`, `scalablelux`/`starlight`, or `!opt.chunkLight` |
| `PalettedContainerMemoryMixin` | Common | `PalettedContainer` | `passthrough`, `!opt.memory`, or (`compat.strictDelegate && ferritecore`) |
| `PalettedContainerLookupMixin` | Common | `PalettedContainer` | `passthrough`, `!opt.memory`, or (`compat.strictDelegate && (lithium \|\| ferritecore)`) |
| `PerlinNoiseWorldgenMixin` | Common | `PerlinNoise` | `passthrough` or `!opt.worldgenNoise` |
| `NoiseStackPerlinWorldgenMixin` | Common | `NoiseStack$Perlin` | `passthrough` or `!opt.worldgenNoise` |
| `SmearedPerlinNoiseWorldgenMixin` | Common | `SmearedPerlinNoise` | `passthrough` or `!opt.worldgenNoise` |
| `LazyYConditionWorldgenMixin` | Common | `MaterialRuleContext$LazyYCondition` | `passthrough` or `!opt.worldgenNoise` |
| `LazyXZConditionWorldgenMixin` | Common | `MaterialRuleContext$LazyXZCondition` | `passthrough` or `!opt.worldgenNoise` |
| `SamplerContextWorldgenMixin` | Common | `SamplerContext` | `passthrough` or `!opt.worldgenNoise` |
| `NoiseChunkWorldgenMixin` | Common | `NoiseChunk` | `passthrough` or `!opt.worldgenNoise` |
| `ChunkGeneratorWorldgenMixin` | Common | `ChunkGenerator` | `passthrough` or `!opt.worldgenNoise` |
| `DensityBufferPoolWorldgenMixin` | Common | `DensityBufferPool` | `passthrough` or `!opt.worldgenNoise` |
| `RandomStateWorldgenMixin` | Common | `RandomState` | `passthrough` or `!opt.worldgenNoise` |
| `MaterialRuleContextWorldgenMixin` | Common | `MaterialRuleContext` | `passthrough` or `!opt.worldgenNoise` |
| `MaterialSystemWorldgenMixin` | Common | `MaterialSystem` | `passthrough` or `!opt.worldgenNoise` |
| `BeardifierWorldgenMixin` | Common | `Beardifier` | `passthrough` or `!opt.worldgenNoise` |
| `OreFeatureWorldgenMixin` | Common | `OreFeature` | `passthrough` or `!opt.worldgenNoise` |
| `XoroshiroRandomSourceWorldgenMixin` | Common | `XoroshiroRandomSource` | `passthrough` or `!opt.worldgenNoise` |
| `VerticalGradientConditionWorldgenMixin` | Common | `VerticalGradientCondition` | `passthrough` or `!opt.worldgenNoise` |
| `AquiferWorldgenMixin` | Common | `Aquifer$NoiseBasedAquifer` | `passthrough` or `!opt.worldgenNoise` |
| `MinecraftFrameMixin` | Client | `Minecraft` | Never (zero-alloc frame interval telemetry + `clientBoostGuard` transition hook) |
| `DebugScreenOverlayMixin` | Client | `DebugScreenOverlay` | `passthrough` (no-op at runtime unless F3 is open and `hud.f3Info=true`) |
| `SectionCompilerTelemetryMixin` | Client | `SectionCompiler` | `sodium` |
| `ChunkSectionInfoChunkRenderMixin` | Client | `ChunkSectionInfo` | `passthrough`, `sodium`, or `!opt.renderCulling` |
| `DynamicGpuDataChunkRenderMixin` | Client | `DynamicGpuData` | `passthrough`, `sodium`, or `!opt.renderCulling` |
| `DynamicGpuDataStorageMappedChunkRenderMixin` | Client | `DynamicGpuData$MappedStorage` | `passthrough`, `sodium`, or `!opt.renderCulling` |
| `DynamicGpuDataStorageNonMappedChunkRenderMixin` | Client | `DynamicGpuData$NonMappedStorage` | `passthrough`, `sodium`, or `!opt.renderCulling` |
| `CompiledSectionMeshChunkRenderMixin` | Client | `CompiledSectionMesh` | `passthrough`, `sodium`, or `!opt.renderCulling` |
| `UberGpuBufferChunkRenderMixin` | Client | `UberGpuBuffer` | `passthrough`, `sodium`, or `!opt.renderCulling` |
| `SectionRenderDispatcherChunkRenderMixin` | Client | `SectionRenderDispatcher` | `passthrough`, `sodium`, or `!opt.renderCulling` |
| `RenderSectionChunkRenderMixin` | Client | `RenderSection` | `passthrough`, `sodium`, or `!opt.renderCulling` |
| `LevelRendererChunkRenderMixin` | Client | `LevelRenderer` | `passthrough`, `sodium`, or `!opt.renderCulling` |

## Data Flow & Threading Model
- **Render thread:** Single-writer `setRelease` frame interval stores; transitions `clientBoostGuard` on `(renderLevel && mc.level != null)` edges. `ferrum$prepareChunkRendersIndirectFast` executes strictly on the Render thread under `sectionRenderDispatcher.lock()`; primitive draw-group tables and staging `int[]` arrays belong exclusively to `LevelRenderer`.
- **Light engine & chunk readers:** `LayerLightSectionStorage#swapSectionMap()` publishes only mutated column shards into `ColumnShardedLightTable` using `VarHandle.setRelease`; arbitrary reader threads perform wait-free `getAcquire` reads observing each column's light `DataLayer` entries and sky `topSections` value atomically.
- **Server & client biome epoch isolation:** `BiomeQueryCache` maintains independent `SERVER_EPOCH` and `CLIENT_EPOCH` counters. `BiomeManagerOptimizationMixin` tags each `BiomeManager` via `source instanceof LevelReader r && r.isClientSide()` (propagated across `withDifferentSource` for non-`LevelReader` resolvers). `ClientChunkEvents` only bump `CLIENT_EPOCH`, `ServerChunkEvents` (`!generated` load / unload) only bump `SERVER_EPOCH`, and both `ClientPlayConnectionEvents.DISCONNECT`, `CLIENT_STOPPING`, and `SERVER_STOPPED` invoke `clearAll()` to drop `Holder<Biome>` references immediately.
- **Server thread:** Single-writer `setRelease` tick timing; `SERVER_STOPPED` clears `BiomeQueryCache` and `MaterialDensityBufferPool` free lists via weak references.
- **Worldgen worker threads:** Zero cross-core atomic contention in `AdaptiveExecutionEngine` (per-thread bucket counters + volatile `clientBoostGuard` fast check). Per-thread bounded scratch buffers in `PalettedContainerMemoryMixin` (`16.25 KiB`), `PerlinNoiseEngine` (axis tables), `MaterialDensityBufferPool` (`2/8/12` resizable `ReusableDensityBuffer` instances, `try/finally`-scoped around `MaterialSystem#buildSurface` and `#topMaterial`), `OreFeatureWorldgenMixin` (bounded `BitSet`/`MutableBlockPos`/`double[]`), `ClimateRTreeBiomeMixin` (`56 B`), and `NativeBridge` (`32–256 KiB` off-heap `Arena.ofAuto()`).
- **Background daemons:** `EntropyScheduler` stays dormant with zero live threads until first task submission; optional `ferrum-pulse-reporter` runs only when `telemetry.periodicLog=true`.

## Native ABI v3 (`ferrum_bridge.dll`, `v0.2.0`, `windows-x86_64`)
- `ferrum_abi_version() -> u32` — returns `3`.
- `ferrum_cpu_features() -> u32` — bitmask (`SSE2=1, AVX=2, AVX2=4, FMA=8, POPCNT=16`).
- `ferrum_perlin_add_volume(out_ptr, out_len, perms_ptr, ox, oy, oz, min_x..z, step_x..z, size_x..z, xz_scale, y_scale, amp) -> i32` — bounds-checked (`0` = ok, negative = error).
- `ferrum_perlin_stack_add_volume(out_ptr, out_len, layer_count, perms_ptr, offsets_ptr, freqs_ptr, amps_ptr, ...) -> i32` — batched multi-octave evaluation in one FFM downcall.
- `ferrum_smeared_perlin_add_volume(out_ptr, out_len, perms_ptr, ox, oy, oz, min_x..z, step_x..z, size_x..z, xz_scale, y_scale, fudge_y_scale, amp) -> i32` — hoists smeared Y preparation out of XZ iteration (rejects zero or non-finite `fudge_y_scale` with `-5`).
- **Vectorization & precision guarantee:** All three kernels share a prepared-Y evaluation core using strict non-FMA IEEE-754 `_mm256_add_ps`/`_mm256_sub_ps`/`_mm256_mul_ps` (8-wide AVX2 loop), a 4-wide 128-bit VEX SIMD tail step for `rem >= 4`, and a matching scalar remainder — verified **0-ULP bit-for-bit identical** (`Float.floatToRawIntBits`) to Vanilla Minecraft `26.3`.
- **GC safety:** Standard (non-`critical`) FFM downcalls against off-heap thread-local scratch segments prevent JEP 423 G1GC Eden pinning and allow immediate safepoints.


---

## `1.0.0` Multi-Loader & UX Architecture Addendum

- **Shared Loader-Agnostic Core (`src/main` + `src/client`):** 100% of mixins, RenderPearl packing, wait-free sharded light tables, CoW `PalettedContainer`, `BlockState` render-shape cache, primitive `Climate$RTree`, `MaterialRuleCompiler`, FFM Rust ABI v3 bridge, `StutterDoctor`, `FerrumPulseHud`, and `FerrumConfigScreen` compile with zero Fabric/NeoForge imports (enforced by `MultiLoaderIsolationTest`).
- **Platform SPI (`dev.ferrum.platform.FerrumPlatform`):** Thin `ServiceLoader` adapters in `src/fabric` (`FabricPlatformAdapter`, `FerrumFabricMod`, `FerrumFabricClientMod`, optional `FerrumModMenuIntegration`) and `neoforge/` (`NeoForgePlatformAdapter`, `FerrumNeoForgeMod`, `FerrumNeoForgeClient` registering `IConfigScreenFactory` and `RegisterKeyMappingsEvent`).
- **Single-Source Access Widening:** `src/main/resources/ferrum.accesswidener` is the sole access-widening source; `:neoforge:generateAccessTransformer` (`GenerateAccessTransformerTask`, Gradle 9 configuration-cache clean) generates `META-INF/accesstransformer.cfg` automatically at build time.
- **UX & Diagnostics Layer:** `HudPulseOverlayMixin` (`Hud#extractRenderState` TAIL, immediate volatile boolean return when `hud.pulseOverlay=false`, auto-hides on F1/F3) + 4 Hz reusable-array `FerrumPulseHud` sparkline + `StutterDoctor` + `FerrumConfigScreen` Live Session Impact & Modpack Synergy card (`FerrumMemoryStats` contention-free `LongAdder` counters).
