# Ferrum Hypernova (`0.2.0-alpha.1`)

**PROCESS LESS. RENDER MORE.**

Ferrum Hypernova is a greenfield, profile-driven optimization engine for **Minecraft Java Edition 26.3** (Fabric Loader `0.20.1+`, Fabric API `>=0.168.0+26.3`, Java `25`), featuring direct primitive RenderPearl indirect GPU packing, a wait-free 256-shard column-atomic light snapshot table, scoped resizable worldgen density pooling, verified-disjoint compatibility with Lithium and FerriteCore, client-boost-aware adaptive dispatch, and an optional **0-ULP bit-exact Rust FFM AVX2 SIMD** native library (`windows-x86_64`, ABI v3) with a complete pure-Java fallback.

## Verified Highlights (Minecraft `26.3`, `1280×720`, `RD=16`, `SIM=12`, VSync Off, Seed `20260401`)

*Medians across `n=5` clean unattended cold-JVM trials (`10s` warmup / `30s` measure) on Ryzen 5 5600G (65W PPT) / GTX 1660 SUPER / 16 GiB RAM / Temurin JDK 25.0.5.1+2-LTS (`-Xms2G -Xmx3G -XX:+UseG1GC`). Full tables, ranges, commit lineage, and `0.1.0-alpha.1` comparisons are in [BENCHMARK_RESULTS.md](BENCHMARK_RESULTS.md).*

| Scenario (`n=5` medians) | Baseline | **Ferrum Hypernova (`0.2.0-alpha.1`)** | Delta vs Baseline |
|---|---:|---:|---|
| Client **Flight** Avg FPS | `523.2` `[511.3..533.1]` | **`737.8`** `[728.4..747.3]` *(default `AUTO`)* | **+41.0%** *(zero overlap)* |
| Client **Flight** Median FPS | `625.2` | **`859.0`** | **+37.4%** |
| Client **Flight** 1% / 0.1% Low FPS | `90.2` / `27.4` | **`130.0` / `33.8`** | **+44.1% / +23.4%** |
| Client **Flight** P95 / P99 Frame | `3.84 / 5.99 ms` | **`2.34 / 4.37 ms`** | **-39.1% / -27.0%** |
| Client **Flight** MSPT / Sections | `8.66 ms` (`13,953`) | **`8.31 ms` (`14,098`)** | **-4.0% MSPT (+145 sections)** |
| Client **Flight** Allocation / GC | `674.3 MiB/s` · `28 (449 ms)` | **`288.1 MiB/s` · `14 (309 ms)`** | **-57.3% alloc · -50.0% GCs (-31.2% ms)** |
| Client **Sweep** Avg / 1% Low FPS *(vs `0.1.0-alpha.1`)* | `962.7` / `199.1` | **`994.4`** `[988.1..998.1]` / **`225.8`** | **+3.3% FPS · +13.4% 1% low · -35.4% alloc (`115.9 MiB/s`)** |
| **vs Sodium `0.9.4` Standalone** Flight | `562.7 FPS` · `630.2 MiB/s` | **`737.8 FPS` · `288.1 MiB/s`** | **+31.1% FPS · -54.3% alloc** |
| **Sodium `0.9.4` + Ferrum** Flight | `562.7 FPS` `[546.3..565.7]` · `630.2 MiB/s` · `22 GCs` | **`600.4 FPS`** `[587.0..606.1]` · **`357.7 MiB/s` · `14 GCs`** | **+6.7% FPS *(zero overlap)* · +6.3% 1% low · -43.2% alloc · -36.4% GCs** |
| **Sodium `0.9.4` + Ferrum** Sweep *(vs `0.1.0-alpha.1`)* | `920.3` / `185.8` · `224.5 MiB/s` | **`948.8`** `[943.3..964.5]` / **`219.9`** · **`170.7 MiB/s`** | **+3.1% FPS · +18.4% 1% low · -24.0% alloc** |
| **Full 7-Mod Stack + Ferrum** Flight *(vs 6-mod)* | `572.2 FPS` `[553.0..579.2]` · `1% 114.2` · `554.6 MiB/s` · `20 GCs` | `564.2 FPS` `[527.6..576.8]` · **`1% 121.9`** · **`362.9 MiB/s` · `14 GCs`** | **+6.7% 1% low · -1.3% P99 · -34.6% alloc · -30.0% GCs** *(-1.4% AvgFPS, overlapping)* |
| Server **ChunkGen** (`n=5`) | `731.4 ms` | **`659.0 ms`** *(AVX2)* / `706.0 ms` *(Java fb)* | **-9.9% faster** *(AVX2)* |
| Server **Shapes** (`120k×4`, `chk=895000`) | `195.10 ms` | **`22.99 ms`** *(AVX2)* / **`18.10 ms`** *(Java fb)* | **8.49×–10.78× faster** |
| Server **BiomeLocal / BiomeSweep** | `19.94 / 13.47 ms` | **`8.60 / 7.16 ms`** | **2.32× / 1.88× faster** |
| Server **Alloc per Trial** | `594 MiB` | **`175 MiB`** | **-70.5% alloc** *(-30.0% vs `0.1.0-alpha.1`)* |
| **Multi-Dim Stress** (150 chunks, 16 TNT, 500 ent) | `961 MiB` alloc · `406 MiB` heap *(`0.1.0-alpha.1`)* | **`852 MiB` alloc · `308 MiB` heap** | **-11.3% alloc · -24.1% heap · exact hash `996be3adb12f17ad`** |

