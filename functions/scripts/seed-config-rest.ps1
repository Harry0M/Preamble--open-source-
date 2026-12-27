# Seeds config/ai, config/limits and config/launch via the Firestore REST API.
#
# Uses the gcloud user credential (gcloud auth print-access-token) rather than
# Application Default Credentials, so it works without running
# `gcloud auth application-default login`.
#
# PATCH with an updateMask writes only the listed fields, which is the REST
# equivalent of set(..., {merge:true}) — an operator's later console edits to
# other fields survive a re-run.
param([switch]$Apply, [switch]$OnlyStudent)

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
Set-Doc -Path "config/student" -Fields @{
    fromEmail      = @{ stringValue = "Preamble <onboarding@resend.dev>" }
    allowedDomains = @{ arrayValue  = @{ values = @() } }
    blockedDomains = @{ arrayValue  = @{ values = @() } }
    note           = @{ stringValue = "Update fromEmail to your verified Resend domain sender (e.g. Preamble <no-reply@yourdomain.com>). Add unindexed college domains to allowedDomains." }
}

if (-not $Apply) { Write-Output "`nDRY RUN - re-run with -Apply to commit." }
