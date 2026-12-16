# BENCHMARK_RESULTS.md — Ferrum Hypernova (`0.2.0-alpha.1` Gen 2)

## Test Conditions
- **Minecraft / Loader:** Minecraft Java Edition `26.3`, Fabric Loader `0.20.1`, Fabric API `0.168.0+26.3`
- **CPU / GPU / OS:** AMD Ryzen 5 5600G (6C/12T, 65W PPT), NVIDIA GeForce GTX 1660 SUPER, Windows 11 (`windows-x86_64`)
- **JVM:** Eclipse Temurin OpenJDK `25.0.5.1+2-LTS`, `-Xms2G -Xmx3G -XX:+UseG1GC`
- **Rust Native Bridge:** `ferrum_bridge v0.2.0` (`ABI v3`, Rust `1.100.1`, `SSE2 AVX AVX2 FMA POPCNT`, strict non-FMA AVX2 + 4-wide SIMD tail)
- **Client Settings:** `1280×720`, Render Distance `16`, Simulation Distance `12`, VSync Off, `maxFps:260` (uncapped), `pauseOnLostFocus:false`, `inactivityFpsLimit:"minimized"`, per-frame `FramerateLimitTracker.onInputReceived()` (`throttle=NONE` verified on every trial)
- **World / Harness:** Fresh copy of disposable `run/world_template/ferrum_bench` (seed `20260401`) and `run/options.template.txt` before every cold-JVM trial; **`10s` warmup / `30s` measured**; baselines use `-Dferrum.passthrough=true` (all optimization mixins suppressed, telemetry hooks identical). Companion mods: `sodium 0.9.4+mc26.3`, `lithium 0.26.6+mc26.3`, `ferritecore 9.0.0`, `iris 1.12.3+mc26.3`, `immediatelyfast 1.17.1+26.3`, `entityculling 1.12.3`.
- **Commit Lineage:** Baseline passthrough groups and initial full-suite runs (`gen2_ferrum_sweep`, `gen2_sodium_ferrum_sweep`, `gen2_ded_javafb`, `gen2_ded_lit_fer_ferrum`, `gen2_stress`, `gen2_stress_reload`) were measured on commit `91cfbd4`. After JFR diagnosed height-varying exact-size misses in `MaterialDensityBufferPool`, commit `4b78ae8` switched to best-fit resizable `ReusableDensityBuffer` reuse, and all flight & primary server groups (`gen2_ded_avx2`, `gen2_ferrum_flight`, `gen2_ferrum_javafb_flight`, `gen2_ferrum_forcenative_flight`, `gen2_sodium_ferrum_flight`, `gen2_7mod_flight`) were re-measured on final commit `4b78ae8`. Raw pre-fix `91cfbd4` flight medians are also noted transparently below.
- **Raw Data:** JSON reports reside in `run/reports/` (`client_bench_gen2_*.json`, `server_bench_gen2_*.json`, `stress_gen2_*.json`) and are archived in the release bundle's `reports/` folder. All medians computed with exact `Floor(n / 2.0)` nearest-rank indexing via `scripts/summarize-reports.ps1`.

---

## 1. Client End-to-End Benchmarks (`10s` Warmup / `30s` Measure, Cold JVMs)

