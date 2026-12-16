# Prints installed vs latest for the function runtime dependencies.
# Avoids PowerShell 7-only syntax so it runs under Windows PowerShell 5.1 too.
$pkgs = @("firebase-functions", "firebase-admin", "@types/node", "typescript", "@google/genai")

Write-Output ("{0,-22} {1,-14} {2}" -f "package", "installed", "latest")
Write-Output ("-" * 52)

foreach ($p in $pkgs) {
    $tree = (& npm ls $p --depth=0 --json 2>$null) | ConvertFrom-Json
    $installed = $null
    if ($tree.dependencies -and $tree.dependencies.$p) { $installed = $tree.dependencies.$p.version }
    if (-not $installed -and $tree.devDependencies -and $tree.devDependencies.$p) {
        $installed = $tree.devDependencies.$p.version
    }
    if (-not $installed) { $installed = "-" }

    $latest = (& npm view $p version 2>$null)
    if (-not $latest) { $latest = "?" }

    Write-Output ("{0,-22} {1,-14} {2}" -f $p, $installed, $latest)
}
