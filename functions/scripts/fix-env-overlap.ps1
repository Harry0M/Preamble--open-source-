# Clears the legacy plaintext provider keys off the three AI Cloud Run services.
#
# Why this is needed: those services were originally given GEMINI_API_KEY and
# MISTRAL_API_KEY as plaintext env vars, outside of Firebase. Now that the
# functions declare the same names as Secret Manager secrets, Cloud Run rejects
# the update with "Secret environment variable overlaps non secret environment
# variable". The plaintext copy has to go first.
#
# Expect a short AI outage between this script and the redeploy that follows:
# these services briefly run with no provider key. Task sync, notifications and
# everything non-AI are unaffected.
param([switch]$Apply)

$project = "preambl-fbea6"
$region  = "us-central1"
$services = @("aichat", "aiparsetask", "aiplanday")

foreach ($svc in $services) {
    Write-Output ""
    Write-Output "--- $svc ---"

    $current = (& gcloud run services describe $svc --region=$region --project=$project `
        --format="value(spec.template.spec.containers[0].env.list(show='keys'))" 2>$null)
    Write-Output "  env keys now : $current"

    if (-not $Apply) {
        Write-Output "  DRY RUN - would remove GEMINI_API_KEY, MISTRAL_API_KEY"
        continue
    }

    & gcloud run services update $svc --region=$region --project=$project `
        --remove-env-vars=GEMINI_API_KEY,MISTRAL_API_KEY --quiet 2>&1 |
        Select-String -Pattern "Service|ERROR|Deploying|revision" | ForEach-Object { "  $_" }
}

if (-not $Apply) {
    Write-Output ""
    Write-Output "DRY RUN - re-run with -Apply, then immediately redeploy:"
    Write-Output "  firebase deploy --only functions:aiChat,functions:aiParseTask,functions:aiPlanDay --force"
}
