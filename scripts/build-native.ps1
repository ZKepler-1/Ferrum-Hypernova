$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$nativeDir = Join-Path $root "native"
$outDir = Join-Path $root "src\main\resources\natives\windows-x86_64"

Push-Location $nativeDir
try {
    Write-Host "[Ferrum/Native] Running Rust unit & 0-ULP scalar-vs-AVX2 tests..."
    & cargo test --release --locked
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

    Write-Host "[Ferrum/Native] Building release ferrum_bridge.dll..."
    & cargo build --release --locked
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

    New-Item -ItemType Directory -Force -Path $outDir | Out-Null
    $dll = Join-Path $nativeDir "target\release\ferrum_bridge.dll"
    Copy-Item -Force $dll (Join-Path $outDir "ferrum_bridge.dll")
    $info = Get-Item (Join-Path $outDir "ferrum_bridge.dll")
    Write-Host "[Ferrum/Native] Staged $($info.FullName) ($($info.Length) bytes)"
} finally {
    Pop-Location
}
