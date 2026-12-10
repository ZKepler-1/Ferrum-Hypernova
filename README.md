# Ferrum Hypernova (`0.2.0-beta.1`)

**PROCESS LESS. RENDER MORE.**

A high-efficiency, reversible optimization engine for **Minecraft Java Edition `26.3`** (Fabric Loader `0.20.1+`, Fabric API `>=0.168.0+26.3`, Java `25`). Works cleanly **standalone** on vanilla RenderPearl *or* **stacked alongside Sodium, Lithium, FerriteCore, Iris, ImmediatelyFast, and EntityCulling** — with **zero mandatory dependencies** beyond Fabric API and **0-ULP bit-exact world generation**.

---

## Why Ferrum Hypernova?

- **Faster standalone rendering on MC `26.3` RenderPearl:** Direct primitive indirect GPU packing, reusable flat `int[]` staging buffers copied via `MemorySegment.copy`, collision-free per-layer reference-identity draw-group matching, and flattened section slice caching lift client flight medians **+41.0%** (`523.2 → 737.8 FPS`) while slashing allocation rate **-57.3%** (`674.3 → 288.1 MiB/s`).
- **Real gains *on top of* Sodium:** Automatically yields chunk rendering to Sodium with zero mixin conflicts while accelerating light snapshots, worldgen noise & density buffers, biome queries, and `PalettedContainer` lookups — delivering **+6.7% FPS** (`562.7 → 600.4 FPS`, non-overlapping), **-43.2% allocation rate**, **-36.4% GC count**, and **-35.2% heap** on `Sodium 0.9.4 + Ferrum`.
- **Verified-disjoint coexistence with Lithium & FerriteCore:** Only delegates mixins that actually overlap (`Shapes` → Lithium, chunk rendering → Sodium, light → ScalableLux/Starlight). Biome cache, `Climate$RTree`, and `PalettedContainer` fast paths stay active alongside Lithium `0.26.6` and FerriteCore `9.0.0` (reversible via `compat.strictDelegate=true`).
- **Built-in QoL & diagnostics:** Zero-dependency native in-game config screen (`/ferrumclient config` or optional **Mod Menu** button), live-toggleable single-line **F3** status indicator, color-formatted commands with one-click **`[Copy Diagnostics]`**, automatic **`SystemReport`** crash-log entry, schema auto-migration, and full **English (`en_us`)** + **Portuguese (`pt_br`)** localization.
- **Bit-exact worldgen & GC-safe native speed:** Every Perlin, `NoiseStack`, `SmearedPerlin`, and `Xoroshiro` optimization matches vanilla `26.3` to **0 ULP** (`Float.floatToRawIntBits`). Includes an optional **Rust FFM AVX2** native library (ABI v3, safepoint-safe off-heap scratch — zero G1GC pinning) with a **100% pure-Java fallback**.

---

## Verified Benchmark Results (`n=5` Cold-JVM Medians)

> **Test Environment (`0.2.0` Gen 2, `10s` warmup / `30s` measure, 5 clean cold JVMs per row):**  
> AMD Ryzen 5 5600G (65W PPT) · NVIDIA GTX 1660 SUPER · 16 GiB RAM · Windows 11 x86-64 · Eclipse Temurin JDK `25.0.5.1+2-LTS` (`-Xms2G -Xmx3G -XX:+UseG1GC`) · Minecraft `26.3` · `1280×720` · Render Distance `16` · Simulation Distance `12` · VSync Off · Seed `20260401`.  
> *Full `n=5` trial ranges, commit lineage, `0.1.0-alpha.1` deltas, and JFR profiles live in [BENCHMARK_RESULTS.md](BENCHMARK_RESULTS.md).*

