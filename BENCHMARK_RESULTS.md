# BENCHMARK_RESULTS.md

## Test Conditions (Fixed Across All Clean Runs)
- **Date:** `2026-12-08` – `2026-12-09` (unattended, idle system; an earlier diagnostic run while Roblox was open was discarded and excluded).
- **CPU:** AMD Ryzen 5 5600G (6 cores / 12 logical processors @ 3.90 GHz base, AVX2/FMA).
- **GPU:** NVIDIA GeForce GTX 1660 SUPER (`32.0.16.1088`, OpenGL 3.3 / RenderPearl).
- **RAM:** `15.89 GiB` (`17,062,109,184` bytes).
- **OS / Toolchain:** Windows 11 x86-64, Temurin OpenJDK `25.0.5.1+2-LTS`, Rust `1.100.1`, Gradle `9.8.2`, Fabric Loom `1.19.7`.
- **Target:** Minecraft Java Edition `26.3`, Fabric Loader `0.20.1`, Fabric API `0.168.0+26.3`.
- **JVM Args:** `-Xms2G -Xmx3G -XX:+UseG1GC --enable-native-access=ALL-UNNAMED`.
- **Client Options (`run/options.template.txt`, reset before every trial):** `1280×720`, `enableVsync:false`, `maxFps:260` (unlimited), `renderDistance:16`, `simulationDistance:12`, `graphicsPreset:"fancy"`, `biomeBlendRadius:2`, `pauseOnLostFocus:false`, `inactivityFpsLimit:"minimized"`. All trials verified `throttle=NONE` via `FramerateLimitTracker.onInputReceived()`.
- **World:** Disposable `ferrum_bench` (`seed=20260401`), reset to a byte-identical copy of `run/world_template/ferrum_bench` before every client trial, and freshly deleted/regenerated before every server run.
- **Raw Data:** All per-trial JSON summaries and per-frame CSV traces are preserved in `run/reports/`.

---

## 1. Client Benchmarks — Continuous Chunk-Streaming Flight (`flight`, 10s warmup + 25s measure, Medians)

| Config | Trials | Avg FPS (range) | Med FPS | 1% Low | 0.1% Low | P95 (ms) | P99 (ms) | MSPT (ms) | Sections (avg ms) | Alloc (MiB/s) | GC (ms) | Heap (MiB) |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| **A. `vanilla_flight`** *(passthrough)* | 5 | `510.8` `[465.2..526.4]` | `591.6` | `93.9` | `29.3` | `3.89` | `5.73` | `8.91` | `11904` (`2.57`) | `660.3` | `22` (`375`) | `1277` |
| *Wave 1 (`ferrum_w1_flight`)* | 3 | `622.1` `[588.7..622.1]` | `751.5` | `108.1` | `33.0` | `3.52` | `5.53` | `9.16` | `12082` (`2.68`) | `613.4` | `21` (`364`) | `1860` |
| *Wave 1+2 (`ferrum_w2_flight`)* | 3 | `609.6` `[593.0..609.6]` | `747.1` | `108.8` | `31.5` | `3.50` | `5.67` | `9.19` | `12018` (`2.63`) | `532.0` | `20` (`369`) | `1693` |
| **B1. `ferrum_final_flight`** *(FFM critical)* | 5 | **`593.4`** `[546.8..652.1]` | **`721.4`** | **`101.0`** | **`30.4`** | **`3.42`** | `5.48` | **`8.63`** | `11980` (`2.61`) | `477.1` | **`16`** (`322`) | `1655` |
| **B2. `ferrum_nopin_flight`** *(release, safepoint-safe FFM)* | 5 | **`573.9`** `[557.3..612.0]` | **`698.3`** | **`97.8`** | `27.9` | **`3.44`** | **`5.46`** | **`8.86`** | **`12011`** (**`2.49`**) | **`474.2`** | **`16`** (**`321`**) | `1340` |
| **B3. `ferrum_javafb_flight`** *(`-Dferrum.native=false`)* | 1 | `625.1` *(single run)* | `768.8` | `107.9` | `30.8` | `3.17` | `5.37` | `8.52` | `12042` (`2.43`) | `471.1` | `16` (`317`) | `1508` |
| **C. `sodium_only_flight`** *(Sodium `0.9.4`)* | 5 | `549.8` `[510.3..580.7]` | `610.2` | `110.1` | `30.6` | `3.19` | `4.84` | `9.53` | — *(Sodium)* | `627.3` | `18` (`318`) | `1497` |
| **D. `sodium_plus_ferrum_flight`** | 5 | `544.3` `[527.1..578.0]` | `600.2` | `109.8` | `29.4` | `3.28` | `4.87` | **`9.48`** | — *(Sodium)* | **`534.7`** | **`16` (`291`)** | **`1080`** |
| **E1. `fullstack_only_flight`** *(6 mods)* | 3 | `559.4` `[526.2..559.4]` | `622.7` | `121.4` | `33.0` | `3.31` | `4.81` | `8.26` | — *(Sodium)* | `570.9` | `15` (`271`) | `1395` |
| *E2a. `fullstack_ferrum_flight` (critical FFM)* | 3 | `555.8` `[528.3..555.8]` | `618.4` | `121.8` | `32.4` | `3.29` | `4.89` | `8.31` | — *(Sodium)* | `563.9` | `21` (`304`) ⚠️ | `1756` |
| **E2b. `fullstack_nopin_flight`** *(release, safepoint-safe FFM)* | 3 | **`562.7`** `[523.8..562.7]` | **`629.8`** | `118.2` | **`34.3`** | `3.39` | `5.00` | `8.87` | — *(Sodium)* | **`569.2`** | **`15` (`277`)** ✅ | `1782` |