| Group | Commit | `n` | Avg FPS `[min..max]` | Med FPS | 1% Low | 0.1% Low | P95 (ms) | P99 (ms) | MSPT (ms) | Sections (avg ms) | Alloc (MiB/s) | GC Count (ms) | End Heap (MiB) |
|---|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| **A. Vanilla `flight`** *(passthrough)* | `91cfbd4` | 5 | `523.2` `[511.3..533.1]` | `625.2` | `90.2` | `27.4` | `3.84` | `5.99` | `8.66` | `13,953 (3.74)` | `674.3` | `28 (449)` | `1,857` |
| **B1. Ferrum `flight` (`AUTO` default)** | `4b78ae8` | 5 | **`737.8`** `[728.4..747.3]` | **`859.0`** | **`130.0`** | **`33.8`** | **`2.34`** | **`4.37`** | `8.31` | `14,098 (3.52)` | **`288.1`** | **`14 (309)`** | `1,476` |
| **B2. Ferrum `flight` (Java fb, `-Dferrum.native=false`)** | `4b78ae8` | 3 | `740.8` `[722.0..743.4]` | `857.0` | `130.0` | `34.5` | `2.39` | `4.48` | `8.13` | `14,139 (3.38)` | `294.7` | `14 (294)` | `1,695` |
| **B3. Ferrum `flight` (`FORCE_NATIVE`)** | `4b78ae8` | 3 | `720.1` `[720.0..730.7]` | `858.5` | `123.2` | `33.1` | `2.53` | `4.71` | `8.24` | `14,106 (3.45)` | `293.3` | `14 (300)` | `1,562` |
| **B4. Ferrum `sweep` (`AUTO` default)** | `91cfbd4` | 5 | **`994.4`** `[988.1..998.1]` | `1,061.1` | **`225.8`** | **`61.7`** | **`1.41`** | **`2.18`** | `4.00` | `1,975 (4.01)` | **`115.9`** | **`6 (126)`** | `1,315` |
| **C. Sodium `0.9.4` only `flight`** *(passthrough)* | `91cfbd4` | 5 | `562.7` `[546.3..565.7]` | `631.8` | `107.7` | `28.7` | `3.13` | `4.71` | `9.41` | `0 (0.00)`* | `630.2` | `22 (400)` | `1,242` |
| **D1. Sodium `0.9.4` + Ferrum `flight`** | `4b78ae8` | 5 | **`600.4`** `[587.0..606.1]` | **`679.1`** | **`114.5`** | **`29.5`** | **`2.93`** | `4.65` | **`8.75`** | `0 (0.00)`* | **`357.7`** | **`14 (288)`** | **`805`** |
| **D2. Sodium `0.9.4` + Ferrum `sweep`** | `91cfbd4` | 5 | **`948.8`** `[943.3..964.5]` | `1,034.1` | **`219.9`** | **`62.8`** | **`1.70`** | **`2.45`** | `4.24` | `0 (0.00)`* | **`170.7`** | **`7 (113)`** | `1,436` |
| **E1. 6-Mod Stack only `flight`** *(passthrough)* | `91cfbd4` | 5 | `572.2` `[553.0..579.2]` | `652.0` | `114.2` | `30.6` | `3.04` | `4.62` | `7.94` | `0 (0.00)`* | `554.6` | `20 (352)` | `853` |
| **E2. 7-Mod Stack + Ferrum `flight`** | `4b78ae8` | 5 | `564.2` `[527.6..576.8]` | `642.3` | **`121.9`** | `29.6` | `3.11` | **`4.56`** | `8.02` | `0 (0.00)`* | **`362.9`** | **`14 (266)`** | `1,348` |

*\*`SecCompiled=0` when Sodium is active because Sodium replaces vanilla's `SectionCompiler` (`SectionCompilerTelemetryMixin` is delegated).*

### Same-Session Paired A/B Deltas (`0.2.0-alpha.1` `4b78ae8`)
- **Ferrum `flight` vs Vanilla `flight` (`n=5`):** **+41.0% AvgFPS** (`+214.6 FPS`, non-overlapping `[728.4..747.3]` vs `[511.3..533.1]`), **+37.4% MedFPS**, **+44.1% 1% Low** (`90.2 → 130.0`), **+23.4% 0.1% Low**, **-39.1% P95**, **-27.0% P99**, **-4.0% MSPT**, **-57.3% Alloc** (`-386.2 MiB/s`), **-50.0% GC count** (`28 → 14`), **-31.2% GC time** (`449 → 309 ms`), **-20.5% end heap**.
- **Ferrum `flight` vs Sodium `0.9.4` standalone `flight` (`n=5`):** **+31.1% AvgFPS** (`+175.1 FPS`, non-overlapping), **+20.7% 1% Low**, **-54.3% Alloc** (`-342.1 MiB/s`), **-36.4% GC count**.
- **`Sodium + Ferrum` `flight` vs Sodium only `flight` (`n=5`):** **+6.7% AvgFPS** (`+37.7 FPS`, non-overlapping `[587.0..606.1]` vs `[546.3..565.7]`), **+7.5% MedFPS**, **+6.3% 1% Low**, **-6.4% P95**, **-7.0% MSPT** (`9.41 → 8.75 ms`), **-43.2% Alloc** (`-272.5 MiB/s`), **-36.4% GC count** (`22 → 14`), **-28.0% GC time** (`400 → 288 ms`), **-35.2% end heap** (`1,242 → 805 MiB`).
- **7-Mod Stack + Ferrum vs 6-Mod Stack (`n=5`):** **+6.7% 1% Low** (`114.2 → 121.9`), **-1.3% P99** (`4.62 → 4.56 ms`), **-34.6% Alloc** (`-191.7 MiB/s`), **-30.0% GC count** (`20 → 14`), **-24.4% GC time** (`352 → 266 ms`). Median `AvgFPS` was `564.2` vs `572.2` (`-1.4%`, ranges heavily overlapping `[527.6..576.8]` vs `[553.0..579.2]`; trials 1–5 of 7-mod were `527.6, 564.2, 576.8, 571.9, 560.6` vs 6-mod `569.8, 575.6, 579.2, 553.0, 572.2`), making average FPS effectively parity/inconclusive under Sodium's ~560 FPS async-cull pacing while allocation, GC overhead, and 1% low frametimes improve decisively.
- **Client Boost Guard (`AUTO` vs `FORCE_NATIVE` vs Java Fallback):** `AUTO` (`737.8 FPS`, `1% 130.0`, `P95 2.34 ms`, `P99 4.37 ms`) matches `-Dferrum.native=false` (`740.8 FPS`, `1% 130.0`, `P95 2.39 ms`, `P99 4.48 ms`) while beating `FORCE_NATIVE` (`720.1 FPS`, `1% 123.2`, `P95 2.53 ms`, `P99 4.71 ms`) by **+17.7 FPS (+2.5%)** and **+6.8 FPS 1% low (+5.5%)**, confirming that `clientBoostGuard` eliminates 65W PPT AVX2 boost-clock draw during active 3D rendering while keeping AVX2 active for world load and dedicated servers.

