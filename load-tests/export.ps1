param([Parameter(Mandatory)][string]$Directory)
$ErrorActionPreference = 'Stop'
New-Item -ItemType Directory -Force $Directory | Out-Null
docker exec paycore-load-monitor-1 python timings.py | Set-Content -Encoding utf8 "$Directory/timings.csv"
if ($LASTEXITCODE) {throw 'Failed to collect timelines'}
$series = [uri]::EscapeDataString('{__name__=~"pc_.*|kafka_consumergroup_lag_sum|up"}[30m]')
$data = (Invoke-RestMethod "http://127.0.0.1:9090/api/v1/query?query=$series").data.result
$rows = foreach ($s in $data) {
    $labels = $s.metric
    foreach ($pair in $s.values) {
        [pscustomobject]@{
            utc = [DateTimeOffset]::FromUnixTimeMilliseconds([long]($pair[0]*1000)).UtcDateTime.ToString('o')
            metric = $labels.__name__
            service = "$($labels.service)$($labels.consumergroup)"
            instance = $labels.instance
            value = $pair[1]
        }
    }
}
$rows | Export-Csv "$Directory/metrics.csv" -NoTypeInformation -Encoding utf8
