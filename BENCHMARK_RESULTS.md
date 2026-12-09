# BENCHMARK_RESULTS.md — Ferrum Hypernova (`0.1.0-alpha.1`)

All results below are clean, unattended measurements captured on an idle machine. Earlier runs contaminated by Roblox running in the background were discarded and excluded. Raw JSON snapshots are shipped in `reports/` (`run/reports/` in source checkout).

> **Data-integrity note (ADR-014):** `scripts/summarize-reports.ps1` originally used `[int]($s.Count / 2)` in PowerShell 5.1, where banker's rounding evaluated `[int](1.5) = 2` (reporting the max instead of median for `n=3` groups; `n=5` groups were unaffected because `[int](2.5) = 2`). The script now uses `[int][Math]::Floor($s.Count / 2.0)` with `InvariantCulture`, and **every number below is the exact recomputed median**.

## Test Environment
- **CPU:** AMD Ryzen 5 5600G (6C/12T @ 3.9 GHz, SSE2/AVX/AVX2/FMA/POPCNT)
- **RAM:** 15.89 GiB system memory
- **GPU:** NVIDIA GeForce GTX 1660 SUPER (driver `32.0.16.1088`)
- **OS:** Windows 11 x86-64
- **Java / Rust:** Eclipse Temurin JDK `25.0.5.1+2-LTS` | Rust `1.100.1`
- **Minecraft / Fabric:** Minecraft Java Edition `26.3`, Fabric Loader `0.20.1`, Fabric API `0.168.0+26.3`
- **JVM Flags:** `-Xms2G -Xmx3G -XX:+UseG1GC --enable-native-access=ALL-UNNAMED`
- **Client Options (`run/options.template.txt`, reset before every trial):** `1280×720`, `enableVsync:false`, `maxFps:260`, `renderDistance:16`, `simulationDistance:12`, `fancy`, `biomeBlendRadius:2`, `pauseOnLostFocus:false`, `inactivityFpsLimit:"minimized"`, active `FramerateLimitTracker.onInputReceived()` (`throttle=NONE` verified on all trials).
- **World:** Seed `20260401`, byte-identical world template `run/world_template/ferrum_bench` copied fresh before every client trial; fresh `run/ferrum_bench` before every server benchmark (except explicit `*_reload` persistence runs).
- **Companion Mod Versions (`run/compat_cache/`):** Sodium `0.9.4+mc26.3`, Lithium `0.26.6+mc26.3`, FerriteCore `9.0.0`, Iris `1.12.3+mc26.3`, ImmediatelyFast `1.17.1+26.3`, EntityCulling `1.12.3`.

## 1. Client `flight` Scenario (10s warmup + 25s measured streaming flight, medians)

