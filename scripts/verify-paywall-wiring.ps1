# Confirms the paywall is reachable from every surface it should be.
#
# This exists because the original failure was not a bug in the paywall — the
# sheet worked fine. It was simply unreachable: one entry point, behind a
# feature gate that defaults off. A grep is the cheapest guard against that
# regressing.
$root = "app\src\main\java\com\theblankstate\preamble"

$checks = @(
    @{ what = "Home header chip";        file = "ui\screens\HomeScreen.kt";       pattern = "ProChip\(" },
    @{ what = "Home hosts paywall";      file = "ui\screens\HomeScreen.kt";       pattern = "PremiumPaywallSheet\(" },
    @{ what = "AI limit card -> paywall"; file = "ui\screens\HomeScreen.kt";      pattern = "paywallReason = " },
    @{ what = "Settings row";            file = "ui\screens\SettingsScreen.kt";   pattern = "PremiumSettingsRow\(" },
    @{ what = "Settings hosts paywall";  file = "ui\screens\SettingsScreen.kt";   pattern = "PremiumPaywallSheet\(" },
    @{ what = "Onboarding page";         file = "ui\screens\OnboardingScreen.kt"; pattern = "PAGE_PREMIUM ->" },
    @{ what = "Onboarding hosts paywall"; file = "ui\screens\OnboardingScreen.kt"; pattern = "PremiumPaywallSheet\(" },
    @{ what = "PremiumState started";    file = "PreambleApplication.kt";         pattern = "PremiumState.start\(" },
    # Requirement A: the student row under the purchase CTA, plus the three
    # capabilities that used to fail their gate silently with no entry point.
    @{ what = "Paywall student row";     file = "ui\components\PremiumPaywallSheet.kt"; pattern = "StudentVerifyRow\(" },
    @{ what = "Settings cloud-backup row"; file = "ui\screens\SettingsScreen.kt";  pattern = "premium_backup_row_title" },
    @{ what = "Focus history premium row"; file = "ui\screens\FocusHistoryScreen.kt"; pattern = "premium_backup_row_title" },
    @{ what = "Add task sync toggles";   file = "ui\components\AddTaskSheet.kt";   pattern = "PremiumSyncLockedRow\(" }
)

$fail = 0
foreach ($c in $checks) {
    $path = Join-Path $root $c.file
    $hit = Select-String -Path $path -Pattern $c.pattern -ErrorAction SilentlyContinue
    if ($hit) {
        Write-Output ("  OK    {0,-26} {1}:{2}" -f $c.what, (Split-Path $c.file -Leaf), $hit[0].LineNumber)
    } else {
        Write-Output ("  FAIL  {0,-26} pattern not found in {1}" -f $c.what, $c.file)
        $fail++
    }
}

Write-Output ""
if ($fail -eq 0) { Write-Output "VERDICT: all entry points wired" } else { Write-Output "VERDICT: $fail missing" }
