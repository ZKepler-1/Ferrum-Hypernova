# DECISIONS.md — Architectural Decision Log

## ADR-001: Separate Greenfield Directory Inside Active Workspace
- **Decision:** Create `c:\Users\Felipe\Documents\Ferrum Neon\Ferrum-Hypernova`, leaving legacy `Sigma Ferrum hydro`, `Ferrum 2.0`, and `Ferroso` completely untouched.
- **Rationale:** Preserves recovery of all historical artifacts while keeping the new codebase cleanly inside the open workspace (`Ferrum Neon`), itself a sibling of the legacy Ferrum directories.

## ADR-002: Deobfuscated Minecraft 26.3 Toolchain + Pinned JDK 25 Daemon
- **Decision:** Target Minecraft `26.3` (no `officialMojangMappings()`), Fabric Loader `0.20.1`, Fabric API `>=0.168.0` (`0.168.0+26.3` cached), Loom `1.19.7`, Gradle `9.8.2`, pinned via `gradle/gradle-daemon-jvm.properties` (`toolchainVersion=25`).
- **Rationale:** Machine `JAVA_HOME` points to Minecraft's bundled Java 21 runtime, which breaks Loom 1.19.x. Pinning daemon JVM makes builds deterministic across terminals.

## ADR-003: Class-Load-Time Mixin Gating (`IMixinConfigPlugin`)
- **Decision:** Gate optimization mixins before bytecode transformation using `FerrumMixinPlugin` and `FerrumClientMixinPlugin`.
- **Rationale:** When Sodium, Lithium, FerriteCore, or an external light engine is installed, Ferrum never injects conflicting mixins — zero mixin conflicts and zero hot-path config checks on delegated paths. Also provides `-Dferrum.passthrough=true` for clean automated A/B runs.

## ADR-004: Reject Legacy Strong-Reference `ThreadLocal` World Caching
- **Decision:** Do NOT copy `Sigma Ferrum hydro`'s `BiomeQueryCache` verbatim.
- **Evidence from audit:** `BiomeQueryCache` stored strong references to `BiomeManager` (which retains `Level`/`WorldGenRegion`) in worker `ThreadLocal`s (world unload leak), double-hashed via HEAD+RETURN `@Inject` (allocating `CallbackInfoReturnable`), and did not invalidate on chunk load or biome changes.

## ADR-005: Explicit AFK-Throttle Prevention in Automated Client Benchmarks
- **Decision:** Call `mc.getFramerateLimitTracker().onInputReceived()` inside `ClientBenchmarkRunner` and stage `pauseOnLostFocus:false`, `inactivityFpsLimit:"minimized"`, `enableVsync:false`, `maxFps:260`.
- **Evidence from audit:** Legacy `Ferrum 2.0` and `Ferroso` sessions suffered 10 FPS (`p95 = 100.0 ms`) and 30 FPS (`median = 33.333 ms`) contamination from MC 26.3's inactivity throttle.

## ADR-006: Zero-Dead-Code Incremental Policy
- **Decision:** Introduce `AdaptiveExecutionEngine`, `EntropyScheduler`, and `NativeBridge` only alongside real measured hot paths that consume them.
- **Rationale:** Legacy `Sigma Ferrum hydro` shipped scaffolded subsystems (`DeltaMeshPlanner`, `AdaptiveController`, `EntropyScheduler`, `NativeBridge`) disconnected from gameplay hot paths.