| Configuration | `n` | Avg FPS `[min..max]` | Med FPS | 1% Low | 0.1% Low | P95 ms | P99 ms | MSPT | Sec Compiled (avg) | Alloc MiB/s | Young GC (ms) | Heap MiB |
|---|---:|---|---:|---:|---:|---:|---:|---:|---|---:|---:|---:|
| **Vanilla** (`passthrough=true`) | 5 | `510.8` `[465.2..526.4]` | `591.6` | `93.9` | `29.3` | `3.89` | `5.73` | `8.91` | `11904 (2.57 ms)` | `660.3` | `22 (375)` | `1277` |
| Ferrum Wave 1 (render only) | 3 | `618.3` `[588.7..622.1]` | `734.3` | `102.5` | `30.7` | `3.10` | `5.29` | `9.00` | `12042 (2.58 ms)` | `604.1` | `20 (354)` | `1665` |
| Ferrum Wave 2 (+world/cache/mem) | 3 | `603.4` `[593.0..609.6]` | `739.4` | `104.8` | `29.8` | `3.32` | `5.33` | `9.02` | `11968 (2.42 ms)` | `526.1` | `20 (360)` | `1430` |
| Ferrum Wave 4 (`critical` FFM) | 5 | `593.4` `[546.8..652.1]` | `721.4` | `101.0` | `30.4` | `3.42` | `5.48` | `8.63` | `11980 (2.61 ms)` | `477.1` | `16 (322)` | `1655` |
| Ferrum Wave 4 (safepoint-safe FFM) | 5 | `573.9` `[557.3..612.0]` | `698.3` | `97.8` | `27.9` | `3.44` | `5.46` | `8.86` | `12011 (2.49 ms)` | `474.2` | `16 (321)` | `1340` |
| Ferrum Wave 5 (`NoiseChunk` + `Xoroshiro`) | 5 | `587.6` `[563.1..606.0]` | `713.6` | `103.0` | `27.3` | `3.41` | `5.43` | `8.63` | `11972 (2.44 ms)` | `421.3` | `14 (310)` | `1587` |
| **Ferrum Wave 5b (RELEASE, Native AVX2)** | **5** | **`588.2` `[572.1..600.2]`** | **`725.6`** | **`104.6`** | **`29.3`** | **`3.42`** | **`5.46`** | **`8.61`** | **`12018 (2.39 ms)`** | **`413.7`** | **`14 (304)`** | **`1397`** |
| **Ferrum Wave 5b (RELEASE, Java fallback)** | **3** | **`593.0` `[585.8..614.7]`** | **`732.3`** | `103.2` | `28.9` | **`3.34`** | **`5.34`** | `8.76` | `11953 (2.40 ms)` | `422.8` | `15 (314)` | `1452` |
| Sodium `0.9.4` only (`passthrough=true`) | 5 | `549.8` `[510.3..580.7]` | `610.2` | `110.1` | `30.6` | `3.19` | `4.84` | `9.53` | — *(Sodium)* | `627.3` | `18 (318)` | `1497` |
| Sodium + Ferrum Wave 4 (`critical` FFM) | 5 | `544.3` `[527.1..578.0]` | `600.2` | `109.8` | `29.4` | `3.28` | `4.87` | `9.48` | — *(Sodium)* | `534.7` | `16 (291)` | `1080` |
| **Sodium + Ferrum Wave 5b (RELEASE)** | **5** | `539.7` `[523.4..570.3]` | `608.4` | `107.9` | `30.2` | `3.36` | `4.93` | **`9.37`** | — *(Sodium)* | **`485.5`** | **`16 (301)`** | **`1149`** |
| 6-Mod Stack only *(no Ferrum)* | 3 | `542.0` `[526.2..559.4]` | `590.2` | `120.8` | `32.9` | `3.16` | `4.76` | `8.14` | — *(Sodium)* | `562.6` | `15 (268)` | `1363` |
| 7-Mod Stack + Ferrum W4 (`critical` FFM) | 3 | `543.9` `[528.3..555.8]` | `595.3` | `112.0` | `31.4` | `3.13` | `4.68` | `8.09` | — *(Sodium)* | `556.5` | `15 (275)` *(max 21)* | `1753` |
| 7-Mod Stack + Ferrum W4 (safepoint-safe) | 3 | `559.5` `[523.8..562.7]` | `624.5` | `117.6` | `32.0` | `3.14` | `4.90` | `8.26` | — *(Sodium)* | `568.6` | `15 (270)` | `1520` |
| **7-Mod Stack + Ferrum Wave 5b (RELEASE)** | **5** | `534.3` `[517.8..558.7]` | `585.5` | `118.9` | `32.4` | `3.23` | `4.78` | `8.29` | — *(Sodium)* | **`506.6`** | **`13 (242)`** | `1382` |

