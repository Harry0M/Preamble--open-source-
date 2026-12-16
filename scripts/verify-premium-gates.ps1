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
    @{ what = "Google Calendar + Tasks"; file = "sync\GoogleSyncCoordinator.kt";   pattern = "PremiumGate.allows" }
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
$free = @(
    @{ what = "Task repository writes"; file = "repository\TaskRepository.kt" },
    @{ what = "Notification task add";  file = "notification\NotificationReceiver.kt" },
    @{ what = "Voice task entry";       file = "notification\VoiceTaskService.kt" },
    @{ what = "AI parsing worker";      file = "ai\AiParsingWorker.kt" },
    @{ what = "Reminder scheduling";    file = "ai\AiReminderEngine.kt" }
)
foreach ($f in $free) {
    $path = Join-Path $root $f.file
    if (-not (Test-Path $path)) { Write-Output ("  SKIP  {0,-26} file not found" -f $f.what); continue }
    $hit = Select-String -Path $path -Pattern "PremiumGate" -ErrorAction SilentlyContinue
    if ($hit) { Write-Output ("  FAIL  {0,-26} gated at line {1}" -f $f.what, $hit[0].LineNumber); $fail++ }
    else { Write-Output ("  OK    {0,-26} ungated" -f $f.what) }
}

Write-Output ""
Write-Output "=== server-side parse cap ==="
$hit = Select-String -Path "functions\src\ai-parse-task.ts" -Pattern "consumeParseQuota" -ErrorAction SilentlyContinue
if ($hit) { Write-Output ("  OK    parse quota enforced   ai-parse-task.ts:{0}" -f $hit[0].LineNumber) }
else { Write-Output "  FAIL  AI parsing is unmetered"; $fail++ }

Write-Output ""
if ($fail -eq 0) { Write-Output "VERDICT: free/paid split matches the plan" } else { Write-Output "VERDICT: $fail problem(s)" }
