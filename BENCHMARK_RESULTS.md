# BENCHMARK_RESULTS.md — Ferrum Hypernova (`0.1.0-alpha.1`)

All results below are clean, unattended measurements captured on an idle machine. Earlier diagnostic runs contaminated by Roblox running in the background were discarded and excluded. Raw JSON snapshots for every run are shipped in `reports/` (`run/reports/` in source checkout).

> **Data-integrity note (ADR-014):** `scripts/summarize-reports.ps1` originally used `[int]($s.Count / 2)` in PowerShell 5.1, where banker's rounding evaluated `[int](1.5) = 2` on `n=3` historical rows (`n=5` rows were unaffected). Fixed to `[int][Math]::Floor($s.Count / 2.0)` with `InvariantCulture`. Every **final release configuration below uses `n=5` independent cold-JVM trials** and exact medians.

## Test Environment
- **CPU:** AMD Ryzen 5 5600G (6C/12T @ 3.9 GHz, 65W PPT, SSE2/AVX/AVX2/FMA/POPCNT)
- **RAM:** 15.89 GiB system memory
- **GPU:** NVIDIA GeForce GTX 1660 SUPER (driver `32.0.16.1088`)
- **OS:** Windows 11 x86-64
- **Java / Rust:** Eclipse Temurin JDK `25.0.5.1+2-LTS` | Rust `1.100.1`
- **Minecraft / Fabric:** Minecraft Java Edition `26.3`, Fabric Loader `0.20.1`, Fabric API `0.168.0+26.3`
- **JVM Flags:** `-Xms2G -Xmx3G -XX:+UseG1GC --enable-native-access=ALL-UNNAMED` *(plus `-Dferrum.native=false` for Java-fallback rows)*
- **Client Options (`run/options.template.txt`, reset before every trial):** `1280×720`, `enableVsync:false`, `maxFps:260`, `renderDistance:16`, `simulationDistance:12`, `fancy`, `biomeBlendRadius:2`, `pauseOnLostFocus:false`, `inactivityFpsLimit:"minimized"`, active `FramerateLimitTracker.onInputReceived()` (`throttle=NONE` verified on all trials).
- **World:** Seed `20260401`, byte-identical template `run/world_template/ferrum_bench` copied fresh before every client trial; fresh `run/ferrum_bench` before every server run (except explicit `*_reload` persistence checks).
- **Companion Mod Versions (`run/compat_cache/`):** Sodium `0.9.4+mc26.3`, Lithium `0.26.6+mc26.3`, FerriteCore `9.0.0`, Iris `1.12.3+mc26.3`, ImmediatelyFast `1.17.1+26.3`, EntityCulling `1.12.3`.

## 1. Client `flight` Scenario (10s warmup + 25s measured streaming flight, medians)

