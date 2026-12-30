# Confirms every locale of strings_compliance.xml carries exactly the keys of the
# English master (values/strings_compliance.xml), and that each translation keeps
# the master's %1$s placeholders. Run from the repo root:
#   powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\verify-compliance-strings.ps1
$res     = "app\src\main\res"
$locales = @("values", "values-hi", "values-ja", "values-ko", "values-zh-rCN", "values-zh-rTW",
             "values-de", "values-fr", "values-es", "values-it")

$fail = 0
function Pass($what, $where) { Write-Output ("  OK    {0,-16} {1}" -f $what, $where) }
function Fail($what, $why)   { Write-Output ("  FAIL  {0,-16} {1}" -f $what, $why); $script:fail++ }

function Read-Strings($dir) {
    $file = Join-Path $res (Join-Path $dir "strings_compliance.xml")
    if (-not (Test-Path $file)) { return $null }
    [xml]$xml = [System.IO.File]::ReadAllText((Resolve-Path $file), [System.Text.Encoding]::UTF8)
    $map = [ordered]@{}
    foreach ($node in $xml.resources.string) { $map[$node.name] = $node.InnerText }
    return $map
}

$master = Read-Strings "values"
if ($null -eq $master) {
    Write-Output "VERDICT: values/strings_compliance.xml is missing"
    exit 1
}
$masterKeys = @($master.Keys | Sort-Object)
Write-Output ("master: values/strings_compliance.xml, {0} keys" -f $masterKeys.Count)

foreach ($dir in $locales) {
    $map = Read-Strings $dir
    if ($null -eq $map) { Fail $dir "strings_compliance.xml missing"; continue }
    $keys = @($map.Keys | Sort-Object)
    $missing = @($masterKeys | Where-Object { $keys -notcontains $_ })
    $extra   = @($keys | Where-Object { $masterKeys -notcontains $_ })
    $badArgs = @()
    foreach ($key in $masterKeys) {
        if ($keys -notcontains $key) { continue }
        $want = (([regex]::Matches($master[$key], '%\d\$s') | ForEach-Object Value) | Sort-Object) -join ","
        $got  = (([regex]::Matches($map[$key], '%\d\$s') | ForEach-Object Value) | Sort-Object) -join ","
        if ($want -ne $got) { $badArgs += $key }
    }
    if ($missing.Count -eq 0 -and $extra.Count -eq 0 -and $badArgs.Count -eq 0) {
        Pass $dir ("{0} keys, identical set, placeholders match" -f $keys.Count)
    } else {
        $why = @()
        if ($missing.Count) { $why += "missing: " + ($missing -join ", ") }
        if ($extra.Count)   { $why += "extra: " + ($extra -join ", ") }
        if ($badArgs.Count) { $why += "placeholders differ: " + ($badArgs -join ", ") }
        Fail $dir ($why -join "; ")
    }
}

Write-Output ""
if ($fail -eq 0) { Write-Output ("VERDICT: {0} locales share {1} keys" -f $locales.Count, $masterKeys.Count) }
else { Write-Output ("VERDICT: {0} problem(s)" -f $fail); exit 1 }
