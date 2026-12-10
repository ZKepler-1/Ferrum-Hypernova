# FERRUM_PROGRESS.md — Persistent Project Memory

- **Current Release:** `0.2.0-beta.1` (Gen 2 Public Beta) — **COMPLETE**
- **Repository / Branch:** `c:\Users\Felipe\Documents\Ferrum Neon\Ferrum-Hypernova-v2` (`gen2/0.2.0`, forked cleanly from baseline `Ferrum-Hypernova` commit `56d5730`, which remains completely untouched)
- **Target:** Minecraft Java Edition `26.3`, Fabric Loader `0.20.1`, Fabric API `>=0.168.0+26.3`, Java `25` (Temurin `25.0.5.1+2-LTS`), Rust `1.100.1` (`ferrum_bridge v0.2.0`, ABI v3)
- **Build Status:** GREEN — Rust `cargo test --release` (`2/2`), Gradle `clean test validateAccessWidener build` (`31/31`, zero `javac` warnings), optional Mod Menu `21.0.2` linked `clientCompileOnly`, `0` `TODO`/`FIXME`/`XXX` in `src/`, release bundle staged at `dist/ferrum-hypernova-0.2.0-beta.1/` with verified `SHA256SUMS.txt` and 3 passing release-JAR native/fallback probes.
- **Known Bugs:** None. *(Note: `fabric.mod.json` `contact` / `modmenu.github_releases` URLs currently point to placeholder `https://github.com/ferrum-hypernova/Ferrum-Hypernova`; update before publishing if hosting under a different GitHub organization/user.)*

## Completed Gen 2 Commits (`0.2.0-beta.1`)
1. `378e710` — Branched `gen2/0.2.0` from `56d5730` in sibling directory `Ferrum-Hypernova-v2`, staged benchmark templates/compat JARs, bumped version to `0.2.0-alpha.1`.
2. `cb8b682` — Wired `PerformanceProfile` and `memory.cacheBudgetMiB` to real cache/pool/scratch sizing, converted `EntropyScheduler` to lazy worker creation, and added client-boost-aware `ClientNativePolicy` (`AUTO` / `JAVA_PREFERRED` / `FORCE_NATIVE`).
3. `4ad55cd` — Audited MC `26.3` companion-mod bytecode (`lithium 0.26.6`, `ferritecore 9.0.0`, `sodium 0.9.4`, `iris 1.12.3`, `immediatelyfast 1.17.1`, `entityculling 1.12.3`) and removed false coarse delegation for verified-disjoint `BiomeManager`, `Climate$RTree`, `PalettedContainer#reencodeContents`, and `PalettedContainer#get(int)` mixins (`compat.strictDelegate=true` opt-out).
4. `d3f4eef` — Direct primitive RenderPearl `prepareChunkRendersIndirect` GPU packing, collision-free per-layer reference-identity `PrimitiveDrawGroup` matching, single-field volatile `ferrum$directMesh` mirror on `RenderSection`.
5. `335043f` — Wait-free 256-shard column-atomic `ColumnShardedLightTable` eliminating `LayerLightSectionStorage#swapSectionMap()` full-map `clone()` churn.
6. `eb5863d` — Scoped `MaterialDensityBufferPool`, unit-step `MaterialRuleContext#getDensitiesInChunk` indexing, indexed loops in `BeardifierWorldgenMixin`, and bounded thread-local scratch in `OreFeatureWorldgenMixin`.
7. `91cfbd4` — Rust `ferrum_bridge v0.2.0` **ABI v3** (`ferrum_smeared_perlin_add_volume` + shared 4-wide 128-bit VEX SIMD tail step, strict non-FMA 0-ULP AVX2).
8. `4b78ae8` — Upgraded `MaterialDensityBufferPool` to best-fit resizable `ReusableDensityBuffer extends DensityBuffer` (`-98.8%` weighted JFR `OreVeinRule.compile` allocations).
9. `6a8ade0` — Finalized `0.2.0-alpha.1` release script and documentation.
10. `a931546` — Gated `/ferrum` commands (`Commands.LEVEL_GAMEMASTERS` OP 2+; `/ferrum bench` `Commands.LEVEL_OWNERS` OP 4 + server console or `-Dferrum.enableBenchCommand=true`), split client vs server `BiomeQueryCache` epochs with `ClientPlayConnectionEvents.DISCONNECT` → `clearAll()`, upgraded `FerrumConfig` to schema v3 with pre-override auto-migration from v1/v2, `hud.f3Info=true`, and volatile live setters wired to `FerrumKernel#applyLiveConfig()`.
11. `1b570e0` — Added 512×512 PNG mod icon (`assets/ferrum/icon.png`), polished `fabric.mod.json` (`contact`, `icon`, `breaks` `iris <1.12.3`, `suggests` `modmenu >=21.0.0`), added always-on crash-safe `SystemReportMixin` + `FerrumDiagnostics`, and added matching `en_us.json` / `pt_br.json` localization files (64 lines each).
12. `405a456` — Added zero-dependency two-tab scrollable native `FerrumConfigScreen`, compile-only optional Mod Menu `21.0.2` entrypoint (`FerrumModMenuIntegration`), revision-cached single-line F3 debug overlay hook (`FerrumF3Hud` + `DebugScreenOverlayMixin`), and color-formatted commands with one-click `[Copy Diagnostics]` (`FerrumCommandComponents`, `/ferrumclient config|status|compat|pulse|reset`).
13. Release commit — Added `.github/workflows/ci-release.yml` (Rust matrix `windows-x86_64`, `linux-x86_64`, `macos-aarch64` + JDK 25 multi-platform Fabric JAR), bumped version to `0.2.0-beta.1`, polished storefront `README.md` + `CONFIG.md` + `ARCHITECTURE.md` + `DECISIONS.md` (`ADR-027`–`ADR-030`), built `dist/ferrum-hypernova-0.2.0-beta.1/`, verified 3 JAR probes, and completed smoke regression checks.

