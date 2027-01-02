# Confirms the student verification flow is wired end to end, and that the
# things which must NOT appear in it still do not.
#
# Same reasoning as verify-paywall-wiring.ps1: the flow spans an Activity, two
# Compose surfaces, three Cloud Functions, the deployed rules file and an
# operational seed script, so a grep is the cheapest guard against one half of
# it being refactored away from the other.
$app   = "app\src\main\java\com\theblankstate\preamble"
$rules = "firebase-firestore-rules.rules"

$fail = 0
function Pass($what, $where) { Write-Output ("  OK    {0,-34} {1}" -f $what, $where) }
function Fail($what, $why)   { Write-Output ("  FAIL  {0,-34} {1}" -f $what, $why); $script:fail++ }

Write-Output "=== app wiring ==="
$checks = @(
    @{ what = "StudentOfferScreen hosted";    file = "$app\MainActivity.kt";                        pattern = "StudentOfferScreen\(" },
    @{ what = "Offer hosts verify sheet";     file = "$app\ui\screens\StudentOfferScreen.kt";       pattern = "StudentVerificationSheet\(" },
    @{ what = "Paywall hosts verify sheet";   file = "$app\ui\components\PremiumPaywallSheet.kt";   pattern = "StudentVerificationSheet\(" }
)
foreach ($c in $checks) {
    $hit = Select-String -Path $c.file -Pattern $c.pattern -ErrorAction SilentlyContinue
    if ($hit) { Pass $c.what ("{0}:{1}" -f (Split-Path $c.file -Leaf), $hit[0].LineNumber) }
    else { Fail $c.what ("pattern not found in {0}" -f $c.file) }
}

Write-Output ""
Write-Output "=== firestore rules ==="
foreach ($coll in @("student_otp", "student_emails", "student_email_sends")) {
    $hit = Select-String -Path $rules -Pattern ("match\s+/{0}/" -f $coll) -ErrorAction SilentlyContinue
    if ($hit) { Pass ("match block: $coll") ("{0}:{1}" -f (Split-Path $rules -Leaf), $hit[0].LineNumber) }
    else { Fail ("match block: $coll") "no match block before the catch-all" }
}

# The profile allow-list is what keeps a client from writing its own student
# verification. Server-owned fields stay out of it.
$rulesText = Get-Content $rules -Raw
$allowList = [regex]::Match($rulesText, "function writesOnlyOwnProfileFields\(keys\)\s*\{.*?\}\s*\n", "Singleline")
if (-not $allowList.Success) {
    Fail "profile allow-list readable" "writesOnlyOwnProfileFields not found"
} elseif ($allowList.Value -match "student_|entitlement_") {
    Fail "no student_ field client-writable" "writesOnlyOwnProfileFields admits a server-owned field"
} else {
    Pass "no student_ field client-writable" "writesOnlyOwnProfileFields"
}

Write-Output ""
Write-Output "=== cloud functions ==="
$startFile = "functions\src\student-verification.ts"
$startText = Get-Content $startFile -Raw
if ($startText -match "studentVerificationStart" -and $startText -match 'secrets:\s*\[\s*"RESEND_API_KEY"\s*\]') {
    $hit = Select-String -Path $startFile -Pattern 'secrets:' -ErrorAction SilentlyContinue
    Pass "studentVerificationStart declares secret" ("student-verification.ts:{0}" -f $hit[0].LineNumber)
} else {
    Fail "studentVerificationStart declares secret" "no secrets array naming RESEND_API_KEY: the deploy would wipe env vars"
}

# One mailer, one place the Resend endpoint is spelled. Sources only: lib/ is
# tsc output and node_modules/ is not ours.
function Sources($paths, $include) {
    Get-ChildItem -Path $paths -Recurse -Include $include -File |
        Where-Object { $_.FullName -notmatch "\\(lib|node_modules|build)\\" }
}
$senders = Sources "functions" @("*.ts", "*.js", "*.ps1") |
    Where-Object { (Get-Content $_.FullName -Raw) -match "api\.resend\.com" }
$outsideMailer = $senders | Where-Object { $_.Name -ne "student-mailer.ts" }
if ($senders.Count -eq 0) { Fail "api.resend.com only in mailer" "no file sends through Resend at all" }
elseif ($outsideMailer) { Fail "api.resend.com only in mailer" (($outsideMailer | ForEach-Object { $_.Name }) -join ", ") }
else { Pass "api.resend.com only in mailer" "student-mailer.ts" }

# Resend's shared test domain only delivers to the account owner, so the old
# hardcoded default silently failed for every real student. The only surviving
# mention is the seed script's refusal check.
$devDomain = Sources @("functions", $app) @("*.ts", "*.js", "*.ps1", "*.kt") |
    Where-Object { (Get-Content $_.FullName -Raw) -match "resend\.dev" }