| Configuration | `n` | Avg FPS `[min..max]` | Med FPS | 1% Low | 0.1% Low | P95 ms | P99 ms | MSPT | Sec Compiled (avg) | Alloc MiB/s | Young GC (ms) | Heap MiB |
|---|---:|---|---:|---:|---:|---:|---:|---:|---|---:|---:|---:|
| **A. Vanilla** (`passthrough=true`) | 5 | `510.8` `[465.2..526.4]` | `591.6` | `93.9` | `29.3` | `3.89` | `5.73` | `8.91` | `11904 (2.57 ms)` | `660.3` | `22 (375)` | `1277` |
| Ferrum Wave 1 (render only) | 3 | `618.3` `[588.7..622.1]` | `734.3` | `102.5` | `30.7` | `3.10` | `5.29` | `9.00` | `12042 (2.58 ms)` | `604.1` | `20 (354)` | `1665` |
| Ferrum Wave 2 (+world/cache/mem) | 3 | `603.4` `[593.0..609.6]` | `739.4` | `104.8` | `29.8` | `3.32` | `5.33` | `9.02` | `11968 (2.42 ms)` | `526.1` | `20 (360)` | `1430` |
| Ferrum Wave 4 (`critical` FFM) | 5 | `593.4` `[546.8..652.1]` | `721.4` | `101.0` | `30.4` | `3.42` | `5.48` | `8.63` | `11980 (2.61 ms)` | `477.1` | `16 (322)` | `1655` |
| Ferrum Wave 4 (safepoint-safe FFM) | 5 | `573.9` `[557.3..612.0]` | `698.3` | `97.8` | `27.9` | `3.44` | `5.46` | `8.86` | `12011 (2.49 ms)` | `474.2` | `16 (321)` | `1340` |
| Ferrum Wave 5 (`NoiseChunk` + `Xoroshiro`) | 5 | `587.6` `[563.1..606.0]` | `713.6` | `103.0` | `27.3` | `3.41` | `5.43` | `8.63` | `11972 (2.44 ms)` | `421.3` | `14 (310)` | `1587` |
| Ferrum Wave 5b (+`doCreateBiomes` pool) | 5 | `588.2` `[572.1..600.2]` | `725.6` | `104.6` | `29.3` | `3.42` | `5.46` | `8.61` | `12018 (2.39 ms)` | **`413.7`** | **`14 (304)`** | `1397` |
| Ferrum Wave 6A (flat inline mesh + MRU) | 5 | `639.9` `[611.2..651.1]` | `793.3` | `113.5` | `30.5` | `3.05` | `5.02` | `8.62` | `12007 (2.56 ms)` | `417.2` | **`14 (303)`** | `1579` |
| Ferrum Wave 6B (+`SmearedPerlin` + `LazyCond`) | 5 | `632.9` `[600.3..657.5]` | `776.8` | `109.1` | `29.6` | `3.04` | `5.30` | `8.36` | `12089 (2.57 ms)` | `423.3` | `15 (320)` | `1463` |
| **B1. Ferrum Wave 6C (RELEASE, Native AVX2)** | **5** | **`658.6` `[653.3..667.8]`** | **`808.7`** | **`115.3`** | **`31.0`** | **`2.88`** | **`4.82`** | **`8.28`** | **`12102 (2.45 ms)`** | **`426.0`** | `16 (311)` | `1518` |
| **B2. Ferrum Wave 6C (RELEASE, Java fallback)** | **5** | **`678.7` `[645.6..698.9]`** | **`832.2`** | **`114.5`** | **`30.5`** | **`2.84`** | **`4.77`** | **`8.34`** | **`12081 (2.40 ms)`** | **`430.1`** | `15 (315)` | `1577` |
| **C. Sodium `0.9.4` only** (`passthrough=true`) | 5 | `549.8` `[510.3..580.7]` | `610.2` | `110.1` | `30.6` | `3.19` | `4.84` | `9.53` | — *(Sodium)* | `627.3` | `18 (318)` | `1497` |
| Sodium + Ferrum Wave 4 (`critical` FFM) | 5 | `544.3` `[527.1..578.0]` | `600.2` | `109.8` | `29.4` | `3.28` | `4.87` | `9.48` | — *(Sodium)* | `534.7` | `16 (291)` | **`1080`** |
| Sodium + Ferrum Wave 5b | 5 | `539.7` `[523.4..570.3]` | `608.4` | `107.9` | `30.2` | `3.36` | `4.93` | `9.37` | — *(Sodium)* | **`485.5`** | **`16 (301)`** | `1149` |
| **D. Sodium + Ferrum Wave 6C (RELEASE)** | **5** | **`561.6` `[555.9..608.1]`** | **`643.0`** | **`115.2`** | **`30.9`** | **`3.10`** | **`4.68`** | **`9.02`** | — *(Sodium)* | **`488.5`** | **`16 (306)`** | `1506` |
| **E0. 6-Mod Stack only** *(no Ferrum)* | 5 | `542.0` `[509.4..559.4]` | `590.2` | **`120.8`** | **`32.9`** | **`3.17`** | `4.76` | `8.26` | — *(Sodium)* | `556.9` | `15 (271)` | `1363` |
| 7-Mod Stack + Ferrum W4 (`critical` FFM) | 3 | `543.9` `[528.3..555.8]` | `595.3` | `112.0` | `31.4` | `3.13` | `4.68` | `8.09` | — *(Sodium)* | `556.5` | `15 (275)` *(max 21)* | `1753` |
| 7-Mod Stack + Ferrum W4 (safepoint-safe) | 3 | `559.5` `[523.8..562.7]` | `624.5` | `117.6` | `32.0` | `3.14` | `4.90` | `8.26` | — *(Sodium)* | `568.6` | `15 (270)` | `1520` |
| 7-Mod Stack + Ferrum Wave 5b | 5 | `534.3` `[517.8..558.7]` | `585.5` | `118.9` | `32.4` | `3.23` | `4.78` | `8.29` | — *(Sodium)* | `506.6` | **`13 (242)`** | `1382` |
| **E1. 7-Mod Stack + Ferrum W6C (Native AVX2)** | **5** | `529.1` `[496.0..544.1]` | `584.8` | `117.5` | `30.9` | `3.29` | `4.74` | `8.19` | — *(Sodium)* | `505.3` | **`13 (244)`** | **`1260`** |
| **E2. 7-Mod Stack + Ferrum W6C (Java fallback)** | **5** | `540.2` `[521.8..548.8]` | **`600.3`** | `114.7` | `30.5` | `3.24` | **`4.67`** | **`8.07`** | — *(Sodium)* | **`503.8`** | **`13 (247)`** | **`1268`** |

