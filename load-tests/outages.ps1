param([Parameter(Mandatory)][string]$Directory,
      [string]$Fixture="$env:TEMP\paycore-nt-accounts.txt")
$ErrorActionPreference = 'Stop'
$compose = @('compose','-p','paycore-load','-f','docker-compose.yml','-f','compose.load.yml')
$run = [guid]::NewGuid().ToString('N').Substring(0,8)
$ids = (Get-Content $Fixture -Raw).Trim()
$runner = "paycore-load-fault-$run"
function Write-TestEvent([string]$message) {
    "$([datetime]::UtcNow.ToString('o')) $message" | Tee-Object -FilePath "$Directory/events.log" -Append
}
function Get-TestState {
    $sql = "select count(*), count(*) filter(where status='SUCCESS'), count(*) filter(where status='FAILED'), count(*) filter(where status='CREATED') from transfers where idempotency_key::text like '$run-%'"
    $row = docker @compose exec -T postgres sh -c 'psql -U "$POSTGRES_USER" -d "$1" -Atc "$2"' sh $db $sql
    if ($LASTEXITCODE -or !$row) {throw 'Cannot check progress'}
    Write-TestEvent "received|success|failed|created $row" | Out-Host
    $row.Split('|')
}
function Invoke-TestFailure([ValidateSet('kafka','payment-service')]$service) {
    $container = "paycore-load-$service-1"
    if ((docker inspect -f '{{.State.Health.Status}}' $container) -ne 'healthy') {throw "$service is not healthy"}
    if ((docker inspect -f '{{.State.Running}}' $runner) -ne 'true') {throw 'k6 stopped'}
    Write-TestEvent "kill $service"
    try {
        docker @compose kill -s SIGKILL $service
        if ($LASTEXITCODE) {throw "Could not kill $service"}
        Write-TestEvent "offline $service"
        Start-Sleep -Seconds 10
        $null = Get-TestState
    } finally {
        Write-TestEvent "start $service"
        docker start $container
        if ($LASTEXITCODE) {throw "Could not start $service"}
    }
    $until = (Get-Date).AddSeconds(120)
    $healthy = $false
    do {
        Start-Sleep -Seconds 2
        $row = Get-TestState
        if (!$healthy -and (docker inspect -f '{{.State.Health.Status}}' $container) -eq 'healthy') {
            Write-TestEvent "healthy $service"
            $healthy = $true
        }
        if ($healthy -and ([int]$row[0] - [int]$row[1]) -le 5 -and [int]$row[2] -eq 0) {
            Write-TestEvent "caught-up $service"
            return
        }
    } while ((Get-Date) -lt $until)
    throw "$service recovery timeout"
}
Push-Location (Split-Path $PSScriptRoot -Parent)
try {
    New-Item -ItemType Directory -Force $Directory | Out-Null
    $db = docker @compose exec -T monitor printenv TRANSFER_DB
    if (!$db) {throw 'Start the test stack first'}
    docker @compose run -d --name $runner --no-deps k6 run --quiet -e "RATE=15" -e "SECONDS=120" -e "RUN=$run" -e "ACCOUNTS=$ids" /scripts/transfers.js
    if ($LASTEXITCODE) {throw 'Failed to launch k6'}
    Write-TestEvent "k6 $run"
    Start-Sleep -Seconds 8
    $row = Get-TestState
    if ([int]$row[1] -lt 10) {throw 'Baseline failed'}
    Invoke-TestFailure kafka
    Start-Sleep -Seconds 5
    Invoke-TestFailure payment-service
    $code = docker wait $runner
    $summary = docker logs $runner
    $summary | Tee-Object -FilePath "$Directory/phases.log" -Append
    $stats = $summary | ConvertFrom-Json
    if (!$stats.requests) {throw 'No requests'}
    docker @compose exec -T monitor python verify.py $run $stats.requests | Tee-Object -FilePath "$Directory/phases.log" -Append
    if ($LASTEXITCODE -or $code -ne '0' -or $stats.dropped -or $stats.errors) {throw 'Review outage run'}
    docker rm $runner
    Write-TestEvent 'verified'
} finally {
    Pop-Location
}
