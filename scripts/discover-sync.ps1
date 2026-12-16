# Finds the public sync entry points on the Google Calendar / Tasks managers,
# which is where the Premium gate belongs.
$root = "app\src\main\java\com\theblankstate\preamble"

foreach ($f in @("sync\GoogleCalendarManager.kt", "sync\GoogleTasksManager.kt")) {
    $path = Join-Path $root $f
    if (-not (Test-Path $path)) {
        # managers may live elsewhere
        $found = Get-ChildItem $root -Recurse -Filter (Split-Path $f -Leaf) | Select-Object -First 1
        if ($found) { $path = $found.FullName } else { Write-Output "MISSING $f"; continue }
    }
    Write-Output ""
    Write-Output "=== $(Split-Path $path -Leaf) ==="
    Select-String -Path $path -Pattern "^\s*(suspend )?fun \w+" |
        ForEach-Object { "  {0,5}: {1}" -f $_.LineNumber, $_.Line.Trim() } | Select-Object -First 20
}
