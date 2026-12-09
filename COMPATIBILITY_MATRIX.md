# COMPATIBILITY_MATRIX.md — Ferrum Hypernova (`0.1.0-alpha.1`)

## Target Environment
- **Minecraft:** Java Edition `26.3` (official deobfuscated release)
- **Mod Loader:** Fabric Loader `0.20.1` (`>=0.18.0` compatible baseline)
- **Fabric API:** `0.168.0+26.3` (`>=0.168.0`)
- **Java:** `25` (verified on Eclipse Temurin `25.0.5.1+2-LTS`)
- **Native Acceleration:** Optional `windows-x86_64` (`ferrum_bridge.dll`, Rust ABI v2); Linux/macOS/ARM64 and JVMs without `--enable-native-access=ALL-UNNAMED` automatically run the pure-Java fallback.

## Tested Mod Configurations (All Verified In-Game on MC `26.3`)

| Configuration | Companion Mods & Exact Versions | Side | Status | Delegated Mixins (Auto-Skipped) | Measured Summary |
|---|---|---|---|---|---|
| **A. Vanilla** (`passthrough=true`) | None | Client + Server | **PASS** | All optimization mixins suppressed | `flight` `510.8 FPS`, `660.3 MiB/s`; `sweep` `893.8 FPS`, `379.5 MiB/s` |
| **B1. Ferrum Only (Native AVX2)** | None | Client + Server | **PASS** | None (all active) | `flight` **`588.2 FPS` (+15.2%)**, **`413.7 MiB/s` (-37.3%)**, `14 GCs`; `sweep` **`937.6 FPS` (+4.9%)**, **`182.1 MiB/s` (-52.0%)**, `6 GCs` |
| **B2. Ferrum Only (Pure-Java Fallback)** | None (`-Dferrum.native=false`, stripped JAR, `--illegal-native-access=deny`) | Client + Server + Probe | **PASS** | None (`NativeBridge` gracefully falls back to `JAVA_FAST`) | `flight` **`593.0 FPS`** (`n=3`), `422.8 MiB/s`, `15 GCs` |
| **C. Sodium Only** (`passthrough=true`) | `sodium 0.9.4+mc26.3` | Client | **PASS** | All Ferrum mixins suppressed | `flight` `549.8 FPS`, `627.3 MiB/s`, `18 GCs`, `1,497 MiB` heap |
| **D. Sodium + Ferrum** | `sodium 0.9.4+mc26.3` | Client | **PASS** | 6 `*ChunkRenderMixin` + `SectionCompilerTelemetryMixin` | `flight` `539.7 FPS` (`MedFPS` `608.4`), **`485.5 MiB/s` (-22.6%)**, **`16 GCs`**, **`1,149 MiB` heap (-23.2%)**, `0` conflicts |
| **E. Full 7-Mod Ecosystem Stack** | `sodium 0.9.4+mc26.3`, `lithium 0.26.6+mc26.3`, `ferritecore 9.0.0`, `iris 1.12.3+mc26.3`, `immediatelyfast 1.17.1+26.3`, `entityculling 1.12.3` *(64 total Fabric entries)* | Client | **PASS** | 6 `*ChunkRenderMixin`, `SectionCompilerTelemetryMixin`, `ShapesOptimizationMixin`, `BiomeManagerOptimizationMixin`, `ClimateRTreeBiomeMixin`, `PalettedContainerMemoryMixin` *(Light + all 11 Worldgen mixins stay active)* | `flight` `534.3 FPS` (`n=5`, `MedFPS` `585.5`, 6-mod baseline `542.0` `n=3`), **`506.6 MiB/s` (-10.0%)**, **`13 GCs (242 ms)`** vs `15 (268 ms)`, `0` conflicts |
| **F. Dedicated Server Stack** | `lithium 0.26.6+mc26.3`, `ferritecore 9.0.0` | Server | **PASS** | `ShapesOptimizationMixin`, `BiomeManagerOptimizationMixin`, `ClimateRTreeBiomeMixin`, `PalettedContainerMemoryMixin` | Exact checksums (`895000`, `1640186`, `799536`); stress suite **`OW 2912.2 ms`**, **`1008 MiB` alloc (-15.8%)**, **`506 MiB` heap (-23.8%)**, exact 3-dim biome hash `996be3adb12f17ad` |
| **G. Multi-Dim Save & Reload** | None (`Overworld`, `Nether`, `End`) | Server | **PASS** | None | Persisted `DIAMOND_BLOCK`/`GOLD_BLOCK`/`EMERALD_BLOCK` sentinels verified across cold restart; exact biome hash `996be3adb12f17ad` |

## Additional Automatic Delegation Rules
- **ScalableLux / Starlight (`scalablelux`, `starlight`):** `DataLayerStorageMapLightMixin` is auto-skipped via `FerrumMixinPlugin` *(rule verified in `CompatibilityLedgerTest`; mods not separately available/installed in this MC `26.3` test cache)*.
- **Subclassed `BiomeSource` mods:** `ChunkGeneratorWorldgenMixin` uses an exact class check (`this.biomeSource.getClass() == MultiNoiseBiomeSource.class`) so custom modded biome sources keep their unmodified `createResolverForChunk` implementation while still reclaiming `SamplerContext` cached buffers safely.
- **Legacy RNG dimensions (`LegacyRandomSource`):** `VerticalGradientConditionWorldgenMixin`, `MaterialSystemWorldgenMixin`, and `AquiferWorldgenMixin` guard with `instanceof XoroshiroRandomSource.XoroshiroPositionalRandomFactory`, delegating transparently to vanilla for non-Xoroshiro factories.

## Known Version Notes
- Use **Iris `1.12.3+mc26.3` or newer** with **Sodium `0.9.4+mc26.3`** (older Iris builds targeted Sodium `0.9.4-beta.2` and crash independently of Ferrum).
- No incompatibilities or mixin conflicts were observed across any supported MC `26.3` combination above.