| Configuration / Scenario (`n=5` medians) | Baseline | **Ferrum Hypernova (`0.2.0`)** | Delta vs Baseline |
|---|---:|---:|---|
| **Standalone Client Flight** Avg FPS | `523.2` `[511.3..533.1]` | **`737.8`** `[728.4..747.3]` *(default `AUTO`)* | **+41.0%** *(zero overlap)* |
| **Standalone Client Flight** Median FPS | `625.2` | **`859.0`** | **+37.4%** |
| **Standalone Client Flight** 1% / 0.1% Low | `90.2` / `27.4 FPS` | **`130.0` / `33.8 FPS`** | **+44.1% / +23.4%** |
| **Standalone Client Flight** P95 / P99 Frame | `3.84 / 5.99 ms` | **`2.34 / 4.37 ms`** | **-39.1% / -27.0%** |
| **Standalone Client Flight** Alloc / Young GC | `674.3 MiB/s` · `28 (449 ms)` | **`288.1 MiB/s` · `14 (309 ms)`** | **-57.3% alloc · -50.0% GCs** |
| **Standalone Client Sweep** Avg / 1% Low | `962.7` / `199.1` *(`0.1.0`)* | **`994.4`** `[988.1..998.1]` / **`225.8`** | **+3.3% FPS · +13.4% 1% low · `115.9 MiB/s`** |
| **vs Sodium `0.9.4` Alone** Flight | `562.7 FPS` · `630.2 MiB/s` | **`737.8 FPS` · `288.1 MiB/s`** | **+31.1% FPS · -54.3% alloc** |
| **Sodium `0.9.4` + Ferrum** Flight | `562.7` `[546.3..565.7]` · `630.2 MiB/s` · `22 GCs` | **`600.4`** `[587.0..606.1]` · **`357.7 MiB/s` · `14 GCs`** | **+6.7% FPS *(zero overlap)* · -43.2% alloc · -36.4% GCs** |
| **Sodium `0.9.4` + Ferrum** Sweep | `920.3` / `185.8` *(`0.1.0`)* | **`948.8`** `[943.3..964.5]` / **`219.9`** | **+3.1% FPS · +18.4% 1% low · `170.7 MiB/s`** |
| **7-Mod Stack + Ferrum** Flight *(vs 6-mod)*\* | `572.2` `[553.0..579.2]` · `1% 114.2` · `554.6 MiB/s` · `20 GCs` | `564.2` `[527.6..576.8]` · **`1% 121.9`** · **`362.9 MiB/s` · `14 GCs`** | **+6.7% 1% low · -34.6% alloc · -30.0% GCs** *(-1.4% avg, overlapping)* |
| **Dedicated Server ChunkGen** (`n=5`) | `731.4 ms` | **`659.0 ms`** *(AVX2)* / `706.0 ms` *(Java)* | **-9.9%** *(AVX2)* / `-3.5%` *(Java)* |
| **Dedicated Server Shapes** (`chk=895000`) | `195.10 ms` | **`22.99 ms`** *(AVX2)* / **`18.10 ms`** *(Java)* | **8.49×–10.78× faster** |
| **Dedicated Server BiomeLocal / Sweep** | `19.94 / 13.47 ms` | **`8.60 / 7.16 ms`** | **2.32× / 1.88× faster** |
| **Dedicated Server Alloc / Trial** | `594 MiB` | **`175 MiB`** | **-70.5% alloc** |

*\*6-mod baseline: Sodium `0.9.4`, Lithium `0.26.6`, FerriteCore `9.0.0`, Iris `1.12.3`, ImmediatelyFast `1.17.1`, EntityCulling `1.12.3`. Real-world FPS varies by GPU, CPU power envelope, render distance, shaders, and modpack.*

---

## What's New in `0.2.0-beta.1`

- **Command permission hardening:** `/ferrum` subcommands (`status`, `compat`, `pulse`) now require MC `26.3` **Gamemaster (OP 2+)** permission (`Commands.LEVEL_GAMEMASTERS`). `/ferrum bench` requires **Owner (OP 4)** permission (`Commands.LEVEL_OWNERS`) **and** either the server console or `-Dferrum.enableBenchCommand=true` to protect live worlds from accidental block mutation and tick stalls.
- **Split client & server `BiomeQueryCache` epochs:** Client chunk load/unload events no longer invalidate the integrated server's biome cache during singleplayer flight, and leaving a world/server clears cached `Holder<Biome>` references immediately via `ClientPlayConnectionEvents.DISCONNECT`.
- **Config schema v3 with automatic migration:** Upgrades existing v1 and v2 `config/ferrum-hypernova.properties` files in place while preserving every user setting (never persisting transient `-Dferrum.*` flags). Adds `hud.f3Info=true` and thread-safe live setters.
- **Zero-dependency in-game Config Screen (`/ferrumclient config`):** Two-tab native MC `26.3` UI (*Performance & Options* + read-only *Compatibility & Status* ledger) with tooltips, yellow `*` restart-required markers, live application for HUD/telemetry/adaptive/native policy, **Reset Defaults**, and optional **Mod Menu** (`>=21.0.0`) entrypoint (no crash when Mod Menu is absent).
- **Toggleable single-line F3 debug entry (`hud.f3Info`):** Displays a revision-cached one-liner standalone and alongside Sodium — zero allocations and zero work when F3 is hidden or toggled off.
- **Color-formatted commands & one-click bug-report copy:** Adds `/ferrumclient status` and `/ferrumclient compat` for non-OP multiplayer checks plus clickable `[Copy Diagnostics]` (`ClickEvent.CopyToClipboard`) buttons.
- **Crash-report integration, icon & localization:** Always-on crash-safe `"Ferrum Hypernova"` entry in Minecraft's `SystemReport`, 512×512 PNG mod icon, `fabric.mod.json` metadata (`contact`, `icon`, `breaks` `iris <1.12.3`), and matching `en_us` / `pt_br` translations.
- **Cross-platform Rust CI workflow:** Added `.github/workflows/ci-release.yml` building & testing `ferrum_bridge` (ABI v3) on `windows-x86_64`, `linux-x86_64`, and `macos-aarch64`.

---

## Installation

