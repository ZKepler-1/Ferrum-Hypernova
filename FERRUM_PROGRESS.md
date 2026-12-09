# FERRUM_PROGRESS.md

- **Project:** Ferrum Hypernova (`ferrum` `0.1.0-alpha.1`)
- **Target:** Minecraft `26.3`, Fabric Loader `0.20.1`, Fabric API `0.168.0+26.3`, Java `25`, Windows x86-64
- **Current Milestone:** Milestone 1 Complete → Milestone 2 (Baseline Measurement & JFR Profiling)
- **Build Status:** PASS (`.\gradlew.bat test build --no-daemon`, 33s)

## Completed Subsystems
- Greenfield repo initialized at `c:\Users\Felipe\Documents\Ferrum Neon\Ferrum-Hypernova`
- `FerrumKernel`, `ModuleRegistry`, `FerrumConfig`, `HardwareCapabilities`
- `CompatibilityLedger` + class-load-time `FerrumMixinPlugin` & `FerrumClientMixinPlugin`
- `PulseEngine` (`SampleRingBuffer` release/acquire, `LatencyStats`, `MemoryTelemetry`)
- `MinecraftServerTickMixin`, `MinecraftFrameMixin`, `SectionCompilerTelemetryMixin` (zero boxing)
- `ServerBenchmarkSuite` (multi-trial CSV+JSON, checksums, alloc/GC deltas)
- `ClientBenchmarkRunner` (`sweep` + `flight` scenarios, AFK-throttle prevention, raw per-frame CSV+JSON)
- Unit tests (`FerrumConfigTest`, `CompatibilityLedgerTest`, `PulseAndStatsTest`, `ModuleRegistryTest`)

## Known Issues / Notes
- `build.gradle.kts` updated to replace deprecated `vmArg` with `vmArgs` and accept optional `FERRUM_JFR_OUT`.

## Exact Next Task
- Commit Milestone 1 checkpoint, launch dedicated MC 26.3 server with `FERRUM_PASSTHROUGH=true` + JFR profile to generate deterministic `ferrum_bench` world (seed `20260401`) and capture 5-trial baseline + hotspot profile.