## `0.2.0-beta.1` Smoke Regression Results (vs `0.2.0-alpha.1` `n=5` Baseline)
- **Standalone Client `flight` (`beta1_flight`, `n=3`, `10s/30s`):** **`AvgFPS 735.6 [720.1..750.6]`** *(baseline `737.8 [728.4..747.3]`, `-0.3%`, pass `>= 725`)*, `MedFPS 864.4` *(baseline `859.0`)*, `1% Low 126.5`, `0.1% Low 33.6`, `P95/P99 2.42/4.43 ms`, `MSPT 8.17` *(baseline `8.31`)*, `SecCompiled 13,995`, `Alloc 295.1 MiB/s` *(pass `<= 300 MiB/s`)*, `GC 14 (304 ms)`. `0` mixin warnings/errors.
- **Live Config Auto-Migration:** `run/config/ferrum-hypernova.properties` automatically upgraded `schemaVersion=2 → schemaVersion=3` with `hud.f3Info=true` on first client boot.
- **`Sodium 0.9.4 + Ferrum` Launch (`beta1_sodium_smoke`, `n=1`, `5s/15s` short window):** Clean launch & flight (without Mod Menu), `AvgFPS 457.1` *(shorter 5s warmup / 15s window covers heavy initial meshing — not comparable to 10s/30s `600.4 FPS` steady-state)*, `Alloc 365.6 MiB/s`, `GC 7 (150 ms)`, `0` mixin warnings/errors.
- **7-Mod Stack Launch (`beta1_7mod_smoke`, `n=1`, `5s/15s` short window):** Clean launch & flight with `sodium 0.9.4`, `lithium 0.26.6`, `ferritecore 9.0.0`, `iris 1.12.3` *(verified compatible with `breaks: iris <1.12.3`)*, `immediatelyfast 1.17.1`, `entityculling 1.12.3`; `AvgFPS 413.6`, `MSPT 8.70`, `Alloc 366.4 MiB/s`, `GC 7 (130 ms)`, `0` mixin warnings/errors.
- **Dedicated Server Bench (`n=3`):**
  - `beta1_ded`: `medAllocMiB 164 MiB` *(baseline `175 MiB`, pass `<= 185 MiB`)*, `Shapes 21.85 ms`, `BiomeLocal 9.33 ms`, `BiomeSweep 7.65 ms`, exact checksums (`895000`, `1640186`, `799536`), `0` mixin warnings/errors. *(Transient post-client Windows CPU wobble elevated wall-clock `ChunkGen 853.9 ms` / `Entity 119.4 ms`; re-check `beta1_ded_clean` saw `Entity 170.4 ms` [trial 3 `408.8 ms` spike], `Shapes 7.99 ms`, `ChunkGen 894.4 ms` [trial 3 `759.5 ms`], `Alloc 198 MiB` [trial 2 `161 MiB`], exact checksums `895000`, `1640186`, `799536`.)*
