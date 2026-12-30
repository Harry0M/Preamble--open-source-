# Runs the launch-gift backfill and prints each page's tally.
#
# Dry run by default. Pass -Apply to actually grant.
#
# Pages until nextPageToken comes back null rather than assuming one call
# covers every account: Auth listing is cursor-based, and a silent truncation
# would leave part of the user base un-granted with no error to notice.
param(
    [switch]$Apply,
    [int]$PageSize = 500
)

$uri    = "https://us-central1-preambl-fbea6.cloudfunctions.net/grantLaunchGift"

# The admin token is read from Secret Manager at run time and must never be
# written into this file. The repository is public, and an earlier version of
# this script leaked the previous token by hardcoding it here.
$secret = (& gcloud secrets versions access latest --secret=ADMIN_TASK_SECRET --project preambl-fbea6 2>$null | Out-String).Trim()
if (-not $secret) {
    Write-Error "Could not read ADMIN_TASK_SECRET from Secret Manager. Run: gcloud auth login"
    exit 1
}
$headers = @{ Authorization = "Bearer $secret" }

$dryRun = -not $Apply
Write-Output ("MODE: " + $(if ($dryRun) { "DRY RUN" } else { "APPLY (writing entitlements)" }))
Write-Output ""

$token = $null
$page  = 0
$totalExamined = 0; $totalEligible = 0; $totalGranted = 0
$totalTooNew = 0;   $totalExcluded = 0; $totalAlready = 0
$allExcluded = @()

do {
    $page++
    $bodyObj = @{ dryRun = $dryRun; limit = $PageSize }
    if ($token) { $bodyObj.startAfter = $token }
    $body = $bodyObj | ConvertTo-Json -Compress

    try {
        $r = Invoke-RestMethod -Method Post -Uri $uri -Headers $headers `
             -ContentType "application/json" -Body $body
    } catch {
        Write-Output "PAGE $page FAILED: $($_.Exception.Message)"
        if ($_.ErrorDetails.Message) { Write-Output "  $($_.ErrorDetails.Message)" }
        exit 1
    }

    Write-Output "--- page $page ---"
    Write-Output "  cutoff          : $($r.cutoffIso)"
    Write-Output "  permanent       : $($r.permanent)   giftDays=$($r.giftDays)"
    Write-Output "  examined        : $($r.examined)"
    Write-Output "  eligible        : $($r.eligible)"
    Write-Output "  granted         : $($r.granted)"
    Write-Output "  skippedTooNew   : $($r.skippedTooNew)"
    Write-Output "  skippedExcluded : $($r.skippedExcluded)"
    Write-Output "  skippedAlready  : $($r.skippedAlready)"
    if ($r.excludedSeen) { Write-Output "  excludedSeen    : $($r.excludedSeen -join ', ')" }

    $totalExamined += $r.examined; $totalEligible += $r.eligible
    $totalGranted  += $r.granted;  $totalTooNew   += $r.skippedTooNew
    $totalExcluded += $r.skippedExcluded; $totalAlready += $r.skippedAlready
    if ($r.excludedSeen) { $allExcluded += $r.excludedSeen }

    $token = $r.nextPageToken
} while ($token)

Write-Output ""
Write-Output "=== TOTAL over $page page(s) ==="
Write-Output "  examined        : $totalExamined"
Write-Output "  eligible        : $totalEligible"
Write-Output "  granted         : $totalGranted"
Write-Output "  skippedTooNew   : $totalTooNew"
Write-Output "  skippedExcluded : $totalExcluded"
Write-Output "  skippedAlready  : $totalAlready"
Write-Output "  excluded emails : $($allExcluded -join ', ')"
if ($dryRun) { Write-Output "`nDRY RUN - nothing written. Re-run with -Apply." }
