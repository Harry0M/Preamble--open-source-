# Resets the tester account to a clean free-tier entitlement.
#
# Why: this document predates entitlement.ts and holds a contradictory state
# left by an old RevenueCat INITIAL_PURCHASE test --
#   expires_at             = 2026-09-26 (past)   -> rules deny premium
#   entitlement_expires_at = 2027-04-22 (future) -> app grants premium
#   entitlement_tier       = "PRO"               -> not an app-side enum member
# The account is meant to exercise the free tier and the paywall, which it
# cannot do while the app believes it is Premium and the rules disagree.
#
# Writes only the entitlement fields via updateMask, so tasks, profile and
# everything else on the document are untouched. The comp_grant marker is left
# absent, so the account stays eligible for nothing and the exclusion list
# continues to protect it on any future backfill.
param([switch]$Apply)

$base = "https://firestore.googleapis.com/v1/projects/preambl-fbea6/databases/preamble/documents"
$uid  = "Esi6UQ7UebS9izgOHNQDBHIi0t32"   # palhariom698@gmail.com

$token = (& gcloud auth print-access-token 2>$null)
if (-not $token) { Write-Error "No gcloud access token. Run: gcloud auth login"; exit 1 }
$headers = @{ Authorization = "Bearer $token"; "Content-Type" = "application/json" }

$fields = @{
    entitlement_tier       = @{ stringValue  = "FREE_TIER" }
    entitlement_expires_at = @{ integerValue = "0" }
    is_premium             = @{ booleanValue = $false }
    expires_at             = @{ integerValue = "0" }
    entitlement_state      = @{ stringValue  = "none" }
    plan_id                = @{ nullValue    = $null }
    revenuecat_last_event  = @{ nullValue    = $null }
}

Write-Output "target: users/$uid  (palhariom698@gmail.com)"
Write-Output ""
Write-Output "BEFORE:"
$b = Invoke-RestMethod -Method Get -Uri "$base/users/$uid" -Headers $headers
foreach ($k in @("entitlement_tier","entitlement_expires_at","is_premium","expires_at","entitlement_state","plan_id")) {
    $p = $b.fields.$k
    $v = if ($p) { ($p.PSObject.Properties | Where-Object { $_.Name -like "*Value" } | Select-Object -First 1).Value } else { "<absent>" }
    Write-Output ("  {0,-24} {1}" -f $k, $v)
}

if (-not $Apply) {
    Write-Output ""
    Write-Output "DRY RUN - re-run with -Apply to write."
    exit 0
}

$mask = ($fields.Keys | ForEach-Object { "updateMask.fieldPaths=$_" }) -join "&"
$body = @{ fields = $fields } | ConvertTo-Json -Depth 10 -Compress

try {
    Invoke-RestMethod -Method Patch -Uri "$base/users/$uid`?$mask" -Headers $headers -Body $body | Out-Null
    Write-Output ""
    Write-Output "written."
} catch {
    Write-Output ""
    Write-Output "FAILED: $($_.Exception.Message)"
    exit 1
}

Write-Output ""
Write-Output "AFTER:"
$a = Invoke-RestMethod -Method Get -Uri "$base/users/$uid" -Headers $headers
$ok = $true
foreach ($k in @("entitlement_tier","entitlement_expires_at","is_premium","expires_at","entitlement_state","plan_id")) {
    $p = $a.fields.$k
    $v = if ($p) { ($p.PSObject.Properties | Where-Object { $_.Name -like "*Value" } | Select-Object -First 1).Value } else { "<absent>" }
    Write-Output ("  {0,-24} {1}" -f $k, $v)
}
if ($a.fields.is_premium.booleanValue -ne $false) { Write-Output "  !! is_premium not false"; $ok = $false }
if ("$($a.fields.expires_at.integerValue)" -ne "0") { Write-Output "  !! expires_at not 0"; $ok = $false }
if ("$($a.fields.entitlement_expires_at.integerValue)" -ne "0") { Write-Output "  !! entitlement_expires_at not 0"; $ok = $false }
if ($a.fields.entitlement_tier.stringValue -ne "FREE_TIER") { Write-Output "  !! tier not FREE_TIER"; $ok = $false }

Write-Output ""
if ($ok) { Write-Output "RESULT: tester is on a clean free tier, both expiry fields agree" }
else { Write-Output "RESULT: reset incomplete" }