*Key finding:* All Ferrum-only configurations (`B1`/`B2`/`B3`) show **zero range overlap** above Vanilla `26.3` (`[546.8..652.1]` and `[557.3..612.0]` vs `[465.2..526.4]`), cut allocation rate by **-27.7% to -28.2%** (`660.3 → 474.2 MiB/s`), cut GC collections by **-27.3%** (`22 → 16`), and outperform standalone Sodium `0.9.4+mc26.3` on Avg FPS (`+4.4%` to `+7.9%`), Median FPS (`+14.4%` to `+18.2%`), MSPT (`-7.0%` to `-9.4%`), and allocation rate (`-24.4%`). Note that Sodium applied its automatic `[NVIDIA_THREADED_OPTIMIZATIONS_BROKEN]` workaround on driver `610.88`, while achieving tighter flight P95/P99 (`3.19`/`4.84 ms`) and 1% low (`110.1`). When paired with Sodium (`D`), Ferrum preserves FPS parity while cutting allocation rate by **-14.8%** (`-92.6 MiB/s`), GC pause time by **-8.5%**, and heap usage by **-27.9%** (`-417 MiB`). Switching FFM from `Linker.Option.critical(true)` to safepoint-safe off-heap scratch eliminated the **6 extra pinned-Eden Young GCs** (`21 → 15`) observed on the 7-mod stack (`E2a → E2b`).

---

## 2. Client Benchmarks — Fixed 360° Sweep (`sweep`, 10s warmup + 20s measure, Medians)

| Config | Trials | Avg FPS (range) | Med FPS | 1% Low | 0.1% Low | P95 (ms) | P99 (ms) | MSPT (ms) | Sections (avg ms) | Alloc (MiB/s) | GC (ms) | Heap (MiB) |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| **A. `vanilla_sweep`** *(passthrough)* | 5 | `893.8` `[889.5..905.2]` | `1040.6` | `172.7` | `50.3` | `2.10` | `3.19` | `4.85` | `1758` (`5.16`) | `379.5` | `9` (`137`) | `1253` |
| *Wave 1 (`ferrum_w1_sweep`)* | 3 | `941.3` `[935.6..941.3]` | `1061.0` | `188.6` | `54.6` | `1.87` | `3.00` | `4.79` | `1816` (`5.45`) | `300.6` | `8` (`131`) | `1651` |
| **B. `ferrum_final_sweep`** | 5 | **`936.5`** `[929.3..938.9]` | **`1063.6`** | **`177.9`** | `49.7` | **`1.91`** | **`2.89`** | `4.95` | `1706` (**`4.51`**) | **`205.4`** | **`7` (`125`)** | **`833`** |
| **C. `sodium_only_sweep`** *(Sodium `0.9.4`)* | 5 | `877.1` `[867.0..886.5]` | `1014.8` | `174.3` | `46.1` | `2.04` | `3.22` | `5.26` | — *(Sodium)* | `292.8` | `8` (`136`) | `828` |
| **D. `sodium_plus_ferrum_sweep`** | 5 | `875.0` `[864.4..887.7]` | **`1024.8`** | **`176.5`** | **`48.6`** | `2.07` | **`3.20`** | `5.32` | — *(Sodium)* | **`246.8`** | **`7` (`118`)** | `1207` |