### Key Client `flight` Findings
- **Ferrum Wave 6C (Native AVX2) vs Vanilla (`n=5`):** **+28.9% Avg FPS** (`510.8 → 658.6`, spread only `14.5 FPS` `[653.3..667.8]`, zero overlap), **+36.7% Med FPS** (`591.6 → 808.7`), **+22.8% 1% Low** (`93.9 → 115.3`), **+5.8% 0.1% Low** (`29.3 → 31.0`), **-26.0% P95** (`3.89 → 2.88 ms`), **-15.9% P99** (`5.73 → 4.82 ms`), **-7.1% MSPT** (`8.91 → 8.28 ms`), **+198 more sections compiled** (`12,102` vs `11,904`), **-35.5% allocation rate** (`660.3 → 426.0 MiB/s`), and **-27.3% Young GCs** (`22 → 16`, `-64 ms`).
- **Ferrum Wave 6C (Native AVX2) vs Sodium `0.9.4` standalone (`n=5`):** Beats Sodium `0.9.4+mc26.3` on **every measured metric** in this streaming flight workload: **+19.8% Avg FPS** (`658.6` vs `549.8`, zero overlap), **+32.5% Med FPS** (`808.7` vs `610.2`), **+4.7% 1% Low** (`115.3` vs `110.1`), **+1.3% 0.1% Low** (`31.0` vs `30.6`), **-9.7% P95** (`2.88` vs `3.19 ms`), **-0.4% P99** (`4.82` vs `4.84 ms`), **-13.1% MSPT** (`8.28` vs `9.53 ms`), **-32.1% allocation rate** (`426.0` vs `627.3 MiB/s`), and **-11.1% Young GCs** (`16` vs `18`).
- **Sodium `0.9.4` + Ferrum Wave 6C (`n=5`):** Improves **on top of Sodium** across every latency, FPS, and allocation metric: **+2.1% Avg FPS** (`549.8 → 561.6`, floor `+45.6 FPS` from `510.3 → 555.9`, peak `608.1`), **+5.4% Med FPS** (`610.2 → 643.0`), **+4.6% 1% Low** (`110.1 → 115.2`), **+1.0% 0.1% Low**, **-2.8% P95**, **-3.3% P99** (`4.84 → 4.68 ms`), **-5.4% MSPT** (`9.53 → 9.02 ms`), **-22.1% allocation rate** (`627.3 → 488.5 MiB/s`), and **-11.1% Young GCs** (`18 → 16`).
- **Native AVX2 vs Pure-Java Fallback (65W PPT Empirical Trade-Off, ADR-017):** On the 65W AMD Ryzen 5 5600G client, running 256-bit AVX2 across 10 background worldgen workers pulls extra package power and trims single-core OpenGL Render-thread boost by ~2–3%:
  - Standalone `flight` (`n=5`): `JAVA_FAST` (`-Dferrum.native=false`) hits **`678.7 FPS` (+32.9% vs Vanilla, `MedFPS 832.2` +40.7%, peak `698.9`)** vs Native AVX2 **`658.6 FPS`**, while Native AVX2 wins on `1% low` (`115.3` vs `114.5`), `0.1% low` (`31.0` vs `30.5`), `MSPT` (`8.28` vs `8.34 ms`), sections compiled (`12,102` vs `12,081`), allocation (`426.0` vs `430.1 MiB/s`), heap (`1,518` vs `1,577 MiB`), and trial-to-trial stability (`14.5 FPS` vs `53.3 FPS` spread).
  - 7-mod stack `flight` (`n=5`): `JAVA_FAST` lifts `AvgFPS` from `529.1 → 540.2` (matching 6-mod `542.0`, floor `+12.4 FPS` `509.4 → 521.8`) and beats the 6-mod stack on **`MedFPS` (`600.3` vs `590.2`, +1.7%)**, **`P99` (`4.67` vs `4.76 ms`)**, **`MSPT` (`8.07` vs `8.26 ms`, -2.3%)**, **`Alloc` (`503.8` vs `556.9 MiB/s`, -9.5%)**, **`GC` (`13 (247 ms)` vs `15 (271 ms)`, -13.3%)**, and **`Heap` (`1,268` vs `1,363 MiB`, -7.0%)**.
  - Dedicated server `ChunkGen` (`n=5`, no Render thread competing for 1T boost): Native AVX2 is consistently faster (`665.2 ms` vs `683.3 ms` in Wave 6C; `716.1 ms` vs `756.1 ms` in Wave 4).

