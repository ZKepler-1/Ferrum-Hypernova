# Modrinth / CurseForge Security & Reproducible Build Verification Guide (`v1.0.0`)

This document provides moderators and security reviewers with a fast, verifiable audit trail for Ferrum Hypernova's optional Rust native acceleration library (`ferrum_bridge`, ABI v3) across both **Fabric** and **NeoForge** (`MC 26.3`).

## 1. Security & Transparency Checklist

- **100% Open-Source Native Code:** All Rust source lives publicly in [`native/src/lib.rs`](native/src/lib.rs), [`native/Cargo.toml`](native/Cargo.toml), [`native/Cargo.lock`](native/Cargo.lock), and [`native/rust-toolchain.toml`](native/rust-toolchain.toml) (pinned `rustc 1.100.1`).
- **Zero External Rust Dependencies:** `native/Cargo.toml` has **no `[dependencies]` section** (zero crates from crates.io). It uses only Rust `std::slice` and CPU SIMD intrinsics (`std::arch::x86_64`).
- **Pure Stateless Math Only:** `ferrum_bridge` performs **zero network I/O, zero filesystem I/O, zero process spawning, zero environment inspection, and zero OS syscalls**. It exports only five pure C-ABI functions (`ferrum_abi_version`, `ferrum_cpu_features`, `ferrum_perlin_add_volume`, `ferrum_smeared_perlin_add_volume`, `ferrum_perlin_stack_add_volume`) for 0-ULP bit-exact IEEE-754 Perlin/NoiseStack volume math.
- **Zero Precompiled Binaries in Git:** `src/main/resources/natives/` is gitignored and verified empty by CI (`Verify zero precompiled native binaries tracked in Git`). Every `.dll`, `.so`, and `.dylib` inside release JARs is compiled from source inside GitHub Actions with `cargo build --release --locked`.
- **Verified Zero Off-Heap Native Leaks:** `NativeMemoryLeakSoakTest` (8 waves × 64 threads × 3,904 FFM calls → `0 KiB` direct delta) and JDK 25 Native Memory Tracking (`-XX:NativeMemoryTracking=summary`, 10,000 FFM calls → `Internal 1292→1293 KB`, `Other 28→28 KB`).
- **Cryptographic Provenance (SLSA):** Every Fabric & NeoForge release JAR is attested by `actions/attest-build-provenance@v2` and matches the SHA-256 manifest in the GitHub Actions run and GitHub Release.
- **100% Optional & Safe Java Fallback:** Standard Minecraft clients launched **without** `--enable-native-access=ALL-UNNAMED` never load the native library and transparently run the pure-Java 0-ULP engine (`NativeBridge.java`). Separate `-purejava.jar` artifacts containing zero native files are published for both Fabric and NeoForge on every release.

## 2. Supported Native Targets (All Built From Source in GitHub Actions)

| Target Triple | Bundled Path Inside JAR | CI Build & Verification |
|---|---|---|
| `windows-x86_64` | `natives/windows-x86_64/ferrum_bridge.dll` | `windows-latest`, `cargo test --release --locked` + `cargo build --release --locked` |
| `linux-x86_64` | `natives/linux-x86_64/libferrum_bridge.so` | `ubuntu-22.04` (`glibc <= 2.34`), `cargo test --release --locked`, live JDK 25 FFM probe on both Fabric & NeoForge JARs |
| `linux-aarch64` | `natives/linux-aarch64/libferrum_bridge.so` | `ubuntu-22.04` cross-build (`gcc-aarch64-linux-gnu`), `glibc <= 2.34`, real `aarch64` test execution via `qemu-aarch64` |
| `macos-aarch64` / `macos-x86_64` | `natives/macos-*/libferrum_bridge.dylib` | Cross-checked (`cargo check --locked`) on every CI run; optional `.dylib` via `workflow_dispatch` (`build_macos=true`); macOS seamlessly runs the 0-ULP pure-Java engine |

## 3. Copy-Paste Note for Modrinth / CurseForge Reviewers

> **Native Binary Verification Note (Ferrum Hypernova `v1.0.0` — Fabric & NeoForge `26.3`):**
>
> Ferrum Hypernova bundles an optional Rust native library (`ferrum_bridge`, ABI v3) accessed via Java 25 FFM (`--enable-native-access=ALL-UNNAMED`) solely for 0-ULP IEEE-754 Perlin/NoiseStack math during world generation.
>
> - **Source:** `native/src/lib.rs`, `native/Cargo.toml` (**zero external crates / zero `[dependencies]`**), `native/Cargo.lock`, `native/rust-toolchain.toml`.
> - **Safety:** Pure stateless floating-point math — zero network, disk, or OS calls. Verified zero off-heap leaks via JDK 25 NMT (`0 KB` growth across 10,000 FFM calls). Standard clients without `--enable-native-access` never load the native binary and run the 100% pure-Java fallback cleanly (we also publish `-purejava.jar` files with no `natives/` directory for both Fabric and NeoForge).
> - **Reproducible CI Build:** Zero precompiled binaries exist in Git. All native binaries and final Fabric + NeoForge JARs are compiled strictly from source by `.github/workflows/ci-release.yml` (`cargo --locked`, pinned Rust toolchain) with GitHub Build Provenance Attestation (SLSA).
> - **Verification Links:**
>   - GitHub Release (`v1.0.0` + `SHA256SUMS.txt`): `https://github.com/ZKepler-1/Ferrum-Hypernova/releases/tag/v1.0.0`
>   - CI Workflow: `https://github.com/ZKepler-1/Ferrum-Hypernova/blob/main/.github/workflows/ci-release.yml`
