# PayCore Payment Service

PayCore — учебная платёжная платформа для практики с транзакциями PostgreSQL и распределёнными системами. Payment Service управляет счетами, выполняет пополнения, списания и переводы и хранит историю успешно выполненных операций.

## Архитектура и данные

Сервис использует Java 25, Spring Boot 4.0.10, Spring MVC, Jakarta Bean Validation, Lombok и Actuator. Maven Wrapper закрепляет версию Maven. Пакет `account` отвечает за счета и стратегии операций, `operation` — за REST API команд и хранение истории. `AccountService.execute()` выполняет все финансовые команды. Репозитории используют JdbcTemplate, явный SQL и RowMapper.

- `accounts` хранит UUID счёта, внешний UUID владельца, баланс `NUMERIC(19,2)`, валюту, статус и отметки времени. Владелец может иметь несколько счетов в одной валюте. Ограничения PostgreSQL проверяют баланс, валюту и статус, триггер запрещает изменение валюты.
- `payment_operations` хранит UUID операции, ссылки на счета участников, тип, сумму, валюту и время создания. CHECK проверяет положительность суммы и сочетание участников для каждого типа операции. Индексы ускоряют поиск по владельцу и внешним ключам участников.
- Миграция 003 обновляет схему 001–002 с сохранением идентификаторов, балансов и истории. В ранней схеме сведений о владельце не было, поэтому для старых записей `owner_id` заполняется UUID самого счёта, а `updated_at` — значением `created_at`. При наличии внешнего справочника владельцев старые записи потребуют отдельного сопоставления.

## Локальный запуск

Для запуска нужны JDK 25 и Docker с Compose. Скопируйте `.env.example` в `.env` в корне репозитория и задайте локальный пароль PostgreSQL в `PAYCORE_DB_PASSWORD`. Из корня репозитория запустите PostgreSQL и Kafka.

```powershell
docker compose up -d --wait postgres kafka
```

В двух терминалах, открытых в корне репозитория, запустите сервисы. Каждый сервис применит свои миграции Liquibase.

```powershell
# Первый терминал
Set-Location transfer-service
.\mvnw.cmd spring-boot:run
```

```powershell
# Второй терминал
Set-Location payment-service
.\mvnw.cmd spring-boot:run
```

Compose публикует PostgreSQL на порту 5432 и Kafka на 9092. PostgreSQL хранит данные в именованном томе.

## Swagger UI

