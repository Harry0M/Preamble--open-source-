param([string[]]$Include = @())
# Finds user-visible text that is still hardcoded instead of coming from a
# string resource.
#
# A hardcoded literal is English on every phone, whatever language the user
# picked, and nothing else in the build notices. This check lists them.
#
# Kotlin (app/src/main/java/**/*.kt): a double-quoted literal outside comments
# and raw (triple-quoted) strings is a candidate when, after removing $name and
# ${...} templates, it holds a run of 2+ letters and has whitespace, starts
# with a capital followed by a lowercase letter, or carries a template. Not
# candidates: identifiers and paths (^[a-z0-9_.:/-]+$), ALL_CAPS, URLs. Lines
# containing 'Log.', '@Query(' or '@Suppress' are skipped. On a 'const val'
# line only a value that starts with a capital and holds whitespace is a
# candidate.
# XML (res/layout, res/xml): android:text|hint|contentDescription|label|title
# values that do not start with @ or ?.
#
# Exceptions live in scripts/hardcoded-strings-allowlist.txt, one per line:
#   relative/path | exact literal or * | reason
# path is matched against the end of the file path (forward slashes); the
# literal is the source text between the quotes (leading and trailing
# whitespace ignored, since allowlist lines are trimmed); '*' covers a whole non-UI
# file. reason is one of protocol, ai-prompt, log, brand, license,
# format-pattern, dead-code, test-asserted.
#
# -Include limits the scan to files whose path contains any of the given
# substrings. Run from the repository root. ASCII only: Windows PowerShell 5.1
# misreads BOM-less UTF-8 scripts.
$javaRoot = "app\src\main\java"
$resRoot = "app\src\main\res"
$allowPath = "scripts\hardcoded-strings-allowlist.txt"
$reasons = @("protocol", "ai-prompt", "log", "brand", "license", "format-pattern", "dead-code", "test-asserted")

$tokenRegex = New-Object System.Text.RegularExpressions.Regex(
    '//[^\n]*|/\*[\s\S]*?\*/|"""[\s\S]*?"""(?!")|''(?:\\u[0-9a-fA-F]{4}|\\.|[^''\\\n])''|"((?:\\.|\$\{(?:[^{}"]|"(?:\\.|[^"\\\n])*")*\}|[^"\\\n])*)"')
$templateRegex = '\$\{(?:[^{}"]|"(?:\\.|[^"\\\n])*")*\}|\$[A-Za-z_][A-Za-z0-9_]*'
$xmlRegex = 'android:(text|hint|contentDescription|label|title)="([^"]*)"'

# powershell -File passes "-Include a.kt,b.kt" as one string, so split on commas.
$Include = @($Include | ForEach-Object { $_ -split ',' } | ForEach-Object { $_.Trim() } | Where-Object { $_ -ne "" })

