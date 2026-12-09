# COMPATIBILITY_MATRIX.md — Ferrum Hypernova (`0.2.0-alpha.1`)

## Target Environment
- **Minecraft:** Java Edition `26.3` (official deobfuscated release)
- **Mod Loader:** Fabric Loader `0.20.1` (`>=0.18.0`)
- **Fabric API:** `0.168.0+26.3` (`>=0.168.0`)
- **Java:** `25` (verified on Eclipse Temurin `25.0.5.1+2-LTS`)
- **Native Acceleration:** Optional `windows-x86_64` (`ferrum_bridge.dll`, Rust `v0.2.0` ABI v3, requires `--enable-native-access=ALL-UNNAMED`). Default `native.clientPolicy=AUTO` runs AVX2 on dedicated servers and during client spawn generation while guarding active 3D rendering on `CONSERVATIVE`/`BALANCED`. Linux/macOS/ARM64 and standard launchers without that flag run the **100% pure-Java fallback** cleanly.

## Verified-Disjoint Bytecode Audit (MC `26.3`)
Direct `javap` inspection of `run/compat_cache/*.jar` established:
- **`lithium 0.26.6+mc26.3`** hooks `Shapes`, `PalettedContainer` (`no_locking`, `serialization`, `random_block_ticking`, `debug/palette`), `StrategyMixin` (`LithiumHashPalette`), and `Biome` (`spread_ice`, `temperature_cache`). It does **not** touch `BiomeManager`, `Climate$RTree`, `PalettedContainer#reencodeContents`, `PalettedContainer#get(int)`, or `LayerLightSectionStorage`. In 7-mod JFR (`gen2_7mod.jfr` vs `gen2_6mod.jfr`), keeping `PalettedContainerLookupMixin` active still cut `PalettedContainer.get` CPU samples by **-39.7%** (`131 → 79`) alongside `LithiumHashPalette`.
- **`ferritecore 9.0.0`** hooks `PalettedContainer` threading-detector access only (`malte0811.ferritecore.mixin.threaddetec.PalettedContainerMixin`), leaving `reencodeContents` and `get(int)` untouched.
- **None** of the 6 companion mods touch `DataLayerStorageMap`, `visibleSectionData`, `updatingSectionData`, `swapSectionMap`, or `topSections`.
- Users who prefer `0.1.0-alpha.1`-style coarse delegation around Lithium/FerriteCore can set `compat.strictDelegate=true` (or `-Dferrum.compat.strictDelegate=true`).

## Tested Mod Configurations (Verified In-Game on MC `26.3`, Cold-JVM Trials)

