# Modrinth / CurseForge Security & Reproducible Build Verification Guide

This document provides moderators and security reviewers with a fast, verifiable audit trail for Ferrum Hypernova's optional Rust native acceleration library (`ferrum_bridge`, ABI v3).

## 1. Security & Transparency Checklist

- **100% Open-Source Native Code:** All Rust source lives publicly in [`native/src/lib.rs`](native/src/lib.rs) (~940 lines), [`native/Cargo.toml`](native/Cargo.toml), [`native/Cargo.lock`](native/Cargo.lock), and [`native/rust-toolchain.toml`](native/rust-toolchain.toml).
- **Zero External Rust Dependencies:** `native/Cargo.toml` has **no `[dependencies]` section** (zero crates from crates.io). It uses only Rust `std::slice` and CPU SIMD intrinsics (`std::arch::x86_64`).
- **Pure Stateless Math Only:** `ferrum_bridge` performs **zero network I/O, zero filesystem I/O, zero process spawning, zero environment inspection, and zero OS syscalls**. It exports only five pure C-ABI functions (`ferrum_abi_version`, `ferrum_cpu_features`, `ferrum_perlin_add_volume`, `ferrum_smeared_perlin_add_volume`, `ferrum_perlin_stack_add_volume`) for 0-ULP bit-exact IEEE-754 Perlin/NoiseStack volume math.
- **Zero Precompiled Binaries in Git:** `src/main/resources/natives/` is gitignored and verified empty by CI (`Verify zero precompiled native binaries tracked in Git`). Every `.dll`, `.so`, and `.dylib` inside release JARs is compiled from source inside GitHub Actions using pinned `rustc` (`native/rust-toolchain.toml`) + `cargo build --release --locked`.
- **Cryptographic Provenance (SLSA):** Every release JAR is attested by `actions/attest-build-provenance@v2` and matches the SHA-256 manifest in the GitHub Actions run and GitHub Release.
- **100% Optional & Safe Java Fallback:** Standard Minecraft clients launched **without** `--enable-native-access=ALL-UNNAMED` never load the native library and transparently run the pure-Java 0-ULP engine (`NativeBridge.java`). A separate `-purejava.jar` artifact containing zero native files is also built on every CI run.

## 2. Supported Native Targets (All Built From Source in GitHub Actions)

| Target Triple | Bundled Path Inside JAR | CI Build & Verification |
|---|---|---|
| `windows-x86_64` | `natives/windows-x86_64/ferrum_bridge.dll` | `windows-latest`, `cargo test --release --locked` + `cargo build --release --locked` |
| `linux-x86_64` | `natives/linux-x86_64/libferrum_bridge.so` | `ubuntu-22.04` (`glibc <= 2.35`), `cargo test --release --locked`, live JDK 25 FFM probe |
| `linux-aarch64` | `natives/linux-aarch64/libferrum_bridge.so` | `ubuntu-22.04` cross-build (`gcc-aarch64-linux-gnu`), real `aarch64` test execution via `qemu-aarch64` |
| `macos-aarch64` | `natives/macos-aarch64/libferrum_bridge.dylib` | Cross-checked (`cargo check --locked`) on every CI run; optional `.dylib` via `workflow_dispatch` (`build_macos=true`); macOS seamlessly runs the 0-ULP pure-Java engine when omitted |
| `macos-x86_64` | `natives/macos-x86_64/libferrum_bridge.dylib` | Cross-checked (`cargo check --locked`) on every CI run; optional `.dylib` via `workflow_dispatch` (`build_macos=true`); macOS seamlessly runs the 0-ULP pure-Java engine when omitted |

## 3. Copy-Paste Note for Modrinth Reviewers

> **Native Binary Verification Note (Ferrum Hypernova `v0.2.0-beta.2`):**
>
> Ferrum Hypernova bundles an optional Rust native library (`ferrum_bridge`, ABI v3) accessed via Java 25 FFM (`--enable-native-access=ALL-UNNAMED`) solely for 0-ULP IEEE-754 Perlin/NoiseStack math during world generation.
>
> - **Source:** `native/src/lib.rs`, `native/Cargo.toml` (**zero external crates / zero `[dependencies]`**), `native/Cargo.lock`, `native/rust-toolchain.toml`.
> - **Safety:** Pure stateless floating-point math — zero network, disk, or OS calls. Standard clients without `--enable-native-access` never load the native binary and use the 100% pure-Java fallback cleanly (we also publish a `-purejava.jar` with no `natives/` directory).
> - **Reproducible CI Build:** Zero precompiled binaries exist in Git. All native binaries and final JARs are compiled from source by `.github/workflows/ci-release.yml` (`cargo --locked`, pinned Rust toolchain) with GitHub Build Provenance Attestation (SLSA).
> - **Verification Links:**
>   - Clean Git Tag: `https://github.com/ZKepler-1/Ferrum-Hypernova/releases/tag/v0.2.0-beta.2`
>   - GitHub Actions CI Run: `https://github.com/ZKepler-1/Ferrum-Hypernova/actions/runs/49867307952`
>   - Multi-Platform JAR SHA-256 (`ferrum-hypernova-0.2.0-beta.2.jar`): `085748523eff22af8ded82a902a640f75be7a58a2845d9484ce2b0a39e4cc00d`
>   - Pure-Java JAR SHA-256 (`ferrum-hypernova-0.2.0-beta.2-purejava.jar`): `5d01093cd7756e9535af985c59cc64c60b4c3d67b2d9cf34c3c08bb125b89d51`