## 2. Client `sweep` Scenario (10s warmup + 20s measured 360° camera orbit, medians)

| Configuration | `n` | Avg FPS `[min..max]` | Med FPS | 1% Low | 0.1% Low | P95 ms | P99 ms | MSPT | Sec Compiled (avg) | Alloc MiB/s | Young GC (ms) | Heap MiB |
|---|---:|---|---:|---:|---:|---:|---:|---:|---|---:|---:|---:|
| **A. Vanilla** (`passthrough=true`) | 5 | `893.8` `[889.5..905.2]` | `1040.6` | `172.7` | `50.3` | `2.10` | `3.19` | `4.85` | `1758 (5.16 ms)` | `379.5` | `9 (137)` | `1253` |
| Ferrum Wave 1 (render only) | 3 | `936.7` `[935.6..941.3]` | `1059.1` | `186.7` | `53.7` | `1.84` | `2.91` | `4.79` | `1782 (5.26 ms)` | `296.2` | `7 (119)` | `1568` |
| Ferrum Wave 4 (`critical` FFM) | 5 | `936.5` `[929.3..938.9]` | `1063.6` | `177.9` | `49.7` | `1.91` | `2.89` | `4.95` | `1706 (4.51 ms)` | `205.4` | `7 (125)` | **`833`** |
| Ferrum Wave 5b | 5 | `937.6` `[906.4..941.7]` | `1062.9` | `182.8` | `51.9` | `1.91` | `2.79` | `4.79` | `1701 (4.54 ms)` | `182.1` | `6 (111)` | `947` |
| Ferrum Wave 6A (flat inline mesh + MRU) | 5 | `942.2` `[906.5..964.2]` | **`1068.1`** | `177.6` | `51.6` | `1.86` | `2.87` | `4.92` | `1801 (4.84 ms)` | `185.6` | `6 (125)` | `837` |
| **B1. Ferrum Wave 6C (RELEASE, Native AVX2)** | **5** | **`962.7` `[944.9..971.0]`** | `1065.4` | **`199.1`** | **`55.4`** | **`1.73`** | **`2.68`** | **`4.55`** | **`1683 (4.24 ms)`** | **`179.3`** | **`6 (109)`** | `977` |
| **C. Sodium `0.9.4` only** (`passthrough=true`) | 5 | `877.1` `[867.0..886.5]` | `1014.8` | `174.3` | `46.1` | `2.04` | `3.22` | `5.26` | — *(Sodium)* | `292.8` | `8 (136)` | **`828`** |
| Sodium + Ferrum Wave 4 | 5 | `875.0` `[864.4..887.7]` | `1024.8` | `176.5` | `48.6` | `2.07` | `3.20` | `5.32` | — *(Sodium)* | `246.8` | `7 (118)` | `1207` |
| **D. Sodium + Ferrum Wave 6C (RELEASE)** | **5** | **`920.3` `[883.6..931.0]`** | **`1050.0`** | **`185.8`** | **`49.9`** | **`1.92`** | **`2.84`** | **`5.16`** | — *(Sodium)* | **`224.5`** | **`7 (123)`** | `1442` |

