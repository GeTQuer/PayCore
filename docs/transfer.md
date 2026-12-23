# Пример перевода

В PowerShell выполните блок целиком. Он создаёт два новых счёта, пополняет первый на 100 RUB и переводит 25 RUB на второй. Повторный запрос использует тот же идентификатор перевода.

```powershell
$payment = 'http://localhost:8080/api/v1'
$transfers = 'http://localhost:8081/api/v1/transfers'

function Send-PayCoreRequest($uri, $payload, $headers = @{}) {
    Invoke-RestMethod -Method Post -Headers $headers -Uri $uri -ContentType 'application/json' -Body ($payload | ConvertTo-Json)
}

function Wait-PayCoreResult($operationId) {
    $deadline = (Get-Date).AddSeconds(90)
    do {
        $result = Invoke-RestMethod "$transfers/$operationId"
        if ($result.status -eq 'SUCCESS') { return $result }
        if ($result.status -eq 'FAILED') { throw "FAILED $operationId $($result.errorMessage)" }
        Start-Sleep -Seconds 1
    } while ((Get-Date) -lt $deadline)
    throw "Timeout $operationId, status = $($result.status)"
}

$source = Send-PayCoreRequest "$payment/accounts" @{ ownerId = [guid]::NewGuid().ToString(); currency = 'RUB' }
$target = Send-PayCoreRequest "$payment/accounts" @{ ownerId = [guid]::NewGuid().ToString(); currency = 'RUB' }

$deposit = @{
    recipientUuid = $source.uuid
    currency = 'RUB'
    amount = 100
}
$depositHeaders = @{ 'Idempotency-Key' = [guid]::NewGuid().ToString() }
$deposit = Send-PayCoreRequest "$transfers/deposit" $deposit $depositHeaders
Wait-PayCoreResult $deposit.operationId

$transferBody = @{
    senderUuid = $source.uuid
    recipientUuid = $target.uuid
    currency = 'RUB'
    amount = 25
}
$headers = @{ 'Idempotency-Key' = [guid]::NewGuid().ToString() }
$transfer = Send-PayCoreRequest "$transfers/transfer" $transferBody $headers
Wait-PayCoreResult $transfer.operationId
$retry = Send-PayCoreRequest "$transfers/transfer" $transferBody $headers
if ($retry.operationId -ne $transfer.operationId) { throw "Duplicate transfer" }

Invoke-RestMethod "$payment/operations/$($transfer.operationId)"
$a = Invoke-RestMethod "$payment/accounts/$($source.uuid)"
$b = Invoke-RestMethod "$payment/accounts/$($target.uuid)"
if ($a.balance -ne 75 -or $b.balance -ne 25) { throw "Unexpected balances: $($a.balance), $($b.balance)" }
$a, $b | Format-Table uuid, balance, currency
```

Ожидаемые остатки после повтора — **75 RUB** и **25 RUB**. При таймауте повторите запрос с тем же ключом и телом. Повторный запуск всего блока создаст другую пару счетов.

Для ручных запросов из IntelliJ IDEA есть [request.http](../request.http). Замените UUID счетов в примерах значениями из ответов Payment Service.

[Справочник API](api.md) · [К обзору проекта](../README.md)