### Key Client `flight` Findings
- **Ferrum Wave 5b vs Vanilla (`n=5`):** **+15.2% Avg FPS** (`510.8 → 588.2`, zero range overlap `[465.2..526.4]` vs `[572.1..600.2]`), **+22.7% Med FPS** (`591.6 → 725.6`), **+11.4% 1% Low** (`93.9 → 104.6`), **-12.1% P95**, **-4.7% P99**, **-3.4% MSPT**, **-7.0% section compile time**, **-37.3% allocation rate** (`660.3 → 413.7 MiB/s`), and **-36.4% Young GCs** (`22 → 14`, `-71 ms` pause).
- **Native AVX2 vs Pure-Java Fallback (Wave 5b):** FPS is statistically tied (`588.2` `n=5` vs `593.0` `n=3`, overlapping ranges). Native AVX2 is slightly ahead on `1% low` (`104.6` vs `103.2`), `0.1% low` (`29.3` vs `28.9`), `MSPT` (`8.61` vs `8.76 ms`), sections compiled (`12,018` vs `11,953`), allocation (`413.7` vs `422.8 MiB/s`), Young GC (`14 (304 ms)` vs `15 (314 ms)`), and heap (`1,397` vs `1,452 MiB`), while `AdaptiveExecutionEngine` reliably keeps `SMALL` on `JAVA_FAST` and routes `LARGE` (88k+ calls/session) to `NATIVE_SIMD` (`~15–19 µs` vs `~51–121 µs`).
- **Sodium + Ferrum Wave 5b (`n=5`):** Average FPS differs within trial-to-trial run variance (`539.7` `[523.4..570.3]` vs `549.8` `[510.3..580.7]`, `MedFPS` `-0.3%` flat at `608.4` vs `610.2`), while Ferrum slashes allocation by **-22.6% (`-141.8 MiB/s`)**, reduces heap by **-23.2% (`-348 MiB`)**, reduces Young GCs from `18 → 16` (`-17 ms`), and lowers MSPT (`9.53 → 9.37 ms`).
- **7-Mod Ecosystem Stack (`Sodium + Lithium + FerriteCore + Iris + ImmediatelyFast + EntityCulling + Ferrum`):** FPS ranges overlap closely (`534.3` `[517.8..558.7]` `n=5` vs `542.0` `[526.2..559.4]` `n=3`, `MedFPS` `-0.8%`), while Ferrum's non-overlapping MC `26.3` `DensityBuffer` pool fixes and zero-alloc `Xoroshiro` paths stack cleanly on top of all 6 mods to cut allocation by **-10.0% (`562.6 → 506.6 MiB/s`)** and Young GCs from **`15 (268 ms)` → `13 (242 ms)`** (`-13.3%` count, `-9.7%` pause time; per-trial counts `[13, 13, 13, 13, 14]`).
- **Inconclusive delta note:** When paired with Sodium (alone or in the 7-mod stack), chunk rendering is fully delegated to Sodium, so the `-1.4%` to `-1.8%` median `AvgFPS` shift falls well inside the `~40–70 FPS` cross-trial spread (`[510..581]` vs `[523..570]`) and is **inconclusive** for peak FPS, while memory allocation and GC reductions are large, repeatable, and consistent across every trial.

## 2. Client `sweep` Scenario (10s warmup + 20s measured 360° camera orbit, medians)

| Configuration | `n` | Avg FPS `[min..max]` | Med FPS | 1% Low | 0.1% Low | P95 ms | P99 ms | MSPT | Sec Compiled (avg) | Alloc MiB/s | Young GC (ms) | Heap MiB |
|---|---:|---|---:|---:|---:|---:|---:|---:|---|---:|---:|---:|
| **Vanilla** (`passthrough=true`) | 5 | `893.8` `[889.5..905.2]` | `1040.6` | `172.7` | `50.3` | `2.10` | `3.19` | `4.85` | `1758 (5.16 ms)` | `379.5` | `9 (137)` | `1253` |
| Ferrum Wave 1 (render only) | 3 | `936.7` `[935.6..941.3]` | `1059.1` | `186.7` | `53.7` | `1.84` | `2.91` | `4.79` | `1782 (5.26 ms)` | `296.2` | `7 (119)` | `1568` |
| Ferrum Wave 4 (`critical` FFM) | 5 | `936.5` `[929.3..938.9]` | `1063.6` | `177.9` | `49.7` | `1.91` | `2.89` | `4.95` | `1706 (4.51 ms)` | `205.4` | `7 (125)` | `833` |
| **Ferrum Wave 5b (RELEASE, Native AVX2)** | **5** | **`937.6` `[906.4..941.7]`** | **`1062.9`** | **`182.8`** | **`51.9`** | **`1.91`** | **`2.79`** | **`4.79`** | **`1701 (4.54 ms)`** | **`182.1`** | **`6 (111)`** | **`947`** |
| Sodium `0.9.4` only (`passthrough=true`) | 5 | `877.1` `[867.0..886.5]` | `1014.8` | `174.3` | `46.1` | `2.04` | `3.22` | `5.26` | — *(Sodium)* | `292.8` | `8 (136)` | `828` |
| Sodium + Ferrum Wave 4 | 5 | `875.0` `[864.4..887.7]` | `1024.8` | `176.5` | `48.6` | `2.07` | `3.20` | `5.32` | — *(Sodium)* | **`246.8`** | **`7 (118)`** | `1207` |