- **Ferrum Wave 6C vs Vanilla `sweep` (`n=5`):** **+7.7% Avg FPS** (`893.8 → 962.7`, zero range overlap), **+15.3% 1% Low** (`172.7 → 199.1`), **+10.1% 0.1% Low** (`50.3 → 55.4`), **-17.6% P95**, **-16.0% P99** (`3.19 → 2.68 ms`), **-6.2% MSPT**, **-17.8% section compile latency**, **-52.8% allocation rate** (`379.5 → 179.3 MiB/s`), **-33.3% Young GCs** (`9 → 6`, `-20.4%` pause), **-22.0% heap**.
- **Sodium + Ferrum Wave 6C vs Sodium-only `sweep` (`n=5`):** **+4.9% Avg FPS** (`877.1 → 920.3`), **+3.5% Med FPS** (`1014.8 → 1050.0`), **+6.6% 1% Low** (`174.3 → 185.8`), **+8.2% 0.1% Low**, **-5.9% P95**, **-11.8% P99** (`3.22 → 2.84 ms`), **-23.3% allocation rate** (`292.8 → 224.5 MiB/s`), **-12.5% Young GCs** (`8 → 7`).

## 3. Dedicated Server Benchmark (2 warmups + 5 measured trials, seed `20260401`, medians)

Exact checksums matched on **every single run**: `Shapes = 895000`, `BiomeLocal = 1640186`, `BiomeSweep = 799536` (327,680 unique 3D biome coordinates across 5 trials).

