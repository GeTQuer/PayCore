param([ValidateRange(1,500)][int]$Rate=1, [ValidateRange(1,60)][int]$Seconds=10,
      [string]$Fixture="$env:TEMP\paycore-nt-accounts.txt")
$ErrorActionPreference = 'Stop'
Push-Location (Split-Path $PSScriptRoot -Parent)
try {
    $compose = @('compose','-p','paycore-load','-f','docker-compose.yml','-f','compose.load.yml')
    if (!(Test-Path $Fixture)) {
        $ids = docker @compose exec -T monitor python prepare.py
        if ($LASTEXITCODE) {throw 'Failed to prepare accounts'}
        Set-Content -Encoding ascii -Path $Fixture -Value $ids
    }
    $ids = (Get-Content $Fixture -Raw).Trim()
    $run = [guid]::NewGuid().ToString('N').Substring(0,8)
    $summary = docker @compose run --rm --no-deps k6 run --quiet -e "RATE=$Rate" -e "SECONDS=$Seconds" -e "RUN=$run" -e "ACCOUNTS=$ids" /scripts/transfers.js
    $exit = $LASTEXITCODE
    $summary
    $stats = $summary | ConvertFrom-Json
    if (!$stats.requests) { throw 'No requests' }
    docker @compose exec -T monitor python verify.py $run $stats.requests
    if ($LASTEXITCODE -or $exit -or $stats.dropped -or $stats.errors) {throw 'Check this phase before increasing load'}
} finally {
    Pop-Location
}