$strayDevDomain = $devDomain | Where-Object { $_.Name -ne "seed-config-rest.ps1" }
if ($strayDevDomain) { Fail "no resend.dev sender" (($strayDevDomain | ForEach-Object { $_.Name }) -join ", ") }
elseif (Select-String -Path "functions\scripts\seed-config-rest.ps1" -Pattern "onboarding@resend\.dev" -ErrorAction SilentlyContinue) {
    Fail "no resend.dev sender" "seed-config-rest.ps1 still seeds onboarding@resend.dev"
} else { Pass "no resend.dev sender" "only the seed script's refusal check" }

Write-Output ""
Write-Output "=== one source of billing copy ==="
# Price and renewal wording lives in BillingDisclosure, not in the sheet. Match
# currency figures and renewal phrasing, never the bare words price/renew:
# those appear in this file's KDoc and in identifiers like monthlyPriceLabel.
# The currency class is written as escapes so this file stays ASCII, which
# Windows PowerShell 5.1 needs for a BOM-less script.
$sheet = "$app\ui\components\StudentVerificationSheet.kt"
$copyHits = Select-String -Path $sheet -Pattern '\$\d', '[\u20B9\u20AC\u00A3\u00A5\u20A9]', '/month', 'per month', 'Cancel anytime', 'renews automatically' -ErrorAction SilentlyContinue
if ($copyHits) { Fail "sheet carries no price copy" ("line(s) " + (($copyHits | ForEach-Object { $_.LineNumber }) -join ", ")) }
else { Pass "sheet carries no price copy" "StudentVerificationSheet.kt" }

Write-Output ""
Write-Output "=== analytics consent ==="
# Consent has to be applied before PostHog initialises, or the first events are
# queued before the user has answered.
$appFile = "$app\PreambleApplication.kt"
$consentLine = (Select-String -Path $appFile -Pattern "AnalyticsManager\.applyConsent\(" -ErrorAction SilentlyContinue | Select-Object -First 1)
$setupLine = (Select-String -Path $appFile -Pattern "PostHogAndroid\.setup\(" -ErrorAction SilentlyContinue | Select-Object -First 1)
if (-not $consentLine) { Fail "consent applied before PostHog" "no AnalyticsManager.applyConsent call" }
elseif (-not $setupLine) { Fail "consent applied before PostHog" "no PostHogAndroid.setup call" }
elseif ($consentLine.LineNumber -lt $setupLine.LineNumber) {
    Pass "consent applied before PostHog" ("PreambleApplication.kt:{0} before :{1}" -f $consentLine.LineNumber, $setupLine.LineNumber)
} else {
    Fail "consent applied before PostHog" ("applyConsent at :{0} runs after setup at :{1}" -f $consentLine.LineNumber, $setupLine.LineNumber)
}

# Free users see AdMob ads, and AdMob needs AD_ID on Android 13+, so AD_ID must
# NOT be stripped and the AdMob app ID must be declared. The Play Console
# "Ads" and "Advertising ID" declarations must both say Yes to match.
$manifest = Get-Content "app\src\main\AndroidManifest.xml" -Raw
if ($manifest -match 'permission\.AD_ID"\s*\r?\n\s*tools:node="remove"') { Fail "AD_ID kept for AdMob" "AD_ID is stripped, but AdMob ads need it" }
elseif ($manifest -notmatch 'com\.google\.android\.gms\.ads\.APPLICATION_ID') { Fail "AD_ID kept for AdMob" "AdMob APPLICATION_ID meta-data is missing" }
else { Pass "AD_ID kept for AdMob" "AndroidManifest.xml" }
# Firebase Analytics also brings the Privacy Sandbox ad-services permissions.
foreach ($perm in @("ACCESS_ADSERVICES_AD_ID", "ACCESS_ADSERVICES_ATTRIBUTION")) {
    if ($manifest -match ('permission\.' + $perm + '"\s*\r?\n\s*tools:node="remove"')) { Pass "$perm removed" "AndroidManifest.xml" }
    else { Fail "$perm removed" "tools:node=`"remove`" is no longer on $perm" }
}
# The value, not just the key: a meta-data entry flipped to "true" would pass a
# check that only looks for the name.
if ($manifest -match 'google_analytics_adid_collection_enabled"\s*\r?\n\s*android:value="false"') {
    Pass "adid collection disabled" "AndroidManifest.xml"
} elseif ($manifest -match "google_analytics_adid_collection_enabled") {
    Fail "adid collection disabled" "google_analytics_adid_collection_enabled is not set to false"
} else {
    Fail "adid collection disabled" "google_analytics_adid_collection_enabled is gone"
}

Write-Output ""
if ($fail -eq 0) { Write-Output "VERDICT: student flow wired" } else { Write-Output "VERDICT: $fail problem(s)" }