## What's New in `0.2.0-alpha.1` (Gen 2)
- **Direct primitive RenderPearl indirect GPU packing** (`prepareChunkRendersIndirect`): writes section info and indexed indirect draw records into reusable flat `int[]` staging buffers copied via `MemorySegment.copy` (forward write-combining staging for reversed translucent groups), replaces the colliding 32-bit draw-group hash map with collision-free per-layer reference-identity matching, and mirrors only a single volatile `ferrum$directMesh` field on `RenderSection`.
- **Wait-free 256-shard column-atomic light snapshot table** (`ColumnShardedLightTable`): replaces full `Long2ObjectOpenHashMap.clone()` / `Long2IntOpenHashMap.clone()` copies in `LayerLightSectionStorage#swapSectionMap()` (cutting sampled light snapshot allocations **13.0×**, `1,285 → 99 MiB` in 30s JFR).
- **Scoped best-fit resizable `MaterialDensityBufferPool`**: reuses `DensityBuffer` backing arrays across chunks with differing `maxSurfaceY` values (cutting `OreVeinRule.compile` allocations **98.8%**, `1,177.6 → 14.6 MiB` weighted JFR), paired with unit-step direct `float[]` indexing in `MaterialRuleContext#getDensitiesInChunk`, indexed loops in `Beardifier`, and bounded thread-local scratch reuse in `OreFeature`.
- **Verified-disjoint coexistence with Lithium & FerriteCore**: keeps `BiomeManager`, `Climate$RTree`, `PalettedContainer#reencodeContents`, and `PalettedContainer#get(int)` active alongside Lithium `0.26.6` and FerriteCore `9.0.0` (verified disjoint via bytecode audit; server `BiomeLocal` improves `2.39×` and `BiomeSweep` `1.87×` on the Lithium+FerriteCore stack). Opt back into coarse delegation with `compat.strictDelegate=true`.
- **Client-boost-aware adaptive native policy (`native.clientPolicy=AUTO`)**: runs Rust AVX2 on dedicated servers and client world spawn loading, then automatically routes background chunk noise to `JAVA_FAST` while actively rendering 3D frames under `CONSERVATIVE`/`BALANCED` profiles — recovering **+17.7 FPS** (`737.8` vs `720.1 FPS` `FORCE_NATIVE`) and **+6.8 FPS 1% low** on power-limited 65W CPUs.
- **Rust `ferrum_bridge v0.2.0` (ABI v3)**: adds 0-ULP non-FMA AVX2 `ferrum_smeared_perlin_add_volume` plus a 4-wide 128-bit SIMD tail step shared across Perlin volume kernels.
- **Zero dead configuration**: `PerformanceProfile` and `memory.cacheBudgetMiB` concretely size `BiomeQueryCache`, `ShapeQueryCache`, `DensityBufferPool`, `MaterialDensityBufferPool`, and per-thread off-heap FFM scratch; `EntropyScheduler` lazily spawns worker threads only on first submitted task.