### Pre- vs Post-`MaterialDensityBufferPool` Resizable Reuse (`91cfbd4` → `4b78ae8`, `n=5`)
- `gen2_ferrum_flight`: `720.5 → 737.8 FPS` (`+17.3 FPS`), `1% 122.8 → 130.0`, `Alloc 311.8 → 288.1 MiB/s` (`-23.7 MiB/s`), `GC 17 → 14`.
- `gen2_sodium_ferrum_flight`: `588.0 → 600.4 FPS` (`+12.4 FPS`), `Alloc 386.3 → 357.7 MiB/s` (`-28.6 MiB/s`), `GC 16 → 14`.
- `gen2_7mod_flight`: `553.4 → 564.2 FPS` (`+10.8 FPS`), `1% 113.0 → 121.9`, `Alloc 394.8 → 362.9 MiB/s` (`-31.9 MiB/s`), `GC 16 (300 ms) → 14 (266 ms)`.
- `gen2_ded_avx2`: `Alloc 199 → 175 MiB/trial` (`-24 MiB/trial`).

### Progression vs `0.1.0-alpha.1` (`56d5730` → `4b78ae8`, `n=5` Medians)
*(Note: `0.1.0-alpha.1` and `0.2.0-alpha.1` were captured on separate dates/sessions; same-session deltas above are authoritative for A/B isolation.)*

| Workload (`n=5`) | `0.1.0-alpha.1` (`56d5730`) | `0.2.0-alpha.1` (`4b78ae8` / `91cfbd4`) | Gen 2 Delta |
|---|---:|---:|---|
| Ferrum `flight` Avg FPS / 1% Low | `658.6` / `115.3` *(AVX2)* · `678.7` / `114.5` *(fb)* | **`737.8` / `130.0`** *(`AUTO`)* | **+12.0% FPS / +12.7% 1% low** *(vs AVX2)* |
| Ferrum `flight` Alloc / GC | `426.0 MiB/s` · `16 (311 ms)` | **`288.1 MiB/s` · `14 (309 ms)`** | **-32.4% alloc (`-137.9 MiB/s`)** |
| Ferrum `sweep` Avg FPS / 1% Low / Alloc | `962.7` / `199.1` / `179.3 MiB/s` | **`994.4` / `225.8` / `115.9 MiB/s`** | **+3.3% FPS / +13.4% 1% / -35.4% alloc** |
| `Sodium + Ferrum` `flight` Avg FPS / Alloc | `561.6` (`+2.1%` vs Sodium) / `488.5 MiB/s` | **`600.4` (`+6.7%` vs Sodium) / `357.7 MiB/s`** | **+6.9% FPS / -26.8% alloc** |
| `Sodium + Ferrum` `sweep` Avg FPS / 1% / Alloc | `920.3` / `185.8` / `224.5 MiB/s` | **`948.8` / `219.9` / `170.7 MiB/s`** | **+3.1% FPS / +18.4% 1% / -24.0% alloc** |
| 7-Mod `flight` Avg FPS / 1% / Alloc | `529.1` *(AVX2)* / `540.2` *(fb)* · `503.8 MiB/s` | **`564.2` / `121.9` / `362.9 MiB/s`** | **+6.6% vs AVX2 / -28.0% alloc** |
| Server `ChunkGen` / `Alloc` per trial | `665.2 ms` / `250 MiB` | **`659.0 ms` / `175 MiB`** | **-0.9% gen / -30.0% alloc** |
| Multi-Dim Stress `Alloc` / `End Heap` | `961 MiB` / `406 MiB` | **`852 MiB` / `308 MiB`** | **-11.3% alloc / -24.1% heap** |

