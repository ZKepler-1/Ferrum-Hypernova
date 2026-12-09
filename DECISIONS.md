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
- **Evidence:** Under 10 concurrent worldgen workers (~2,500 calls/sec), `critical(true)` pinned G1GC Eden regions and produced a worst-case `21` Young GC spike (3-trial set `[15, 15, 21]`, max `304 ms`) and `1,753 MiB` median heap on the 7-mod stack. Off-heap scratch added only `~3 µs` in synthetic `5×49×5×8` (`33.8–36.8 µs`, still **4.02×–4.48× vs Vanilla**), eliminated the `21`-GC outlier completely (`[15]` on `fullstack_nopin_flight`, `[13, 13, 13, 13, 14]` on `fullstack_w5b_flight`), lifted corrected 7-mod `n=3` median FPS from `543.9` to `559.5` (`MedFPS` `595.3 → 624.5`), and cut `ferrum_only` flight heap by **-315 MiB** (`1,655 → 1,340 MiB`).

## ADR-011: Non-FMA AVX2 Rounding for 0-ULP Worldgen Determinism
- **Decision:** Restrict Rust AVX2 Perlin inner loops to `_mm256_add_ps`, `_mm256_sub_ps`, and `_mm256_mul_ps` (no FMA contraction).
- **Evidence:** Verified literal `Float.floatToRawIntBits` **0-ULP bit-for-bit equality** between Vanilla reference Java, Ferrum Java fast-path, Rust scalar, and Rust AVX2 across positive, negative, odd-sized, single-voxel, and `HALF_ROUND_OFF` wrap-boundary volumes.

## ADR-012: Recycle Leaked `SamplerContext` `ScopedDensityBuffer`s & Pool Biome Climate Volumes (Wave 5 / 5b)
- **Decision:** Release all `ScopedDensityBuffer` references stored in `SamplerContext.cacheCells` when `NoiseChunk#close()` and `ChunkGenerator#doCreateBiomes(...)` finish (nulling `cell.buffer`/`cell.volume` first for safety), acquire the 6 synchronous `MultiNoiseBiomeSource` climate volume buffers from `DensityBufferPool` (guarded by exact class check `== MultiNoiseBiomeSource.class`), enforce a 96-buffer per-pool cap with O(1) swap-remove in `DensityBufferPool`, and increase idle `DensityBufferPool` retention in `RandomState` from `20` to `100` ticks (5s).
- **Evidence:** Vanilla MC `26.3` returned `DensityBufferPool` to `RandomState` without closing `SamplerContext.cacheCells` buffers (`11.42%` of all vanilla flight allocations). Combined with ADR-013, client flight allocation dropped **-60.5 MiB/s** further (`474.2 → 413.7 MiB/s`, **-37.3% vs Vanilla**), Young GCs fell `16 → 14` (`321 → 304 ms`), flight FPS rose `573.9 → 588.2` (`MedFPS` `698.3 → 725.6`, `1% low` `97.8 → 104.6`, range tightened to `[572.1..600.2]`), `Sodium + Ferrum` flight allocation dropped `534.7 → 485.5 MiB/s` (**-22.6% vs Sodium-only**), and the 7-mod stack dropped `562.6 → 506.6 MiB/s` (**-10.0%**) with GCs dropping `15 → 13`.

## ADR-013: Bit-Exact Zero-Allocation Positional `XoroshiroRandomSource` Fast Paths & `Aquifer` Scratch Reuse (Wave 5 / 5b)
- **Decision:** Defer `MarsagliaPolarGaussian` instantiation in `XoroshiroRandomSource` via a shared immutable uninitialized sentinel (required because SpongeMixin forbids `@Redirect(NEW)` from returning `null`), replace hot single-draw positional allocations in `VerticalGradientCondition` (`firstNextFloat`) and `MaterialSystem#getSurfaceDepth` (`firstNextDouble`) with stateless 64-bit Xoroshiro128++ arithmetic (`XoroshiroFastMath`), and reuse a single lazy `XoroshiroRandomSource` + `MutableDouble` per single-threaded `Aquifer.NoiseBasedAquifer`.
- **Evidence:** Completely removed `XoroshiroRandomSource.<init>` (`5.40%`), `XoroshiroPositionalRandomFactory.at` (`2.01%`), and `Aquifer` `MutableDouble` (`1.58%`) from the top 25 JFR allocation sites. Verified **0-ULP bit-exact** (`floatToRawIntBits` / `doubleToRawLongBits` / `nextInt(10), nextInt(9), nextInt(10)`) across 30,000+ coordinates and the all-zero seed golden-ratio fallback in `XoroshiroFastMathDifferentialTest`, plus cross-JVM identical 3-dimension biome hash `996be3adb12f17ad`.

## ADR-014: Fix PowerShell 5.1 Banker's Rounding in `scripts/summarize-reports.ps1`
- **Decision:** Changed `[int]($s.Count / 2)` to `[int][Math]::Floor($s.Count / 2.0)` and enforced `CultureInfo.InvariantCulture`.
- **Evidence:** In .NET/PowerShell 5.1, `[int](3 / 2)` rounds `1.5` to even (`2`), previously reporting `$s[2]` (max) instead of `$s[1]` (median) for `n=3` groups (`n=5` groups were unaffected since `[int](2.5) == 2`). All `n=3` rows in `BENCHMARK_RESULTS.md` and `COMPATIBILITY_MATRIX.md` were recomputed and updated verbatim.

