# WorkManager instantiates Workers reflectively by class name, so a renamed or
# shrunk Worker fails the same way a Firestore model does — at runtime, release
# only. androidx.work ships consumer ProGuard rules that should cover this; this
# script confirms it rather than assuming it.
#
# Worker names are detected by filename rather than by matching the superclass,
# because these declarations wrap across lines:
#     class AiParsingWorker(
#         ctx: Context, params: WorkerParameters
#     ) : CoroutineWorker(ctx, params)
$ErrorActionPreference = "Stop"

$raw = ((Get-Content "local.properties" | Select-String "^sdk\.dir").Line -split '=', 2)[1].Trim()
$sdk = $raw.Replace('\:', ':').Replace('\\', '\')
$bt = (Get-ChildItem (Join-Path $sdk "build-tools") -Directory | Sort-Object Name | Select-Object -Last 1).FullName
$dexdump = Join-Path $bt "dexdump.exe"

$apk = "app\build\outputs\apk\release\app-release-unsigned.apk"
if (-not (Test-Path $apk)) { Write-Error "Run :app:assembleRelease first"; exit 1 }

# Any top-level class whose name ends in Worker.
$workers = Get-ChildItem "app\src\main\java" -Recurse -Include "*.kt" |
    Select-String -Pattern "^\s*(internal\s+)?class\s+(\w*Worker)\b" |
    ForEach-Object { $_.Matches[0].Groups[2].Value } |
    Sort-Object -Unique

Write-Output "=== Worker classes in source ($($workers.Count)) ==="
$workers | ForEach-Object { "  $_" }

$work = Join-Path $env:TEMP "pdex-workers"
Remove-Item $work -Recurse -Force -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Path $work | Out-Null
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::OpenRead((Resolve-Path $apk))
foreach ($e in $zip.Entries) {
    if ($e.Name -like "*.dex") {
        [System.IO.Compression.ZipFileExtensions]::ExtractToFile($e, (Join-Path $work $e.Name), $true)
    }
}
$zip.Dispose()

$text = ""
foreach ($d in Get-ChildItem $work -Filter "*.dex") {
    $text += ((& $dexdump $d.FullName 2>$null) -join "`n")
}

Write-Output ""
Write-Output "=== present in release dex under the original name? ==="
$bad = 0
foreach ($w in $workers) {
    $found = $text -match "/$w;"
    if ($found) {
        Write-Output ("  {0,-32} kept" -f $w)
    } else {
        Write-Output ("  {0,-32} RENAMED/REMOVED - WorkManager will fail to instantiate" -f $w)
        $bad++
    }
}

Write-Output ""
if ($bad -eq 0) { Write-Output "VERDICT: all workers safe" } else { Write-Output "VERDICT: $bad worker(s) need a keep rule" }

Remove-Item $work -Recurse -Force -ErrorAction SilentlyContinue