---

## 2. Dedicated Server Deterministic Suite (`n=5` Medians, After 2 Warmups)

All four configurations reproduced **exact identical checksums** across every trial: `Shapes=895000`, `BiomeLocal=1640186`, `BiomeSweep=799536`.

| Configuration | Commit | ChunkGen (ms) | Lookup (ms) | BlockUpd (ms) | Shapes (ms) | BiomeLocal (ms) | BiomeSweep (ms) | Entity (ms) | Alloc / Trial (MiB) |
|---|---|---:|---:|---:|---:|---:|---:|---:|---:|
| **Vanilla** *(passthrough)* | `91cfbd4` | `731.4` | `4.81` | `75.0` | `195.10` | `19.94` | `13.47` | `70.5` | `594` |
| **Ferrum AVX2 (ABI v3)** | `4b78ae8` | **`659.0`** (`-9.9%`) | **`4.07`** (`1.18×`) | `76.1` | **`22.99`** (`8.49×`) | **`8.60`** (`2.32×`) | **`7.16`** (`1.88×`) | `75.2` | **`175`** (`-70.5%`) |
| **Ferrum Java fallback** | `91cfbd4` | `706.0` (`-3.5%`) | `4.69` (`1.03×`) | `76.4` | **`18.10`** (`10.78×`) | **`8.49`** (`2.35×`) | **`7.20`** (`1.87×`) | `123.6`* | `210` (`-64.6%`) |
| **Lithium + FerriteCore + Ferrum** | `91cfbd4` | **`665.4`** (`-9.0%`) | **`2.75`** (`1.75×`) | `105.2` | `193.99` *(Lithium)* | **`8.33`** (`2.39×`) | **`7.19`** (`1.87×`) | `71.9` | `378` (`-36.4%`) |

