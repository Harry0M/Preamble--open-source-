# Seeds config/ai, config/limits and config/launch via the Firestore REST API.
#
# Uses the gcloud user credential (gcloud auth print-access-token) rather than
# Application Default Credentials, so it works without running
# `gcloud auth application-default login`.
#
# PATCH with an updateMask writes only the listed fields, which is the REST
# equivalent of set(..., {merge:true}) — an operator's later console edits to
# other fields survive a re-run.
#
# The OTP sender address is NEVER seeded by default. Pass it explicitly once
# mail.theblankstate.com is verified in Resend:
#   seed-config-rest.ps1 -OnlyStudent -FromEmail "Preamble <no-reply@mail.theblankstate.com>" -Apply
param([switch]$Apply, [switch]$OnlyStudent, [string]$FromEmail)

# Validated before anything else, including the gcloud token below, so a bad
# address is refused on a dry run and on a machine without gcloud.
$seedFromEmail = $false
if ($PSBoundParameters.ContainsKey('FromEmail')) {
    $FromEmail = $FromEmail.Trim()
    if (-not $FromEmail) {
        Write-Error "-FromEmail is empty. Omit it to leave config/student.fromEmail untouched."
        exit 1
    }
    if ($FromEmail -match 'resend\.dev') {
        Write-Error "-FromEmail '$FromEmail' uses Resend's shared test domain, which only delivers to the Resend account owner — every real student's code would silently fail. Verify your own sending domain and pass an address on it, e.g. 'Preamble <no-reply@mail.theblankstate.com>'."
        exit 1
    }
    if ($FromEmail -notmatch '@') {
        Write-Error "-FromEmail '$FromEmail' is not an email address. Use 'Name <user@domain>' or 'user@domain'."
        exit 1
    }
    $seedFromEmail = $true
}

$project  = "preambl-fbea6"
$database = "preamble"
$base     = "https://firestore.googleapis.com/v1/projects/$project/databases/$database/documents"

$token = (& gcloud auth print-access-token 2>$null)
if (-not $token) {
    Write-Error "No gcloud access token. Run: gcloud auth login"
    exit 1
}
$headers = @{ Authorization = "Bearer $token"; "Content-Type" = "application/json" }

function Set-Doc {
    param([string]$Path, [hashtable]$Fields)

    $mask = ($Fields.Keys | ForEach-Object { "updateMask.fieldPaths=$_" }) -join "&"
    $uri  = "$base/$Path" + "?" + $mask
    $body = @{ fields = $Fields } | ConvertTo-Json -Depth 12 -Compress

    if (-not $Apply) {
        Write-Output "DRY  $Path"
        return
    }
    try {
        Invoke-RestMethod -Method Patch -Uri $uri -Headers $headers -Body $body | Out-Null
        Write-Output "OK   $Path"
    } catch {
        Write-Output "FAIL $Path -> $($_.Exception.Message)"
    }
}

function Seed-CoreDocs {
# --- config/ai : which model answers, plus the global kill switch -----------
Set-Doc -Path "config/ai" -Fields @{
    chatModel        = @{ stringValue  = "ministral-8b-latest" }
    parseModel       = @{ stringValue  = "mistral-small-latest" }
    memoryModel      = @{ stringValue  = "gemini-2.5-flash-lite" }
    plannerModel     = @{ stringValue  = "gemini-2.5-flash" }
    killSwitch       = @{ booleanValue = $false }
    maxHistoryWindow = @{ integerValue = "12" }
}

# --- config/limits : quotas and task-push abuse caps ------------------------
Set-Doc -Path "config/limits" -Fields @{
    avgTokensPerMessage = @{ integerValue = "4000" }
    dailyFreeTokens = @{ mapValue = @{ fields = @{
        "ministral-8b-latest" = @{ integerValue = "24000" }
    } } }
    dailyProTokens = @{ mapValue = @{ fields = @{
        "ministral-8b-latest" = @{ integerValue = "120000" }
    } } }
    taskPushDailyLimit               = @{ integerValue = "40" }
    taskPushPerRecipientDailyLimit   = @{ integerValue = "15" }
    taskPushCooldownSeconds          = @{ integerValue = "3" }
    taskPushDistinctRecipientsPerDay = @{ integerValue = "25" }
}

# --- config/launch : who qualifies for the launch grandfathering ------------
# The gift is PERMANENT (functions/src/launch-gift.ts GIFT_DAYS = null), so
# there is no giftDays here. excludedEmails lets a tester be added later
# without a redeploy; the compiled-in list already covers the known two.
$cutoff = [DateTimeOffset]::Parse("2026-10-20T00:00:00Z").ToUnixTimeMilliseconds()
Set-Doc -Path "config/launch" -Fields @{
    giftCutoffMs   = @{ integerValue = "$cutoff" }
    giftPermanent  = @{ booleanValue = $true }
    excludedEmails = @{ arrayValue = @{ values = @(
        @{ stringValue = "palhariom698@gmail.com" },
        @{ stringValue = "outofthoughts01@gmail.com" }
    ) } }
    note = @{ stringValue = "Accounts created before giftCutoffMs are grandfathered to Premium permanently, except excludedEmails (test accounts)." }
}
}

if (-not $OnlyStudent) { Seed-CoreDocs }

# --- config/student : student OTP sender & SWOT domain overrides -----------
# fromEmail is written ONLY when -FromEmail is supplied. With no address
# configured, studentVerificationStart refuses before issuing a challenge
# (isMailerConfigured() is false), which is the honest state — a seeded address
# that cannot deliver would look configured while every send failed.
$studentFields = @{
    allowedDomains = @{ arrayValue  = @{ values = @() } }
    blockedDomains = @{ arrayValue  = @{ values = @() } }
    note           = @{ stringValue = "Set fromEmail with: seed-config-rest.ps1 -OnlyStudent -FromEmail `"Preamble <no-reply@mail.theblankstate.com>`" -Apply, after verifying the sending domain in Resend. Add unindexed college domains to allowedDomains." }
}
if ($seedFromEmail) {
    $studentFields.fromEmail = @{ stringValue = $FromEmail }
}
Set-Doc -Path "config/student" -Fields $studentFields

if (-not $Apply) { Write-Output "`nDRY RUN - re-run with -Apply to commit." }