*Key finding:* `ferrum_final_sweep` beats Vanilla by **+4.8% Avg FPS** (zero range overlap), **-9.0% P95**, **-9.4% P99**, **-12.6% section compile time**, **-45.9% allocation rate** (`379.5 → 205.4 MiB/s`), and **-33.5% heap** (`1253 → 833 MiB`). `sodium_plus_ferrum_sweep` improves `sodium_only` on Med FPS (`+1.0%`), 1% low (`+1.3%`), 0.1% low (`+5.4%`), allocation rate (**-15.7%**), and GC pause time (**-13.2%**).

---

## 3. Server Benchmarks (2 Warmups + Measured Trials, Fresh Seed `20260401`, Medians)

| Config | Trials | ChunkGen (25ch) | ChunkLookup (100k) | BlockUpdates (8192) | Shapes (120k×4) | BiomeLocal (120k) | BiomeSweep (65k) | Entity (200×20) | Alloc/Trial |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| `vanilla_base` *(passthrough)* | 5 | `700.6 ms` | `7.54 ms` | `77.9 ms` | `208.43 ms` (`895000`) | `20.50 ms` (`1640186`) | `13.89 ms` (`799536`) | `101.9 ms` | `639 MiB` |
| `ferrum_final_server` *(critical FFM)* | 5 | `720.9 ms` | **`4.20 ms`** | `82.8 ms` | **`35.21 ms`** (`895000`) | **`8.11 ms`** (`1640186`) | **`7.00 ms`** (`799536`) | **`73.5 ms`** | **`339 MiB`** |
| `ferrum_nopin_server` *(safepoint-safe FFM)* | 5 | `716.1 ms` | `6.69 ms` | `86.7 ms` | **`36.73 ms`** (`895000`) | **`8.20 ms`** (`1640186`) | **`7.53 ms`** (`799536`) | `131.4 ms` | **`367 MiB`** |
| `ferrum_javafb_server` *(Java fallback)* | 5 | `756.1 ms` | `4.67 ms` | `78.2 ms` | **`29.59 ms`** (`895000`) | **`8.69 ms`** (`1640186`) | **`7.66 ms`** (`799536`) | `116.3 ms` | **`358 MiB`** |
| `ded_lithium_ferrite_ferrum` *(compat)* | 2 | `1057.6 ms` *(cold 2-trial)* | `5.22 ms` | `135.2 ms` | `228.74 ms` (`895000`) | `20.07 ms` (`1640186`) | `13.63 ms` (`799536`) | `92.7 ms` | `506 MiB` |

*Checksum integrity:* Across **every single run and all 5 trials**, `shapeChecksum` (`895000`), `biomeChecksum` (`1640186`, `1126643`, `1200000`, `1200000`, `720000`), and `biomeSweepChecksum` (`799536`, `643950`, `655360`, `557553`, `395280` — 327,680 unique 3D coordinates) matched Vanilla **100.000% identically**. End-to-end `ChunkGen` is within ~2–3% run-to-run variance vs cold `vanilla_base` (`700.6 ms`) and **-6.4% faster** (`824.5 vs 881.1 ms`) when measured back-to-back under warm host state (`vanilla_recheck`); native AVX2 beat Java fallback by **-4.7% to -5.3%** (`716.1 / 720.9 ms` vs `756.1 ms`). `Entity` ticking shows high trial-to-trial variance (within-run JIT/GC sensitivity) and is therefore reported as inconclusive rather than claimed as a guaranteed speedup.

---

## 4. Before / After JFR Hotspot Comparison (`flight`, `settings=profile`)

