# Post-deploy verification.
#
# Three things worth proving, because each has silently broken before:
#   1. provider keys resolve from Secret Manager, with no plaintext copy left
#   2. every live endpoint actually executes our code (not 404/5xx)
#   3. the removed rewarded-ad endpoint is really gone
#
# Note on (1): a secret-backed env var still has a `name`; what distinguishes it
# is `valueFrom.secretKeyRef` instead of a literal `value`. Firebase also points
# secretKeyRef at a hashed alias, so matching on the key name there is wrong.
# The JSON view is parsed to tell the two apart reliably.
$project = "preambl-fbea6"
$region  = "us-central1"
$sensitive = @("GEMINI_API_KEY", "MISTRAL_API_KEY", "REVENUECAT_WEBHOOK_SECRET", "ADMIN_TASK_SECRET")

Write-Output "=== 1. secret vs plaintext bindings ==="
foreach ($svc in @("aichat", "aiparsetask", "aiplanday", "revenuecatwebhook", "grantlaunchgift")) {
    $json = (& gcloud run services describe $svc --region=$region --project=$project --format=json 2>$null) | ConvertFrom-Json
    $env = $json.spec.template.spec.containers[0].env

    $asSecret = @()
    $asPlain  = @()
    foreach ($e in $env) {
        if ($sensitive -notcontains $e.name) { continue }
        if ($e.valueFrom.secretKeyRef) { $asSecret += $e.name } else { $asPlain += $e.name }
    }

    $verdict = if ($asPlain.Count -eq 0) { "clean" } else { "PLAINTEXT LEFT: " + ($asPlain -join ",") }
    Write-Output ("  {0,-20} secret=[{1}]  {2}" -f $svc, ($asSecret -join ","), $verdict)
}

Write-Output ""
Write-Output "=== 2. endpoints executing our code ==="
# aiCreditsBalance is GET-only, so a POST correctly yields 405.
$expected = @{
    aiChat = "401"; aiChatContinue = "401"; aiParseTask = "401"
    aiPlanDay = "401"; revenueCatWebhook = "401"; aiCreditsBalance = "405"
}
foreach ($f in $expected.Keys | Sort-Object) {
    $u = "https://us-central1-$project.cloudfunctions.net/$f"
    $code = (& curl.exe -s -o NUL -w "%{http_code}" -X POST $u -H "Content-Type: application/json" -d "{}" --max-time 30 2>$null)
    $note = if ($code -eq $expected[$f]) { "OK" } elseif ($code -eq "404") { "MISSING" } else { "unexpected" }
    Write-Output ("  {0,-20} HTTP {1}  (expected {2})  {3}" -f $f, $code, $expected[$f], $note)
}

Write-Output ""
Write-Output "=== 3. removed endpoint should be gone ==="
$u = "https://us-central1-$project.cloudfunctions.net/aiCreditsReward"
$code = (& curl.exe -s -o NUL -w "%{http_code}" -X POST $u -H "Content-Type: application/json" -d "{}" --max-time 30 2>$null)
$verdict = if ($code -eq "404") { "OK - deleted" } else { "STILL LIVE" }
Write-Output ("  aiCreditsReward      HTTP {0}  {1}" -f $code, $verdict)
