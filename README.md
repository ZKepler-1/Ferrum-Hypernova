# Ferrum Hypernova (`0.1.0-alpha.1`)

**PROCESS LESS. RENDER MORE.**

Ferrum Hypernova is a greenfield, profile-driven optimization engine for **Minecraft Java Edition 26.3** (Fabric Loader `0.20.1+`, Java `25`), featuring class-load-time compatibility delegation, zero-allocation telemetry, an adaptive runtime execution engine, and an optional **0-ULP bit-exact Rust FFM AVX2 SIMD** native library (`windows-x86_64`) with a complete pure-Java fallback.

## Verified Highlights (Minecraft `26.3`, `1280×720`, `RD=16`, `SIM=12`, VSync Off, Seed `20260401`)

*Medians across `n=5` clean unattended trials per configuration on Ryzen 5 5600G / GTX 1660 SUPER / 16 GiB RAM / Temurin JDK 25.0.5.1 LTS (`-Xms2G -Xmx3G -XX:+UseG1GC`). Full tables, ranges, and test conditions in [BENCHMARK_RESULTS.md](BENCHMARK_RESULTS.md).*

| Scenario (`n=5` medians) | Baseline | **Ferrum Hypernova (`0.1.0-alpha.1`)** | Delta vs Baseline |
|---|---:|---:|---|
| Client **Flight** Avg FPS | `510.8` `[465.2..526.4]` | **`658.6`** *(AVX2)* / **`678.7`** *(Java fb)* | **+28.9% to +32.9%** *(zero overlap)* |
| Client **Flight** Median FPS | `591.6` | **`808.7`** *(AVX2)* / **`832.2`** *(Java fb)* | **+36.7% to +40.7%** |
| Client **Flight** 1% / 0.1% Low FPS | `93.9` / `29.3` | **`115.3` / `31.0`** *(AVX2)* | **+22.8% / +5.8%** |
| Client **Flight** P95 / P99 Frame | `3.89 / 5.73 ms` | **`2.88 / 4.82 ms`** *(AVX2)* · **`2.84 / 4.77 ms`** *(Java fb)* | **-26.0% to -27.0% / -15.9% to -16.8%** |
| Client **Flight** MSPT / Sections | `8.91 ms` (`11,904`) | **`8.28 ms` (`12,102`)** | **-7.1% MSPT (+198 sections)** |
| Client **Flight** Allocation / GC | `660.3 MiB/s` · `22 (375 ms)` | **`426.0 MiB/s` · `16 (311 ms)`** | **-35.5% alloc · -27.3% GCs** |
| Client **Sweep** Avg FPS | `893.8` `[889.5..905.2]` | **`962.7`** `[944.9..971.0]` | **+7.7%** *(zero overlap)* |
| Client **Sweep** 1% / 0.1% Low FPS | `172.7` / `50.3` | **`199.1` / `55.4`** | **+15.3% / +10.1%** |
| Client **Sweep** P95 / P99 Frame | `2.10 / 3.19 ms` | **`1.73 / 2.68 ms`** | **-17.6% / -16.0%** |
| Client **Sweep** Allocation / GC | `379.5 MiB/s` · `9 (137 ms)` | **`179.3 MiB/s` · `6 (109 ms)`** | **-52.8% alloc · -33.3% GCs** |
| Client **GPU Buffer Resizes** (`2→4096`) | `25` per session | **`0`** | **-100%** |
| **vs Sodium `0.9.4` Standalone** Flight | `549.8 FPS` · `627.3 MiB/s` | **`658.6 FPS` · `426.0 MiB/s`** | **+19.8% FPS · -32.1% alloc** |
| **Sodium `0.9.4` + Ferrum** Flight | `549.8 FPS` · `627.3 MiB/s` | **`561.6 FPS`** (`Med 643.0`) · **`488.5 MiB/s`** | **+2.1% FPS (+5.4% Med) · -22.1% alloc** |
| **Sodium `0.9.4` + Ferrum** Sweep | `877.1 FPS` · `292.8 MiB/s` | **`920.3 FPS`** (`1% 185.8`) · **`224.5 MiB/s`** | **+4.9% FPS (+6.6% 1%) · -23.3% alloc** |
| **Full 7-Mod Stack + Ferrum** Flight | `542.0 FPS` (`Med 590.2`) · `556.9 MiB/s` · `15 GCs` | **`540.2 FPS` (`Med 600.3`)** *(Java fb)* · **`503.8 MiB/s` · `13 GCs`** | **+1.7% Med · -9.5% alloc · -13.3% GCs · 0 conflicts** |
| Server **ChunkGen** (`n=5`) | `700.6 ms` | **`665.2 ms`** *(AVX2)* | **-5.1% faster** |
| Server **Shapes** (`120k×4`, `chk=895000`) | `208.43 ms` | **`14.58 ms`** *(AVX2)* | **14.30× faster (-93.0%)** |
| Server **BiomeLocal / BiomeSweep** | `20.50 / 13.89 ms` | **`8.30 / 7.16 ms`** | **2.47× / 1.94× faster** |
| Server **Entity / Alloc per Trial** | `101.9 ms` · `639 MiB` | **`69.2 ms` · `250 MiB`** (`247` Java fb) | **1.47× Entity · -60.9% alloc** |
| **Multi-Dim Stress** (150 chunks, 16 TNT, 500 ent) | `1,197 MiB` alloc · `664 MiB` heap | **`961 MiB` alloc · `406 MiB` heap** | **-19.7% alloc · -38.9% heap · exact hash `996be3adb12f17ad`** |

## Installation

1. Install **Minecraft Java Edition `26.3`** with **Fabric Loader `0.20.1+`**, **Fabric API `0.168.0+26.3`**, and **Java 25+**.
2. Drop `ferrum-hypernova-0.1.0-alpha.1.jar` into your `.minecraft/mods/` (or dedicated server `mods/`) folder.
3. *(Optional, for Rust FFM AVX2 native noise acceleration — best for dedicated servers, chunk pre-generation, and tightest 1% low variance)* Add JVM flag `--enable-native-access=ALL-UNNAMED` to your launcher arguments.
   - Without this flag (or on Linux/macOS/ARM64, or with `-Dferrum.native=false`), Ferrum automatically runs its **100% pure-Java fallback** with zero errors (which also maximizes peak single-thread client FPS on 65W-class laptops/APUs by avoiding multi-core AVX2 boost-clock draw).
4. Edit `config/ferrum-hypernova.properties` if you want to toggle any individual optimization. See [CONFIG.md](CONFIG.md).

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
.\scripts\run-benchmarks.ps1 -Mode client -Label my_flight -Passthrough false -Scenario flight -WarmupSec 10 -MeasureSec 25 -Trials 5
.\scripts\summarize-reports.ps1
```

## Documentation
- [ARCHITECTURE.md](ARCHITECTURE.md) — Implemented subsystems, threading model, mixin delegation map, Rust ABI v2.
- [BENCHMARK_RESULTS.md](BENCHMARK_RESULTS.md) — Complete clean multi-trial A/B/C/D/E benchmark results and JFR profiles.
- [COMPATIBILITY_MATRIX.md](COMPATIBILITY_MATRIX.md) — Verified companion mods and delegation rules.
- [CONFIG.md](CONFIG.md) — Configuration options and system property overrides.
- [DECISIONS.md](DECISIONS.md) — Architectural Decision Records (including rejected experiments).
- [FERRUM_PROGRESS.md](FERRUM_PROGRESS.md) — Milestone progress and checkpoints.

## License
MIT — see [LICENSE](LICENSE).
