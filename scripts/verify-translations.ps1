# Confirms every shipped locale translates every English string resource.
#
# Android falls back to English silently when a key is missing, so a gap is
# invisible until someone opens that screen in that language. This check reads
# the locale list from res/xml/locale_config.xml and, for each locale, compares
# its values-<locale> folder with res/values:
#   - every translatable <string> and every <plurals> exists in the locale,
#   - the locale defines no key that res/values lacks (ExtraTranslation is
#     fatal in lintVitalRelease),
#   - each string carries the same format specifiers as English,
#   - every plural has an 'other' item; the locale's 'other' carries the same
#     specifiers as English 'other' and its other quantities a subset of them.
# Run from the repository root. ASCII only: Windows PowerShell 5.1 misreads
# BOM-less UTF-8 scripts.
$res = "app\src\main\res"
$expected = @("en", "ja", "ko", "de", "fr", "es", "it", "hi", "zh-CN", "zh-TW")
$specRegex = '%%|%(?:\d+\$)?[-#+0,(]*\d*(?:\.\d+)?[a-zA-Z]'
$problems = 0

function Get-Specs([string]$text) {
    $list = @()
    foreach ($m in [regex]::Matches($text, $specRegex)) { $list += $m.Value }
    return (($list | Sort-Object) -join " ")
}

function Get-SpecList([string]$text) {
    $list = @()
    foreach ($m in [regex]::Matches($text, $specRegex)) { $list += $m.Value }
    return $list
}

# Reads every values*.xml file in one folder into two tables:
# strings (name -> text) and plurals (name -> table quantity -> text).
function Read-Folder([string]$dir, [bool]$skipUntranslatable) {
    $strings = @{}
    $plurals = @{}
    if (-not (Test-Path $dir)) { return @{ strings = $strings; plurals = $plurals } }
    foreach ($f in Get-ChildItem $dir -Filter *.xml) {
        [xml]$x = Get-Content $f.FullName -Encoding UTF8 -Raw
        if (-not $x.resources) { continue }
        foreach ($s in $x.resources.SelectNodes("string")) {
            if ($skipUntranslatable -and $s.GetAttribute("translatable") -eq "false") { continue }
            $strings[$s.GetAttribute("name")] = $s.InnerText
        }
        foreach ($p in $x.resources.SelectNodes("plurals")) {
            $q = @{}
            foreach ($i in $p.SelectNodes("item")) { $q[$i.GetAttribute("quantity")] = $i.InnerText }
            $plurals[$p.GetAttribute("name")] = $q
        }
    }
    return @{ strings = $strings; plurals = $plurals }
}

function Fail([string]$msg) {
    Write-Output ("  FAIL  " + $msg)
    $script:problems++
}

# 1. Declared locales.
$configPath = Join-Path $res "xml\locale_config.xml"
[xml]$config = Get-Content $configPath -Encoding UTF8 -Raw
$declared = @()
foreach ($l in $config.'locale-config'.locale) { $declared += $l.GetAttribute("name", "http://schemas.android.com/apk/res/android") }
Write-Output ("Declared locales: " + ($declared -join ", "))
foreach ($e in $expected) {
    if ($declared -contains $e) { Write-Output ("  OK    {0,-6} declared" -f $e) } else { Fail ("{0,-6} not declared in locale_config.xml" -f $e) }
}
foreach ($d in $declared) {
    if (-not ($expected -contains $d)) { Fail ("{0,-6} declared but not an expected locale" -f $d) }
}

# 2. English source.
$en = Read-Folder (Join-Path $res "values") $true
$enAll = Read-Folder (Join-Path $res "values") $false
$pluralItems = 0
foreach ($k in $en.plurals.Keys) {
    $pluralItems += $en.plurals[$k].Count
    if (-not $en.plurals[$k].ContainsKey("other")) { Fail ("en     plural {0} has no 'other' item" -f $k) }
}
Write-Output ("English: {0} translatable strings, {1} plurals ({2} plural items)" -f $en.strings.Count, $en.plurals.Count, $pluralItems)

# 3. Each locale against English.
foreach ($loc in $expected) {
    if ($loc -eq "en") { continue }
    $folderName = "values-" + ($loc -replace '-', '-r')
    $dir = Join-Path $res $folderName
    if (-not (Test-Path $dir)) { Fail ("{0,-6} folder {1} missing" -f $loc, $folderName); continue }
    $tr = Read-Folder $dir $false
    $before = $script:problems
    $missingStrings = 0
    $missingPlurals = 0
    foreach ($k in ($en.strings.Keys | Sort-Object)) {
        if (-not $tr.strings.ContainsKey($k)) { Fail ("{0,-6} missing string {1}" -f $loc, $k); $missingStrings++; continue }
        $a = Get-Specs $en.strings[$k]
        $b = Get-Specs $tr.strings[$k]
        if ($a -ne $b) { Fail ("{0,-6} string {1}: specifiers [{2}] vs English [{3}]" -f $loc, $k, $b, $a) }
    }
    foreach ($k in ($tr.strings.Keys | Sort-Object)) {
        if (-not $enAll.strings.ContainsKey($k)) { Fail ("{0,-6} extra string {1} (not in values/)" -f $loc, $k) }
        elseif (-not $en.strings.ContainsKey($k)) { Fail ("{0,-6} string {1} is translatable=false in values/ but translated" -f $loc, $k) }
    }
    foreach ($k in ($en.plurals.Keys | Sort-Object)) {
        if (-not $tr.plurals.ContainsKey($k)) { Fail ("{0,-6} missing plural {1}" -f $loc, $k); $missingPlurals++; continue }
        $q = $tr.plurals[$k]
        if (-not $q.ContainsKey("other")) { Fail ("{0,-6} plural {1} has no 'other' item" -f $loc, $k); continue }
        $enOther = $en.plurals[$k]["other"]
        if ($null -eq $enOther) { continue }
        $a = Get-Specs $enOther
        $b = Get-Specs $q["other"]
        if ($a -ne $b) { Fail ("{0,-6} plural {1} other: specifiers [{2}] vs English [{3}]" -f $loc, $k, $b, $a) }
        $allowed = Get-SpecList $enOther
        foreach ($qty in $q.Keys) {
            if ($qty -eq "other") { continue }
            foreach ($s in (Get-SpecList $q[$qty])) {
                if (-not ($allowed -contains $s)) { Fail ("{0,-6} plural {1} {2}: specifier {3} not in English 'other'" -f $loc, $k, $qty, $s) }
            }
        }
    }
    foreach ($k in ($tr.plurals.Keys | Sort-Object)) {
        if (-not $enAll.plurals.ContainsKey($k)) { Fail ("{0,-6} extra plural {1} (not in values/)" -f $loc, $k) }
    }
    if ($script:problems -eq $before) {
        Write-Output ("  OK    {0,-6} {1} strings, {2} plurals, specifiers match" -f $loc, $tr.strings.Count, $tr.plurals.Count)
    } else {
        Write-Output ("        {0,-6} {1} strings and {2} plurals missing" -f $loc, $missingStrings, $missingPlurals)
    }
}

Write-Output ""
Write-Output ("VERDICT: {0} problem(s)" -f $problems)