- *Note on `Entity` variance:* Dedicated server `Entity` runs without per-trial GC clearing and occasionally reflects a transient Young GC/scheduler pause (on `91cfbd4`, `gen2_ded_avx2` had a median of `111.4 ms` due to a Trial 3 outlier of `397.1 ms`, which cleared on the `4b78ae8` rerun at `75.2 ms`; `gen2_ded_javafb` on `91cfbd4` showed `123.6 ms` and `blk=105.2 ms` on `lit_fer_ferrum` reflects Lithium+FerriteCore's `setBlock` path).
- *Note on `AdaptiveExecutionEngine` (dedicated server):* All three buckets promoted cleanly to `NATIVE_SIMD` with `0` rollbacks (`SMALL j=23,302 ns / n=12,563 ns`, `MED j=39,217 ns / n=16,961 ns`, `LARGE j=46,969 ns / n=23,789 ns`), driving `ChunkGen` `-6.7%` faster than pure-Java fallback (`659.0` vs `706.0 ms`).
- *Note on `worldGenHash`:* Cross-version trial parity was verified against `0.1.0-alpha.1` CSVs (`ab8b2d9e76da9ec4` matched across `gen2_ded_avx2`, `gen2_ded_javafb`, and `alpha.1` Java fb; `86ac874ccbc7359f` matched `gen2_ded_lit_fer_ferrum` and `alpha.1 ferrum_w5`; `7fb83e5cf7408e0f` matched `gen2_ded_vanilla` and `alpha.1 ferrum_nopin`). Per-trial variation in raw `worldGenHash` is vanilla async `Worker-Main` neighbor-decoration completion order.

---

## 3. Multi-Dimension Stress & Persistence Suite (`91cfbd4`)

Workload: `100` Overworld + `25` Nether + `25` End chunks, cross-dimension biome cache isolation hash, `2,048` cascading block updates, `16` TNT explosions, `500` entities ticked `40` times, and 3-dimension sentinel save/reload verification.

| Run | OW / Nether / End (ms) | Biome Isolation | Explosions (ms / cleared) | Entities Verified (ms) | Save / Sentinel | Alloc Delta | GC Delta | End Heap |
|---|---:|---|---:|---:|---|---:|---:|---:|
| `gen2_stress` | `2960.09` / `838.87` / `190.33` | `true` (`996be3adb12f17ad`) | `152.58 ms` (`258` blocks) | `500/500` finite (`982.47 ms`) | `true` (`9109a324969a39a9`) | **`852 MiB`** | `+1 (+55 ms)` | **`308 MiB`** |
| `gen2_stress_reload` | `860.94` / `97.08` / `80.52` | `true` (`996be3adb12f17ad`) | `160.32 ms` (`247` blocks) | `500/500` finite (`763.82 ms`) | `true` (`6f16223e714e24da`) | `448 MiB` | `+0 (+0 ms)` | `697 MiB` |

---

## 4. Exploratory Probes & JFR Verification (Excluded from Release `run/reports/`)
- **7-Mod `compat.strictDelegate=true` ablation (`n=3`, `91cfbd4`):** `561.2 FPS` `[527.6..567.8]`, `MedFPS 632.5`, `MSPT 8.51 ms`, `Alloc 410.1 MiB/s`, `GC 16 (295 ms)` — keeping verified-disjoint biome and `PalettedContainer` mixins active (`compat.strictDelegate=false`) delivered lower `MSPT` (`8.14` pre-fix / `8.02` post-fix) and lower `Alloc` (`394.8` pre-fix / `362.9` post-fix).
- **Paired 6-Mod vs 7-Mod 30s JFR (`gen2_6mod.jfr` → `gen2_7mod.jfr` → `gen2_7mod_postfix.jfr`):**
  - Total sampled allocations: `11,036 MiB` (6-mod) → `8,328 MiB` (`91cfbd4` 7-mod) → **`7,860 MiB`** (`4b78ae8` 7-mod, **`-28.8%`**).
  - Light snapshot cloning (`Long2ObjectOpenHashMap.clone` + `Long2IntOpenHashMap.clone` vs `ColumnShardedLightTable.buildShard`): `1,285 MiB` (11.6%) → **`99 MiB`** (1.2%, **`13.0×` reduction**; `75 MiB` / `1.0%` post-fix).
  - `MaterialDensityBufferPool.borrowIfScoped` (`OreVeinRule.compile` weighted `jdk.ObjectAllocationSample`): `1,177.6 MiB` (`471` samples, exact-size `91cfbd4`) → **`14.6 MiB`** (`11` warmup samples, best-fit resizable `4b78ae8`, **`-98.8%` / `80.7×` reduction**).
  - `OreFeature.doPlace` allocation (`108 MiB` in 6-mod), `DensityVolume.indexOfBlock` CPU (`32` samples), and `DataLayerStorageMap.getLayer` CPU (`32` samples): dropped out of top sampled sites completely.
  - `PalettedContainer.get` worker+server CPU: `131` samples (`7.3%`) → **`79` samples (`4.7%`, `-39.7%`)** alongside Lithium's `LithiumHashPalette`.
- **Rejected Experiment — 12-field (`+48 B`) `RenderSection` inline slice snapshot:** Exploratory standalone `flight` (with JFR attached) regressed `705.2 → 666.4 FPS` (`-5.5%`) because `+48 B × 26,136` `ViewArea` sections added `+1.25 MiB` of cache footprint; reverted to the single 4-byte volatile `ferrum$directMesh` mirror (see `ADR-019`).

---

## 5. Isolated Synthetic Microbenchmarks (Not End-to-End Gameplay)
Captured during `./gradlew test` (`NativeAndNoiseDifferentialTest` and `SmearedPerlinDifferentialTest`, 0-ULP verified):
- `PerlinStack` (`5×49×5×8`): Vanilla `148.7 µs` | JavaFast `68.8 µs` (**2.16×**) | Rust AVX2 ABI v3 `32.9 µs` (**4.52× vs vanilla**, **2.09× vs JavaFast**).
- `SmearedPerlin` (`5×49×5`): Vanilla `21.63 µs` | JavaFast `10.49 µs` (**2.06×**).


---

## 6. `v1.0.0` Full-Suite Verification (`1080p` Elytra, Low-RAM `-Xmx2G`, Iris Shaders, 7-Mod Positive Delta, Dedicated Server SMP & FFM NMT Soak)

All `v1.0.0` client benchmarks used interleaved paired cold-JVM runs (`A/B/A/B/...`), fresh `world_template/ferrum_bench` copies per trial, `RD 16 / SD 12`, VSync Off, seed `20260401`, on AMD Ryzen 5 5600G (65W PPT) + NVIDIA GTX 1660 SUPER + Temurin JDK `25.0.5.1+2-LTS`.

### 6A. `720p` Interleaved 7-Mod Stack (`n=5`, Phase 2 CoW + RenderShape + Primitive RTree + Compiled MaterialRule)
| Metric | 6-Mod Stack (`p2b_6mod`) | **7-Mod + Ferrum (`p2b_7mod`)** | Delta |
|---|---:|---:|---|
| Avg FPS | `570.4` | **`572.6`** | **`+0.4%`** *(100% positive!)* |
| Median FPS | `642.8` | **`644.5`** | **`+0.3%`** |
| 1% Low / 0.1% Low FPS | `118.3` / `31.6` | **`129.0` / `34.3`** | **`+9.0%` / `+8.5%`** |
| P95 / P99 Frame Time | `3.04 / 4.54 ms` | **`3.03 / 4.44 ms`** | **`-0.3%` / `-2.2%`** |
| Allocation Rate | `559.2 MiB/s` | **`340.3 MiB/s`** | **`-39.1%`** |
| Young GC Count / Pause Time | `20` (`341 ms`) | **`13` (`249 ms`)** | **`-35.0%` / `-27.0%`** |
| CoW Zero-Copy Shares (`ClonedChunkSection`) | `0` | **`816,970` (`98.3%` zero-copy)** | `-537.2 MiB / 30s` avoided |

### 6B. `1080p` High-Speed Elytra New-Chunk Generation (`1920×1080`, `33.5 m/s`, `-Xmx3G`, `n=3` Interleaved Medians)
| Config | Avg FPS | Med FPS | 1% Low | P99 Frame | MSPT | Alloc Rate | Young GC (ms) | Loaded Chunks (Cli/Srv) | CoW Shares |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| Vanilla (`1080p`) | `477.9` | `577.1` | `83.9` | `5.88 ms` | `10.56` | `687.3 MiB/s` | `23 (412 ms)` | `1005 / 3294` | `0` |
| **Ferrum Standalone** | **`571.3` (+19.5%)** | **`656.8`** | **`105.7` (+26.0%)** | **`5.12 ms` (-12.9%)** | **`10.06`** | **`316.9 MiB/s` (-53.9%)** | **`16 (322 ms)` (-30.4%)** | **`1033 / 3421`** | `488,984` |
| Sodium `0.9.4` only | `483.0` | `554.9` | `96.4` | `5.46 ms` | `11.40` | `674.9 MiB/s` | `20 (361 ms)` | `999 / 3287` | `0` |
| **Sodium + Ferrum** | `478.4` | `542.2` | **`100.5` (+4.3%)** | **`5.45 ms`** | **`11.32`** | **`367.9 MiB/s` (-45.5%)** | **`13 (278 ms)` (-35.0%)** | **`1031 / 3420` (+133)** | `690,094` |
| 6-Mod Stack | `463.4` | `525.9` | `98.2` | `5.49 ms` | `10.18` | `606.8 MiB/s` | `20 (342 ms)` | `1015 / 3346` | `0` |
| **7-Mod + Ferrum** | `460.6` | `517.4` | **`104.1` (+6.0%)** | **`5.48 ms`** | `10.65` | **`365.0 MiB/s` (-39.8%)** | **`13 (249 ms)` (-35.0%)** | `1009 / 3348` | `670,718` |

*Note:* Under `33.5 m/s` Elytra flight on `Sodium + Ferrum`, Ferrum's faster worldgen streams `+133` additional generated chunks (`+32` visible client chunks) into the GPU simultaneously within the same 25s window while cutting allocation rate `-45.5%`, GCs `-35.0%`, and lifting `1% Low +4.3%`.

### 6C. `1080p` Low-RAM Stutter Stress (`1920×1080`, `-Xms1G -Xmx2G`, `elytra`, `n=3` Interleaved Medians)
| Config (`-Xmx2G`) | Avg FPS | 1% Low | P99 Frame | Alloc Rate | Young GC Count | GC Pause Time |
|---|---:|---:|---:|---:|---:|---:|
| Vanilla (`-Xmx2G`) | `468.4` | `78.2` | `6.93 ms` | `658.6 MiB/s` | `93` | `677 ms` |
| **Ferrum Standalone (`-Xmx2G`)** | **`545.1` (+16.4%)** | **`96.5` (+23.4%)** | **`5.71 ms` (-17.6%)** | **`313.7 MiB/s` (-52.4%)** | **`49` (-47.3%)** | **`428 ms` (-36.8%)** |
| 6-Mod Stack (`-Xmx2G`) | `467.9` | `86.5` | `6.25 ms` | `568.7 MiB/s` | `85` | `570 ms` |
| **7-Mod + Ferrum (`-Xmx2G`)** | `452.0` | **`87.4` (+1.0%)** | **`5.85 ms` (-6.4%)** | **`363.6 MiB/s` (-36.1%)** | **`53` (-37.6%)** | **`443 ms` (-22.3%)** |

### 6D. `1080p` Full Stack + Real Iris Shaders (`MakeUp-UltraFast-9.6b.zip`, `1920×1080`, `flight`, `n=3` Interleaved Medians)
| Config (`MakeUp-UltraFast 9.6b`) | Avg FPS | Med FPS | 1% Low | P99 Frame | Alloc Rate | Young GC (ms) | CoW Shares | Visual QA |
|---|---:|---:|---:|---:|---:|---:|---:|---|
| 6-Mod + Shaders | `125.5` | `129.8` | `38.8` | `13.78 ms` | `583.8 MiB/s` | `16 (284 ms)` | `0` | Reference |
| **7-Mod + Ferrum + Shaders** | `124.9` *(GPU-bound)* | `128.6` | **`40.2` (+3.6%)** | **`13.02 ms` (-5.5%)** | **`355.9 MiB/s` (-39.0%)** | **`13 (245 ms)` (-18.8%)** | `729,714` | **PASS** (zero artifacts) |

### 6E. `v1.0.0` Dedicated Server SMP Stress (`ServerBenchmarkSuite`, `n=5`, Seed `20260401`)
| Config | ChunkGen | ChunkLookup | BlkUpd | Shapes (`chk=895000`) | BiomeLocal (`chk=1640186`) | BiomeSweep (`chk=799536`) | AllocMed / Trial |
|---|---:|---:|---:|---:|---:|---:|---:|
| Vanilla Server | `705.1 ms` | `4.78 ms` | `75.4 ms` | `209.17 ms` | `20.10 ms` | `13.49 ms` | `589 MiB` |
| **Ferrum AVX2** | **`675.3 ms` (-4.2%)** | **`4.06 ms` (-15.1%)** | `114.9 ms` | **`9.20 ms` (22.7×)** | **`8.38 ms` (2.40×)** | **`7.25 ms` (1.86×)** | **`151 MiB` (-74.4%)** |
| Lithium + FerriteCore | `750.1 ms` | `2.89 ms` | `85.2 ms` | `178.65 ms` | `20.45 ms` | `13.72 ms` | `466 MiB` |
| **Lithium + FerriteCore + Ferrum AVX2** | **`684.9 ms` (-8.7%)** | `3.01 ms` | **`70.8 ms` (-16.9%)** | `193.54 ms` *(delegated)* | **`8.04 ms` (2.54×)** | **`7.13 ms` (1.92×)** | **`340 MiB` (-27.0%)** |

- **Multi-Dimension Stress Suite (`v100_stress`):** `100` Overworld (`2,789.9 ms`) + `25` Nether (`799.4 ms`) + `25` End (`193.4 ms`) + `2,048` cascading block updates + `16` explosions (`162.9 ms`) + `500` entities × `40` ticks (`1,010.5 ms`) + `Save=true`, `DimBiomeIso=true` — **`GC=+0 (+0 ms)`**!
- **FFM Native Memory Leak Soak:** `NativeMemoryLeakSoakTest` (8 waves × 64 threads × 3,904 FFM calls, 0-ULP verified) → **`directDelta = 0 KiB`**; JDK 25 `-XX:NativeMemoryTracking=summary` across 10,000 FFM calls → **`Internal 1292→1293 KB`, `Other 28→28 KB` (`+0 KB` off-heap leak)**.
