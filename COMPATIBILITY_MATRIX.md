# COMPATIBILITY_MATRIX.md — Ferrum Hypernova (`0.1.0-alpha.1`)

## Target Environment
- **Minecraft:** Java Edition `26.3` (official deobfuscated release)
- **Mod Loader:** Fabric Loader `0.20.1` (`>=0.18.0`)
- **Fabric API:** `0.168.0+26.3` (`>=0.168.0`)
- **Java:** `25` (verified on Eclipse Temurin `25.0.5.1+2-LTS`)
- **Native Acceleration:** Optional `windows-x86_64` (`ferrum_bridge.dll`, Rust ABI v2, requires `--enable-native-access=ALL-UNNAMED`). Linux/macOS/ARM64 and standard launchers without that flag automatically run the **100% pure-Java fallback**.

## Tested Mod Configurations (All Verified In-Game on MC `26.3`, `n=5` Cold-JVM Trials)

| Configuration | Companion Mods & Exact Versions | Side | Status | Delegated Mixins (Auto-Skipped) | Measured Median (`n=5`) |
|---|---|---|---|---|---|
| **A. Vanilla** (`passthrough=true`) | None | Client + Server | **PASS** | All optimization mixins suppressed | `flight` `510.8 FPS`, `660.3 MiB/s`; `sweep` `893.8 FPS`, `379.5 MiB/s` |
| **B1. Ferrum Only (Native AVX2)** | None | Client + Server | **PASS** | None (all active) | `flight` **`658.6 FPS` (+28.9%)**, **`426.0 MiB/s` (-35.5%)**, `1% low 115.3`, `MSPT 8.28 ms`; `sweep` **`962.7 FPS` (+7.7%)**, **`179.3 MiB/s` (-52.8%)**, `6 GCs` |
| **B2. Ferrum Only (Pure-Java Fallback)** | None (`-Dferrum.native=false`, stripped JAR, `--illegal-native-access=deny`) | Client + Server + Probe | **PASS** | None (`NativeBridge` activates `JAVA_FAST`) | `flight` **`678.7 FPS` (+32.9%)**, `MedFPS 832.2`, `430.1 MiB/s`, `15 GCs`; server `AllocMed 247 MiB` |
| **C. Sodium Only** (`passthrough=true`) | `sodium 0.9.4+mc26.3` | Client | **PASS** | All Ferrum mixins suppressed | `flight` `549.8 FPS`, `627.3 MiB/s`, `18 GCs`; `sweep` `877.1 FPS`, `292.8 MiB/s`, `8 GCs` |
| **D. Sodium + Ferrum** | `sodium 0.9.4+mc26.3` | Client | **PASS** | 6 `*ChunkRenderMixin` + `SectionCompilerTelemetryMixin` | `flight` **`561.6 FPS` (+2.1%)**, `Med 643.0` (+5.4%), **`488.5 MiB/s` (-22.1%)**, `16 GCs`; `sweep` **`920.3 FPS` (+4.9%)**, **`224.5 MiB/s` (-23.3%)**, `7 GCs`, `0` conflicts |
| **E. Full 7-Mod Ecosystem Stack** | `sodium 0.9.4+mc26.3`, `lithium 0.26.6+mc26.3`, `ferritecore 9.0.0`, `iris 1.12.3+mc26.3`, `immediatelyfast 1.17.1+26.3`, `entityculling 1.12.3` *(64 Fabric entries)* | Client | **PASS** | 6 `*ChunkRenderMixin`, `SectionCompilerTelemetryMixin`, `ShapesOptimizationMixin`, `BiomeManagerOptimizationMixin`, `ClimateRTreeBiomeMixin`, `PalettedContainerMemoryMixin`, `PalettedContainerLookupMixin` *(Light + all 14 Worldgen mixins stay active)* | Native: `529.1 FPS`, **`505.3 MiB/s` (-9.3%)**, **`13 GCs (244 ms)`**, **`1,260 MiB` heap (-7.6%)**; Java fb: **`540.2 FPS` (`Med 600.3` +1.7% vs 6-mod `590.2`)**, **`P99 4.67 ms`**, **`MSPT 8.07 ms`**, **`503.8 MiB/s` (-9.5%)**, **`13 GCs (247 ms)`**, `0` conflicts |
| **F. Dedicated Server Stack** | `lithium 0.26.6+mc26.3`, `ferritecore 9.0.0` | Server | **PASS** | `ShapesOptimizationMixin`, `BiomeManagerOptimizationMixin`, `ClimateRTreeBiomeMixin`, `PalettedContainerMemoryMixin`, `PalettedContainerLookupMixin` *(all 5 verified in startup log)* | Exact checksums (`895000`, `1640186`, `799536`), `AllocMed 455 MiB`; stress **`OW 2822.0 ms` (-8.0%)**, **`Expl 112.4 ms` (-32.9%)**, **`Alloc 1042 MiB` (-12.9%)**, exact 3-dim biome hash `996be3adb12f17ad` |
| **G. Multi-Dim Save & Reload** | None (`Overworld`, `Nether`, `End`) | Server | **PASS** | None | Persisted `DIAMOND_BLOCK`/`GOLD_BLOCK`/`EMERALD_BLOCK` sentinels verified across cold restart; exact biome hash `996be3adb12f17ad` |

## Additional Automatic Delegation Rules
- **ScalableLux / Starlight (`scalablelux`, `starlight`):** `DataLayerStorageMapLightMixin` is auto-skipped via `FerrumMixinPlugin` *(unit-tested in `CompatibilityLedgerTest`)*.
- **Subclassed `BiomeSource` mods:** `ChunkGeneratorWorldgenMixin` enforces an exact class match (`== MultiNoiseBiomeSource.class`), delegating custom subclasses cleanly while still reclaiming `SamplerContext` cached buffers.
- **Legacy RNG dimensions (`LegacyRandomSource`):** All positional Xoroshiro mixins guard with `instanceof XoroshiroRandomSource.XoroshiroPositionalRandomFactory`.

## Known Version Notes
- Use **Iris `1.12.3+mc26.3` or newer** with **Sodium `0.9.4+mc26.3`** (older Iris builds targeted Sodium `0.9.4-beta.2`).
- Zero mixin conflicts or crashes observed across all verified configurations above.
