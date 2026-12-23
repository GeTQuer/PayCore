param([ValidateSet('up', 'smoke', 'down', 'status')][string]$Action = 'smoke')

$ErrorActionPreference = 'Stop'
Push-Location (Split-Path $PSScriptRoot -Parent)
try {
    $compose = @('compose', '-p', 'paycore-load', '-f', 'docker-compose.yml', '-f', 'compose.load.yml')
    switch ($Action) {
        'up'     { docker @compose up -d --build --wait }
        'smoke'  { docker @compose run --rm --no-deps k6 }
        'down'   { docker @compose down }
        'status' { docker @compose ps -a }
    }
    if ($LASTEXITCODE -ne 0) { throw "PayCore load test command failed ($LASTEXITCODE)" }
} finally {
    Pop-Location
}