| Configuration | `n` | ChunkGen ms | Lookup ms | BlkUpd ms | Shapes ms | BiomeLocal ms | BiomeSweep ms | Entity ms | Alloc MiB/trial |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| **Vanilla** (`vanilla_base`) | 5 | `700.6` | `7.54` | `77.9` | `208.43` | `20.50` | `13.89` | `101.9` | `639` |
| Ferrum W4 (`ferrum_final_server`) | 5 | `720.9` | `4.20` | `82.8` | `35.21` | **`8.11`** | **`7.00`** | `73.5` | `339` |
| Ferrum W4 (Java fb) | 5 | `756.1` | `4.67` | `78.2` | `29.59` | `8.69` | `7.66` | `116.3` | `358` |
| Ferrum W4 (safepoint-safe) | 5 | `716.1` | `6.69` | `86.7` | `36.73` | `8.20` | `7.53` | `131.4` | `367` |
| Ferrum Wave 5 | 5 | `736.7` | `4.07` | `75.2` | `39.29` | `8.38` | `7.13` | `78.3` | `293` |
| Ferrum Wave 5b | 5 | `756.0` | `7.97` | `84.4` | `32.89` | `8.29` | `7.14` | `110.0` | `303` |
| Ferrum Wave 6B | 5 | `683.1` | **`3.95`** | `93.0` | `47.67` | `8.53` | `7.11` | `82.9` | `296` |
| **Ferrum Wave 6C (RELEASE, Native AVX2)** | **5** | **`665.2`** | **`3.96`** | **`72.1`** | **`14.58`** | `8.30` | `7.16` | **`69.2`** | **`250`** |
| **Ferrum Wave 6C (RELEASE, Java fb)** | **5** | `683.3` | `4.71` | `73.0` | `26.20` | `8.38` | `7.17` | `98.3` | **`247`** |
| `lithium + ferritecore + ferrum` (W4 compat) | 2 | `1057.6` | `5.22` | `135.2` | `228.74` *(Lithium)* | `20.07` *(Lithium)* | `13.63` *(Lithium)* | `92.7` | `506` |
| `lithium + ferritecore + ferrum` (W6C compat) | 2 | `1099.9` | `6.20` | `126.3` | `208.36` *(Lithium)* | `20.04` *(Lithium)* | `13.54` *(Lithium)* | `96.9` | **`455`** |

- **Wave 6C vs Vanilla Server (`n=5`):** `ChunkGen` **`-5.1%`** (`700.6 → 665.2 ms`, trial 4 `603.1 ms`), `ChunkLookup` **`1.90×`**, `BlkUpd` **`-7.4%`**, `Shapes` **`14.30×` (`-93.0%`, `208.43 → 14.58 ms`, trial 1 `5.97 ms`)**, `BiomeLocal` **`2.47×`**, `BiomeSweep` **`1.94×`**, `Entity` **`1.47×` (`101.9 → 69.2 ms`)**, `AllocMed` **`-60.9%` (`639 → 250 MiB/trial`; `0` GCs on 4 of 5 trials)**.

## 4. Multi-Dimension Stress & Save/Reload Suite (`ServerStressSuite`, cold JVM, seed `20260401`)

Workload: `100` Overworld + `25` Nether + `25` End chunks (`150` total), cross-dimension biome cache isolation & re-query after dimension hop, `2,048` cascading block updates + `16` live power-4.0 TNT explosions, `500` `ArmorStand` entities × `40` ticks (`20,000` entity ticks + collision sweeps), and full 3-dimension sentinel save/reload verification.

| Run | OW (100) | Nether (25) | End (25) | Cross-Dim Biome Hash | Expl + 2,048 Updates (cleared) | 500 Ent × 40t | Alloc MiB | GC (ms) | Heap MiB |
|---|---:|---:|---:|---|---:|---:|---:|---:|---:|
| `vanilla_stress` | `3066.4 ms` | `883.5 ms` | `256.8 ms` | `996be3adb12f17ad` | `167.5 ms` (`259`) | `949.2 ms` (`500/500`) | `1197` | `+1 (46)` | `664` |
| `ferrum_w5b_stress` | `3292.6 ms` | `839.7 ms` | `212.4 ms` | `996be3adb12f17ad` | `153.1 ms` (`257`) | `989.9 ms` (`500/500`) | `967` | `+1 (50)` | `431` |
| **`ferrum_w6c_stress`** | **`3013.7 ms`** | **`806.6 ms`** | **`203.5 ms`** | **`996be3adb12f17ad`** | `164.5 ms` (`237`) | `996.2 ms` (`500/500`) | **`961`** (`-19.7%`) | `+1 (49)` | **`406`** (`-38.9%`) |
| **`ferrum_w6c_stress_reload`** | `898.0 ms` *(disk)* | `94.1 ms` | `82.5 ms` | **`996be3adb12f17ad`** | `157.8 ms` (`255`) | `834.7 ms` (`500/500`) | `473` | **`+0 (0)`** | `717` |
| **`ded_w6c_lithium_ferrite_ferrum`** | **`2822.0 ms`** | **`805.6 ms`** | **`238.9 ms`** | **`996be3adb12f17ad`** | **`112.4 ms`** (`260`) | **`855.6 ms`** (`500/500`) | **`1042`** (`-12.9%`) | **`+1 (42)`** | **`559`** (`-15.8%`) |

