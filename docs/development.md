# Локальная разработка

## Быстрый старт

Для запуска из корня проекта нужны Docker Engine 25+, Compose 2.20.2+ и Linux-контейнеры. Maven и Java 25 входят в сборку. При первом запуске создайте файл окружения в PowerShell.

```powershell
if (-not (Test-Path .env)) { Copy-Item .env.example .env }
```

Укажите непустой `PAYCORE_DB_PASSWORD` в `.env`. Для существующего тома сохраните прежние учётные данные. Освободите порты 8080–8082, если приложения запущены из IDE.

```powershell
docker compose up -d --build --wait
```

PostgreSQL, Kafka, Redis и [Kafka UI](http://localhost:8090) запускаются параллельно. После готовности PostgreSQL контейнер `db-init` создаёт недостающие базы, ждёт 10 секунд и завершается с кодом 0. Длительность паузы задаёт `DB_START_DELAY_SECONDS` в `.env`. При смене имени базы создаётся пустая база, данные автоматически не переносятся.

Transfer Service ждёт завершения `db-init` и готовности Kafka, затем применяет миграции Liquibase и объявляет топики. После успешного ответа `/actuator/health` Transfer стартуют Payment и Notification со своими миграциями. Redis пока не участвует в обработке платежей.

| Сервис | Swagger UI | OpenAPI |
| --- | --- | --- |
| Payment Service | [localhost:8080](http://localhost:8080/swagger-ui.html) | [JSON](http://localhost:8080/v3/api-docs) |
| Transfer Service | [localhost:8081](http://localhost:8081/swagger-ui.html) | [JSON](http://localhost:8081/v3/api-docs) |
| Notification Service | [localhost:8082](http://localhost:8082/swagger-ui.html) | [JSON](http://localhost:8082/v3/api-docs) |

Проверить состояние можно через `docker compose ps -a`, посмотреть журналы через `docker compose logs -f`. Для остановки выполните `docker compose down`. Именованные тома сохранятся. Для запуска одной инфраструктуры используйте `docker compose up -d postgres db-init kafka redis kafka-ui`.

В Payment Service пауза между завершением одного прохода Outbox и началом следующего по умолчанию составляет 10 мс. Чтобы изменить её, задайте `PAYMENT_OUTBOX_DELAY_MS` в `.env` и выполните `docker compose up -d --no-deps --wait payment-service`.

## Сборка и тесты

Для сборки вне Docker установите JDK 25 и задайте `JAVA_HOME`. Оставьте Docker запущенным для Testcontainers. Запускайте Maven от корневого `pom.xml`, чтобы общий модуль контрактов собрался до приложений.

```powershell
.\payment-service\mvnw.cmd -f pom.xml clean verify
```

Для отдельного теста и его зависимостей используйте

```powershell
.\payment-service\mvnw.cmd -f pom.xml -pl payment-service -am "-Dtest=ConcurrentTransferTest" "-Dsurefire.failIfNoSpecifiedTests=false" test
```

В тестах Payment запускается PostgreSQL и отключается автоматический запуск внешнего Kafka Listener. Тесты Transfer и Notification используют PostgreSQL и Kafka через Testcontainers.

| Где смотреть | Что проверяют тесты |
| --- | --- |
| [ConcurrentTransferTest](../payment-service/src/test/java/com/getquer/paycore/payment_service/concurrency/ConcurrentTransferTest.java) | Встречные переводы, смешанные операции, итоговые балансы и записи в истории |
| [ConcurrentWithdrawTest](../payment-service/src/test/java/com/getquer/paycore/payment_service/concurrency/ConcurrentWithdrawTest.java) | Попытки параллельно списать больше доступного остатка |
| [ConcurrentIdempotencyTest](../payment-service/src/test/java/com/getquer/paycore/payment_service/concurrency/ConcurrentIdempotencyTest.java) | Конкурентные команды с одинаковым идентификатором |
| [OutboxOrderingIntegrationTest](../payment-service/src/test/java/com/getquer/paycore/payment_service/outbox/OutboxOrderingIntegrationTest.java) | Приоритет старых событий независимо от UUID и исключение уже захваченных строк |
| [NotificationIntegrationTest](../notification-service/src/test/java/com/getquer/paycore/notification_service/NotificationIntegrationTest.java) | Уведомления обоих участников перевода и повторная доставка |
| [TransferIntegrationTest](../transfer-service/src/test/java/com/getquer/paycore/transfer_service/TransferIntegrationTest.java) | Регистрация платёжных команд в Transfer Service |
| [OutboxResilienceIntegrationTest](../transfer-service/src/test/java/com/getquer/paycore/transfer_service/OutboxResilienceIntegrationTest.java) | Обработка сбоев публикации Outbox |

## Диагностика

| Симптом | Что проверить |
| --- | --- |
| Maven сообщает, что версия Java 25 не поддерживается | В каталоге модуля выполните `.\mvnw.cmd -v`. Проверьте JDK в `JAVA_HOME` и в настройках IDE. |
| Приложение не находит `.env` | Проверьте имя файла, расположение в корне и рабочий каталог модуля. |
| PostgreSQL не находит `transfer_db` | Для существующего тома проверьте список баз командой `docker compose exec postgres psql -U paycore -d account_db -c "\l"` при стандартных именах. Проверьте журнал `docker compose logs db-init` и значение `TRANSFER_DB_NAME` в `.env`. |
| Команда долго остаётся в `CREATED` | Проверьте запуск Transfer Service, доступность Kafka на 9092 и публикацию в `payment-commands`. |
| Команда долго остаётся в `IN_PROGRESS` | Найдите `operationId` в логах обоих приложений. Проверьте историю платежей, затем топики `payment-results` и `payment-results.DLT`. |

[Нагрузочное тестирование](../load-tests/README.md) · [К обзору проекта](../README.md)
