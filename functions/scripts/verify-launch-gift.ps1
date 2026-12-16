# Verifies the launch-gift backfill from the data side, not from the function's
# own return value.
#
# The function reporting "granted: 245" only proves it thought it wrote. These
# checks read Firestore back: the count of lifetime entitlements, a sample of
# granted documents, and — the one that matters most — that the two test
# accounts are NOT premium.

$project  = "preambl-fbea6"
$database = "preamble"
$base     = "https://firestore.googleapis.com/v1/projects/$project/databases/$database/documents"
$LIFETIME = "253402300799000"
$testEmails = @("palhariom698@gmail.com", "outofthoughts01@gmail.com")

$token = (& gcloud auth print-access-token 2>$null)
if (-not $token) { Write-Error "No gcloud access token. Run: gcloud auth login"; exit 1 }
$headers = @{ Authorization = "Bearer $token"; "Content-Type" = "application/json" }

$fail = 0

Write-Output "=== 1. count of lifetime entitlements ==="
$agg = @{
    structuredAggregationQuery = @{
        structuredQuery = @{
            from  = @(@{ collectionId = "users" })
            where = @{ fieldFilter = @{
                field = @{ fieldPath = "expires_at" }
                op    = "EQUAL"
                value = @{ integerValue = $LIFETIME }
            } }
        }
        aggregations = @(@{ alias = "n"; count = @{} })
    }
} | ConvertTo-Json -Depth 14 -Compress

try {
    $r = Invoke-RestMethod -Method Post -Uri "$base`:runAggregationQuery" -Headers $headers -Body $agg
    $n = [int]($r.result.aggregateFields.n.integerValue | Select-Object -First 1)
    Write-Output "  users with expires_at = year-9999 sentinel : $n"
    if ($n -eq 245) { Write-Output "  OK  matches the 245 reported granted" }
    else { Write-Output "  MISMATCH expected 245, got $n"; $fail++ }
} catch {
    Write-Output "  aggregation failed: $($_.Exception.Message)"; $fail++
}

Write-Output ""
Write-Output "=== 2. sample of granted documents ==="
$q = @{
    structuredQuery = @{
        from  = @(@{ collectionId = "users" })
        where = @{ fieldFilter = @{
            field = @{ fieldPath = "expires_at" }
            op    = "EQUAL"
            value = @{ integerValue = $LIFETIME }
        } }
        limit = 3
    }
} | ConvertTo-Json -Depth 14 -Compress

try {
    $rows = Invoke-RestMethod -Method Post -Uri "$base`:runQuery" -Headers $headers -Body $q
    foreach ($row in @($rows | Where-Object { $_.document })) {
        $f = $row.document.fields
        $uid = ($row.document.name -split "/")[-1]
        Write-Output "  $uid"
        Write-Output "     entitlement_tier       = $($f.entitlement_tier.stringValue)"
        Write-Output "     entitlement_expires_at = $($f.entitlement_expires_at.integerValue)"
        Write-Output "     is_premium             = $($f.is_premium.booleanValue)"
        Write-Output "     expires_at             = $($f.expires_at.integerValue)"
        Write-Output "     entitlement_state      = $($f.entitlement_state.stringValue)"
        Write-Output "     plan_id                = $($f.plan_id.stringValue)"
        Write-Output "     comp_grant_launch_2026 = $($f.comp_grant_launch_2026.integerValue)"

        # All five consumers must agree, or some surface will disagree at runtime.
        $okTier  = $f.entitlement_tier.stringValue -eq "PROMOTIONAL"
        $okPrem  = $f.is_premium.booleanValue -eq $true
        $okExpA  = "$($f.expires_at.integerValue)" -eq $LIFETIME
        $okExpB  = "$($f.entitlement_expires_at.integerValue)" -eq $LIFETIME
        $okMark  = [string]::IsNullOrEmpty($f.comp_grant_launch_2026.integerValue) -eq $false
        if ($okTier -and $okPrem -and $okExpA -and $okExpB -and $okMark) {
            Write-Output "     -> OK all fields consistent"
        } else {
            Write-Output "     -> INCONSISTENT"; $fail++
        }
    }
} catch {
    Write-Output "  query failed: $($_.Exception.Message)"; $fail++
}