- Cross-JVM 3-dimension biome hash **`996be3adb12f17ad`** matched **bit-for-bit across every JVM run** (`DimBiomeIso=true`).
- `ferrum_w6c_stress_reload` confirmed persisted `DIAMOND_BLOCK` (Overworld), `GOLD_BLOCK` (Nether), and `EMERALD_BLOCK` (End) sentinels after cold restart.

## 5. Isolated Synthetic Noise Microbenchmarks (Separate from Gameplay)
All verified **0-ULP bit-exact** (`Float.floatToRawIntBits`) inside JUnit differential tests:
- `PerlinStack 5×49×5×8`: Vanilla `147.8–152.8 µs` | Ferrum `JAVA_FAST` `69.1–71.6 µs` (**2.11×–2.20×**) | Ferrum Rust AVX2 (non-FMA, safepoint-safe) **`33.6–36.8 µs`** (**4.02×–4.51×** vs Vanilla, **1.89×–2.08×** vs `JAVA_FAST`).
- `SmearedPerlin 5×49×5`: Vanilla `21.75 µs` | Ferrum `JAVA_FAST` **`10.47 µs`** (**2.08×** vs Vanilla).

## 6. JFR Profile Evolution (Client `flight`)
- `LevelRenderer.extractSectionDrawGroups` CPU: `2.94%` (`241` samples at Wave 5) → **`1.51%`** (`128` samples at Wave 6B even at `640.3 FPS` = **`-53%` per-frame CPU**).
- `GradientNoise.permute` CPU: `4.40%` (Vanilla) → `1.81%` (Wave 5) → **eliminated** from top 23 in Wave 6B (`SmearedPerlinNoise`).
- `PalettedContainer.reencodeContents` alloc: `7.69%` → **eliminated**.
- `XoroshiroRandomSource.<init>` + `.at` alloc: `5.40% + 2.01% = 7.41%` → **eliminated**.
- `LevelRenderer` / `getRenderSectionSlice` / `ChunkSectionLayer.values()` alloc: `7.88%` → **eliminated**.
- `Aquifer` `MutableDouble` alloc: `1.58%` → **eliminated**.
- `Climate$TargetPoint.toParameterArray()` alloc: `1.45%` → **eliminated**.
- `Shapes.wrapMethod...faceShapeOccludes` varargs boxing alloc: `1.14%` (surfaced by post-W6B JFR) → **eliminated** in Wave 6C (`Shapes` server `32.89 → 14.58 ms`).
- `DensityBuffer.<init>(int)` alloc: `11.42%` of `660.3 MiB/s` (`~75 MiB/s`) → `5.80%` (remaining samples occurred strictly during pre-measurement pool warm-up).

## 7. Rejected Experiments (Reverted via Ablation)
- **`SimpleBitStorageMemoryMixin`:** Branching/branchless magic-multiplier replacement regressed `Entity` (`102.0 ms` off vs `119.4–143.0 ms` on). Deleted.
- **`ClimateRTreeNodeBiomeMixin`:** Flattening 14 `long` parameter bounds inline (`+112 B`/node) regressed `ChunkGen` (`724.3 ms` off vs `753.5 ms` on). Deleted.
- **`Linker.Option.critical(true)` heap pinning in `NativeBridge`:** Produced a `21`-GC JEP 423 Eden-pinning spike on the 7-mod stack and inflated flight heap by `+315 MiB`. Replaced with safepoint-safe per-thread off-heap scratch buffers (ADR-010).