- **Ferrum Wave 5b vs Vanilla `sweep` (`n=5`):** **+4.9% Avg FPS** (zero range overlap), **+5.8% 1% Low** (`172.7 → 182.8`), **+3.2% 0.1% Low** (`50.3 → 51.9`), **-9.0% P95**, **-12.5% P99** (`3.19 → 2.79 ms`), **-12.0% section compile time**, **-52.0% allocation rate** (`379.5 → 182.1 MiB/s`), **-33.3% Young GCs** (`9 → 6`, `-19.0%` pause), **-24.4% heap**.

## 3. Dedicated Server Benchmark (2 warmups + 5 measured trials, seed `20260401`, medians)

Exact checksums matched on **every single run**: `Shapes = 895000`, `BiomeLocal = 1640186`, `BiomeSweep = 799536` (327,680 unique 3D biome coordinates across 5 trials).

| Configuration | ChunkGen ms | Lookup ms | BlkUpd ms | Shapes ms | BiomeLocal ms | BiomeSweep ms | Entity ms | Alloc MiB/trial |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| **Vanilla** (`vanilla_base`) | `700.6` | `7.54` | `77.9` | `208.43` | `20.50` | `13.89` | `101.9` | `639` |
| Ferrum W4 (`ferrum_final_server`) | `720.9` | `4.20` | `82.8` | `35.21` | `8.11` | `7.00` | `73.5` | `339` |
| Ferrum W4 (Java fb) | `756.1` | `4.67` | `78.2` | **`29.59`** | `8.69` | `7.66` | `116.3` | `358` |
| Ferrum W4 (safepoint-safe) | `716.1` | `6.69` | `86.7` | `36.73` | `8.20` | `7.53` | `131.4` | `367` |
| Ferrum Wave 5 (`ferrum_w5_server`) | `736.7` | **`4.07`** | **`75.2`** | `39.29` | `8.38` | `7.13` | `78.3` | **`293`** |
| **Ferrum Wave 5b (`ferrum_w5b_server`)** | `756.0` | `7.97` | `84.4` | **`32.89`** | **`8.29`** | **`7.14`** | `110.0` | **`303`** |
| `lithium + ferritecore + ferrum` (`n=2` compat) | `1057.6` | `5.22` | `135.2` | `228.74` *(Lithium)* | `20.07` *(Lithium)* | `13.63` *(Lithium)* | `92.7` | `506` |

## 4. Multi-Dimension Stress & Save/Reload Suite (`ServerStressSuite`, cold JVM, seed `20260401`)

Workload: `10×10 = 100` Overworld chunks + `5×5 = 25` Nether chunks + `5×5 = 25` End chunks (`150` chunks total), cross-dimension biome cache isolation & immediate re-query after dimension hop, `2,048` cascading block updates (stone/cobblestone/torches) + `16` live power-4.0 TNT explosions, `500` `ArmorStand` entities ticked & collision-swept for `40` ticks (`20,000` entity ticks), and full 3-dimension sentinel save (`server.saveEverything(true, true, true)`) with disk reload verification (`*_reload`).

