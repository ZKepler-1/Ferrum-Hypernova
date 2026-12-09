# ARCHITECTURE.md — Ferrum Hypernova

*Documents implemented reality only. Updated after each milestone.*

## Core Design Principle
**Process Less. Render More.** Eliminate redundant work first, delegate already-owned capabilities to companion optimization mods at class-load time, keep caches strictly bounded and leak-free, and move computation to Rust FFM only when batched primitive execution beats JVM C2.

## Implemented Subsystems (Milestone 1–2)

| Package | Responsibility | Key Classes |
|---|---|---|
| `dev.ferrum.core` | Idempotent lifecycle bootstrap, fault-isolated module registry, shutdown hook | `FerrumKernel`, `ModuleRegistry`, `FerrumModule`, `FerrumMod` |
| `dev.ferrum.config` | Schema-versioned persistent `.properties` config, per-feature toggles, system overrides, passthrough A/B mode | `FerrumConfig`, `PerformanceProfile` |
| `dev.ferrum.hardware` | Host OS/arch triple, logical CPU count, max heap, Java feature version | `HardwareCapabilities` |
| `dev.ferrum.compatibility` | Authoritative capability ownership ledger (`FERRUM_ACTIVE`, `DELEGATED`, `DISABLED_BY_CONFIG`, `DISABLED_FOR_SAFETY`) | `CompatibilityLedger`, `Capability` |
| `dev.ferrum.mixin` | Class-load-time mixin gating (`IMixinConfigPlugin`) for Sodium, Lithium, FerriteCore, ScalableLux/Starlight, ImmediatelyFast, EntityCulling | `FerrumMixinPlugin`, `MinecraftServerTickMixin` |
| `dev.ferrum.profiler` | Lock-free `VarHandle` release/acquire ring buffers, nearest-rank latency stats, true tail 1%/0.1% lows, GC/heap/direct/allocation telemetry | `PulseEngine`, `SampleRingBuffer`, `LatencyStats`, `MemoryTelemetry` |
| `dev.ferrum.benchmark` | Reproducible multi-trial server benchmark suite with warmup, checksums, allocation/GC deltas, CSV+JSON output | `ServerBenchmarkSuite` |
| `dev.ferrum.client` | Client entrypoint, frame interval telemetry, zero-boxing section compile telemetry, automated `sweep`/`flight` client benchmark with AFK-throttle prevention | `FerrumClientMod`, `FerrumClientMixinPlugin`, `MinecraftFrameMixin`, `SectionCompilerTelemetryMixin`, `ClientBenchmarkRunner` |

## Threading Model
- **Render thread:** Single-writer `setRelease` write into `SampleRingBuffer` (no CAS, no allocation).
- **Server thread:** Single-writer `setRelease` tick timing; benchmark mutations execute exclusively on `ServerLevel`'s thread.
- **Chunk worker threads:** Multi-writer `recordConcurrent` with primitive `ThreadLocal<long[]>` timer (zero boxing). Skipped when Sodium is installed.
- **Reporter daemon:** Optional min-priority daemon (`ferrum-pulse-reporter`); all sorting/percentile aggregation happens off hot threads.

## Native Interface
*Not yet bundled — planned for Milestone 4 once profiling identifies a real batched workload where Rust FFM beats JVM C2.*
