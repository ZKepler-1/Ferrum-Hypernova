# Ferrum Hypernova (`0.1.0-alpha.1`)

**PROCESS LESS. RENDER MORE.**

Ferrum Hypernova is a greenfield, profile-driven optimization engine for **Minecraft Java Edition 26.3** (Fabric Loader `0.20.1+`, Java `25`), featuring class-load-time compatibility delegation, zero-allocation telemetry, an adaptive runtime execution engine, and an optional **0-ULP bit-exact Rust FFM AVX2 SIMD** native library (`windows-x86_64`) with a complete pure-Java fallback.

## Verified Highlights (Minecraft `26.3`, `1280×720`, `RD=16`, `SIM=12`, VSync Off, Seed `20260401`)

*Medians across `n=5` clean unattended trials per configuration on Ryzen 5 5600G / GTX 1660 SUPER / 16 GiB RAM / Temurin JDK 25.0.5.1 LTS (`-Xms2G -Xmx3G -XX:+UseG1GC`). Full tables, ranges, and test conditions in [BENCHMARK_RESULTS.md](BENCHMARK_RESULTS.md).*

| Scenario | Vanilla `26.3` | **Ferrum Hypernova** | Delta vs Vanilla |
|---|---:|---:|---|
| Client **Flight** Avg FPS (`n=5`) | `510.8` `[465.2..526.4]` | **`593.4`** *(critical FFM)* / **`573.9`** *(safepoint-safe FFM)* | **+12.4% to +16.2%** *(zero range overlap)* |
| Client **Flight** Median FPS (`n=5`) | `591.6` | **`721.4`** / **`698.3`** | **+18.0% to +21.9%** |
| Client **Flight** Allocation Rate (`n=5`) | `660.3 MiB/s` | **`474.2 MiB/s`** | **-28.2% (-186.1 MiB/s)** |
| Client **Flight** GC Collections (`n=5`) | `22` (`375 ms`) | **`16` (`321 ms`)** | **-27.3% GCs (-14.4% pause)** |
| Client **Sweep** Avg FPS (`n=5`) | `893.8` `[889.5..905.2]` | **`936.5`** `[929.3..938.9]` | **+4.8%** *(zero range overlap)* |
| Client **Sweep** Allocation Rate (`n=5`) | `379.5 MiB/s` | **`205.4 MiB/s`** | **-45.9% (-174.1 MiB/s)** |
| Client **Sweep** Heap Used (`n=5`) | `1,253 MiB` | **`833 MiB`** | **-33.5% (-420 MiB)** |
| Client **GPU Buffer Resizes** (`2→4096`) | `25` per session | **`0`** | **-100%** |
| Server **Shapes** (`120k×4`, exact `chk=895000`) | `208.43 ms` | **`35.21 ms`** (`29.59 ms` Java fb) | **5.92× faster (-83.1%)** |
| Server **BiomeLocal** (`120k`, exact `chk=1640186`) | `20.50 ms` | **`8.11 ms`** | **2.53× faster (-60.4%)** |
| Server **BiomeSweep** (`65k` unique coords, exact `chk=799536`) | `13.89 ms` | **`7.00 ms`** | **1.98× faster (-49.6%)** |
| Server **Heap Allocation / Trial** (`n=5`) | `639 MiB` | **`339 MiB`** (`367 MiB` safepoint-safe) | **-42.6% to -46.9%** |
| **Sodium 0.9.4 + Ferrum** Flight Alloc (`n=5`) | `627.3 MiB/s` *(Sodium only)* | **`534.7 MiB/s`** | **-14.8% (-92.6 MiB/s), 0 conflicts** |
| **Full 7-Mod Stack + Ferrum** Flight (`n=3`) | `559.4 FPS` *(6 mods)* | **`562.7 FPS`** *(0.1% low `34.3` vs `33.0`)* | **+0.6%, 15 vs 15 GCs, 0 conflicts** |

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
