# Ferrum Hypernova (`1.0.0`)

**PROCESS LESS. RENDER MORE.**

A high-efficiency, reversible optimization engine for **Minecraft Java Edition `26.3`** — available natively for both **Fabric (`0.20.1+`)** and **NeoForge (`26.3.0.119+`)** on **Java `25`**. Works cleanly **standalone** on vanilla RenderPearl *or* **stacked alongside Sodium, Lithium, FerriteCore, Iris Shaders, ImmediatelyFast, and EntityCulling** — with **zero mandatory client JVM flags**, **zero Mixin conflicts**, and **0-ULP bit-exact world generation**.

---

## Why Ferrum Hypernova?

- **Faster standalone rendering on MC `26.3` RenderPearl:** Direct primitive indirect GPU packing, reusable flat `int[]` staging buffers (`MemorySegment.copy`), collision-free per-layer draw-group matching, and flattened section slice caching deliver **`+41.0%` FPS at 720p** (`523.2 → 737.8 FPS`) and **`+19.5%` FPS / `+26.0%` 1% Low at 1080p Elytra flight** (`477.9 → 571.3 FPS`, outperforming Sodium `0.9.4` standalone at `483.0 FPS` while cutting allocation rate by **-53.9%**).
- **Genuinely complementary *on top of* Sodium, Lithium, FerriteCore & Iris:** Automatically yields chunk rendering to Sodium/Embeddium, shape collisions to Lithium, and light engines to ScalableLux/Starlight — while accelerating the hotspots they leave untouched:
  - **Copy-on-Write `PalettedContainer.copy()`** (`98.3%` zero-copy shares inside Sodium's `ClonedChunkSection` — avoiding `500–730k` chunk section copies per 25–30s!).
  - **Wait-Free 256-Shard Light Snapshot Table** (eliminates vanilla `Long2ObjectOpenHashMap.clone()` churn).
  - **Primitive 6-Long `Climate$RTree` & Compiled Surface `MaterialRuleCompiler`** (eliminates `TargetPoint`, `BlockPos.offset`, and `BulkSectionAccess` worldgen churn).
  - **1-Byte `BlockState` RenderShape + `ClassValue` `skipRendering` Cache** (cuts `Sodium-ChunkWorker` virtual dispatch).
- **Crushes Low-RAM (`-Xmx2G`) GC stutters & smoothes Iris Shaders:** Cuts Young GC pauses by **`-37.6%` to `-47.3%`** under tight `2 GiB` heaps during `1080p` Elytra chunk generation, and improves **1% Low (`+3.6%`)**, **P99 (`-5.5%`)**, and **allocations (`-39.0%`)** with **Iris `1.12.3` + `MakeUp-UltraFast` shaders** at `1080p` (visually audited — zero sky/water/shadow artifacts).
- **Massive Dedicated Server SMP gains (Standalone *and* with Lithium + FerriteCore):** Cuts server allocations by **`-74.4%`** standalone (`589 → 151 MiB/trial`) and **`-27.0%` further** on top of `Lithium + FerriteCore` (`466 → 340 MiB/trial`), with **`-8.7%` faster chunk generation**, **`2.5×` faster biome queries**, and **zero GC pauses** across multi-dimension explosion/entity stress suites.
- **Built-in QoL & Diagnostics (Zero External UI Dependencies):**
  - Native in-game **Config & Live Impact Dashboard** (`/ferrumclient config`, Fabric **Mod Menu**, and NeoForge native **Mods → Config** button) showing real-time **CoW MiB saved**, **light shards published**, **Modpack Synergy**, and one-click **`[Copy Report]`**.
  - Optional zero-overhead **Pulse Mini-HUD** (`/ferrumclient hud`, off by default — literally one boolean check when disabled, auto-hides on F1/F3) displaying `FPS | 1% Low | MSPT/P99` + live color-coded frametime sparkline.
  - Built-in **Stutter Doctor** (`/ferrumclient doctor`) diagnosing GC pressure, heap saturation, chunk meshing, or tick bottlenecks with localized English (`en_us`) & Brazilian Portuguese (`pt_br`) tips.
  - Unbound-by-default keybindings (zero modpack key conflicts), cached single-line **F3** status (`hud.f3Info`), automatic `SystemReport` crash diagnostics, and auto-migrating config schema v4.
- **Bit-exact worldgen & leak-free optional Rust FFM AVX2 (ABI v3):** Zero external Rust crates, built strictly from source in GitHub Actions with SLSA provenance (`windows-x86_64`, `linux-x86_64`, `linux-aarch64` tested under QEMU, plus `-purejava.jar` variants). Verified **0 KiB off-heap leak** via JDK 25 Native Memory Tracking (`-XX:NativeMemoryTracking=summary`) across 10,000 FFM calls and 64 worker threads.

---

## Verified Benchmark Results (Cold-JVM Medians)

> **Test Environment:** AMD Ryzen 5 5600G (65W PPT) · NVIDIA GTX 1660 SUPER · 16 GiB RAM · Windows 11 x86-64 · Eclipse Temurin JDK `25.0.5.1+2-LTS` (`-XX:+UseG1GC`) · Minecraft `26.3` · Render Distance `16` · Simulation Distance `12` · VSync Off · Seed `20260401`.  
> *Full per-trial breakdowns, `720p` sweeps, NeoForge live runs, and FFM NMT soak logs live in [BENCHMARK_RESULTS.md](BENCHMARK_RESULTS.md).*

### 1. Real-World `1080p` Benchmarks (`1920×1080`, Interleaved Paired A/B, `n=3`)

| Scenario (`1920×1080`, RD 16) | Baseline | **+ Ferrum `1.0.0`** | Measured Delta |
|---|---|---|---|
| **Elytra New-Chunk Flight** *(Vanilla → Ferrum)* | `477.9 FPS` · `1% 83.9` · `P99 5.88ms` · `687.3 MiB/s` · `23 GC` | **`571.3 FPS`** · **`1% 105.7`** · **`P99 5.12ms`** · **`316.9 MiB/s`** · **`16 GC`** | **`+19.5%` FPS · `+26.0%` 1% Low · `-53.9%` alloc · `-30.4%` GCs** |
| **Elytra New-Chunk Flight** *(Sodium `0.9.4` → +Ferrum)* | `483.0 FPS` · `1% 96.4` · `674.9 MiB/s` · `20 GC` · `3287 chunks` | `478.4 FPS` · **`1% 100.5`** · **`367.9 MiB/s`** · **`13 GC`** · **`3420 chunks`** | **`+4.3%` 1% Low · `-45.5%` alloc · `-35.0%` GCs · `+133` more chunks streamed** |
| **Elytra New-Chunk Flight** *(6-Mod Stack\* → 7-Mod)* | `463.4 FPS` · `1% 98.2` · `606.8 MiB/s` · `20 GC` | `460.6 FPS` · **`1% 104.1`** · **`365.0 MiB/s`** · **`13 GC`** | **`+6.0%` 1% Low · `-39.8%` alloc · `-35.0%` GCs** |
| **Low-RAM `-Xmx2G` Elytra** *(Vanilla → Ferrum)* | `468.4 FPS` · `1% 78.2` · `P99 6.93ms` · **`93 GC (677ms)`** | **`545.1 FPS`** · **`1% 96.5`** · **`P99 5.71ms`** · **`49 GC (428ms)`** | **`+16.4%` FPS · `+23.4%` 1% Low · `-47.3%` GC pauses · `-52.4%` alloc** |
| **Low-RAM `-Xmx2G` Elytra** *(6-Mod → 7-Mod)* | `P99 6.25ms` · `568.7 MiB/s` · **`85 GC (570ms)`** | **`P99 5.85ms`** · **`363.6 MiB/s`** · **`53 GC (443ms)`** | **`-6.4%` P99 · `-36.1%` alloc · `-37.6%` GC pauses** |
| **Iris Shaders (`MakeUp-UltraFast`)** *(6-Mod → 7-Mod, GPU-bound)* | `125.5 FPS` · `1% 38.8` · `P99 13.78ms` · `583.8 MiB/s` · `16 GC` | `124.9 FPS` · **`1% 40.2`** · **`P99 13.02ms`** · **`355.9 MiB/s`** · **`13 GC`** | **`+3.6%` 1% Low · `-5.5%` P99 · `-39.0%` alloc · `-18.8%` GCs** |

### 2. CPU-Bound `720p` Benchmarks (`1280×720`, `n=5` Medians) & Dedicated Server SMP (`n=5`)

| Scenario | Baseline | **Ferrum `1.0.0`** | Measured Delta |
|---|---|---|---|
| **720p Flight** *(Vanilla → Ferrum Standalone)* | `523.2 FPS` · `1% 90.2` · `674.3 MiB/s` · `28 GC` | **`737.8 FPS`** · **`1% 130.0`** · **`288.1 MiB/s`** · **`14 GC`** | **`+41.0%` FPS · `+44.1%` 1% Low · `-57.3%` alloc · `-50.0%` GCs** |
| **720p Flight** *(Sodium `0.9.4` → Sodium + Ferrum)* | `562.7 FPS` · `630.2 MiB/s` · `22 GC` | **`600.4 FPS`** · **`357.7 MiB/s`** · **`14 GC`** | **`+6.7%` FPS · `-43.2%` alloc · `-36.4%` GCs** |
| **720p Flight** *(6-Mod Stack\* → 7-Mod Interleaved)* | `570.4 FPS` · `1% 118.3` · `P99 4.54ms` · `559.2 MiB/s` · `20 GC` | **`572.6 FPS`** · **`1% 129.0`** · **`P99 4.44ms`** · **`340.3 MiB/s`** · **`13 GC`** | **100% Positive: `+0.4%` Avg · `+9.0%` 1% Low · `-39.1%` alloc · `-35.0%` GCs** |
| **Dedicated Server** *(Vanilla → Ferrum AVX2)* | `ChunkGen 705.1ms` · `Shapes 209.2ms` · `BiomeL 20.1ms` · `589 MiB` | **`675.3ms`** · **`9.20ms`** · **`8.38ms`** · **`151 MiB`** | **`-4.2%` ChunkGen · `22.7×` Shapes · `2.4×` Biomes · `-74.4%` alloc** |
| **Dedicated Server** *(Lithium+FerriteCore → +Ferrum AVX2)* | `ChunkGen 750.1ms` · `BlkUpd 85.2ms` · `BiomeL 20.45ms` · `466 MiB` | **`684.9ms`** · **`70.8ms`** · **`8.04ms`** · **`340 MiB`** | **`-8.7%` ChunkGen · `-16.9%` BlkUpd · `2.5×` Biomes · `-27.0%` alloc** |

*\*6-mod stack: Sodium `0.9.4`, Lithium `0.26.6`, FerriteCore `9.0.0`, Iris `1.12.3`, ImmediatelyFast `1.17.1`, EntityCulling `1.12.3`. Real-world FPS varies by GPU, CPU power limit, shaders, and modpack.*

---

## Installation (Fabric & NeoForge `26.3`)

- **Fabric:** Install **Minecraft `26.3`**, **Fabric Loader `0.20.1+`**, **Fabric API `>=0.168.0+26.3`**, and **Java `25+`**. Drop `ferrum-hypernova-1.0.0+mc26.3-fabric.jar` into `mods/`. *(Optional: **Mod Menu `21.0.0+`** — or use `/ferrumclient config`.)*
- **NeoForge:** Install **Minecraft `26.3`**, **NeoForge `26.3.0.119+`**, and **Java `25+`**. Drop `ferrum-hypernova-1.0.0+mc26.3-neoforge.jar` into `mods/`. Open settings via NeoForge's native **Mods → Ferrum Hypernova → Config** button or `/ferrumclient config`.
- **Pure-Java Variants (`-purejava.jar`):** Zero native binaries bundled — identical gameplay & worldgen optimizations using the 0-ULP Java 25 engine.

### FAQ: Do I need JVM flags?

**No — ordinary Minecraft clients need zero JVM flags.** Out of the box, Ferrum runs its 0-ULP bit-exact `JAVA_FAST` worldgen path plus every rendering, light-shard, CoW memory, and biome optimization at full speed.

**Optional dedicated server / workstation AVX2 bonus:** Adding `--enable-native-access=ALL-UNNAMED` activates the optional Rust FFM AVX2 library (`ferrum_bridge`, ABI v3) for faster server chunk generation (`-8.7%` on top of Lithium + FerriteCore). On clients under default `BALANCED` (`native.clientPolicy=AUTO`), AVX2 automatically yields during active 3D rendering so power-limited CPUs (e.g., 65W laptops/desktops) retain full single-core boost clocks.

---

## Config GUI, Pulse Mini-HUD & Commands

- **In-game GUI:** `/ferrumclient config`, Mod Menu (Fabric), NeoForge Mods → Config, or bind a key under **Controls → Ferrum Hypernova** (unbound by default).
- **Config file:** `config/ferrum-hypernova.properties` (schema v4, auto-generated & auto-migrated — see [CONFIG.md](CONFIG.md)).

| Command | Permission | Description |
|---|---|---|
| `/ferrumclient config` | Client (anyone) | Opens the native Config & Live Impact Dashboard (CoW MiB saved, Modpack Synergy, Capability Ledger, `[Copy Report]`). |
| `/ferrumclient hud` | Client (anyone) | Toggles the optional top-left **Pulse Mini-HUD** + live frametime sparkline (zero cost when off; auto-hides on F1/F3). |
| `/ferrumclient doctor` | Client (anyone) | Runs **Stutter Doctor** to diagnose GC, heap pressure, tick load, or chunk-mesh spikes with actionable localized tips. |
| `/ferrumclient pulse` / `reset` | Client (anyone) | Shows live FPS, 1% Low, P95/P99, CoW/light session savings, or resets the rolling window. |
| `/ferrumclient status` / `compat` | Client (anyone) | Color-formatted client diagnostics & capability ownership ledger + `[Copy Diagnostics]`. |
| `/ferrum status` / `compat` / `pulse` | OP 2+ / Console | Server profile, modules, native bridge, adaptive dispatch, MSPT, and delegation ledger. |
| `/ferrum bench <label> [trials]` | OP 4 + flag / Console | Deterministic server benchmark suite (requires server console or `-Dferrum.enableBenchCommand=true` on a disposable world). |

---

## Building From Source

Requirements: **JDK `25`** and **Rust `1.100.1`** (`native/rust-toolchain.toml`).

```powershell
# Rust unit tests + release native library (locked)
.\scripts\build-native.ps1

# Dual-loader Java 25 build (Fabric + NeoForge + purejava + 44 unit/differential/soak tests)
.\gradlew.bat clean :test :validateAccessWidener :build :neoforge:build --no-daemon

# Full local Windows release bundle + SHA256SUMS
.\scripts\build-release.ps1

# Automated 1080p reproducible benchmarks
.\scripts\run-benchmarks.ps1 -Mode client -Label test_1080p -Scenario elytra -Width 1920 -Height 1080 -Trials 3
```

## Documentation
- [ARCHITECTURE.md](ARCHITECTURE.md) — Shared multi-loader core, Fabric/NeoForge adapters, mixin gating map, Rust ABI v3.
- [BENCHMARK_RESULTS.md](BENCHMARK_RESULTS.md) — Full `1080p`, Low-RAM `-Xmx2G`, Iris Shader, `720p`, Dedicated Server, and FFM NMT soak results.
- [COMPATIBILITY_MATRIX.md](COMPATIBILITY_MATRIX.md) — Companion mods, visual shader QA, and verified-disjoint delegation rules.
- [CONFIG.md](CONFIG.md) — Schema v4 configuration reference, live toggles, profiles, and benchmark flags.
- [MODRINTH_REVIEW_NOTES.md](MODRINTH_REVIEW_NOTES.md) — Security & reproducible Rust CI build verification guide for platform moderators.
- [DECISIONS.md](DECISIONS.md) & [FERRUM_PROGRESS.md](FERRUM_PROGRESS.md) — Architectural Decision Records and engineering milestone log.

## License
MIT — see [LICENSE](LICENSE).
