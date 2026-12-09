param([string]$ReportsDir = "")
[System.Threading.Thread]::CurrentThread.CurrentCulture = [System.Globalization.CultureInfo]::InvariantCulture
$root = Split-Path -Parent $PSScriptRoot
if (-not $ReportsDir) { $ReportsDir = "$root\run\reports" }

function Get-Median([double[]]$vals) {
    if (-not $vals -or $vals.Count -eq 0) { return 0.0 }
    $s = @($vals | Sort-Object)
    $m = [int][Math]::Floor($s.Count / 2.0)
    if ($s.Count % 2 -eq 1) { return $s[$m] }
    return 0.5 * ($s[$m - 1] + $s[$m])
}

Write-Output "=== SERVER BENCHMARKS ==="
Get-ChildItem $ReportsDir -Filter "server_bench_*.json" | Sort-Object LastWriteTime | ForEach-Object {
    $j = Get-Content $_.FullName -Raw | ConvertFrom-Json
    Write-Output ("{0,-28} | gen={1,6:F1}ms | lkp={2,5:F2}ms | blk={3,5:F1}ms | shp={4,6:F2}ms(c={5}) | bioL={6,5:F2}ms(c={7}) | bioS={8,5:F2}ms(c={9}) | ent={10,5:F1}ms | alloc={11,4}MiB | wg={12}" -f `
        $j.label, $j.medChunkGenMs, $j.medChunkLookupMs, $j.medBlockUpdateMs, `
        $j.medShapeQueryMs, $j.checksums.shape, $j.medBiomeQueryMs, $j.checksums.biomeLocal, `
        $j.medBiomeSweepMs, $j.checksums.biomeSweep, $j.medEntityTickMs, $j.medAllocMiB, $j.worldGenHash)
}

Write-Output ""
Write-Output "=== CLIENT BENCHMARKS (GROUPED BY PREFIX, MEDIAN ACROSS TRIALS) ==="
$clientFiles = Get-ChildItem $ReportsDir -Filter "client_bench_*.json" | Sort-Object LastWriteTime
$groups = @{}
foreach ($f in $clientFiles) {
    $j = Get-Content $f.FullName -Raw | ConvertFrom-Json
    $prefix = $j.label -replace '_t\d+$',''
    if (-not $groups.ContainsKey($prefix)) { $groups[$prefix] = @() }
    $groups[$prefix] += $j
}
foreach ($k in ($groups.Keys | Sort-Object)) {
    $arr = $groups[$k]
    $n = $arr.Count
    $avgFps = Get-Median ($arr | ForEach-Object { [double]$_.avgFps })
    $medFps = Get-Median ($arr | ForEach-Object { [double]$_.medianFps })
    $low1 = Get-Median ($arr | ForEach-Object { [double]$_.onePercentLowFps })
    $low01 = Get-Median ($arr | ForEach-Object { [double]$_.pointOnePercentLowFps })
    $p95 = Get-Median ($arr | ForEach-Object { [double]$_.p95Ms })
    $p99 = Get-Median ($arr | ForEach-Object { [double]$_.p99Ms })
    $mspt = Get-Median ($arr | ForEach-Object { [double]$_.msptAvg })
    $sec = Get-Median ($arr | ForEach-Object { [double]$_.sectionsCompiled })
    $secAvg = Get-Median ($arr | ForEach-Object { [double]$_.sectionCompileAvgMs })
    $alloc = Get-Median ($arr | ForEach-Object { [double]$_.allocMiBPerSec })
    $gcN = Get-Median ($arr | ForEach-Object { [double]$_.gcCountDelta })
    $gcMs = Get-Median ($arr | ForEach-Object { [double]$_.gcTimeDeltaMs })
    $heap = Get-Median ($arr | ForEach-Object { [double]$_.heapUsedMiB })
    $minFps = ($arr | ForEach-Object { [double]$_.avgFps } | Measure-Object -Minimum).Minimum
    $maxFps = ($arr | ForEach-Object { [double]$_.avgFps } | Measure-Object -Maximum).Maximum
    Write-Output ("{0,-24} (n={1}) | AvgFPS={2,6:F1} [{3:F1}..{4:F1}] | MedFPS={5,6:F1} | 1%={6,5:F1} | 0.1%={7,5:F1} | P95={8,4:F2}ms | P99={9,4:F2}ms | MSPT={10,5:F2} | Sec={11,5:F0} ({12:F2}ms) | Alloc={13,5:F1}MiB/s | GC={14:F0}({15:F0}ms) | Heap={16:F0}MiB" -f `
        $k, $n, $avgFps, $minFps, $maxFps, $medFps, $low1, $low01, $p95, $p99, $mspt, $sec, $secAvg, $alloc, $gcN, $gcMs, $heap)
}
