# ARCHITECTURE.md — Ferrum Hypernova

*Documents implemented reality for release `0.1.0-alpha.1` (Minecraft `26.3`, Fabric Loader `0.20.1`, Java `25`, Rust `1.100.1`).*

## Core Design Principle
**Process Less. Render More.** Eliminate redundant allocations and hash lookups first, delegate already-owned capabilities to companion optimization mods at class-load time (`IMixinConfigPlugin`), keep caches strictly bounded and leak-free, and invoke Rust FFM AVX2 only on batched primitive workloads using safepoint-safe off-heap scratch buffers (zero G1GC region pinning).

## Implemented Subsystems

| Subsystem / Package | Responsibility | Key Classes |
|---|---|---|
| **Core** (`dev.ferrum.core`) | Idempotent lifecycle container, fault-isolated module registry, shutdown hook | `FerrumKernel`, `ModuleRegistry`, `FerrumModule`, `FerrumMod` |
| **Config** (`dev.ferrum.config`) | Schema-v1 `.properties` persistence, per-feature toggles, system overrides, passthrough A/B mode | `FerrumConfig`, `PerformanceProfile` |
| **Hardware** (`dev.ferrum.hardware`) | OS/arch triple, logical CPU count, heap budget, recommended worker count | `HardwareCapabilities` |
| **Compatibility** (`dev.ferrum.compatibility`) | Authoritative capability ledger (`FERRUM_ACTIVE`, `DELEGATED`, `DISABLED_BY_CONFIG`) | `CompatibilityLedger`, `Capability` |
| **Telemetry** (`dev.ferrum.profiler`) | Lock-free `VarHandle` release/acquire ring buffers, nearest-rank percentiles, true slowest-tail 1%/0.1% lows, GC/heap/direct/thread-alloc tracking | `PulseEngine`, `SampleRingBuffer`, `LatencyStats`, `MemoryTelemetry` |
| **Memory & Query Caches** (`dev.ferrum.cache`) | Bounded lock-free per-thread caches (zero world/level strong references) | `ShapeQueryCache` (~7 KiB/thread), `BiomeQueryCache` (~32 KiB/thread, monotonic ID + epoch + `clearAll()`) |
| **Worldgen Noise & Memory** (`dev.ferrum.worldgen`) | 0-ULP bit-exact 3D Perlin & multi-octave `NoiseStack` volume engine with precomputed X/Y axis tables and `Arena.ofAuto()` packed octave storage; `SamplerContext` cached `ScopedDensityBuffer` reclamation hooks; stateless bit-exact `XoroshiroFastMath` positional helpers | `PerlinNoiseEngine`, `PackedPerlinStack`, `FerrumSamplerContextAccess`, `XoroshiroFastMath` |
| **Adaptive Execution** (`dev.ferrum.adaptive`) | Contention-free (`ThreadLocal` counters) runtime selector between `JAVA_FAST` and `NATIVE_SIMD` across 3 work-unit buckets (`SMALL`, `MED`, `LARGE`), with warmup, outlier-clamped EMA, 8% hysteresis, 512-call cooldown, 2048-call periodic probing, and 12% regression rollback | `AdaptiveExecutionEngine` |
| **Entropy Scheduler** (`dev.ferrum.scheduler`) | Bounded (`256`), priority-aware (`HIGH`/`NORMAL`/`LOW`) daemon executor with backpressure rejection, cancellation, and clean 2s shutdown | `EntropyScheduler` |
| **Native Acceleration** (`dev.ferrum.nativebridge` + `native/`) | Optional Java 25 FFM bridge to `ferrum_bridge.dll` (ABI v2, SHA-256 cached extraction, runtime `avx2` detection, strict non-FMA IEEE-754 rounding, safepoint-safe off-heap thread-local scratch buffers capped at 128 KiB/thread) + full Java fallback | `NativeBridge`, `native/src/lib.rs` |
| **Rendering Intelligence** (`dev.ferrum.client.render`, `dev.ferrum.client.mixin`) | MC 26.3 RenderPearl unrolled 3-layer chunk draw-group extraction, single-per-frame epoch load, per-layer local-register MRU `(GpuBuffer → List<IndexedDraw>)` bypass, flattened inline `CompiledSectionMesh` fields with pre-shifted `baseVertex`/`firstIndex` (-228 B/mesh, lazy custom index slice cache), pooled `ArrayList<IndexedDraw>`, immutable `ChunkSectionInfo`/`IndexedDraw` reuse, GPU buffer pre-sizing (`2→4096`, transforms `2→64`) | `LevelRendererChunkRenderMixin`, `SectionRenderDispatcherChunkRenderMixin`, `CompiledSectionMeshChunkRenderMixin`, `UberGpuBufferChunkRenderMixin`, `RenderSectionChunkRenderMixin`, `DynamicGpuDataChunkRenderMixin` |
| **Benchmarking & Stress** (`dev.ferrum.benchmark`, `dev.ferrum.client.benchmark`) | Deterministic multi-trial server suite (warmup + checksums + alloc/GC + CSV/JSON), multi-dimension stress & reload suite (`Overworld`/`Nether`/`End`, cascading updates + TNT, 500 entities), and automated client `sweep`/`flight` runner with AFK-throttle suppression | `ServerBenchmarkSuite`, `ServerStressSuite`, `ClientBenchmarkRunner` |

