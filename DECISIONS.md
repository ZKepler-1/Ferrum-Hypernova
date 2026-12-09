# DECISIONS.md — Architectural Decision Log

## ADR-001: Separate Greenfield Directory Inside Active Workspace
- **Decision:** Created `c:\Users\Felipe\Documents\Ferrum Neon\Ferrum-Hypernova`, leaving legacy `Sigma Ferrum hydro`, `Ferrum 2.0`, and `Ferroso` completely untouched.
- **Rationale:** Preserves recovery of all legacy projects while keeping files inside the active workspace (`Ferrum Neon`).

## ADR-002: Deobfuscated Minecraft 26.3 Toolchain + Pinned JDK 25 Daemon
- **Decision:** Target MC `26.3` (no `officialMojangMappings()`), Fabric Loader `0.20.1`, Fabric API `>=0.168.0`, Loom `1.19.7`, Gradle `9.8.2`, pinned via `gradle/gradle-daemon-jvm.properties` (`toolchainVersion=25`).
- **Evidence:** Machine `JAVA_HOME` points to Minecraft's bundled Java 21 runtime; pinning daemon JVM makes all Gradle invocations reproducible.

## ADR-003: Class-Load-Time Mixin Gating (`IMixinConfigPlugin`)
- **Decision:** Gate optimization mixins before bytecode transformation in `FerrumMixinPlugin` and `FerrumClientMixinPlugin`.
- **Evidence:** Verified clean launch across all 6 companion mods simultaneously (`64` Fabric mods loaded, zero mixin conflicts, zero runtime config checks on delegated paths).

## ADR-004: Leak-Free Two-Tier `BiomeQueryCache` (Replacing Legacy Strong-Ref Design)
- **Decision:** Key `BiomeManager` instances by monotonic 64-bit IDs (zero strong references to `BiomeManager`/`Level`/`WorldGenRegion`), pair a 512-slot block cache with a 512-slot Voronoi quart cache, bump epochs on non-generated chunk load/unload, and wipe `Holder` refs on server/client shutdown.
- **Evidence:** Cut `BiomeLocal` `20.50 → 8.11 ms` (**2.53×**) and cold streaming `BiomeSweep` `13.89 → 7.00 ms` (**1.98×**) with 100% checksum match across 327,680 unique 3D coordinates.

## ADR-005: Explicit AFK-Throttle Prevention in Client Benchmarks
- **Decision:** Call `mc.getFramerateLimitTracker().onInputReceived()` every frame in `ClientBenchmarkRunner` with `pauseOnLostFocus:false`, `inactivityFpsLimit:"minimized"`, `enableVsync:false`, `maxFps:260`.
- **Evidence:** Eliminated MC 26.3's 10/30 FPS inactivity cap observed in legacy repos; all clean trials logged `throttle=NONE`.

## ADR-006: Zero-Dead-Code Policy
- **Decision:** Ship only wired, verified modules and config toggles (removed unused `opt.fluidTick` and reverted mixins).

## ADR-007: Lazy Initialization of `ChunkSectionLayer[]` Outside Mixin `<clinit>`
- **Decision:** Lazily cache `ChunkSectionLayer.values()` inside `<init>` / first `extractSectionDrawGroups` call instead of `static final` fields on render mixins.
- **Evidence:** Calling `ChunkSectionLayer.values()` during `LevelRenderer.<clinit>` initialized the enum before `RenderPipelines` built its pipelines (`NPE` in `SectionRenderDispatcher.lambda$new$0`). Lazy init fixed it immediately and delivered `+21.8%` Wave 1 flight FPS.

## ADR-008: Reject `SimpleBitStorageMemoryMixin` & `ClimateRTreeNodeBiomeMixin`
- **Decision:** Reverted and deleted both mixins after server ablation.
- **Evidence:** `SimpleBitStorage` branching mispredicted across 4/5/6-bit sections and even branchless precomputed unsigned multipliers added `+16 B`/object (`Entity`: `102.0 ms` off vs `119.4–143.0 ms` on). `Climate$RTree$Node` flattened bounds added `+112 B`/node, inflating L1/L2 cache footprint (`ChunkGen`: `724.3 ms` off vs `753.5 ms` on). Retained `PalettedContainerMemoryMixin` (`-7.69%` JFR alloc site eliminated) and `ClimateRTreeBiomeMixin` (`-1.45%` JFR alloc site eliminated).

## ADR-009: Replace MixinExtras `@WrapMethod`/`@WrapOperation` on Primitive-Arg Hot Paths With `@Overwrite`
- **Decision:** Converted `BiomeManagerOptimizationMixin` and `PerlinNoiseWorldgenMixin` / `NoiseStackPerlinWorldgenMixin` to `@Overwrite`.
- **Evidence:** Post-W3 JFR exposed `BiomeManager$$Lambda.call(Object[])` at **1.37% CPU** from boxing `(int x, int y, int z)` into `Object[]` on cold misses. Converting to pure `@Overwrite` dropped `BiomeLocal` `11.01 → 8.11 ms` and `BiomeSweep` `9.49 → 7.00 ms`.

## ADR-010: Safepoint-Safe Off-Heap Scratch FFM Downcalls (Eliminating JEP 423 G1GC Region Pinning)
- **Decision:** Replaced `Linker.Option.critical(true)` heap-array pinning in `NativeBridge` with standard downcalls backed by bounded per-thread `Arena.ofAuto()` off-heap scratch segments (16–128 KiB/thread) + `MemorySegment.copy` intrinsics, plus SHA-256 content-addressed DLL extraction.
- **Evidence:** Under 10 concurrent worldgen workers (~2,500 calls/sec), `critical(true)` pinned G1GC Eden regions and caused **+6 premature Young GCs** (`21` vs `15`) on the 7-mod stack. Off-heap scratch added only `~3.4 µs` in synthetic `5×49×5×8` (`33.4 → 36.8 µs`, still **4.02× vs Vanilla, 1.89× vs JavaFast**), restored Young GCs to **15 (matching baseline)**, improved 7-mod stack flight FPS (`555.8 → 562.7`, 0.1% low `32.4 → 34.3`), and cut `ferrum_only` flight heap by **-315 MiB** (`1655 → 1340 MiB`).

## ADR-011: Non-FMA AVX2 Rounding for 0-ULP Worldgen Determinism
- **Decision:** Restrict Rust AVX2 Perlin inner loops to `_mm256_add_ps`, `_mm256_sub_ps`, and `_mm256_mul_ps` (no FMA contraction).
- **Evidence:** Verified literal `Float.floatToRawIntBits` **0-ULP bit-for-bit equality** between Vanilla reference Java, Ferrum Java fast-path, Rust scalar, and Rust AVX2 across positive, negative, odd-sized, single-voxel, and `HALF_ROUND_OFF` wrap-boundary volumes.