| Hotspot | Vanilla JFR | Post-Ferrum W3 JFR | Result |
|---|---:|---:|---|
| `HashMap.getNode(Object)` (CPU) | `4.35%` (`390` samples) | *Not in top 20* | Eliminated via cached GPU slices & direct arrays |
| `GradientNoise.permute(int)` (CPU) | `4.40%` (`394` samples) | `1.57%` (`138` samples) | **-64.3%** via Rust AVX2 & inline gradients |
| `DataLayerStorageMap.getLayer(long)` (CPU) | `1.28%` (`115` samples) | *Not in top 20* | Eliminated via L0 MRU + L1 8-slot cache |
| `PalettedContainer.reencodeContents` (Alloc) | `7.69%` | *Not in top 20* | Eliminated via thread-local scratch + remap |
| `SectionRenderDispatcher.getRenderSectionSlice` (Alloc) | `3.39%` | *Not in top 20* | Eliminated via zero-alloc `ScratchSlice` |
| `Climate$TargetPoint.toParameterArray` (Alloc) | `1.45%` | *Not in top 20* | Eliminated via thread-local `long[7]` |
| `ChunkSectionLayer.values()` (Alloc) | `1.09%` | *Not in top 20* | Eliminated via lazy cached layer array |
| `Arrays.copyOf(Object[], int)` (Alloc) | `2.33%` | `1.04%` *(pre-W4)* | Further reduced by W4 pooled `ArrayList` |
| `BiomeManager$$Lambda.call(Object[])` (CPU) | `0.00%` | `1.37%` *(W2/W3)* | **Eliminated in W4** via pure `@Overwrite` |

---

## 5. Synthetic Microbenchmarks (Separated from In-Game Results)
Source: `NativeAndNoiseDifferentialTest` (`300` warmup + `1,500` measured iterations, **0-ULP bit-exact `Float.floatToRawIntBits` verified**).

| Kernel (`5×49×5 × 8` octaves = `9,800` 3D Perlin samples) | Vanilla Ref Java | Ferrum Java Fast-Path | Ferrum Rust FFM AVX2 (critical) | Ferrum Rust FFM AVX2 (release, safepoint-safe) |
|---|---:|---:|---:|---:|
| Median time / call | `147.8 – 152.8 µs` | `69.1 – 71.3 µs` (**2.12× – 2.20×**) | `32.8 – 33.4 µs` (**4.48× – 4.58×**) | **`36.8 µs` (4.02× vs Vanilla, 1.89× vs JavaFast)** |

### Live In-Game `AdaptiveExecutionEngine` Sample (Client Flight, `ferrum_nopin_flight`)
- `SMALL` (`<256` work units): **`JAVA_FAST`** (`4,059 ns` Java vs `12,377 ns` native, `>=28,720` calls, `0` rollbacks)
- `MEDIUM` (`256..2047`): **`NATIVE_SIMD`** (`29,228 ns` native vs `118,074 ns` Java, `>=4,144` calls)
- `LARGE` (`>=2048`): **`NATIVE_SIMD`** (`19,032 – 30,890 ns` native vs `61,685 – 133,203 ns` Java, **`>=90,160` calls**)

---

## 6. Rejected / Reverted Optimizations
- **`SimpleBitStorageMemoryMixin` (Rejected in Wave 2 ablation):** Both power-of-two branching (`if (cs >= 0)` mispredicted across mixed 4/5/6-bit sections) and branchless precomputed unsigned multipliers (`+16 B` object bloat) regressed server `ChunkGen`/`Entity` relative to vanilla C2 (`Entity: 102.0 ms` off vs `119.4–143.0 ms` on). Removed completely.
- **`ClimateRTreeNodeBiomeMixin` (Rejected in Wave 2 ablation):** Inlining 14 primitive `long` bounds (+112 B per node) bloated R-Tree L1/L2 cache footprint and regressed `ChunkGen` (`724.3 ms` off vs `753.5 ms` on). Removed completely; zero-alloc `ClimateRTreeBiomeMixin` retained.
- **`Linker.Option.critical(true)` heap pinning in `NativeBridge` (Replaced in Perfection Cycle):** Caused JEP 423 G1GC Eden region pinning across 10 concurrent worldgen workers (`21` vs `15` Young GCs on the 7-mod stack). Replaced with safepoint-safe off-heap scratch downcalls (`21 → 15` GCs, `+6.9 FPS` on full stack).
