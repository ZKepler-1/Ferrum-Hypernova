param(
    [Parameter(Mandatory=$true)][ValidateSet("server","client")] [string]$Mode,
    [Parameter(Mandatory=$true)] [string]$Label,
    [ValidateSet("true","false")] [string]$Passthrough = "false",
    [ValidateSet("sweep","flight")] [string]$Scenario = "flight",
    [int]$WarmupSec = 10,
    [int]$MeasureSec = 30,
    [int]$Trials = 5,
    [string]$JfrOut = "",
    [string]$ExtraJvmArgs = ""
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root

$env:JAVA_HOME = 'C:\Program Files\Eclipse Adoptium\jdk-25.0.5.10002-hotspot'
$env:FERRUM_PASSTHROUGH = $Passthrough
$baseJvm = "-Xms2G -Xmx3G -XX:+UseG1GC"
if ($ExtraJvmArgs) { $env:FERRUM_JVM_ARGS = "$baseJvm $ExtraJvmArgs" } else { $env:FERRUM_JVM_ARGS = $baseJvm }
if ($JfrOut) { $env:FERRUM_JFR_OUT = $JfrOut } else { Remove-Item Env:FERRUM_JFR_OUT -ErrorAction SilentlyContinue }

if ($Mode -eq "server") {
    # Always delete run/ferrum_bench before server suite so every run generates identical fresh chunks for seed 20260401
    if (Test-Path "$root\run\ferrum_bench") { Remove-Item -Recurse -Force "$root\run\ferrum_bench" }
    $env:FERRUM_AUTO_SERVER_BENCH = $Label
    $env:FERRUM_AUTO_SERVER_BENCH_TRIALS = "$Trials"
    Remove-Item Env:FERRUM_AUTO_CLIENT_BENCH -ErrorAction SilentlyContinue
    & .\gradlew.bat :runServer --no-daemon --no-configuration-cache --args='--nogui'
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
} else {
    Remove-Item Env:FERRUM_AUTO_SERVER_BENCH -ErrorAction SilentlyContinue
    $template = "$root\run\world_template\ferrum_bench"
    if (-not (Test-Path $template)) {
        throw "Missing world template at $template. Run server baseline first and copy spawn template."
    }
    for ($i = 1; $i -le $Trials; $i++) {
        $trialLabel = "${Label}_t${i}"
        Write-Host "=== CLIENT BENCHMARK $trialLabel ($Scenario, passthrough=$Passthrough, ${WarmupSec}s/${MeasureSec}s) ==="
        if (Test-Path "$root\run\saves\ferrum_bench") { Remove-Item -Recurse -Force "$root\run\saves\ferrum_bench" }
        Copy-Item -Recurse -Force $template "$root\run\saves\ferrum_bench"
        # Reset deterministic options.txt before every trial
        Copy-Item -Force "$root\run\options.template.txt" "$root\run\options.txt"
        $env:FERRUM_AUTO_CLIENT_BENCH = $trialLabel
        $env:FERRUM_BENCH_WORLD = "ferrum_bench"
        $env:FERRUM_BENCH_SCENARIO = $Scenario
        $env:FERRUM_BENCH_WARMUP_SEC = "$WarmupSec"
        $env:FERRUM_BENCH_MEASURE_SEC = "$MeasureSec"
        if ($JfrOut -and $i -eq 1) { $env:FERRUM_JFR_OUT = $JfrOut } else { Remove-Item Env:FERRUM_JFR_OUT -ErrorAction SilentlyContinue }
        & .\gradlew.bat :runClient --no-daemon --no-configuration-cache
        if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
    }
}
