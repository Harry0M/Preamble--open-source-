# Proves the reflectively-instantiated models survived R8 intact.
#
# Why this reads the DEX and not mapping.txt: when R8 keeps a class and its
# members unrenamed it emits only the class header in mapping.txt and omits
# identity member mappings. So "no <init>() line in the mapping" is ambiguous —
# it means either "kept and unrenamed" or "deleted". Only the compiled DEX
# answers the question, and the question matters: a missing no-arg constructor
# crashes Firestore at runtime in release builds only, with
#
#   Could not deserialize object. Class X does not define a no-argument
#   constructor.
$ErrorActionPreference = "Stop"

$raw = ((Get-Content "local.properties" | Select-String "^sdk\.dir").Line -split '=', 2)[1].Trim()
$sdk = $raw.Replace('\:', ':').Replace('\\', '\')
$buildTools = (Get-ChildItem (Join-Path $sdk "build-tools") -Directory | Sort-Object Name | Select-Object -Last 1).FullName
$dexdump = Join-Path $buildTools "dexdump.exe"

$apk = "app\build\outputs\apk\release\app-release-unsigned.apk"
if (-not (Test-Path $apk)) { $apk = "app\build\outputs\apk\release\app-release.apk" }
if (-not (Test-Path $apk)) {
    Write-Error "No release APK. Run: .\gradlew.bat :app:assembleRelease"
    exit 1
}

Write-Output "apk     : $apk"
Write-Output "dexdump : $(Split-Path $buildTools -Leaf)"
Write-Output ""

# Unpack the dex files once; dexdump cannot read inside a zip.
$work = Join-Path $env:TEMP "preamble-dex"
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

$dexFiles = Get-ChildItem $work -Filter "*.dex"
Write-Output "dex files: $($dexFiles.Count)"

# One dexdump pass per dex, cached, so each model is a cheap string search.
$dump = New-Object System.Text.StringBuilder
foreach ($d in $dexFiles) {
    $null = $dump.Append((& $dexdump -d $d.FullName 2>$null) -join "`n")
}
$text = $dump.ToString()
Write-Output ""

$models = @(
    "Lcom/theblankstate/preamble/repository/Friend;",
    "Lcom/theblankstate/preamble/repository/WorkspaceInvite;",
    "Lcom/theblankstate/preamble/collab/OutgoingInvite;",
    "Lcom/theblankstate/preamble/sync/RemoteTask;",
    "Lcom/theblankstate/preamble/ui/screens/AiRenderBlock;",
    "Lcom/theblankstate/preamble/ui/screens/AiRenderEnvelope;"
)

foreach ($m in $models) {
    $short = ($m.TrimEnd(';') -split '/')[-1]
    $present = $text.Contains($m)

    # dexdump prints, for each method:  Class descriptor : 'L...;'  then
    #   name : '<init>'   type : '()V'
    # A no-arg constructor is the pair <init> / ()V inside that class block.
    $hasCtor = $false
    if ($present) {
        $pattern = "Class descriptor\s*:\s*'" + [regex]::Escape($m) + "'(?<body>[\s\S]*?)(?=Class descriptor\s*:|\z)"
        $blocks = [regex]::Matches($text, $pattern)
        foreach ($b in $blocks) {
            $body = $b.Groups["body"].Value
            if ($body -match "name\s*:\s*'<init>'\s*\r?\n\s*type\s*:\s*'\(\)V'") { $hasCtor = $true; break }
        }
    }

    $cls = if ($present) { "in dex" } else { "ABSENT" }
    $ctor = if ($hasCtor) { "no-arg ctor PRESENT" } else { "NO-ARG CTOR MISSING" }
    Write-Output ("{0,-20} {1,-9} {2}" -f $short, $cls, $ctor)
}

Remove-Item $work -Recurse -Force -ErrorAction SilentlyContinue
