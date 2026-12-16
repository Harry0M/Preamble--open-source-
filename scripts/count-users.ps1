# How many real accounts exist, and how many pre-date paid plans.
#
# This decides whether a hard paywall is a pricing change or a migration: every
# one of these people installed a free app and has tasks stored in it.
$project = "preambl-fbea6"
$cutoff  = [DateTimeOffset]::Parse("2026-10-20T00:00:00Z").ToUnixTimeMilliseconds()

$total = 0
$before = 0
$after = 0
$token = $null

do {
    $args = @("auth:export", "$env:TEMP\u.json", "--project", $project, "--format", "json")
    # firebase auth:export writes the whole set; paging is not needed.
    $null = & firebase @args 2>$null
    break
} while ($true)

if (-not (Test-Path "$env:TEMP\u.json")) {
    Write-Output "auth export unavailable - falling back to Firestore user docs"
    $t = (& gcloud auth print-access-token 2>$null)
    $uri = "https://firestore.googleapis.com/v1/projects/$project/databases/preamble/documents/users?pageSize=1"
    try {
        $r = Invoke-RestMethod -Uri $uri -Headers @{ Authorization = "Bearer $t" }
        Write-Output "users collection reachable; exact count needs a full scan"
    } catch {
        Write-Output "could not read: $($_.Exception.Message)"
    }
    exit 0
}

$data = Get-Content "$env:TEMP\u.json" -Raw | ConvertFrom-Json
foreach ($u in $data.users) {
    $total++
    $created = [long]$u.createdAt
    if ($created -lt $cutoff) { $before++ } else { $after++ }
}

Write-Output "total accounts            : $total"
Write-Output "created before 2026-10-20 : $before   (would be locked out by a hard paywall)"
Write-Output "created after             : $after"

Remove-Item "$env:TEMP\u.json" -ErrorAction SilentlyContinue