| Configuration | Companion Mods & Exact Versions | Side | Status | Delegated Mixins (Auto-Skipped) | Measured Median |
|---|---|---|---|---|---|
| **A. Vanilla** (`passthrough=true`) | None | Client + Server | **PASS** | All optimization mixins suppressed | `flight` (`n=5`): `523.2 FPS`, `1% 90.2`, `674.3 MiB/s`, `28 GCs`; server (`n=5`): `gen 731.4 ms`, `alloc 594 MiB` |
| **B1. Ferrum Only (Default `AUTO`, ABI v3)** | None | Client + Server | **PASS** | None (all 26 common + 11 client active) | `flight` (`n=5`): **`737.8 FPS` (+41.0%)**, **`1% 130.0` (+44.1%)**, **`288.1 MiB/s` (-57.3%)**, **`14 GCs (309 ms)`**; `sweep` (`n=5`): **`994.4 FPS`**, **`1% 225.8`**, **`115.9 MiB/s`**; server (`n=5`): **`gen 659.0 ms` (-9.9%)**, **`alloc 175 MiB` (-70.5%)** |
| **B2. Ferrum Only (Pure-Java Fallback)** | None (`-Dferrum.native=false`, stripped JAR, `--illegal-native-access=deny`) | Client + Server + JAR Probes | **PASS** | None (`NativeBridge` activates `JAVA_FAST`) | `flight` (`n=3`): **`740.8 FPS`**, **`1% 130.0`**, **`294.7 MiB/s`**, **`14 GCs (294 ms)`**; server (`n=5`): `gen 706.0 ms`, `alloc 210 MiB` |
| **B3. Ferrum Only (`FORCE_NATIVE`)** | None (`-Dferrum.native.clientPolicy=FORCE_NATIVE`) | Client | **PASS** | None (AVX2 allowed during 3D render) | `flight` (`n=3`): `720.1 FPS`, `1% 123.2`, `293.3 MiB/s`, `14 GCs (300 ms)` |
| **C. Sodium Only** (`passthrough=true`) | `sodium 0.9.4+mc26.3` | Client | **PASS** | All Ferrum optimization mixins suppressed | `flight` (`n=5`): `562.7 FPS` `[546.3..565.7]`, `1% 107.7`, `630.2 MiB/s`, `22 GCs (400 ms)` |
| **D. Sodium + Ferrum** | `sodium 0.9.4+mc26.3` | Client | **PASS** | 9 `*ChunkRenderMixin` + `SectionCompilerTelemetryMixin` | `flight` (`n=5`): **`600.4 FPS` (+6.7%, `[587.0..606.1]`)**, **`Med 679.1` (+7.5%)**, **`1% 114.5` (+6.3%)**, **`MSPT 8.75 ms` (-7.0%)**, **`357.7 MiB/s` (-43.2%)**, **`14 GCs (288 ms)`**, `0` conflicts; `sweep` (`n=5`): **`948.8 FPS`**, **`1% 219.9`**, **`170.7 MiB/s`** |
| **E. Full 7-Mod Ecosystem Stack** | `sodium 0.9.4+mc26.3`, `lithium 0.26.6+mc26.3`, `ferritecore 9.0.0`, `iris 1.12.3+mc26.3`, `immediatelyfast 1.17.1+26.3`, `entityculling 1.12.3` *(64 Fabric entries)* | Client | **PASS** | 9 `*ChunkRenderMixin`, `SectionCompilerTelemetryMixin`, `ShapesOptimizationMixin` *(24 common optimization mixins remain active)* | vs 6-mod (`572.2 FPS`, `1% 114.2`, `P99 4.62 ms`, `554.6 MiB/s`, `20 GCs`): `564.2 FPS` `[527.6..576.8]` *(-1.4%, overlapping)*, **`1% 121.9` (+6.7%)**, **`P99 4.56 ms` (-1.3%)**, **`362.9 MiB/s` (-34.6%)**, **`14 GCs (266 ms)` (-30.0% count / -24.4% ms)**, `0` conflicts |
| **F. Dedicated Server Stack** | `lithium 0.26.6+mc26.3`, `ferritecore 9.0.0` | Server | **PASS** | `ShapesOptimizationMixin` only | `n=5`: **`gen 665.4 ms` (-9.0%)**, **`lkp 2.75 ms` (1.75×)**, **`bioL 8.33 ms` (2.39×)**, **`bioS 7.19 ms` (1.87×)**, `alloc 378 MiB` (-36.4%), exact checksums (`895000`, `1640186`, `799536`) |
| **G. Multi-Dim Stress & Reload** | None (`Overworld`, `Nether`, `End`) | Server | **PASS** | None | Initial: `852 MiB` alloc, `1 GC (55 ms)`, `308 MiB` heap, `Save=true` (`9109a324969a39a9`); Reload: `448 MiB` alloc, `0 GCs`, `DimBiomeIso=true` (`996be3adb12f17ad`) |

## Additional Automatic Delegation Rules
- **ScalableLux / Starlight (`scalablelux`, `starlight`):** All 3 `*LightMixin` classes (`DataLayerStorageMapLightMixin`, `LayerLightSectionStorageLightMixin`, `SkyLightSectionStorageLightMixin`) are auto-skipped via `FerrumMixinPlugin` *(unit-tested in `CompatibilityLedgerTest`)*.
- **Strict compatibility toggle (`compat.strictDelegate=true`):** Also skips `BiomeManagerOptimizationMixin`, `ClimateRTreeBiomeMixin`, `PalettedContainerMemoryMixin`, and `PalettedContainerLookupMixin` when `lithium` or `ferritecore` is installed *(ablation verified in-game on the 7-mod stack, `n=3`, `0` conflicts)*.
- **Subclassed `BiomeSource` mods:** `ChunkGeneratorWorldgenMixin` enforces an exact class match (`== MultiNoiseBiomeSource.class`), delegating custom subclasses while still reclaiming `SamplerContext` cached buffers.
- **Legacy RNG dimensions (`LegacyRandomSource`):** All positional Xoroshiro mixins guard with `instanceof XoroshiroRandomSource.XoroshiroPositionalRandomFactory`.

## Known Version Notes
- Use **Iris `1.12.3+mc26.3` or newer** with **Sodium `0.9.4+mc26.3`** (older Iris builds targeted Sodium `0.9.4-beta.2`).
- Zero mixin conflicts, crashes, or Ferrum-originated warnings observed across all verified configurations above.
