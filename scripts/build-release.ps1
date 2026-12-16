$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$version = "1.0.0"
$stage = Join-Path $root "dist\ferrum-hypernova-$version"

Write-Host "=== [1/4] Building & testing Rust native library (ferrum_bridge.dll) ==="
& (Join-Path $PSScriptRoot "build-native.ps1")
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

Write-Host "=== [2/4] Building & testing Fabric + NeoForge mod JARs (Java 25) ==="
$env:JAVA_HOME = 'C:\Program Files\Eclipse Adoptium\jdk-25.0.5.10002-hotspot'
Push-Location $root
try {
    & .\gradlew.bat clean :test :validateAccessWidener :build :neoforge:build --no-daemon --no-configuration-cache
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
} finally {
    Pop-Location
}

Write-Host "=== [3/4] Staging release directory $stage ==="
if (Test-Path $stage) { Remove-Item -Recurse -Force $stage }
New-Item -ItemType Directory -Force -Path "$stage\natives\windows-x86_64", "$stage\config", "$stage\docs", "$stage\reports" | Out-Null

Copy-Item -Force "$root\build\libs\ferrum-hypernova-*.jar" "$stage\"
Copy-Item -Force "$root\neoforge\build\libs\ferrum-hypernova-*.jar" "$stage\"
Copy-Item -Force "$root\src\main\resources\natives\windows-x86_64\ferrum_bridge.dll" "$stage\natives\windows-x86_64\"

@'
# Ferrum Hypernova Default Stable Configuration (schema v4)
# Copy to .minecraft/config/ferrum-hypernova.properties (auto-generated and auto-migrated if older).
# Set any opt.* flag to false to revert that optimization to vanilla behavior.
# profile: CONSERVATIVE | BALANCED | AGGRESSIVE
# native.clientPolicy: AUTO | JAVA_PREFERRED | FORCE_NATIVE
# hud.f3Info: show compact Ferrum status line on the F3 debug screen (live)
# hud.pulseOverlay: show optional top-left Pulse mini-HUD pill (live, zero cost when false)
# hud.pulseSparkline: show frametime sparkline inside the Pulse mini-HUD pill (live)
schemaVersion=4
profile=BALANCED
native.clientPolicy=AUTO
hud.f3Info=true
hud.pulseOverlay=false
hud.pulseSparkline=true
telemetry.enabled=true
telemetry.periodicLog=false
telemetry.logIntervalSeconds=30
native.enabled=true
adaptive.enabled=true
opt.shapeCache=true
opt.biome=true
opt.chunkLight=true
opt.renderCulling=true
opt.memory=true
opt.worldgenNoise=true
compat.strictDelegate=false
scheduler.maxThreads=0
memory.cacheBudgetMiB=8
'@ | ForEach-Object { [System.IO.File]::WriteAllText("$stage\config\ferrum-hypernova.properties", $_, [System.Text.UTF8Encoding]::new($false)) }

foreach ($doc in @("README.md", "CONFIG.md", "ARCHITECTURE.md", "BENCHMARK_RESULTS.md", "COMPATIBILITY_MATRIX.md", "DECISIONS.md", "FERRUM_PROGRESS.md", "LICENSE")) {
    Copy-Item -Force (Join-Path $root $doc) "$stage\docs\"
}
Copy-Item -Force "$root\README.md" "$stage\README.md"
Copy-Item -Force "$root\LICENSE" "$stage\LICENSE"

# Export benchmark summary snapshot if raw reports exist
if (Test-Path "$root\run\reports") {
    $summary = & (Join-Path $PSScriptRoot "summarize-reports.ps1") | Out-String
    [System.IO.File]::WriteAllText("$stage\reports\benchmark-summary.txt", $summary, [System.Text.UTF8Encoding]::new($false))
    Get-ChildItem "$root\run\reports" -Filter "*_bench_*.json" | Copy-Item -Destination "$stage\reports\" -Force
    Get-ChildItem "$root\run\reports" -Filter "stress_*.json" | Copy-Item -Destination "$stage\reports\" -Force
}

Write-Host "=== [4/4] Generating SHA256SUMS.txt ==="
$hashes = Get-ChildItem $stage -Recurse -File | Where-Object { $_.Name -ne "SHA256SUMS.txt" } | Sort-Object FullName | ForEach-Object {
    $h = (Get-FileHash $_.FullName -Algorithm SHA256).Hash.ToLowerInvariant()
    $rel = $_.FullName.Substring($stage.Length + 1).Replace('\', '/')
    "$h  $rel"
}
[System.IO.File]::WriteAllText("$stage\SHA256SUMS.txt", ($hashes -join "`n") + "`n", [System.Text.UTF8Encoding]::new($false))

Write-Host "=== RELEASE COMPLETE: $stage ==="
Get-ChildItem $stage | Select-Object Mode, Length, Name | Format-Table -AutoSize