## Installation

1. Install **Minecraft Java Edition `26.3`** with **Fabric Loader `0.20.1+`**, **Fabric API `0.168.0+26.3`**, and **Java 25+**.
2. Drop `ferrum-hypernova-0.2.0-alpha.1.jar` into your `.minecraft/mods/` (or dedicated server `mods/`) folder.
3. *(Optional, for Rust FFM AVX2 native noise acceleration)* Add JVM flag `--enable-native-access=ALL-UNNAMED` to your launcher arguments.
   - Under the default `profile=BALANCED` + `native.clientPolicy=AUTO`, clients automatically benefit from AVX2 during world load without losing render-thread boost headroom during gameplay, and dedicated servers use AVX2 continuously.
   - Without `--enable-native-access=ALL-UNNAMED` (or on Linux/macOS/ARM64, or with `-Dferrum.native=false`), Ferrum runs its **100% pure-Java fallback** cleanly with zero errors.
4. Edit `config/ferrum-hypernova.properties` to adjust profile, memory budget, native policy, or revert any individual `opt.*` module. See [CONFIG.md](CONFIG.md).

## In-Game Commands
- `/ferrum status` — Shows profile, active modules, native bridge status, live `AdaptiveExecutionEngine` routing, and detected companion mods.
- `/ferrum compat` — Prints the full capability delegation table.
- `/ferrum pulse` — Prints rolling server MSPT, heap/direct memory, GC activity, and bottleneck classification.
- `/ferrum bench <label> [trials]` — Runs the deterministic, checksum-validated server benchmark suite and writes CSV/JSON to `reports/`.
- `/ferrumclient pulse` / `/ferrumclient reset` — Prints or resets the client rolling frame/section-compile telemetry window.

## Building From Source (Windows x86-64)
Requirements: JDK `25`, Rust toolchain (`cargo` / `rustc`). Gradle automatically pins JDK 25 via `gradle/gradle-daemon-jvm.properties`.

```powershell
# Full reproducible release build (Rust tests + DLL + Java tests + JAR + dist/ package)
.\scripts\build-release.ps1

# Native Rust library only
.\scripts\build-native.ps1

# Java build and differential unit tests
.\gradlew.bat test build --no-daemon

# Automated reproducible benchmarks
.\scripts\run-benchmarks.ps1 -Mode server -Label my_test -Passthrough false -Trials 5
.\scripts\run-benchmarks.ps1 -Mode client -Label my_flight -Passthrough false -Scenario flight -WarmupSec 10 -MeasureSec 30 -Trials 5
.\scripts\summarize-reports.ps1
```

## Documentation
- [ARCHITECTURE.md](ARCHITECTURE.md) — Implemented Gen 2 subsystems, threading model, mixin delegation map, Rust ABI v3.
- [BENCHMARK_RESULTS.md](BENCHMARK_RESULTS.md) — Complete multi-trial A/B/C/D/E benchmark results, `0.1.0-alpha.1` deltas, and JFR profiles.
- [COMPATIBILITY_MATRIX.md](COMPATIBILITY_MATRIX.md) — Verified companion mods, bytecode-audited disjoint coexistence, and delegation rules.
- [CONFIG.md](CONFIG.md) — Schema v2 configuration reference, profile sizing table, and system property overrides.
- [DECISIONS.md](DECISIONS.md) — Architectural Decision Records (`ADR-001`–`ADR-026`, including rejected experiments).
- [FERRUM_PROGRESS.md](FERRUM_PROGRESS.md) — Milestone status, commit log, test checks, and residual JFR hotspots.

## License
MIT — see [LICENSE](LICENSE).
