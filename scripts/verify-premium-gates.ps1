# Confirms every Premium capability is actually gated, and that nothing in the
# free tier was gated by accident.
#
# The point of this script: the free/paid split is a product decision encoded in
# a handful of call sites. A grep is the cheapest way to prove the code still
# matches the decision after a refactor.
$root = "app\src\main\java\com\theblankstate\preamble"

Write-Output "=== must be gated (Premium) ==="
$gated = @(
    @{ what = "Firestore task upload";   file = "sync\FirebaseTaskSyncManager.kt"; pattern = "PremiumGate.cloudBackupAllowed" },
    @{ what = "Firestore delta sync";    file = "sync\FirebaseTaskSyncManager.kt"; pattern = "delta sync skipped" },
    @{ what = "Google Calendar + Tasks"; file = "sync\GoogleSyncCoordinator.kt";   pattern = "PremiumGate.googleSyncAllowed" }
)
$fail = 0
foreach ($g in $gated) {
    $hit = Select-String -Path (Join-Path $root $g.file) -Pattern $g.pattern -ErrorAction SilentlyContinue
    if ($hit) { Write-Output ("  OK    {0,-26} {1}:{2}" -f $g.what, (Split-Path $g.file -Leaf), $hit[0].LineNumber) }
    else { Write-Output ("  FAIL  {0,-26} not gated" -f $g.what); $fail++ }
}

Write-Output ""
Write-Output "=== must NOT be gated (free tier) ==="
# These are the free-tier promises. A PremiumGate reference in any of them would
# mean the free plan quietly lost a feature it advertises.
#
# `allowed` names the gates that are legitimately present in a free-tier file
# because they guard a *Premium* side effect of a free action, not the free
# action itself. Without it the assertion is too coarse to tell the two apart.
$free = @(
    @{ what = "Task repository writes"; file = "repository\TaskRepository.kt" },
    @{ what = "Notification task add";  file = "notification\NotificationReceiver.kt" },
    @{ what = "Voice task entry";       file = "notification\VoiceTaskService.kt";
       allowed = "PremiumGate.googleSyncAllowed" },   # gates the Google Tasks push, not voice capture
    @{ what = "AI parsing worker";      file = "ai\AiParsingWorker.kt" },
    @{ what = "Reminder scheduling";    file = "ai\AiReminderEngine.kt" }
)
foreach ($f in $free) {
    $path = Join-Path $root $f.file
    if (-not (Test-Path $path)) { Write-Output ("  SKIP  {0,-26} file not found" -f $f.what); continue }
    $hits = @(Select-String -Path $path -Pattern "PremiumGate" -ErrorAction SilentlyContinue)
    if ($f.allowed) { $hits = @($hits | Where-Object { $_.Line -notmatch [regex]::Escape($f.allowed) }) }
    if ($hits.Count -gt 0) { Write-Output ("  FAIL  {0,-26} gated at line {1}" -f $f.what, $hits[0].LineNumber); $fail++ }
    elseif ($f.allowed) { Write-Output ("  OK    {0,-26} ungated (Premium sync push aside)" -f $f.what) }
    else { Write-Output ("  OK    {0,-26} ungated" -f $f.what) }
}

Write-Output ""
Write-Output "=== server-side parse cap ==="
$hit = Select-String -Path "functions\src\ai-parse-task.ts" -Pattern "consumeParseQuota" -ErrorAction SilentlyContinue
if ($hit) { Write-Output ("  OK    parse quota enforced   ai-parse-task.ts:{0}" -f $hit[0].LineNumber) }
else { Write-Output "  FAIL  AI parsing is unmetered"; $fail++ }

Write-Output ""
if ($fail -eq 0) { Write-Output "VERDICT: 0 problem(s) - free/paid split matches the plan" } else { Write-Output "VERDICT: $fail problem(s)" }
