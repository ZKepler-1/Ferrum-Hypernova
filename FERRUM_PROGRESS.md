# FERRUM_PROGRESS.md

- **Project:** Ferrum Hypernova (`ferrum` `0.1.0-alpha.1`)
- **Repository:** `c:\Users\Felipe\Documents\Ferrum Neon\Ferrum-Hypernova` *(legacy repositories untouched)*
- **Target:** Minecraft Java Edition `26.3`, Fabric Loader `0.20.1`, Fabric API `>=0.168.0`, Java `25`, Windows x86-64 (+ pure-Java fallback)
- **Current Status:** **Milestones 1–5 + Perfection Cycles #1 & #2 COMPLETE — Release Packaged & Verified in `dist/`**
- **Build & Test Status:** PASS (zero `javac` warnings; Rust `cargo test --release` 2/2 + JUnit 19/19 including 0-ULP Perlin AVX2 & Xoroshiro128++ differential tests + `:validateAccessWidener` + 4-stage multi-dimension stress & reload suite)

## Completed Checkpoints
- [x] **Milestone 1 — Foundation (`c5c43dd`):** Clean greenfield repo, Gradle 9.8.2 + Loom 1.19.7 + JDK 25 daemon pin, `FerrumKernel`, `ModuleRegistry`, `FerrumConfig`, `HardwareCapabilities`, `CompatibilityLedger`, class-load mixin gating plugins.
- [x] **Milestone 2 — Measurement & Baselines:** Lock-free `VarHandle` `PulseEngine`, `ServerBenchmarkSuite`, automated `ClientBenchmarkRunner` (`sweep` + `flight`, AFK-throttle prevention `throttle=NONE`), clean 5-trial Vanilla baselines + JFR profiles.
- [x] **Milestone 3 — Wave 1 Rendering Intelligence (`35c7bc5`):** RenderPearl chunk draw-group extraction, direct-indexed `SectionDraw[3]`, GPU slice cache with full invalidation, `ChunkSectionInfo` reuse, GPU buffer pre-sizing (`2→4096`, `25→0` resizes).
- [x] **Milestone 4 — Waves 2–4 Core Engine (`c0a0b95`, `87347f0`):** `ShapeQueryCache` (**5.92×–6.34×**), leak-free two-tier `BiomeQueryCache` + zero-boxing `@Overwrite` `BiomeManagerOptimizationMixin` (**2.47×–2.53×** local, **1.95×–1.98×** sweep), zero-alloc `ClimateRTreeBiomeMixin`, L0/L1 `DataLayerStorageMapLightMixin`, scratch-pooled `PalettedContainerMemoryMixin`, 0-ULP Rust FFM ABI v2 AVX2 `ferrum_bridge.dll` (`129.5 KiB`) + `PerlinNoiseEngine` (**4.02×–4.48×** synthetic), contention-free `AdaptiveExecutionEngine`, bounded `EntropyScheduler`, pooled `ArrayList<IndexedDraw>` + cached `IndexedDraw[3]`. Reverted regressive `SimpleBitStorageMemoryMixin` and `ClimateRTreeNodeBiomeMixin`.
- [x] **Perfection Cycle #1 (`3a7d4b2`):** Replaced `Linker.Option.critical(true)` with safepoint-safe per-thread `Arena.ofAuto()` off-heap scratch buffers (`16–128 KiB/thread`), eliminating the JEP 423 G1GC Eden-pinning `21`-GC spike and dropping flight heap `-315 MiB`.
- [x] **Milestone 5 — Initial Release Packaging (`d7be127`):** Removed unused `opt.fluidTick` toggle, added mixin skip logging, created `scripts/build-release.ps1` + full documentation suite.
- [x] **Perfection Cycle #2 — Waves 5 & 5b (`d0d5157`, `87f9770`):**
  - Fixed two vanilla MC `26.3` `DensityBufferPool` leaks (`NoiseChunk.close()` & `ChunkGenerator.doCreateBiomes` failing to close `SamplerContext.cacheCells` `ScopedDensityBuffer`s).
  - Pooled the 6 synchronous `MultiNoiseBiomeSource` chunk climate `DensityBuffer`s inside `ChunkGenerator.doCreateBiomes` (exact class check for modded compatibility).
  - Bounded `DensityBufferPool` (max 96 buffers/pool) with O(1) swap-remove and extended idle retention `20 → 100` ticks (5s) in `RandomState`.
  - Deferred `MarsagliaPolarGaussian` instantiation in `XoroshiroRandomSource` via immutable sentinel; added 0-ULP `XoroshiroFastMath` (`firstNextFloat`, `firstNextDouble`, `reseedPositional`) for `VerticalGradientCondition`, `MaterialSystem#getSurfaceDepth`, and `Aquifer.NoiseBasedAquifer`; reused per-`NoiseBasedAquifer` `MutableDouble`.
  - Impact: `ferrum_w5b_flight` (`n=5`) **`588.2 FPS` (+15.2% vs Vanilla, `[572.1..600.2]`)**, `MedFPS` **`725.6` (+22.7%)**, `1% low` **`104.6` (+11.4%)**, Alloc **`413.7 MiB/s` (-37.3% vs Vanilla, -60.5 MiB/s vs pre-W5)**, GC **`14 (304 ms)`** (vs `22 (375 ms)`). `ferrum_w5b_sweep` (`n=5`) **`937.6 FPS` (+4.9%)**, `1% low` **`182.8` (+5.8%)**, P99 **`2.79 ms` (-12.5%)**, Alloc **`182.1 MiB/s` (-52.0%)**, GC **`6 (111 ms)`**. `Sodium + Ferrum` (`n=5`) Alloc **`485.5 MiB/s` (-22.6% vs Sodium-only)**, Heap **`1,149 MiB` (-23.2%)**. 7-mod stack (`n=5`) Alloc **`506.6 MiB/s` (-10.0%)**, GC **`13 (242 ms)`** (vs `15 (268 ms)`).
- [x] **Perfection Cycle #2 — Verification & Tooling Hardening:**
  - Fixed PowerShell 5.1 banker's rounding in `scripts/summarize-reports.ps1` (`n=3` medians previously reported max) and enforced `InvariantCulture`.
  - Added and executed 4-stage `ServerStressSuite` (`100` Overworld + `25` Nether + `25` End chunks, cross-dimension biome isolation, `2,048` cascading block updates + `16` TNT explosions, `500` entities × `40` ticks, 3-dimension sentinel save & reload): **100% pass**, bit-identical cross-JVM biome hash `996be3adb12f17ad`, `-19.2%` alloc & `-35.1%` heap vs Vanilla.
  - Re-verified pure-Java fallback (`ferrum_w5b_javafb_flight` `n=3`, stripped-JAR missing-DLL probe, and `--illegal-native-access=deny` probe) and repackaged `dist/ferrum-hypernova-0.1.0-alpha.1/`.

## Known Limitations / Future Post-`alpha.1` Opportunities
- Native `ferrum_bridge` binary is built for `windows-x86_64`; Linux/macOS/ARM64 use the pure-Java fallback (`2.11×–2.20×` faster than vanilla on `PerlinStack`).
- `build.gradle.kts` `loom.runs` `vmArgs(...)` emits a benign Loom 1.19.7 deprecation notice during Gradle configuration.
- Remaining minor JFR hotspots for `0.1.0-alpha.2`: `SmearedPerlinNoise.addToVolume` (`1.81%` CPU), `Long2ObjectOpenHashMap.clone()` (`3.63%` alloc), and Linux/macOS CI cross-builds.