| Run | OW (100) | Nether (25) | End (25) | Cross-Dim Biome Hash | Expl + 2,048 Updates (cleared) | 500 Ent × 40t | Alloc MiB | GC (ms) | Heap MiB |
|---|---:|---:|---:|---|---:|---:|---:|---:|---:|
| `vanilla_stress` | `3066.4 ms` | `883.5 ms` | `256.8 ms` | `996be3adb12f17ad` | `167.5 ms` (`259`) | `949.2 ms` (`500/500`) | `1197` | `+1 (46)` | `664` |
| **`ferrum_w5b_stress`** | `3292.6 ms` | **`839.7 ms`** | **`212.4 ms`** | **`996be3adb12f17ad`** | **`153.1 ms`** (`257`) | `989.9 ms` (`500/500`) | **`967`** (`-19.2%`) | `+1 (50)` | **`431`** (`-35.1%`) |
| **`ferrum_w5b_stress_reload`** | `877.6 ms` *(disk)* | `89.1 ms` | `77.6 ms` | **`996be3adb12f17ad`** | `160.8 ms` (`251`) | `709.2 ms` (`500/500`) | `449` | **`+0 (0)`** | `690` |
| **`ded_w5b_lithium_ferrite_ferrum`** | **`2912.2 ms`** | **`849.9 ms`** | **`211.0 ms`** | **`996be3adb12f17ad`** | **`158.6 ms`** (`248`) | **`874.7 ms`** (`500/500`) | **`1008`** (`-15.8%`) | `+1 (48)` | **`506`** (`-23.8%`) |

- Cross-dimension biome hash **`996be3adb12f17ad`** matched **bit-for-bit across all 4 separate JVM launches** and all 3 dimensions (`DimBiomeIso=true`).
- `ferrum_w5b_stress_reload` confirmed persisted sentinel blocks (`DIAMOND_BLOCK` in Overworld, `GOLD_BLOCK` in Nether, `EMERALD_BLOCK` in End) after cold server restart.

## 5. Synthetic Noise Microbenchmark (Isolated — Separate from Gameplay)
`PerlinStack 5×49×5×8` (0-ULP verified `Float.floatToRawIntBits` inside `NativeAndNoiseDifferentialTest`):
- Vanilla reference loop: `147.8–152.8 µs`
- Ferrum `JAVA_FAST` (axis tables + flat array): `69.1–71.6 µs` (**2.11×–2.20×** vs Vanilla)
- Ferrum Rust AVX2 (`ferrum_bridge.dll`, non-FMA, safepoint-safe off-heap scratch): **`33.8–36.8 µs`** (**4.02×–4.48×** vs Vanilla, **1.89×–2.08×** vs `JAVA_FAST`)

## 6. Post-Wave-5 JFR Profile Deltas (Client `flight`)
- `PalettedContainer.reencodeContents`: `7.69%` alloc → **eliminated** from top 25.
- `XoroshiroRandomSource.<init>` + `.at(int, int, int)`: `5.40% + 2.01% = 7.41%` alloc → **eliminated** from top 25.
- `LevelRenderer.extractSectionDrawGroups` + `getRenderSectionSlice` + `ChunkSectionLayer.values()`: `3.40% + 3.39% + 1.09% = 7.88%` alloc → **eliminated** from top 25.
- `Climate$TargetPoint.toParameterArray()`: `1.45%` alloc → **eliminated** from top 25.
- `DensityBuffer.<init>(int)`: `11.42%` of `660.3 MiB/s` (`~75 MiB/s`) → `6.69%` of `412.4 MiB/s` (`~27 MiB/s`) in Wave 5, reduced further in Wave 5b by pooling `MultiNoiseBiomeSource`'s 6 climate buffers in `ChunkGenerator.doCreateBiomes` and extending pool idle retention `20 → 100` ticks.
- `GradientNoise.permute(int)` CPU: dropped from `4.40%` → `1.81%` (entire remainder is `SmearedPerlinNoise.addToVolume`).

## 7. Rejected Experiments (Reverted via Ablation)
- **`SimpleBitStorageMemoryMixin`:** Branching/branchless magic-multiplier replacement regressed `Entity` tick time (`102.0 ms` off vs `119.4–143.0 ms` on) due to branch misprediction / `+16 B` field bloat. Deleted.
- **`ClimateRTreeNodeBiomeMixin`:** Flattening 14 `long` parameter bounds inline (`+112 B`/node) regressed `ChunkGen` (`724.3 ms` off vs `753.5 ms` on) from L1/L2 cache bloat. Deleted.
- **`Linker.Option.critical(true)` heap pinning in `NativeBridge`:** Produced `21`-GC JEP 423 Eden-pinning outlier on the 7-mod stack and inflated flight heap by `+315 MiB`. Replaced with safepoint-safe per-thread off-heap scratch buffers (ADR-010).
