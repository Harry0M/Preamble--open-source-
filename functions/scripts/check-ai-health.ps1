# Is the AI actually serving right now?
#
# A failed Cloud Run revision does NOT take a service down — traffic stays on
# the last healthy revision. This checks which revision is serving and whether
# the endpoint answers, so a failed deploy can be told apart from an outage.
$project = "preambl-fbea6"
$region  = "us-central1"

foreach ($svc in @("aichat", "aiparsetask", "aiplanday", "aichatcontinue", "aicreditsbalance")) {
    $ready = (& gcloud run services describe $svc --region=$region --project=$project `
        --format="value(status.conditions[0].status)" 2>$null)
    $serving = (& gcloud run services describe $svc --region=$region --project=$project `
        --format="value(status.traffic[0].revisionName)" 2>$null)
    $url = (& gcloud run services describe $svc --region=$region --project=$project `
        --format="value(status.url)" 2>$null)

    # Unauthenticated POST should give 401 (auth required) — that still proves
    # the container is up and running our code.
    $code = "n/a"
    if ($url) {
        try {
            $r = Invoke-WebRequest -Uri $url -Method Post -TimeoutSec 20 `
                -SkipHttpErrorCheck -ErrorAction SilentlyContinue
            $code = $r.StatusCode
        } catch { $code = "unreachable" }
    }

    Write-Output ("{0,-18} ready={1,-6} http={2,-12} serving={3}" -f $svc, $ready, $code, $serving)
}
