# Ferrum Hypernova (`0.1.0-alpha.1`)

**PROCESS LESS. RENDER MORE.**

Ferrum Hypernova is a greenfield, profile-driven optimization engine for **Minecraft Java Edition 26.3** (Fabric Loader `0.20.1+`, Java `25`), featuring class-load-time compatibility delegation, zero-allocation telemetry, an adaptive runtime execution engine, and an optional **0-ULP bit-exact Rust FFM AVX2 SIMD** native library (`windows-x86_64`) with a complete pure-Java fallback.

## Verified Highlights (Minecraft `26.3`, `1280×720`, `RD=16`, `SIM=12`, VSync Off, Seed `20260401`)

*Medians across `n=5` clean unattended trials per configuration on Ryzen 5 5600G / GTX 1660 SUPER / 16 GiB RAM / Temurin JDK 25.0.5.1 LTS (`-Xms2G -Xmx3G -XX:+UseG1GC`). Full tables, ranges, and test conditions in [BENCHMARK_RESULTS.md](BENCHMARK_RESULTS.md).*

| Scenario | Baseline | **Ferrum Hypernova (`0.1.0-alpha.1`)** | Delta vs Baseline |
|---|---:|---:|---|
| Client **Flight** Avg FPS (`n=5`) | `510.8` `[465.2..526.4]` | **`588.2`** `[572.1..600.2]` (`593.0` Java fb, `n=3`) | **+15.2%** *(zero range overlap)* |
| Client **Flight** Median FPS (`n=5`) | `591.6` | **`725.6`** | **+22.7% (+134.0 FPS)** |
| Client **Flight** 1% Low FPS (`n=5`) | `93.9` | **`104.6`** | **+11.4% (+10.7 FPS)** |
| Client **Flight** P95 / P99 Frame (`n=5`) | `3.89 / 5.73 ms` | **`3.42 / 5.46 ms`** | **-12.1% / -4.7%** |
| Client **Flight** Section Compile (`n=5`) | `2.57 ms` (`11,904`) | **`2.39 ms` (`12,018`)** | **-7.0% compile latency** |
| Client **Flight** Allocation Rate (`n=5`) | `660.3 MiB/s` | **`413.7 MiB/s`** | **-37.3% (-246.6 MiB/s)** |
| Client **Flight** GC Collections (`n=5`) | `22` (`375 ms`) | **`14` (`304 ms`)** | **-36.4% GCs (-18.9% pause)** |
| Client **Sweep** Avg FPS (`n=5`) | `893.8` `[889.5..905.2]` | **`937.6`** `[906.4..941.7]` | **+4.9%** *(zero range overlap)* |
| Client **Sweep** 1% Low / P99 (`n=5`) | `172.7 FPS` / `3.19 ms` | **`182.8 FPS` / `2.79 ms`** | **+5.8% / -12.5%** |
| Client **Sweep** Allocation Rate (`n=5`) | `379.5 MiB/s` | **`182.1 MiB/s`** | **-52.0% (-197.4 MiB/s)** |
| Client **Sweep** GC Collections (`n=5`) | `9` (`137 ms`) | **`6` (`111 ms`)** | **-33.3% GCs (-19.0% pause)** |
| Client **GPU Buffer Resizes** (`2→4096`) | `25` per session | **`0`** | **-100%** |
| Server **Shapes** (`120k×4`, `chk=895000`) | `208.43 ms` | **`32.89 ms`** (`ferrum_w5b_server`) | **6.34× faster (-84.2%)** |
| Server **BiomeLocal** (`120k`, `chk=1640186`) | `20.50 ms` | **`8.29 ms`** | **2.47× faster (-59.6%)** |
| Server **BiomeSweep** (`65k` unique, `chk=799536`) | `13.89 ms` | **`7.14 ms`** | **1.95× faster (-48.6%)** |
| Server **Heap Allocation / Trial** (`n=5`) | `639 MiB` | **`293–303 MiB`** (`w5`/`w5b`) | **-52.6% to -54.1%** |
| **Sodium 0.9.4 + Ferrum** Flight Alloc / Heap (`n=5`) | `627.3 MiB/s` / `1,497 MiB` *(Sodium only)* | **`485.5 MiB/s` / `1,149 MiB`** | **-22.6% alloc, -23.2% heap, 0 conflicts** |
| **Full 7-Mod Stack + Ferrum** Flight Alloc / GC | `562.6 MiB/s` / `15 (268 ms)` *(6 mods, `n=3`)* | **`506.6 MiB/s` / `13 (242 ms)`** *(`n=5`)* | **-10.0% alloc, -2 GCs (-9.7% pause), 0 conflicts** |
| **Multi-Dim Stress** (150 chunks, 16 TNT, 500 ent) | `1,197 MiB` alloc / `664 MiB` heap | **`967 MiB` alloc / `431 MiB` heap** | **-19.2% alloc, -35.1% heap, exact biome hash `996be3adb12f17ad`** |

## Installation

1. Install **Minecraft Java Edition `26.3`** with **Fabric Loader `0.20.1+`**, **Fabric API `0.168.0+26.3`**, and **Java 25+**.
2. Drop `ferrum-hypernova-0.1.0-alpha.1.jar` into your `.minecraft/mods/` (or dedicated server `mods/`) folder.
3. *(Optional, for Rust FFM AVX2 native noise acceleration)* Add JVM flag `--enable-native-access=ALL-UNNAMED` to your launcher arguments.
   - Without this flag (or on Linux/macOS/ARM64 without a native binary), Ferrum automatically activates its **100% pure-Java fallback** with zero errors.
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
