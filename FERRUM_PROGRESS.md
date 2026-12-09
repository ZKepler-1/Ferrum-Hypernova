# FERRUM_PROGRESS.md

- **Project:** Ferrum Hypernova (`ferrum` `0.1.0-alpha.1`)
- **Repository:** `c:\Users\Felipe\Documents\Ferrum Neon\Ferrum-Hypernova` *(legacy repositories untouched)*
- **Target:** Minecraft Java Edition `26.3`, Fabric Loader `0.20.1`, Fabric API `>=0.168.0`, Java `25`, Windows x86-64 (+ pure Java fallback)
- **Current Status:** **Milestones 1–5 & Perfection Cycle COMPLETE — Release Packaged in `dist/`**
- **Build & Test Status:** PASS (Rust `cargo test --release` 2/2 + JUnit 16/16 including 0-ULP Java-vs-Rust differential tests + `:validateAccessWidener`)

## Completed Milestones
- [x] **Milestone 1 — Foundation (`c5c43dd`):** Clean greenfield repo, Gradle 9.8.2 + Loom 1.19.7 + JDK 25 daemon pin, `FerrumKernel`, `ModuleRegistry`, `FerrumConfig`, `HardwareCapabilities`, `CompatibilityLedger`, class-load-time mixin gating plugins.
- [x] **Milestone 2 — Measurement & Baselines:** Lock-free `VarHandle` `PulseEngine`, `ServerBenchmarkSuite`, automated `ClientBenchmarkRunner` (`sweep` + `flight`, AFK-throttle prevention `throttle=NONE`), clean 5-trial Vanilla baselines + JFR CPU/allocation profiles.
- [x] **Milestone 3 — Wave 1 Rendering Intelligence (`35c7bc5`):** RenderPearl chunk draw-group extraction, direct-indexed `SectionDraw[3]`, GPU slice cache with full invalidation (`close`, `addAllocation`, `freeAllocation`, epoch), `ChunkSectionInfo` reuse, GPU buffer pre-sizing (`2→4096`). Measured `+21.8%` flight FPS, `+5.3%` sweep FPS, `25→0` GPU buffer resizes.
- [x] **Milestone 4 — Waves 2–4 World, Memory, Lighting, Native FFM AVX2, Adaptive & Scheduler (`c0a0b95`, `87347f0`):**
  - `ShapeQueryCache` + `ShapesOptimizationMixin` (**5.92× faster**, exact `895000`).
  - Leak-free two-tier `BiomeQueryCache` + zero-boxing `@Overwrite` `BiomeManagerOptimizationMixin` (**2.53×** local, **1.98×** cold streaming sweep, 100% exact across 327,680 unique coords).
  - Zero-alloc `ClimateRTreeBiomeMixin` (eliminated `1.45%` JFR alloc site).
  - L0 MRU + L1 8-slot direct-mapped `DataLayerStorageMapLightMixin` (eliminated `1.28%` JFR CPU site).
  - Scratch-pooled + remap-table `PalettedContainerMemoryMixin` (eliminated `7.69%` JFR alloc site).
  - 0-ULP bit-exact **Rust FFM ABI v2 AVX2** `ferrum_bridge.dll` (`129.5 KiB`) + `PerlinNoiseEngine` (**4.02×–4.58×** synthetic speedup, `-64.3%` `GradientNoise.permute` JFR CPU).
  - Contention-free `AdaptiveExecutionEngine` (EMA + outlier clamping + hysteresis + cooldown + rollback).
  - Bounded priority `EntropyScheduler` (256-task queue, backpressure, cancellation, clean shutdown).
  - Wave 4 pooled `ArrayList<IndexedDraw>` + cached `IndexedDraw[3]` (`sweep` alloc `-45.9%`, heap `-33.5%`).
  - Reverted `SimpleBitStorageMemoryMixin` & `ClimateRTreeNodeBiomeMixin` after ablation showed regressions.
- [x] **Milestone 5 — Compatibility & Full 5-Trial Matrix:** Verified `vanilla`, `ferrum_only` (native + Java fallback), `sodium 0.9.4`, `sodium + ferrum`, full **7-mod ecosystem stack** (`sodium 0.9.4 + lithium 0.26.6 + ferritecore 9.0.0 + iris 1.12.3 + immediatelyfast 1.17.1 + entityculling 1.12.3 + ferrum`), dedicated server stack (`lithium + ferritecore + ferrum`), world save/reload persistence (`overworld`/`nether`/`end`), physically stripped-JAR missing-DLL fallback, and `--illegal-native-access=deny` fallback.
- [x] **Perfection Cycle (`3a7d4b2`):** Eliminated JEP 423 G1GC Eden region pinning in `NativeBridge` via safepoint-safe per-thread off-heap scratch buffers (`21 → 15` Young GCs on 7-mod stack, `555.8 → 562.7 FPS`, `-315 MiB` heap on `ferrum_only` flight).

## Known Limitations / Open Items
- Native binary currently built for `windows-x86_64` only; Linux/macOS/ARM64 automatically use the optimized Java fallback (`2.12×–2.20×` faster than vanilla on `PerlinStack`).
- `build.gradle.kts` uses Loom 1.19.7 `vmArgs(...)` helper (emits benign deprecation notice at Gradle config time).
- Future post-`alpha.1` opportunities identified in JFR: `DensityBuffer.<init>` (`11.28%` alloc inside `DensityBuffer.createUnpooled`), `XoroshiroRandomSource.<init>` (`7.30%` alloc), `SmearedPerlinNoise`/`SimplexNoise` (`1.57%` remaining `GradientNoise.permute`), and Linux/macOS CI cross-builds for `ferrum_bridge`.