| Сервис | Интерфейс | OpenAPI |
| --- | --- | --- |
| Payment Service | [Swagger UI](http://localhost:8080/swagger-ui.html) | [JSON](http://localhost:8080/v3/api-docs) |
| Transfer Service | [Swagger UI](http://localhost:8081/swagger-ui.html) | [JSON](http://localhost:8081/v3/api-docs) |

### Сквозной сценарий через Kafka

1. В Payment Service дважды вызовите `POST /api/v1/accounts` с валютой `RUB`. Откройте метод, нажмите **Try it out**, затем **Execute**. Скопируйте `uuid` каждого счёта из ответа. В примерах запросов заменяйте условные UUID счетов этими значениями.
2. В Transfer Service вызовите `POST /api/v1/transfers/deposit`. Подставьте UUID первого счёта в `recipientUuid`, задайте новый `operationId` и сумму `100.00`. Ответ `202 Accepted` подтверждает приём команды. Дождитесь `200 OK` от `GET /api/v1/operations/{operationId}` в Payment Service с тем же идентификатором.
3. В Transfer Service вызовите `POST /api/v1/transfers/transfer`. Задайте новый `operationId`, укажите `operationType: TRANSFER`, первый счёт как `senderUuid`, второй как `recipientUuid` и сумму `25.00`.
4. В Payment Service проверьте перевод через `GET /api/v1/operations/{operationId}` и оба баланса через `GET /api/v1/accounts/{accountId}`. Ожидаемые остатки — `75.00` и `25.00`. Пока операция обрабатывается, её поиск может вернуть `404`.
5. Повторите запрос перевода с тем же телом и `operationId`. Балансы должны остаться прежними. Измените сумму с тем же `operationId`, чтобы проверить `409 Conflict`.

В Transfer Service `GET /api/v1/transfers/{operationId}` показывает состояние команды. В текущей реализации `IN_PROGRESS` означает, что команда опубликована в Kafka. Исполнение проверяйте по истории операции и балансу в Payment Service.

## HTTP API

| Метод и путь | Назначение |
| --- | --- |
| `POST /api/v1/accounts` | Создать счёт с нулевым балансом. Передайте UUID владельца в `ownerId` и код валюты в `currency`. |
| `GET /api/v1/accounts/{accountId}` | Получить счёт. |
| `GET /api/v1/accounts?ownerId={ownerId}` | Получить счета владельца. |
| `PATCH /api/v1/accounts/{accountId}/status` | Изменить статус. Тело `{"status":"BLOCKED"}` или `{"status":"ACTIVE"}`. |
| `POST /api/v1/operations/deposit` | Пополнить счёт. Передайте `operationId`, `recipientUuid` и `amount`. |
| `POST /api/v1/operations/withdraw` | Списать средства. Передайте `operationId`, `senderUuid` и `amount`. |
| `POST /api/v1/operations/transfer` | Перевести средства. Передайте `operationId`, `senderUuid`, `recipientUuid` и `amount`. |
| `GET /api/v1/operations/{operationId}` | Получить выполненную операцию. |
| `GET /actuator/health` | Проверить состояние приложения и БД. |

Сумма должна быть положительной, меньше `100000000000000000` и содержать до двух значащих знаков после запятой. Поддерживаются RUB, USD и EUR. Для перевода оба счёта должны быть в одной валюте.

Создание счёта возвращает `201 Created` и `Location`. Изменение статуса возвращает `200 OK` с `{"result":"UPDATED"}` или `{"result":"UNCHANGED"}`. Успешная платёжная операция возвращает `200 OK`. Ошибки возвращаются как `application/problem+json` с полями `status`, `detail` и `code`. Ошибки входных данных возвращают `400`, отсутствующие ресурсы — `404`, конфликты и отказы обновления баланса — `409`, несовпадение валют — `422`.

### Пример запросов в PowerShell

```powershell
$base = 'http://localhost:8080/api/v1'
$owner = [guid]::NewGuid()
$body = @{ ownerId = $owner; currency = 'RUB' } | ConvertTo-Json
$sender = Invoke-RestMethod "$base/accounts" -Method Post -ContentType 'application/json' -Body $body
$recipient = Invoke-RestMethod "$base/accounts" -Method Post -ContentType 'application/json' -Body $body
$deposit = @{ operationId = [guid]::NewGuid(); recipientUuid = $sender.uuid; amount = 100.25 } | ConvertTo-Json
Invoke-RestMethod "$base/operations/deposit" -Method Post -ContentType 'application/json' -Body $deposit

$operationId = [guid]::NewGuid()
$transfer = @{
    operationId = $operationId
    senderUuid = $sender.uuid
    recipientUuid = $recipient.uuid
    amount = 25.50
} | ConvertTo-Json
Invoke-RestMethod "$base/operations/transfer" -Method Post -ContentType 'application/json' -Body $transfer
Invoke-RestMethod "$base/operations/$operationId"
Invoke-RestMethod "$base/accounts?ownerId=$owner"
```

## Транзакции и идемпотентность

Инициатор команды создаёт `operationId` один раз и использует его для повторов. Сервис сверяет тип, участников и числовое значение суммы с сохранённой командой. Совпадающий повтор получает сохранённую операцию без проверки текущего состояния счёта. Изменение параметров при том же UUID возвращает `409 IDEMPOTENCY_CONFLICT`.

В одной транзакции `READ COMMITTED` сервис регистрирует операцию через `INSERT … ON CONFLICT DO NOTHING` и выполняет стратегию. При конкурентном дубликате следующий SELECT читает уже сохранённый результат победившей транзакции. Любая ошибка откатывает запись истории и все обновления балансов. Пополнение и списание изменяют баланс одним SQL UPDATE. Изменение статуса блокирует строку и определяет результат в одном SQL-операторе.

Перевод захватывает блокировки двух счетов в порядке UUID через `FOR NO KEY UPDATE`. Проверки внешних ключей при регистрации операции берут `KEY SHARE`, совместимую с этой блокировкой. Порядок захвата снижает риск взаимной блокировки между встречными переводами. PostgreSQL сериализует конкурирующие изменения баланса на уровне строк.

## Проверки

В каталоге `payment-service` выполните `.\mvnw.cmd test`. Unit-тесты используют JUnit Jupiter, Mockito и AssertJ. При доступном Docker интеграционные тесты запускают PostgreSQL 17 через Testcontainers и `@ServiceConnection` и проверяют миграции, REST и откат. Без Docker эти тесты пропускаются.

### Подготовка счетов с AccountFixtures

Импортируйте `TestcontainersConfiguration` в свой `@SpringBootTest` и внедрите `AccountFixtures`. У fixture-тестов отключён параллельный запуск JUnit. При его включении используйте общий `@ResourceLock("paycore_test")` во всех тестовых классах, работающих с этими таблицами. `create()` записывает и фиксирует данные в отдельной транзакции. `clear()` очищает обе таблицы в `@AfterEach`. Оба метода проверяют имя базы `paycore_test`.

```java
@Autowired
AccountFixtures fixtures;

@AfterEach
void clearFixtures() {
    fixtures.clear();
}

@Test
void prepareTransferAccounts() {
    Account sender = fixtures.activeRub1000();
    Account recipient = fixtures.secondActiveRub();
    PaymentCommand command = new PaymentCommand(
            UUID.randomUUID(), OperationType.TRANSFER,
            sender.getUuid(), recipient.getUuid(), new BigDecimal("25.00")
    );
    // Передайте command в сценарий теста.
}
```

## Границы MVP

Это учебный проект для локального запуска. Payment Service обрабатывает прямые REST-запросы и команды из Transfer Service через Kafka. Аутентификация, конвертация валют и финансовый реестр остаются за пределами MVP.

## Файлы MVP

В дереве показаны файлы реализации, конфигурации и тестов. Путь базового Java-пакета сокращён.

```text
├── payment-service/
│   └── src/
│       ├── main/
│       │   ├── java/
│       │   │   └── com.getquer.paycore.payment_service/
│       │   │       ├── account/
│       │   │       │   ├── controller/
│       │   │       │   │   └── AccountController.java
│       │   │       │   ├── dto/
│       │   │       │   │   ├── AccountResponse.java
│       │   │       │   │   ├── CreateAccountRequest.java
│       │   │       │   │   └── UpdateAccountStatusRequest.java
│       │   │       │   ├── entity/
│       │   │       │   │   └── Account.java
│       │   │       │   ├── enums/
│       │   │       │   │   ├── AccountStatus.java
│       │   │       │   │   └── AccountUpdateResult.java
│       │   │       │   ├── exceptions/
│       │   │       │   │   ├── AccountNotActiveException.java
│       │   │       │   │   ├── AccountNotFoundException.java
│       │   │       │   │   ├── BalanceUpdateRejectedException.java
│       │   │       │   │   ├── CurrencyMismatchException.java
│       │   │       │   │   ├── InsufficientFundsException.java
│       │   │       │   │   ├── InvalidAmountException.java
│       │   │       │   │   ├── SelfTransferException.java
│       │   │       │   │   └── TransferFailedException.java
│       │   │       │   ├── repository/
│       │   │       │   │   ├── mapper/
│       │   │       │   │   │   └── AccountRowMapper.java
│       │   │       │   │   ├── AccountRepository.java
│       │   │       │   │   └── JdbcAccountRepository.java
│       │   │       │   └── service/
│       │   │       │       ├── strategy/
│       │   │       │       │   ├── DepositStrategy.java
│       │   │       │       │   ├── PaymentStrategy.java
│       │   │       │       │   ├── TransferStrategy.java
│       │   │       │       │   └── WithdrawStrategy.java
│       │   │       │       └── AccountService.java
│       │   │       ├── common/
│       │   │       │   ├── enums/
│       │   │       │   │   └── Currency.java
│       │   │       │   └── exception/
│       │   │       │       └── GlobalExceptionHandler.java
│       │   │       ├── operation/
│       │   │       │   ├── controller/
│       │   │       │   │   └── PaymentOperationController.java
│       │   │       │   ├── dto/
│       │   │       │   │   ├── DepositRequest.java
│       │   │       │   │   ├── PaymentOperationResponse.java
│       │   │       │   │   ├── TransferRequest.java
│       │   │       │   │   └── WithdrawRequest.java
│       │   │       │   ├── entity/
│       │   │       │   │   └── PaymentOperation.java
│       │   │       │   ├── enums/
│       │   │       │   │   └── OperationType.java
│       │   │       │   ├── exceptions/
│       │   │       │   │   ├── IdempotencyConflictException.java
│       │   │       │   │   ├── InvalidPaymentCommandException.java
│       │   │       │   │   └── OperationNotFoundException.java
│       │   │       │   └── repository/
│       │   │       │       ├── mapper/
│       │   │       │       │   └── PaymentOperationRowMapper.java
│       │   │       │       ├── JdbcPaymentOperationRepository.java
│       │   │       │       └── PaymentOperationRepository.java
│       │   │       └── PaymentCommand.java
│       │   └── resources/
│       │       ├── db/
│       │       │   └── changelog/
│       │       │       ├── 001-create-accounts.sql
│       │       │       ├── 002-create-payment-operations.sql
│       │       │       ├── 003-align-payment-schema.sql
│       │       │       └── db.changelog-master.yml
│       │       └── application.yml
│       └── test/
│           ├── java/
│           │   └── com.getquer.paycore.payment_service/
│           │       ├── account/
│           │       │   └── service/
│           │       │       ├── strategy/
│           │       │       │   └── PaymentStrategiesTest.java
│           │       │       └── AccountServiceTest.java
│           │       ├── common/
│           │       │   └── exception/
│           │       │       └── GlobalExceptionHandlerTest.java
│           │       ├── testing/
│           │       │   └── AccountFixtures.java
│           │       ├── PaymentServiceApplicationTests.java
│           │       └── TestcontainersConfiguration.java
│           └── resources/
│               └── junit-platform.properties
├── README.md
└── docker-compose.yml
```