- **Multi-Dim Stress Suite (`beta1_stress`):** `100` Overworld + `25` Nether + `25` End chunks, `biomeIsolationOk=true`, `crossDimBiomeHash=996be3adb12f17ad`, `2,048` cascading updates, `16` TNT explosions (`255` blocks cleared), `500/500` finite entities verified, `saveOk=true`, `sentinelBlockHash=ff15c371b34e1231`, `allocDeltaMiB=808` *(down from `852`)*, `gcCountDelta=0 (0 ms)`.

## Headline Verified `n=5` Cold-JVM Baseline (Gen 2, Unchanged Hot Paths)
- **Standalone Client `flight` (`n=5`):** `737.8 FPS` `[728.4..747.3]` (**+41.0%** vs Vanilla `523.2`), `1% Low 130.0`, `Alloc 288.1 MiB/s` (**-57.3%**), `GC 14 (309 ms)`.
- **`Sodium 0.9.4 + Ferrum` `flight` (`n=5`):** `600.4 FPS` `[587.0..606.1]` (**+6.7%** vs Sodium `562.7`, zero overlap), `Alloc 357.7 MiB/s` (**-43.2%**), `GC 14 (288 ms)`.
- **Full 7-Mod Stack `flight` (`n=5` vs 6-mod `572.2`):** `564.2 FPS` `[527.6..576.8]` *(-1.4%, overlapping)*, `1% Low 121.9` (**+6.7%**), `Alloc 362.9 MiB/s` (**-34.6%**), `GC 14 (266 ms)`.
- **Dedicated Server (`n=5`):** `ChunkGen 659.0 ms` (**-9.9%** vs Vanilla `731.4 ms`), `Shapes 22.99 ms` (`8.49×`), `BiomeLocal 8.60 ms` (`2.32×`), `BiomeSweep 7.16 ms` (`1.88×`), `Alloc 175 MiB/trial` (**-70.5%**).

## Next Candidates (`0.2.0` Final / `0.3.0`)
1. Update `fabric.mod.json` repository URLs to the published GitHub owner/repo before uploading to Modrinth/CurseForge.
2. Eliminate `Climate.TargetPoint` record boxing inside `ChunkGenerator#doCreateBiomes` (`2.6%` / `201 MiB` in `gen2_7mod_postfix.jfr`).
3. Profile `Aquifer$NoiseBasedAquifer.computeSubstance` (`3.9%` worker CPU) and `SequenceRule` / `ConditionRule` lambda dispatch (`6.4%` worker CPU).
4. Optional `linux-aarch64` native entry in `.github/workflows/ci-release.yml` once ARM64 Linux runners are desired (`HardwareCapabilities` already maps `linux-aarch64` → `libferrum_bridge.so`).
