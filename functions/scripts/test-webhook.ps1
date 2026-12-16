# End-to-end check of the RevenueCat webhook's authorization.
#
# Uses an anonymous RevenueCat user id on purpose: the handler short-circuits
# those with "ignored_no_firebase_uid", which proves the Authorization header
# was accepted WITHOUT writing an entitlement for a fake account.
#
# The payload goes via a temp file (curl -d @file). Passing JSON inline on
# Windows is unreliable — curl.exe does not strip single quotes, so an inline
# body arrives as malformed JSON and Express rejects it with a 400 before the
# handler is ever reached, which looks like an auth failure but is not.
$project = "preambl-fbea6"
$url     = "https://us-central1-$project.cloudfunctions.net/revenueCatWebhook"
$secret  = (& gcloud secrets versions access latest --secret=REVENUECAT_WEBHOOK_SECRET --project=$project 2>$null)

if (-not $secret) { Write-Error "Could not read REVENUECAT_WEBHOOK_SECRET"; exit 1 }

$payload = @{
    event = @{
        type                = "TEST"
        app_user_id         = '$RCAnonymousID:probe'
        event_timestamp_ms  = 1
    }
} | ConvertTo-Json -Depth 5 -Compress

$file = Join-Path $env:TEMP "rc-probe.json"
Set-Content -Path $file -Value $payload -Encoding utf8 -NoNewline

function Invoke-Probe($label, $authHeader, $expected) {
    $args = @("-s", "-w", "|%{http_code}", "-X", "POST", $url,
              "-H", "Content-Type: application/json",
              "-d", "@$file", "--max-time", "30")
    if ($authHeader) { $args += @("-H", "Authorization: $authHeader") }
    $out = (& curl.exe @args 2>$null)
    $code = ($out -split '\|')[-1]
    $body = ($out -split '\|')[0]
    $verdict = if ($code -eq $expected) { "OK" } else { "UNEXPECTED (wanted $expected)" }
    Write-Output ("{0,-26} HTTP {1,-5} {2}" -f $label, $code, $verdict)
    Write-Output ("   body: {0}" -f $body)
}

Invoke-Probe "1. no auth header"   $null                      "401"
Invoke-Probe "2. wrong secret"     "Bearer wrong-secret-xyz"  "401"
Invoke-Probe "3. correct secret"   "Bearer $secret"           "200"

Remove-Item $file -ErrorAction SilentlyContinue