Write-Output ""
Write-Output "=== 3. the two test accounts must NOT be premium ==="
# Looked up through Firestore, not the Auth admin API: the gcloud user token
# carries Firestore scope but not identitytoolkit scope, so accounts:lookup
# returns 403. The app writes the signed-in address to users/{uid}.email.
foreach ($email in $testEmails) {
    $q = @{
        structuredQuery = @{
            from  = @(@{ collectionId = "users" })
            where = @{ fieldFilter = @{
                field = @{ fieldPath = "email" }
                op    = "EQUAL"
                value = @{ stringValue = $email }
            } }
            limit = 5
        }
    } | ConvertTo-Json -Depth 14 -Compress

    $docs = @()
    try {
        $docs = @((Invoke-RestMethod -Method Post -Uri "$base`:runQuery" -Headers $headers -Body $q) |
                  Where-Object { $_.document })
    } catch {
        Write-Output "  $email -> query failed: $($_.Exception.Message)"; $fail++; continue
    }

    if ($docs.Count -eq 0) {
        Write-Output "  $email -> no user document, so cannot be premium. OK"
        continue
    }

    foreach ($d in $docs) {
        $f   = $d.document.fields
        $uid = ($d.document.name -split "/")[-1]
        Write-Output "  $email  (uid $uid)"
        Write-Output "     is_premium             = $($f.is_premium.booleanValue)"
        Write-Output "     entitlement_tier       = $($f.entitlement_tier.stringValue)"
        Write-Output "     expires_at             = $($f.expires_at.integerValue)"
        Write-Output "     entitlement_expires_at = $($f.entitlement_expires_at.integerValue)"
        Write-Output "     comp_grant_launch_2026 = $($f.comp_grant_launch_2026.integerValue)"

        # Separate "was gifted" from "is premium for some other reason" -- they
        # need different remedies, so collapsing them hides the real cause.
        $gifted = ("$($f.expires_at.integerValue)" -eq $LIFETIME) `
              -or (-not [string]::IsNullOrEmpty($f.comp_grant_launch_2026.integerValue)) `
              -or ($f.plan_id.stringValue -eq "complimentary_launch_2026")
        if ($gifted) {
            Write-Output "     -> FAIL received the launch gift"; $fail++
        } elseif ($f.is_premium.booleanValue -eq $true) {
            Write-Output "     -> FAIL premium from another source (not the gift)"; $fail++
        } else {
            Write-Output "     -> OK excluded, on the free tier"
        }
    }
}

Write-Output ""
Write-Output "=== 4. no granted document belongs to a test account ==="
# Independent of the email-field assumption above: scan every granted document
# for either address. Only the `email` field means ownership -- an appearance in
# an audit field such as entitlement_updated_by just records who edited it.
$q = @{
    structuredQuery = @{
        from  = @(@{ collectionId = "users" })
        where = @{ fieldFilter = @{
            field = @{ fieldPath = "expires_at" }
            op    = "EQUAL"
            value = @{ integerValue = $LIFETIME }
        } }
    }
} | ConvertTo-Json -Depth 14 -Compress

try {
    $docs = @((Invoke-RestMethod -Method Post -Uri "$base`:runQuery" -Headers $headers -Body $q) |
              Where-Object { $_.document })
    Write-Output "  scanned $($docs.Count) granted documents"
    $owned = 0
    foreach ($d in $docs) {
        $docEmail = "$($d.document.fields.email.stringValue)".ToLower()
        foreach ($email in $testEmails) {
            if ($docEmail -eq $email.ToLower()) {
                Write-Output "  FAIL $email owns granted doc $(($d.document.name -split '/')[-1])"
                $owned++; $fail++
            }
        }
    }
    if ($owned -eq 0) { Write-Output "  OK  no granted document is owned by a test account" }
} catch {
    Write-Output "  scan failed: $($_.Exception.Message)"; $fail++
}

Write-Output ""
if ($fail -eq 0) { Write-Output "ALL CHECKS PASSED" }
else { Write-Output "$fail CHECK(S) FAILED" }