function In-Scope([string]$rel) {
    if ($Include.Count -eq 0) { return $true }
    foreach ($i in $Include) { if ($rel.Contains($i.Replace('\', '/'))) { return $true } }
    return $false
}

# Allowlist.
$allow = @()
$bad = 0
if (Test-Path $allowPath) {
    $n = 0
    foreach ($line in (Get-Content $allowPath -Encoding UTF8)) {
        $n++
        $t = $line.Trim()
        if ($t -eq "" -or $t.StartsWith("#")) { continue }
        $parts = $t -split '\s\|\s', 3
        if ($parts.Count -ne 3) { Write-Output ("  FAIL  allowlist line {0}: expected 'path | literal | reason'" -f $n); $bad++; continue }
        $reason = $parts[2].Trim()
        if (-not ($reasons -contains $reason)) { Write-Output ("  FAIL  allowlist line {0}: unknown reason '{1}'" -f $n, $reason); $bad++; continue }
        $allow += [pscustomobject]@{ path = $parts[0].Trim(); literal = $parts[1].Trim(); reason = $reason; line = $n; used = 0 }
    }
}

function Find-Allow([string]$rel, [string]$literal) {
    foreach ($a in $script:allow) {
        if (-not $rel.EndsWith($a.path)) { continue }
        # Allowlist lines are trimmed, so compare the trimmed literal too.
        if ($a.literal -eq "*" -or $a.literal -eq $literal -or $a.literal -eq $literal.Trim()) { return $a }
    }
    return $null
}

$fails = New-Object System.Collections.ArrayList
$used = New-Object System.Collections.ArrayList
$scanned = 0
$cwd = (Get-Location).Path

# Kotlin sources.
foreach ($f in (Get-ChildItem $javaRoot -Recurse -Filter *.kt)) {
    $rel = $f.FullName.Substring($cwd.Length + 1).Replace('\', '/')
    if (-not (In-Scope $rel)) { continue }
    $scanned++
    $text = [System.IO.File]::ReadAllText($f.FullName, [System.Text.Encoding]::UTF8)
    $lines = $text -split "`n"
    $lineStarts = New-Object System.Collections.Generic.List[int]
    $lineStarts.Add(0)
    for ($i = 0; $i -lt $text.Length; $i++) { if ($text[$i] -eq "`n") { $lineStarts.Add($i + 1) } }
    $lineNo = 0
    foreach ($m in $tokenRegex.Matches($text)) {
        if (-not $m.Groups[1].Success) { continue }
        while ($lineNo + 1 -lt $lineStarts.Count -and $lineStarts[$lineNo + 1] -le $m.Index) { $lineNo++ }
        $src = $lines[$lineNo]
        if ($src.Contains("Log.") -or $src.Contains("@Query(") -or $src.Contains("@Suppress")) { continue }
        $lit = $m.Groups[1].Value
        # A const val is a key or a URL unless its value reads like a sentence.
        if ($src.Contains("const val") -and -not ($lit -cmatch '^\p{Lu}' -and $lit -match '\s')) { continue }
        if ($lit -cmatch '^[a-z0-9_.:/-]+$') { continue }
        if ($lit -cmatch '^[A-Z0-9_]+$') { continue }
        if ($lit -match '^[a-zA-Z][a-zA-Z0-9+.-]*://') { continue }
        $hasTemplate = [regex]::IsMatch($lit, $templateRegex)
        $plain = [regex]::Replace($lit, $templateRegex, " ")
        $plain = [regex]::Replace($plain, '\\[ntrb]', " ")
        if (-not [regex]::IsMatch($plain, '\p{L}{2,}')) { continue }
        if (-not ($plain -match '\s' -or $lit -cmatch '^\p{Lu}\p{Ll}' -or $hasTemplate)) { continue }
        $a = Find-Allow $rel $lit
        $where = "{0}:{1}" -f $rel, ($lineNo + 1)
        if ($a) { $a.used++; if ($a.literal -ne "*") { [void]$used.Add(("  OK    {0} `"{1}`" ({2})" -f $where, $lit, $a.reason)) } }
        else { [void]$fails.Add(("  FAIL  {0} `"{1}`"" -f $where, $lit)) }
    }
}

# XML layouts and xml resources.
foreach ($dir in @("layout", "xml")) {
    $p = Join-Path $resRoot $dir
    if (-not (Test-Path $p)) { continue }
    foreach ($f in (Get-ChildItem $p -Filter *.xml)) {
        $rel = $f.FullName.Substring($cwd.Length + 1).Replace('\', '/')
        if (-not (In-Scope $rel)) { continue }
        $scanned++
        $n = 0
        foreach ($line in (Get-Content $f.FullName -Encoding UTF8)) {
            $n++
            foreach ($m in [regex]::Matches($line, $xmlRegex)) {
                $v = $m.Groups[2].Value
                if ($v.StartsWith("@") -or $v.StartsWith("?") -or $v -eq "") { continue }
                $a = Find-Allow $rel $v
                $where = "{0}:{1}" -f $rel, $n
                if ($a) { $a.used++; [void]$used.Add(("  OK    {0} `"{1}`" ({2})" -f $where, $v, $a.reason)) }
                else { [void]$fails.Add(("  FAIL  {0} `"{1}`"" -f $where, $v)) }
            }
        }
    }
}

Write-Output ("Scanned {0} file(s)" -f $scanned)
Write-Output ""
Write-Output "=== allowed exceptions ==="
foreach ($a in $allow) {
    if ($a.literal -eq "*" -and $a.used -gt 0) { Write-Output ("  OK    {0} * ({1}): {2} literal(s)" -f $a.path, $a.reason, $a.used) }
}
foreach ($u in $used) { Write-Output $u }
Write-Output ""
Write-Output "=== hardcoded ==="
foreach ($x in $fails) { Write-Output $x }
Write-Output ""
Write-Output "=== stale allowlist entries ==="
$stale = 0
foreach ($a in $allow) {
    if ($a.used -gt 0) { continue }
    # Under -Include, an entry for a file outside the scan is not stale.
    $inScope = $false
    foreach ($f in @($a.path)) { if (In-Scope $f) { $inScope = $true } }
    if ($Include.Count -gt 0 -and -not $inScope) { continue }
    Write-Output ("  STALE allowlist line {0}: {1} | {2} | {3}" -f $a.line, $a.path, $a.literal, $a.reason)
    $stale++
}
if ($stale -eq 0) { Write-Output "  (none)" }
Write-Output ""
if ($bad -gt 0) { Write-Output ("{0} malformed allowlist line(s)" -f $bad) }
Write-Output ("VERDICT: {0} hardcoded strings" -f ($fails.Count + $bad))