1. Install **Minecraft Java Edition `26.3`**, **Fabric Loader `0.20.1+`**, **Fabric API `>=0.168.0+26.3`**, and **Java `25+`**.
2. Drop `ferrum-hypernova-0.2.0-beta.1.jar` into `.minecraft/mods/` (or your dedicated server's `mods/` folder).
3. *(Optional)* Install **Mod Menu `21.0.0+`** to open Ferrum's settings screen from the Mods list — or simply run `/ferrumclient config` in-game.

### FAQ: Do I need JVM flags?

**No — ordinary Minecraft clients need zero JVM flags.** Out of the box (with no extra launch arguments), Ferrum runs its 0-ULP bit-exact `JAVA_FAST` worldgen path and all rendering, light, memory, and biome optimizations at full client speed (`740.8 FPS` vs `737.8 FPS` under default `AUTO` with native loaded).

**Optional server / workstation AVX2 bonus:** Adding `--enable-native-access=ALL-UNNAMED` enables the bundled Rust FFM AVX2 library (`ferrum_bridge`, ABI v3). On **dedicated servers**, this speeds chunk generation by **-9.9%** vs vanilla (`659.0` vs `706.0 ms` pure Java). On **clients** under the default `BALANCED` profile (`native.clientPolicy=AUTO`), AVX2 assists initial spawn/loading screens and automatically pauses during active 3D rendering so power-limited CPUs (e.g., 65W laptops/desktops) keep full single-core boost clocks for the render thread.

---

## Config GUI & Commands Quick-Start

- **In-game GUI:** Run `/ferrumclient config` *(works in singleplayer and multiplayer, no Mod Menu required)* or open via Mod Menu.
- **Config file:** `config/ferrum-hypernova.properties` (schema v3, auto-generated & auto-migrated — see [CONFIG.md](CONFIG.md)).

| Command | Permission | Description |
|---|---|---|
| `/ferrumclient config` | Client (anyone) | Opens the native Ferrum configuration & compatibility screen. |
| `/ferrumclient status` | Client (anyone) | Color-formatted client profile, native bridge, adaptive state, companions + `[Copy Diagnostics]`. |
| `/ferrumclient compat` | Client (anyone) | Full client capability ownership ledger + `[Copy Diagnostics]`. |
| `/ferrumclient pulse` / `reset` | Client (anyone) | Displays or resets the rolling FPS, frame percentile, and section-compile window. |
| `/ferrum status` | OP 2+ / Console | Server profile, modules, native bridge, adaptive routing + `[Copy Diagnostics]`. |
| `/ferrum compat` | OP 2+ / Console | Full server capability delegation ledger + `[Copy Diagnostics]`. |
| `/ferrum pulse` | OP 2+ / Console | Rolling server MSPT, heap/direct memory, GC counters, and bottleneck tag. |
| `/ferrum bench <label> [trials]` | OP 4 + flag / Console | Runs the deterministic server benchmark suite (requires server console or `-Dferrum.enableBenchCommand=true` on a **disposable test world**). |

---

## Building From Source

Requirements: **JDK `25`** (pinned via `gradle/gradle-daemon-jvm.properties`) and **Rust** (`cargo` / `rustc`).

```powershell
# Full Windows x86-64 release bundle (Rust tests + DLL + Gradle test/AW/build + dist/ + SHA256SUMS)
.\scripts\build-release.ps1

# Native Rust library only
.\scripts\build-native.ps1

# Java build, Access Widener check, and differential unit tests
.\gradlew.bat test validateAccessWidener build --no-daemon

# Automated reproducible benchmarks
.\scripts\run-benchmarks.ps1 -Mode server -Label my_test -Passthrough false -Trials 5
.\scripts\run-benchmarks.ps1 -Mode client -Label my_flight -Passthrough false -Scenario flight -WarmupSec 10 -MeasureSec 30 -Trials 5
.\scripts\summarize-reports.ps1
```

## Documentation
- [ARCHITECTURE.md](ARCHITECTURE.md) — Implemented subsystems, threading model, mixin gating map, Rust ABI v3.
- [BENCHMARK_RESULTS.md](BENCHMARK_RESULTS.md) — Multi-trial `n=5` A/B/C/D/E benchmarks, `0.1.0-alpha.1` deltas, and JFR profiles.
- [COMPATIBILITY_MATRIX.md](COMPATIBILITY_MATRIX.md) — Verified companion mods, bytecode-audited disjoint coexistence, and delegation rules.
- [CONFIG.md](CONFIG.md) — Schema v3 configuration reference, auto-migration, live toggles, profile scaling, and overrides.
- [DECISIONS.md](DECISIONS.md) — Architectural Decision Records (`ADR-001`–`ADR-030`, including rejected experiments).
- [FERRUM_PROGRESS.md](FERRUM_PROGRESS.md) — Release milestone log, test counts, verification results, and future backlog.

## License
MIT — see [LICENSE](LICENSE).
