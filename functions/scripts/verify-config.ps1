# Prints the three runtime-config documents as the server will read them.
# Handy after seeding, and as a quick production sanity check later.
$project  = "preambl-fbea6"
$database = "preamble"
$token    = (& gcloud auth print-access-token 2>$null)
if (-not $token) { Write-Error "Run: gcloud auth login"; exit 1 }
$headers = @{ Authorization = "Bearer $token" }

function Show-Value($v) {
    if ($null -ne $v.stringValue)  { return $v.stringValue }
    if ($null -ne $v.integerValue) { return $v.integerValue }
    if ($null -ne $v.booleanValue) { return $v.booleanValue }
    if ($null -ne $v.mapValue) {
        $inner = $v.mapValue.fields.PSObject.Properties |
            ForEach-Object { "$($_.Name)=$(Show-Value $_.Value)" }
        return "{ " + ($inner -join ", ") + " }"
    }
    if ($null -ne $v.arrayValue) {
        if (-not $v.arrayValue.values) { return "[]" }
        $items = @($v.arrayValue.values | ForEach-Object { Show-Value $_ })
        return "[ " + ($items -join ", ") + " ]"
    }
    return "(other)"
}

foreach ($doc in @("ai", "limits", "launch", "student")) {
    Write-Output ""
    Write-Output "--- config/$doc ---"
    $uri = "https://firestore.googleapis.com/v1/projects/$project/databases/$database/documents/config/$doc"
    try {
        $r = Invoke-RestMethod -Uri $uri -Headers $headers
        $r.fields.PSObject.Properties | Sort-Object Name | ForEach-Object {
            "  {0,-34} = {1}" -f $_.Name, (Show-Value $_.Value)
        }
    } catch {
        Write-Output "  MISSING or unreadable: $($_.Exception.Message)"
    }
}
