# PayCore

Учебная платёжная система на **Java 25, Spring Boot 4 и PostgreSQL 17**. Два сервиса обмениваются командами и результатами через Apache Kafka. Проект показывает, как провести перевод между счетами, если клиент повторяет запрос, сообщения приходят повторно, а несколько операций одновременно меняют баланс.

[Быстрый старт](#быстрый-старт) · [Пример перевода](#пример-перевода) · [API](#api) · [Тесты](#тесты) · [Ограничения](#ограничения)

## Архитектура

```mermaid
flowchart LR
    C[Клиент] -->|Команда и запрос статуса| T[Transfer Service]
    T <--> TD[(transfer_db)]
    T -->|payment-commands| K1[Kafka]
    K1 --> P[Payment Service]
    P <--> PD[(account_db)]
    P -->|payment-results| K2[Kafka]
    K2 --> T
    C -->|Счета и история операций| P
```

Оба направления используют один брокер Kafka. Локально сервисы работают с разными базами одного экземпляра PostgreSQL.

| Компонент | Задачи | Технологии |
| --- | --- | --- |
| [Transfer Service](transfer-service/) | Принимает команды, хранит их состояние, публикует события и обрабатывает результаты | Spring MVC, Spring Data JPA, Kafka, Liquibase |
| [Payment Service](payment-service/) | Управляет счетами, меняет балансы, ведёт историю выполненных операций | Spring MVC, JdbcTemplate, Kafka, Liquibase |

### Как проходит перевод

1. Клиент отправляет команду в Transfer Service с ключом повтора `Idempotency-Key`. Сервис генерирует `operationId` и возвращает его в ответе. Сервис сохраняет перевод и событие Outbox в одной транзакции. Ответ **202 Accepted** означает, что сервис принял команду или нашёл её по ключу повтора.
2. Фоновый обработчик публикует команду в Kafka. После подтверждения публикации Transfer Service переводит операцию в `IN_PROGRESS`, если она ещё не завершена.
3. Payment Service сохраняет сообщение в Inbox. При обработке он блокирует счета, проверяет валюту, статус и остаток, затем списывает и зачисляет средства.
4. Изменения балансов, запись успешной операции, событие результата в Outbox и завершение Inbox фиксируются одной транзакцией Payment Service.
5. Обработчик Outbox публикует результат в `payment-results`. Вместе с `eventId`, `operationId` и `status` он передаёт `operationType`, `amount`, `currency` и идентификаторы владельцев `senderOwnerId` и `recipientOwnerId` для найденных счетов. При `FAILED` поле `errorCode` содержит код причины. Transfer Service находит команду по `operationId` и сохраняет `SUCCESS` или `FAILED`. Повторный результат для завершённой команды пропускается.

[Обработка входящей команды](payment-service/src/main/java/com/getquer/paycore/payment_service/inbox/processor/InboxExecutionService.java) · [Публикация результата](payment-service/src/main/java/com/getquer/paycore/payment_service/outbox/OutboxPublisher.java)

### Гарантии и границы транзакций

| Сценарий | Механизм |
| --- | --- |
| Клиент повторил запрос после таймаута | Для той же операции клиент сохраняет прежний `Idempotency-Key` и исходные параметры. Изменение параметров с тем же ключом считается конфликтом. |
| Kafka повторно доставила команду | Inbox учитывает идентификатор события `eventId`. На уровне платёжной операции действует отдельная проверка `operationId`. |
| Два перевода одновременно используют одну пару счетов | [Репозиторий счетов](payment-service/src/main/java/com/getquer/paycore/payment_service/account/repository/JdbcAccountRepository.java) выбирает строки в порядке UUID с `FOR NO KEY UPDATE`. Для обоих направлений порядок блокировки одинаков. |
| Одна из частей перевода завершилась ошибкой | Транзакция PostgreSQL откатывает изменения обоих счетов. |
| Kafka подтвердила отправку, а сохранение отметки о публикации не удалось | Возможна повторная публикация. Потребители должны учитывать дубликаты. |

У сервисов нет общей транзакции между PostgreSQL и Kafka. Поэтому успешная операция может уже отображаться в Payment Service, пока Transfer Service ещё ожидает результат. Гарантия однократной доставки сообщений по всей цепочке отсутствует.

## Быстрый старт

Потребуются **JDK 25**, Git, Docker с Compose и PowerShell. Maven Wrapper есть в каждом сервисе. Приложения запускаются на хосте, Compose поднимает инфраструктуру.

### 1. Подготовить окружение

```powershell
git clone https://github.com/GeTQuer/PayCore.git
Set-Location PayCore
java -version
docker compose version
if (-not (Test-Path .env)) { Copy-Item .env.example .env }
```

Откройте `.env` и задайте собственный непустой пароль в `PAYCORE_DB_PASSWORD`. Для первого запуска оставьте имена баз из [шаблона](.env.example).

```dotenv
PAYCORE_DB_USERNAME=paycore
PAYCORE_DB_PASSWORD=replace_with_local_password
PAYMENT_DB_NAME=account_db
TRANSFER_DB_NAME=transfer_db
```

Храните `.env` локально. [Скрипт инициализации PostgreSQL](docker/postgres/init.sql) создаёт `transfer_db` и `notification_db` при первом запуске с пустым томом. Изменение имени в `.env` само по себе новую базу не создаёт.

### 2. Запустить PostgreSQL и Kafka

```powershell
docker compose up -d --wait postgres kafka
docker compose ps
```

При необходимости запустите `docker compose up -d kafka-ui` и откройте [Kafka UI](http://localhost:8090). Redis присутствует в Compose, но для сценария ниже не требуется.

### 3. Запустить сервисы

Откройте два терминала в корне PayCore. Сначала запустите Transfer Service. Он объявляет топики Kafka, а автоматическое создание топиков на брокере отключено.

**Терминал 1 · Transfer Service**

```powershell
Set-Location transfer-service
.\mvnw.cmd spring-boot:run
```

**Терминал 2 · Payment Service**

```powershell
Set-Location payment-service
.\mvnw.cmd spring-boot:run
```

На Linux и macOS из соответствующего каталога можно выполнить `sh mvnw spring-boot:run`. Рабочий каталог важен, поскольку сервисы читают `../.env`. Liquibase применяет миграции при запуске.

| Сервис | Swagger UI | OpenAPI |
| --- | --- | --- |
| Payment Service | [localhost:8080](http://localhost:8080/swagger-ui.html) | [JSON](http://localhost:8080/v3/api-docs) |
| Transfer Service | [localhost:8081](http://localhost:8081/swagger-ui.html) | [JSON](http://localhost:8081/v3/api-docs) |

Для остановки нажмите Ctrl+C в терминалах приложений. Затем из корня выполните `docker compose down`. Именованные тома сохранятся.

### Notification Service · порт 8082

Для существующего тома PostgreSQL один раз создайте базу уведомлений, если её ещё нет. Команда для стандартных имён пользователя и БД:

```powershell
docker compose exec postgres createdb -U paycore notification_db
```

Запустите сервис из корня проекта в отдельном терминале.

```powershell
Set-Location notification-service
.\mvnw.cmd spring-boot:run
```

[Swagger UI](http://localhost:8082/swagger-ui.html) · [OpenAPI](http://localhost:8082/v3/api-docs)

| Метод | Путь | Результат |
| --- | --- | --- |
| GET | `/api/v1/notifications?ownerId={uuid}&page=0&size=20` | История от новых к старым, размер страницы от 1 до 100 |
| GET | `/api/v1/notifications/stream?ownerId={uuid}` | Поток SSE новых уведомлений после коммита |
| PATCH | `/api/v1/notifications/{id}/read?ownerId={uuid}` | 204 при успешной отметке, 404 для отсутствующего или чужого уведомления |

В учебном API клиент указывает UUID владельца счёта. Авторизация пока отсутствует. Подключения SSE хранятся в памяти одного экземпляра сервиса. При подключении и переподключении загружайте историю и объединяйте записи по `id`.

## Пример перевода

В третьем терминале PowerShell выполните блок целиком. Он создаёт два новых счёта, пополняет первый на 100 RUB и переводит 25 RUB на второй. Повторный запрос использует тот же идентификатор перевода.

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

Для ручных запросов из IntelliJ IDEA есть [request.http](request.http). Замените UUID счетов в примерах значениями из ответов Payment Service.

## API

Базовый путь обоих сервисов — `/api/v1`. Для запросов с телом используйте `Content-Type: application/json`. Идентификаторы передаются в формате UUID, суммы — положительными числами с точностью до двух знаков после запятой.

### Transfer Service · порт 8081

Все три POST требуют `currency` (`RUB`, `USD` или `EUR`). Payment Service проверяет валюту по счетам. Все три POST возвращают `202` и созданный сервером `operationId`. Для безопасных повторов передайте заголовок `Idempotency-Key` (UUID). Повтор с тем же ключом и реквизитами возвращает исходную операцию. Изменение типа, валюты, суммы или счетов даёт `409`. Без ключа каждый POST создаёт новую операцию.

| Метод | Путь | Поля JSON или результат |
| --- | --- | --- |
| POST | `/transfers/deposit` | `recipientUuid`, `amount`, `currency` |
| POST | `/transfers/withdraw` | `senderUuid`, `amount`, `currency` |
| POST | `/transfers/transfer` | `senderUuid`, `recipientUuid`, `amount`, `currency` |
| GET | `/transfers/{operationId}` | Состояние команды, реквизиты и поле `errorMessage` |

### Payment Service · порт 8080

| Метод | Путь | Поля JSON или результат |
| --- | --- | --- |
| POST | `/accounts` | `ownerId`, `currency`. Новый счёт имеет нулевой баланс. |
| GET | `/accounts/{accountId}` | Счёт, валюта, статус и баланс |
| GET | `/accounts?ownerId={ownerId}` | Счета владельца |
| PATCH | `/accounts/{accountId}/status` | `{"status":"BLOCKED"}` или `{"status":"ACTIVE"}` |
| POST | `/operations/deposit` | `operationId`, `recipientUuid`, `amount` |
| POST | `/operations/withdraw` | `operationId`, `senderUuid`, `amount` |
| POST | `/operations/transfer` | `operationId`, `senderUuid`, `recipientUuid`, `amount` |
| GET | `/operations/{operationId}` | Выполненная операция |

Валюты счетов — `RUB`, `USD`, `EUR`. Для перевода нужны два разных активных счёта в одной валюте. Transfer Service возвращает HTTP 400 до регистрации операции, если UUID счетов совпадают. Тип операции задаёт эндпоинт. Старые клиенты могут передать `operationType` со значением `TRANSFER` для перевода. При несовпадении валют команды и счетов Payment Service сразу возвращает через Kafka `FAILED` с кодом `CURRENCY_MISMATCH`. Балансы сохраняются, повторных попыток исполнения нет.

Прямой вызов `/operations/*` выполняет операцию синхронно в Payment Service. Для проверки всей цепочки через Kafka отправляйте команды в `/transfers/*`. Пока команда обрабатывается, поиск операции в Payment Service может вернуть `404`.

## Повторные попытки и сбои

| Обработчик | Поведение текущей реализации |
| --- | --- |
| Первичная публикация команд | Transfer Service выбирает до 20 новых событий. Пауза между завершением прохода и следующим запуском — 10 секунд. |
| Повторная публикация команд | Число попыток публикации не ограничено. Четыре воркера выбирают до 20 событий каждый. После завершения группы планировщик ждёт 5 секунд. При захвате `PROCESSING` получает срок повторной обработки 60 секунд. |
| Обработка Inbox | Payment Service проверяет готовые события каждые 5 секунд. Бизнес-отказы, включая нехватку средств, и постоянные ошибки данных завершают обработку сразу. При недоступности БД и временных сбоях блокировок счётчик сохраняется. Для остальных ошибок пятая неудача переводит событие в `FAILED`. |
| Публикация результатов | Payment Service выбирает до 20 событий без `published_at`. После подтверждения Kafka записывает время публикации. |
| Чтение результатов | Для повторяемых ошибок Kafka Consumer настроены три повтора с паузой 1 секунду. Для необрабатываемых результатов предусмотрен топик `payment-results.DLT`. |

Параметры можно проверить в [планировщиках Transfer Service](transfer-service/src/main/java/com/getquer/paycore/transfer_service/outbox/), [обработчике результатов](transfer-service/src/main/java/com/getquer/paycore/transfer_service/consumer/PaymentResultListener.java) и [Inbox Payment Service](payment-service/src/main/java/com/getquer/paycore/payment_service/inbox/).

## Тесты

Нужны работающий Docker, JDK 25 и подготовленный файл `.env`. В каждом модуле свой Maven Wrapper. Из корня репозитория выполните команды по очереди.

```powershell
Push-Location payment-service
try { .\mvnw.cmd clean verify } finally { Pop-Location }

Push-Location transfer-service
try { .\mvnw.cmd clean verify } finally { Pop-Location }
```

В тестовой конфигурации Payment Service используется PostgreSQL через Testcontainers, а автозапуск внешнего Kafka Listener отключён. В Transfer Service настроены контейнеры Kafka и PostgreSQL. Отдельные тесты модулей не заменяют сквозную проверку двух запущенных сервисов.

| Где смотреть | Что проверяют тесты |
| --- | --- |
| [ConcurrentTransferTest](payment-service/src/test/java/com/getquer/paycore/payment_service/concurrency/ConcurrentTransferTest.java) | Встречные переводы, смешанные операции, итоговые балансы и записи в истории |
| [ConcurrentWithdrawTest](payment-service/src/test/java/com/getquer/paycore/payment_service/concurrency/ConcurrentWithdrawTest.java) | Попытки параллельно списать больше доступного остатка |
| [ConcurrentIdempotencyTest](payment-service/src/test/java/com/getquer/paycore/payment_service/concurrency/ConcurrentIdempotencyTest.java) | Конкурентные команды с одинаковым идентификатором |
| [TransferIntegrationTest](transfer-service/src/test/java/com/getquer/paycore/transfer_service/TransferIntegrationTest.java) | Регистрация платёжных команд в Transfer Service |
| [OutboxResilienceIntegrationTest](transfer-service/src/test/java/com/getquer/paycore/transfer_service/OutboxResilienceIntegrationTest.java) | Обработка сбоев публикации Outbox |

Для запуска только теста переводов из каталога `payment-service` выполните `.\mvnw.cmd "-Dtest=ConcurrentTransferTest" test`.

## Диагностика

| Симптом | Что проверить |
| --- | --- |
| Maven сообщает, что версия Java 25 не поддерживается | В каталоге модуля выполните `.\mvnw.cmd -v`. Проверьте JDK в `JAVA_HOME` и в настройках IDE. |
| Приложение не находит `.env` | Проверьте имя файла, расположение в корне и рабочий каталог модуля. |
| PostgreSQL не находит `transfer_db` | Для существующего тома проверьте список баз командой `docker compose exec postgres psql -U paycore -d account_db -c "\l"` при стандартных именах. Инициализация при повторном старте не выполняется. |
| Команда долго остаётся в `CREATED` | Проверьте запуск Transfer Service, доступность Kafka на 9092 и публикацию в `payment-commands`. |
| Команда долго остаётся в `IN_PROGRESS` | Найдите `operationId` в логах обоих приложений. Проверьте историю платежей, затем топики `payment-results` и `payment-results.DLT`. |

## Ограничения

- В Payment Service блокировка `FOR UPDATE SKIP LOCKED` действует до конца транзакции выборки. Пока Kafka не подтвердила публикацию и отметка не записана, другой экземпляр может получить то же событие.
- В Transfer Service повторная обработка использует `next_retry_at`. Поздний результат предыдущей попытки может изменить состояние уже повторно захваченного события. Для защиты нужна проверка владельца или версии захвата при сохранении.
- Локальная конфигурация включает один брокер Kafka с фактором репликации 1. Она предназначена для разработки и не проверяет отказоустойчивость кластера.

Дальнейшие изменения описаны в [ROADMAP.md](ROADMAP.md).

