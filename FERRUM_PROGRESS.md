# FERRUM_PROGRESS.md — Persistent Project Memory

- **Current Release:** `0.2.0-alpha.1` (Gen 2) — **COMPLETE**
- **Repository / Branch:** `c:\Users\Felipe\Documents\Ferrum Neon\Ferrum-Hypernova-v2` (`gen2/0.2.0`, forked cleanly from baseline `Ferrum-Hypernova` commit `56d5730`, which remains completely untouched)
- **Target:** Minecraft Java Edition `26.3`, Fabric Loader `0.20.1`, Fabric API `>=0.168.0+26.3`, Java `25` (Temurin `25.0.5.1+2-LTS`), Rust `1.100.1` (`ferrum_bridge v0.2.0`, ABI v3)
- **Build Status:** GREEN — Rust `cargo test --release` (`2/2`), Gradle `:test` (`23/23`, zero `javac` warnings), `:validateAccessWidener` pass, release bundle staged at `dist/ferrum-hypernova-0.2.0-alpha.1/` with verified `SHA256SUMS.txt` and 3 release-JAR native/fallback probes.
- **Known Bugs:** None.

## Completed Gen 2 Milestones & Commits
1. `378e710` — Branched `gen2/0.2.0` from `56d5730` in sibling directory `Ferrum-Hypernova-v2`, staged benchmark templates/compat JARs, bumped version to `0.2.0-alpha.1`.
2. `cb8b682` — Wired `PerformanceProfile` and `memory.cacheBudgetMiB` to real cache/pool/scratch sizing (`FerrumConfig#resolveCacheBudget`, `DensityPoolBudget`, schema v2 backward-compatible with v1), converted `EntropyScheduler` to lazy worker creation, and added client-boost-aware `ClientNativePolicy` (`AUTO` / `JAVA_PREFERRED` / `FORCE_NATIVE`) hooked from `MinecraftFrameMixin` into `AdaptiveExecutionEngine`.
3. `4ad55cd` — Audited MC `26.3` companion-mod bytecode (`lithium 0.26.6`, `ferritecore 9.0.0`, `sodium 0.9.4`, `iris 1.12.3`, `immediatelyfast 1.17.1`, `entityculling 1.12.3`) and removed false coarse delegation for verified-disjoint `BiomeManager`, `Climate$RTree`, `PalettedContainer#reencodeContents`, and `PalettedContainer#get(int)` mixins (with reversible `compat.strictDelegate=true` opt-out).
4. `d3f4eef` — Implemented direct primitive RenderPearl `prepareChunkRendersIndirect` GPU packing (reusable flat `int[]` staging + `MemorySegment.copy` + forward write-combining staging for reversed translucent groups), replaced the colliding 32-bit `ferrum$groupMap` hash map with collision-free per-layer reference-identity matching, added single-field volatile `ferrum$directMesh` mirror on `RenderSection`, and rejected a `+48 B` 12-field inline slice snapshot after exploratory JFR showed a `-5.5%` regression (`705.2 → 666.4 FPS`).
5. `335043f` — Replaced `LayerLightSectionStorage#swapSectionMap()` full `Long2ObjectOpenHashMap.clone()` / `Long2IntOpenHashMap.clone()` copies with wait-free 256-shard column-atomic `ColumnShardedLightTable` (`VarHandle` acquire/release immutable shards covering sections and sky `topSections` atomically per column, explicit `key == 0L` slot, concurrent 4-reader × 15,000-generation JUnit stress test).
6. `eb5863d` — Added scoped `MaterialDensityBufferPool` (wrapped via `try/finally` around `MaterialSystem#buildSurface` and `#topMaterial`, cleared on `SERVER_STOPPED`), specialized unit-step `MaterialRuleContext#getDensitiesInChunk` indexing, indexed loops in `BeardifierWorldgenMixin`, and bounded thread-local scratch in `OreFeatureWorldgenMixin`.
7. `91cfbd4` — Upgraded Rust `ferrum_bridge` to `v0.2.0` **ABI v3** with shared prepared-Y strict non-FMA AVX2 evaluation, 4-wide 128-bit VEX SIMD tail step, and `ferrum_smeared_perlin_add_volume` routed through `PerlinNoiseEngine` + `AdaptiveExecutionEngine`.
8. `4b78ae8` — Upgraded `MaterialDensityBufferPool` from exact-size matching to best-fit resizable `ReusableDensityBuffer extends DensityBuffer` (matching vanilla `ScopedDensityBuffer`'s `capacity() >= size()` contract) with rounded capacities and largest-first retention (`2/8/12` per thread), eliminating `98.8%` of `OreVeinRule.compile` allocation misses (`1,177.6 → 14.6 MiB` weighted JFR) across height-varying chunks.
9. Release & docs commit — Updated `scripts/build-release.ps1` (version `0.2.0-alpha.1` + schema v2 default config) and all 7 persistent docs, built & verified `dist/ferrum-hypernova-0.2.0-alpha.1/`.

## Headline Verified Results (`0.2.0-alpha.1`, Cold-JVM Medians)
- **Standalone Client `flight` (`n=5`):** **`737.8 FPS`** `[728.4..747.3]` (**+41.0%** vs Vanilla `523.2`, **+12.0%** vs `0.1.0-alpha.1` `658.6`, **+31.1%** vs Sodium `562.7`), `1% Low` **`130.0 FPS`** (**+44.1%**), `Alloc` **`288.1 MiB/s`** (**-57.3%**), `GC` **`14 (309 ms)`** (**-50.0%** count).
- **Standalone Client `sweep` (`n=5`, `91cfbd4`):** **`994.4 FPS`** `[988.1..998.1]`, `1% Low` **`225.8 FPS`**, `Alloc` **`115.9 MiB/s`**, `GC` **`6 (126 ms)`**.
- **Client Boost Guard (`n=3`):** `AUTO` (`737.8`, `n=5`) matches Java fallback (`740.8`) and beats `FORCE_NATIVE` (`720.1`) by **+17.7 FPS** and **+6.8 FPS 1% low** during active 3D rendering on 65W PPT Ryzen 5 5600G.
- **`Sodium 0.9.4 + Ferrum` `flight` (`n=5`):** **`600.4 FPS`** `[587.0..606.1]` (**+6.7%** vs Sodium `562.7` `[546.3..565.7]`, zero overlap), `1% Low` **`114.5`** (**+6.3%**), `MSPT` **`8.75 ms`** (**-7.0%**), `Alloc` **`357.7 MiB/s`** (**-43.2%**), `GC` **`14 (288 ms)`** (**-36.4%** count), `Heap` **`805 MiB`** (**-35.2%**).
- **Full 7-Mod Stack `flight` (`n=5` vs 6-mod `572.2`):** `564.2 FPS` `[527.6..576.8]` *(-1.4%, overlapping)*, **`1% Low 121.9`** (**+6.7%**), **`P99 4.56 ms`**, **`Alloc 362.9 MiB/s`** (**-34.6%**), **`GC 14 (266 ms)`** (**-30.0%** count / **-24.4%** ms), `0` conflicts.
- **Dedicated Server (`n=5`):** `ChunkGen 659.0 ms` (**-9.9%** vs Vanilla `731.4 ms`), `Shapes 22.99 ms` (**8.49×**), `BiomeLocal 8.60 ms` (**2.32×**), `BiomeSweep 7.16 ms` (**1.88×**), `Alloc` **`175 MiB/trial`** (**-70.5%** vs Vanilla `594 MiB`, **-30.0%** vs `0.1.0-alpha.1` `250 MiB`).

## Residual JFR Hotspots & Next Candidates (`0.2.0-alpha.2`)
From `gen2_7mod_postfix.jfr` (`7,860 MiB` sampled across 30s flight on the 7-mod stack):
1. `DirectMethodHandle.allocateInstance` (`12.3%`, `968 MiB`) — Fabric/MC codec & fluid/model rendering lambda instantiation.
2. `SimpleBitStorage.copy <- PalettedContainer$Data.copy` (`4.8%`, `377 MiB`) and `PalettedContainer.pack` (`1.4%`, `112 MiB`) — chunk packet/save snapshotting.
3. `TraversableBiForest.makeTree` (`4.6%`, `361 MiB`) / `RayOcclusionSectionTree` (`1.6%`, `122 MiB`) / `FullTQuad` (`3.1%`, `246 MiB`) — MC/Sodium occlusion tree & translucent quad sorting.
4. `Climate.target <- ChunkGenerator#doCreateBiomes` (`2.6%`, `201 MiB`) — avoiding `Climate.TargetPoint` record boxing by probing `Climate$RTree` directly from primitive `long[7]` values when using `MultiNoiseBiomeSource`.
5. `Aquifer$NoiseBasedAquifer.computeSubstance` (`3.9%` worker CPU), `SequenceRule` / `ConditionRule` lambda dispatch (`6.4%` worker CPU), and optional `LithiumHashPalette` fast branch/specialization in `PalettedContainerLookupMixin` via soft interface check if profiling confirms further headroom.
6. Cross-platform native builds (`linux-x86_64`, `linux-aarch64`, `macos-aarch64`).
