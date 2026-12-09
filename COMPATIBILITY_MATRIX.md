# COMPATIBILITY_MATRIX.md

*Every row marked ✅ Verified was actually launched, joined a world, and completed multi-trial scripted gameplay/server testing on Minecraft `26.3`.*

## Base Environment
- **Minecraft Java Edition:** `26.3` (deobfuscated official Mojang names)
- **Fabric Loader:** `0.20.1` (`>=0.20.0` declared)
- **Fabric API:** `0.168.0+26.3` (`>=0.168.0` declared; `0.169.0+26.3` also available on Modrinth)
- **Java:** Temurin OpenJDK `25.0.5.1+2-LTS` (`>=25` declared)
- **OS / Native Target:** Windows 11 x86-64 (`ferrum_bridge.dll` ABI v2 bundled; pure Java fallback verified on missing DLL & denied `--enable-native-access`)

## Verified Configurations

| Configuration | Exact Mod Versions | Observed Delegations & Skipped Mixins | Gameplay / Test Result | Status |
|---|---|---|---|---|
| **Vanilla 26.3 + Ferrum (Client, Native AVX2)** | `ferrum 0.1.0-alpha.1` | None (all Ferrum optimizations active) | 5× `sweep` (`936.5 FPS`) + 5× `flight` (`573.9–593.4 FPS`, `-28.2%` alloc) | ✅ **Verified** |
| **Vanilla 26.3 + Ferrum (Client, Java Fallback)** | `ferrum 0.1.0-alpha.1` (`-Dferrum.native=false`) | Native disabled; Java fast-path active | `flight` (`625.1 FPS`, `471.1 MiB/s` alloc), zero errors | ✅ **Verified** |
| **Vanilla 26.3 + Ferrum (Server, Native + Fallback)** | `ferrum 0.1.0-alpha.1` | None; client mixins excluded | 5× native + 5× fallback + save/reload persistence (`overworld`/`nether`/`end`) | ✅ **Verified** |
| **Sodium + Ferrum (Client)** | `sodium 0.9.4+mc26.3` + `ferrum` | `chunk.render -> sodium` (all 6 `*ChunkRenderMixin` + `SectionCompilerTelemetryMixin` skipped) | 5× `sweep` + 5× `flight`; FPS parity, **-14.8% to -15.7% alloc**, **-8.5% to -13.2% GC pause** | ✅ **Verified** |
| **Full 7-Mod Ecosystem Stack (Client, 64 mods total)** | `sodium 0.9.4+mc26.3`, `lithium 0.26.6+mc26.3`, `ferritecore 9.0.0`, `iris 1.12.3+mc26.3`, `immediatelyfast 1.17.1+26.3`, `entityculling 1.12.3`, `ferrum 0.1.0-alpha.1` | `chunk.render -> sodium`, `shapes/biome/simulation -> lithium`, `memory.dedup -> ferritecore`, `shader.pipeline -> iris`, `render.immediate -> immediatelyfast`, `render.entityCulling -> entityculling` (`worldgenNoise` + `chunkLight` stay active!) | 3× `flight` (`562.7 FPS` vs `559.4` stack-only, `15` vs `15` GCs, `0.1% low 34.3 vs 33.0`) | ✅ **Verified** |
| **Dedicated Server Stack** | `lithium 0.26.6+mc26.3`, `ferritecore 9.0.0`, `ferrum 0.1.0-alpha.1` | `Shapes`, `BiomeManager`, `ClimateRTree`, `PalettedContainer` mixins skipped at class-load | 2× full server suite, exact checksums (`895000`, `1640186`, `799536`), zero errors | ✅ **Verified** |
| **Missing Native DLL (Stripped JAR)** | `ferrum-no-native-test.jar` (DLL deleted) | `NativeBridge` reports missing resource → Java fallback | Clean startup, `isLoaded() == false`, zero exceptions | ✅ **Verified** |
| **Restricted JVM (`--illegal-native-access=deny`)** | `ferrum-hypernova-0.1.0-alpha.1.jar` | Catches `IllegalCallerException` → Java fallback | Clean startup, `isLoaded() == false`, zero crash | ✅ **Verified** |

## Known Upstream Notes
- Earlier `sodium 0.9.4-beta.2` broke `iris <=1.12.0`; updating to stable **`sodium 0.9.4+mc26.3` + `iris 1.12.3+mc26.3`** resolved the upstream incompatibility completely.
- **ScalableLux / Starlight** and **C2ME** are tracked in `CompatibilityLedger` (`chunk.light`, `chunk.async`), though not separately installed in this test pass.
- **NeoForge:** Not implemented in `0.1.0-alpha.1`. Core/cache/profiler/adaptive/scheduler/native packages contain zero Fabric dependencies for future multi-loader extension.