## Class-Load-Time Mixin Gating Map

| Mixin | Side | Target Class | Skipped When |
|---|---|---|---|
| `MinecraftServerTickMixin` | Common | `MinecraftServer` | Never (zero-alloc tick telemetry) |
| `ShapesOptimizationMixin` | Common | `Shapes` | `passthrough`, `lithium`, or `!opt.shapeCache` |
| `BiomeManagerOptimizationMixin` | Common | `BiomeManager` | `passthrough`, `lithium`, or `!opt.biome` |
| `ClimateRTreeBiomeMixin` | Common | `Climate$RTree` | `passthrough`, `lithium`, or `!opt.biome` |
| `DataLayerStorageMapLightMixin` | Common | `DataLayerStorageMap` | `passthrough`, `scalablelux`/`starlight`, or `!opt.chunkLight` |
| `PalettedContainerMemoryMixin` | Common | `PalettedContainer` | `passthrough`, `ferritecore`, or `!opt.memory` |
| `PalettedContainerLookupMixin` | Common | `PalettedContainer` | `passthrough`, `lithium`, `ferritecore`, or `!opt.memory` |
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
| `XoroshiroRandomSourceWorldgenMixin` | Common | `XoroshiroRandomSource` | `passthrough` or `!opt.worldgenNoise` |
| `VerticalGradientConditionWorldgenMixin` | Common | `VerticalGradientCondition` | `passthrough` or `!opt.worldgenNoise` |
| `MaterialSystemWorldgenMixin` | Common | `MaterialSystem` | `passthrough` or `!opt.worldgenNoise` |
| `AquiferWorldgenMixin` | Common | `Aquifer$NoiseBasedAquifer` | `passthrough` or `!opt.worldgenNoise` |
| `MinecraftFrameMixin` | Client | `Minecraft` | Never (zero-alloc frame interval telemetry) |
| `SectionCompilerTelemetryMixin` | Client | `SectionCompiler` | `sodium` |
| `*ChunkRenderMixin` (6 mixins) | Client | `DynamicGpuData`, `CompiledSectionMesh`, `UberGpuBuffer`, `SectionRenderDispatcher`, `RenderSection`, `LevelRenderer` | `passthrough`, `sodium`, or `!opt.renderCulling` |

## Data Flow & Threading Model
- **Render thread:** Single-writer `setRelease` frame interval stores; `extractSectionDrawGroups` executes strictly on the Render thread under `sectionRenderDispatcher.lock()`. Draw-list pool and scratch slice belong exclusively to `LevelRenderer`.
- **Server thread:** Single-writer `setRelease` tick timing; chunk-load/unload (`!generated`) and world shutdown invalidate `BiomeQueryCache` epochs (`clearAll()` releases `Holder` refs on stop).
- **Worldgen worker threads:** Zero cross-core atomic contention in `AdaptiveExecutionEngine` (per-thread counters). Per-thread bounded scratch buffers in `PalettedContainerMemoryMixin` (16.25 KiB), `PerlinNoiseEngine` (axis tables), `ClimateRTreeBiomeMixin` (56 B), and `NativeBridge` (16–128 KiB off-heap `Arena.ofAuto()`). No shared mutable state mutated without synchronization.
- **Background daemons:** `EntropyScheduler` (non-world-mutating work only) and optional `ferrum-pulse-reporter` (min priority).

## Native ABI v2 (`ferrum_bridge.dll`, `windows-x86_64`)
- `ferrum_abi_version() -> u32` — returns `2`.
- `ferrum_cpu_features() -> u32` — bitmask (`SSE2=1, AVX=2, AVX2=4, FMA=8, POPCNT=16`).
- `ferrum_perlin_add_volume(out_ptr, out_len, perms_ptr, ox, oy, oz, min_x..z, step_x..z, size_x..z, xz_scale, y_scale, amp) -> i32` — bounds-checked (`0` = ok, negative = error).
- `ferrum_perlin_stack_add_volume(out_ptr, out_len, layer_count, perms_ptr, offsets_ptr, freqs_ptr, amps_ptr, ...) -> i32` — batched multi-octave execution in a single FFM call.
- **Precision guarantee:** AVX2 kernel uses `_mm256_add_ps`, `_mm256_sub_ps`, and `_mm256_mul_ps` exclusively (no FMA contraction), guaranteeing **0-ULP bit-for-bit IEEE-754 identity** (`Float.floatToRawIntBits`) with Vanilla Minecraft `26.3`.
- **GC safety:** Uses standard (non-`critical`) downcalls against off-heap thread-local scratch segments so G1GC never pins heap Eden regions (avoiding JEP 423 premature Young GCs) and safepoints proceed immediately.
