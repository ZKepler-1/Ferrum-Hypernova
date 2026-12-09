# COMPATIBILITY_MATRIX.md

*Only configurations directly executed in this repository are marked Verified.*

## Environment
- Minecraft Java Edition: `26.3` (deobfuscated official Mojang names)
- Fabric Loader: `0.20.1`
- Fabric API: `0.168.0+26.3` (`>=0.168.0` declared)
- Java: Temurin OpenJDK `25.0.5.1+2-LTS`
- OS/Arch: Windows 11 x86-64

## Planned & Verified Configurations

| Configuration | Mod Versions | Capability Delegations | Status |
|---|---|---|---|
| Vanilla 26.3 (Passthrough) | Fabric `0.20.1`, FAPI `0.168.0+26.3` | All opts off | Pending baseline |
| Ferrum only (Client) | `ferrum 0.1.0-alpha.1` | None | Pending |
| Ferrum only (Server) | `ferrum 0.1.0-alpha.1` | None | Pending |
| Sodium only | `sodium 0.9.4-beta.2+mc26.3` | N/A | Pending |
| Sodium + Ferrum | `sodium 0.9.4-beta.2+mc26.3` + `ferrum` | `chunk.render -> sodium` | Pending |
| Sodium + Lithium + Ferrum | `+ lithium 0.26.4+mc26.3` | `+ shapes/biome/simulation -> lithium` | Pending |
| FerriteCore / ImmediatelyFast / EntityCulling | To check on Modrinth 26.3 | Delegated per ledger | Pending |
| Iris | Legacy note: Sodium 0.9.4 broke Iris <=1.12.0; re-verify Modrinth | `shader.pipeline -> iris` | Pending |
