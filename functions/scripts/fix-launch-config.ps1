# Removes the stale `giftDays` field from config/launch and reports the result.
#
# Why a field delete and not an overwrite: config/launch is also edited by hand,
# so a full document write would clobber anything added since. A REST PATCH
# whose updateMask names a field that is absent from the body deletes exactly
# that field and leaves the rest of the document alone.
#
# Also checks whether any account already carries comp_grant_launch_2026. That
# marker is idempotency state: if the 30-day version of the backfill had ever
# run for real, those users could not be upgraded to permanent without clearing
# it, so this has to be known before the grant runs.

$project  = "preambl-fbea6"
$database = "preamble"
$base     = "https://firestore.googleapis.com/v1/projects/$project/databases/$database/documents"

$token = (& gcloud auth print-access-token 2>$null)
if (-not $token) { Write-Error "No gcloud access token. Run: gcloud auth login"; exit 1 }
$headers = @{ Authorization = "Bearer $token"; "Content-Type" = "application/json" }

Write-Output "=== 1. config/launch BEFORE ==="
try {
    $before = Invoke-RestMethod -Method Get -Uri "$base/config/launch" -Headers $headers
    $before.fields.PSObject.Properties | ForEach-Object {
        $v = $_.Value.PSObject.Properties | Where-Object { $_.Name -like "*Value" } | Select-Object -First 1
        Write-Output ("  {0,-16} = {1}" -f $_.Name, $v.Value)
    }
} catch {
    Write-Output "  read failed: $($_.Exception.Message)"
}

Write-Output ""
Write-Output "=== 2. deleting giftDays ==="
$hasGiftDays = $before.fields.PSObject.Properties.Name -contains "giftDays"
if (-not $hasGiftDays) {
    Write-Output "  giftDays not present - nothing to do"
} else {
    # Empty fields + updateMask naming giftDays == delete that one field.
    $uri  = "$base/config/launch?updateMask.fieldPaths=giftDays"
    $body = '{"fields":{}}'
    try {
        Invoke-RestMethod -Method Patch -Uri $uri -Headers $headers -Body $body | Out-Null
        Write-Output "  deleted"
    } catch {
        Write-Output "  FAILED: $($_.Exception.Message)"
    }
}

Write-Output ""
Write-Output "=== 3. config/launch AFTER ==="
try {
    $after = Invoke-RestMethod -Method Get -Uri "$base/config/launch" -Headers $headers
    $after.fields.PSObject.Properties | ForEach-Object {
        if ($_.Value.arrayValue) {
            $items = ($_.Value.arrayValue.values | ForEach-Object { $_.stringValue }) -join ", "
            Write-Output ("  {0,-16} = [{1}]" -f $_.Name, $items)
        } else {
            $v = $_.Value.PSObject.Properties | Where-Object { $_.Name -like "*Value" } | Select-Object -First 1
            Write-Output ("  {0,-16} = {1}" -f $_.Name, $v.Value)
        }
    }
    $stillThere = $after.fields.PSObject.Properties.Name -contains "giftDays"
    Write-Output ""
    if ($stillThere) { Write-Output "  RESULT: giftDays STILL PRESENT" }
    else             { Write-Output "  RESULT: giftDays gone" }
} catch {
    Write-Output "  read failed: $($_.Exception.Message)"
}

Write-Output ""
Write-Output "=== 4. existing comp_grant_launch_2026 markers ==="
# orderBy on a field returns only documents that actually have the field,
# which is the cheapest available "where field exists" in Firestore.
$q = @{
    structuredQuery = @{
        from    = @(@{ collectionId = "users" })
        orderBy = @(@{ field = @{ fieldPath = "comp_grant_launch_2026" }; direction = "ASCENDING" })
        limit   = 20
    }
} | ConvertTo-Json -Depth 12 -Compress

try {
    $rows = Invoke-RestMethod -Method Post -Uri "$base`:runQuery" -Headers $headers -Body $q
    $found = @($rows | Where-Object { $_.document })
    Write-Output "  accounts already marked: $($found.Count)"
    foreach ($r in $found) {
        $uid = ($r.document.name -split "/")[-1]
        $exp = $r.document.fields.expires_at.integerValue
        Write-Output "    $uid  expires_at=$exp"
    }
    if ($found.Count -eq 0) {
        Write-Output "  clean - the backfill has never granted, permanent grant will apply to everyone"
    }
} catch {
    Write-Output "  query failed: $($_.Exception.Message)"
}
