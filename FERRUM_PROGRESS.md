# FERRUM_PROGRESS.md

- **Project:** Ferrum Hypernova (`ferrum` `0.1.0-alpha.1`)
- **Repository:** `c:\Users\Felipe\Documents\Ferrum Neon\Ferrum-Hypernova` *(legacy repositories untouched)*
- **Target:** Minecraft Java Edition `26.3`, Fabric Loader `0.20.1`, Fabric API `>=0.168.0`, Java `25`, Windows x86-64 (+ pure-Java fallback)
- **Current Status:** **Milestones 1–5 + Perfection Cycles #1, #2 & #3 COMPLETE — Final Release Packaged & Audited in `dist/`**
- **Build & Test Status:** PASS (zero `javac` warnings, zero Gradle deprecation warnings under `--warning-mode all`; Rust `cargo test --release` 2/2 + JUnit 20/20 including live 0-ULP `PerlinStack`, `SmearedPerlin`, and `Xoroshiro128++` differential tests + `:validateAccessWidener` + multi-dimension stress & reload suite)

## Completed Checkpoints
- [x] **Milestone 1 — Foundation (`c5c43dd`):** Clean greenfield repo, Gradle 9.8.2 + Loom 1.19.7 + JDK 25 daemon pin, `FerrumKernel`, `ModuleRegistry`, `FerrumConfig`, `HardwareCapabilities`, `CompatibilityLedger`, class-load mixin gating plugins.
- [x] **Milestone 2 — Measurement & Baselines:** Lock-free `VarHandle` `PulseEngine`, `ServerBenchmarkSuite`, automated `ClientBenchmarkRunner` (`sweep` + `flight`, AFK-throttle prevention `throttle=NONE`), clean 5-trial Vanilla baselines + JFR profiles.
- [x] **Milestone 3 — Wave 1 Rendering Intelligence (`35c7bc5`):** RenderPearl chunk draw-group extraction, direct-indexed slices with full invalidation, `ChunkSectionInfo` reuse, GPU buffer pre-sizing (`2→4096`, `25→0` resizes).
- [x] **Milestone 4 — Waves 2–4 Core Engine (`c0a0b95`, `87347f0`):** `ShapeQueryCache`, leak-free two-tier `BiomeQueryCache` + zero-boxing `@Overwrite` `BiomeManagerOptimizationMixin`, zero-alloc `ClimateRTreeBiomeMixin`, L0/L1 `DataLayerStorageMapLightMixin`, scratch-pooled `PalettedContainerMemoryMixin`, 0-ULP Rust FFM ABI v2 AVX2 `ferrum_bridge.dll` (`129.5 KiB`) + `PerlinNoiseEngine` (**4.02×–4.51×** synthetic), contention-free `AdaptiveExecutionEngine`, bounded `EntropyScheduler`, pooled `ArrayList<IndexedDraw>` + cached `IndexedDraw`. Reverted regressive `SimpleBitStorageMemoryMixin` & `ClimateRTreeNodeBiomeMixin`.
- [x] **Perfection Cycle #1 (`3a7d4b2`):** Eliminated JEP 423 G1GC Eden region pinning in `NativeBridge` via safepoint-safe per-thread `Arena.ofAuto()` off-heap scratch buffers (`16–128 KiB/thread`).
- [x] **Milestone 5 — Initial Release Packaging (`d7be127`):** Removed unused `opt.fluidTick` toggle, added mixin skip logging, created `scripts/build-release.ps1` + documentation suite.
- [x] **Perfection Cycle #2 — Waves 5 & 5b + Tooling/Stress (`d0d5157`, `87f9770`, `c88fb5c`):** Fixed both vanilla MC `26.3` `SamplerContext` `ScopedDensityBuffer` pool leaks (`NoiseChunk.close()` & `ChunkGenerator.doCreateBiomes`), pooled `MultiNoiseBiomeSource`'s 6 climate buffers, bounded `DensityBufferPool` (max 96, O(1) swap-remove, 100-tick retention), deferred `MarsagliaPolarGaussian` via immutable sentinel, added 0-ULP `XoroshiroFastMath` (`VerticalGradientCondition`, `MaterialSystem`, `Aquifer`), reused per-`Aquifer` `MutableDouble`, fixed PowerShell 5.1 banker's rounding in `scripts/summarize-reports.ps1`, added `ServerStressSuite`.
- [x] **Perfection Cycle #3 — Waves 6A, 6B & 6C (`e675666`, `55f66fe`, `f2dae17`):**
  - **Wave 6A (`e675666`):** Flattened `CompiledSectionMesh` from 8 separate 3-element arrays to contiguous inline fields (`-228 B`/mesh, lazy `CustomIndexSlice[]`), pre-shifted `baseVertex`/`firstIndex`, single-per-frame epoch load, deferred `getRenderOrigin()`, unrolled 3-layer extraction with per-layer local-register MRU draw-group cache (`extractSectionDrawGroups` per-frame JFR CPU **`-53%`**, `flight` **`588.2 → 639.9 FPS`**).
  - **Wave 6B (`55f66fe`):** 0-ULP `SmearedPerlinNoise` axis-table fast path (**`2.08×`** synthetic, `GradientNoise.permute` eliminated from top 23 JFR CPU) + primitive `byte` tri-state in `MaterialRuleContext.LazyYCondition` / `LazyXZCondition` (`ChunkGen` `756.0 → 683.1 ms`, `flight MSPT` `8.62 → 8.36 ms`).
  - **Wave 6C (`f2dae17`):** Pure zero-boxing `@Overwrite` for `Shapes.faceShapeOccludes` + inline trivial short-circuits across `blockOccludes`/`mergedFaceOccludes`/`joinIsNotEmpty` (eliminated `1.14%` JFR varargs boxing; server `Shapes` `32.89 → 14.58 ms` = **`14.30×` vs Vanilla**), plus zero-field ordered `instanceof` devirtualization in `PalettedContainerLookupMixin#get(int)` (auto-skipped with Lithium/FerriteCore).
  - **Full `n=5` Release Results:**
    - `ferrum_w6c_flight`: **`658.6 FPS`** `[653.3..667.8]` (**+28.9%** vs Vanilla, **+19.8%** vs Sodium `0.9.4`), `Med 808.7`, `1% 115.3`, `0.1% 31.0`, `P95 2.88 ms`, `P99 4.82 ms`, `MSPT 8.28 ms`, `Alloc 426.0 MiB/s` (**-35.5%**), `GC 16 (311 ms)`.
    - `ferrum_w6c_javafb_flight`: **`678.7 FPS`** `[645.6..698.9]` (**+32.9%** vs Vanilla), `Med 832.2` (**+40.7%**), `P95 2.84 ms`, `P99 4.77 ms`, `Alloc 430.1 MiB/s`.
    - `ferrum_w6c_sweep`: **`962.7 FPS`** `[944.9..971.0]` (**+7.7%** vs Vanilla), `1% 199.1` (**+15.3%**), `P95 1.73 ms`, `P99 2.68 ms`, `Alloc 179.3 MiB/s` (**-52.8%**), `GC 6 (109 ms)`.
    - `sodium_plus_ferrum_w6c_flight`: **`561.6 FPS`** (`+2.1%` vs Sodium `549.8`, `Med 643.0` `+5.4%`), `1% 115.2`, `P99 4.68 ms`, `MSPT 9.02 ms`, `Alloc 488.5 MiB/s` (**-22.1%**).
    - `sodium_plus_ferrum_w6c_sweep`: **`920.3 FPS`** (`+4.9%` vs Sodium `877.1`, `1% 185.8` `+6.6%`), `P99 2.84 ms`, `Alloc 224.5 MiB/s` (**-23.3%**).
    - `fullstack_w6c` (`n=5` vs 6-mod `n=5`): Native `529.1 FPS`, **`505.3 MiB/s` (-9.3%)**, **`13 GCs (244 ms)`**, **`1,260 MiB` heap (-7.6%)**; Java fb **`540.2 FPS` (`Med 600.3` +1.7%)**, **`P99 4.67 ms`**, **`MSPT 8.07 ms`**, **`503.8 MiB/s` (-9.5%)**, **`13 GCs (247 ms)`**.
    - Server (`n=5`): `ChunkGen` **`665.2 ms`** (`-5.1%`), `Lookup` **`3.96 ms`** (`1.90×`), `BlkUpd` **`72.1 ms`**, `Shapes` **`14.58 ms`** (`14.30×`), `BioL` **`8.30 ms`** (`2.47×`), `BioS` **`7.16 ms`** (`1.94×`), `Entity` **`69.2 ms`** (`1.47×`), `AllocMed` **`250 MiB`** (**-60.9%**).
    - Multi-dim stress & reload (`ferrum_w6c_stress`, `ferrum_w6c_stress_reload`, `ded_w6c_lithium_ferrite_ferrum`): 100% pass, bit-identical cross-JVM biome hash `996be3adb12f17ad`, persisted 3-dim sentinels confirmed.
  - Documented the proven 65W PPT client AVX2 boost-clock trade-off (ADR-017).

## Known Limitations / Future Post-`alpha.1` Opportunities
- Native `ferrum_bridge` binary is built for `windows-x86_64`; Linux/macOS/ARM64 cross-builds can reuse `native/src/lib.rs` unchanged while falling back to `JAVA_FAST` automatically.
- Future `0.1.0-alpha.2` ideas: optional client-side AVX2 boost-aware policy profile (`--enable-native-access` server auto-preference), `SmearedPerlinNoise` Rust AVX2 batching for dedicated servers, and NeoForge entrypoint module.