## ADR-015: Flatten `CompiledSectionMesh` Slice Cache Inline & Unroll 3-Layer MRU Draw Extraction (Wave 6A)
- **Decision:** Replaced 8 separate 3-element heap arrays on `CompiledSectionMesh` with flat inline primitive/reference fields (`-228 B`/mesh, `-96,000` array allocations per 25s flight, lazy `CustomIndexSlice[]` allocated only when `hasCustomIndexBuffer()` is true), precomputed shifted `baseVertex`/`firstIndex` on slice cache fill, hoisted `FerrumMeshSliceCache.currentGlobalEpoch()` out of the section loop (under `dispatcher.lock()`), deferred `section.getRenderOrigin()`, unrolled the 3 standard chunk section layers (retaining a generic fallback for `layerCount != 3` or custom `SectionMesh`), and kept per-layer local-register MRU `(GpuBuffer → List<IndexedDraw>)` bypasses.
- **Evidence:** Cut `LevelRenderer.extractSectionDrawGroups` per-frame JFR CPU share by **`-53%`** (`2.94% → 1.51%`), lifting `flight` (`n=5`) from **`588.2 → 639.9 FPS`** (`+51.7 FPS` / `+8.8%`, zero range overlap `[572.1..600.2]` vs `[611.2..651.1]`, `MedFPS` `725.6 → 793.3`, `1% low` `104.6 → 113.5`, `P95` `3.42 → 3.05 ms`) and `sweep` peak to `964.2 FPS` (`-110 MiB` heap).

## ADR-016: 0-ULP `SmearedPerlinNoise`, Primitive `LazyY/XZCondition`, Zero-Boxing `Shapes`, & Ordered `PalettedContainer.get(int)` (Waves 6B–6C)
- **Decision:** (1) Added `PerlinNoiseEngine.addSmearedVolumeJavaFast` / `sampleSmearedPointFast` hoisting `computeFudgeY` out of the XZ volume loops (`2.08×` isolated, 0-ULP verified). (2) Replaced boxed `Boolean` fields inside `MaterialRuleContext.LazyYCondition` / `LazyXZCondition` with primitive `byte` tri-states (eliminating G1GC write barriers). (3) Converted `Shapes.faceShapeOccludes` from `@WrapMethod` to pure `@Overwrite` and inlined trivial full-cube/empty/identity short-circuits across `blockOccludes`, `mergedFaceOccludes`, and `joinIsNotEmpty` (eliminating MixinExtras varargs `Object[]` boxing surfaced at `1.14%` JFR alloc). (4) Added zero-field ordered `instanceof` dispatch in `PalettedContainerLookupMixin#get(int)` (auto-skipped when `lithium` or `ferritecore` is present) to break HotSpot C2's bimorphic inline-cache wall (`TypeProfileWidth=2`) on the #1 overall CPU method (`8.79%`).
- **Evidence:** Server `ChunkGen` fell `756.0 → 665.2 ms` (`-12.0%`, beating Vanilla `700.6 ms`), `Shapes` plunged `32.89 → 14.58 ms` (**`14.30×` vs Vanilla**), `Entity` fell `110.0 → 69.2 ms` (**`1.47×` vs Vanilla**), and server allocation fell `303 → 250 MiB/trial` (**`-60.9%` vs Vanilla**). Client `flight` (`n=5`) jumped to **`658.6 FPS` `[653.3..667.8]`** (`+28.9%` vs Vanilla, `+19.8%` vs Sodium `0.9.4`, `MSPT 8.28 ms`, `P95 2.88 ms`, `P99 4.82 ms`), `sweep` (`n=5`) hit **`962.7 FPS` `[944.9..971.0]`** (`+7.7%` vs Vanilla, `1% low 199.1`, `Alloc 179.3 MiB/s` `-52.8%`), and `Sodium + Ferrum` outperformed Sodium-only in both `flight` (`561.6` vs `549.8 FPS`, `-22.1%` alloc) and `sweep` (`920.3` vs `877.1 FPS`, `-23.3%` alloc).

## ADR-017: Document Native AVX2 vs Pure-Java Fallback Package-Power Trade-Off on Power-Limited Clients
- **Decision:** Keep `native.enabled=true` in default config (activated only when the user passes Java 25's `--enable-native-access=ALL-UNNAMED`; standard launchers without the flag run `JAVA_FAST` automatically) and document the verified `n=5` trade-off.
- **Evidence:** On the 65W PPT AMD Ryzen 5 5600G test system, 10 background worldgen threads running 256-bit AVX2 win consistently on dedicated server `ChunkGen` (`665.2 ms` vs `683.3 ms`) and client tail stability (`1% low` `115.3` vs `114.5`, spread `14.5` vs `53.3 FPS`, `MSPT 8.28` vs `8.34 ms`, `Alloc 426.0` vs `430.1 MiB/s`), while `JAVA_FAST` (`-Dferrum.native=false`) frees package boost headroom for the single-threaded OpenGL Render thread on client flight (**`678.7` vs `658.6 FPS`** standalone; **`540.2` vs `529.1 FPS`**, `MedFPS 600.3` vs `584.8` on the 7-mod stack). Users on 65W-class laptops/APUs can omit `--enable-native-access=ALL-UNNAMED` (or set `native.enabled=false`) for maximum peak client FPS, while servers and high-TDP workstations benefit from enabling native AVX2.
