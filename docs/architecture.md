# Архитектура PayCore

```mermaid
flowchart LR
    C[Клиент] -->|Команда и запрос статуса| T[Transfer Service]
    T <--> TD[(transfer_db)]
    T -->|payment-commands| K1[Kafka]
    K1 --> P[Payment Service]
    P <--> PD[(account_db)]
    P -->|payment-results| K2[Kafka]
    K2 --> T
    K2 --> N[Notification Service]
    N <--> ND[(notification_db)]
    C -->|Счета и история операций| P
```

Оба направления используют один брокер Kafka. Локально сервисы работают с разными базами одного экземпляра PostgreSQL.

| Компонент | Задачи | Технологии |
| --- | --- | --- |
| [Transfer Service](../transfer-service/) | Принимает команды, хранит их состояние, публикует события и обрабатывает результаты | Spring MVC, Spring Data JPA, Kafka, Liquibase |
| [Payment Service](../payment-service/) | Управляет счетами, меняет балансы, ведёт историю выполненных операций | Spring MVC, JdbcTemplate, Kafka, Liquibase |
| [Notification Service](../notification-service/) | Сохраняет уведомления и отправляет их клиентам по SSE | Spring MVC, JdbcTemplate, Kafka, Liquibase |

Общий модуль [paycore-contracts](../paycore-contracts/) содержит контракты сообщений.

## Как проходит перевод

1. Клиент отправляет команду в Transfer Service с ключом повтора `Idempotency-Key`. Сервис генерирует `operationId` и возвращает его в ответе. Сервис сохраняет перевод и событие Outbox в одной транзакции. Ответ **202 Accepted** означает, что сервис принял команду или нашёл её по ключу повтора.
2. Фоновый обработчик публикует команду в Kafka. После подтверждения публикации Transfer Service переводит операцию в `IN_PROGRESS`, если она ещё не завершена.
3. Payment Service сохраняет сообщение в Inbox. При обработке он блокирует счета, проверяет валюту, статус и остаток, затем списывает и зачисляет средства.
4. Изменения балансов, запись успешной операции, событие результата в Outbox и завершение Inbox фиксируются одной транзакцией Payment Service.
5. Обработчик Outbox публикует результат в `payment-results`. Вместе с `eventId`, `operationId` и `status` он передаёт `operationType`, `amount`, `currency` и идентификаторы владельцев `senderOwnerId` и `recipientOwnerId` для найденных счетов. При `FAILED` поле `errorCode` содержит код причины. Transfer Service находит команду по `operationId` и сохраняет `SUCCESS` или `FAILED`. Повторный результат для завершённой команды пропускается.

[Обработка входящей команды](../payment-service/src/main/java/com/getquer/paycore/payment_service/inbox/processor/InboxExecutionService.java) · [Публикация результата](../payment-service/src/main/java/com/getquer/paycore/payment_service/outbox/OutboxPublisher.java)

## Гарантии и границы транзакций

| Сценарий | Механизм |
| --- | --- |
| Клиент повторил запрос после таймаута | Для той же операции клиент сохраняет прежний `Idempotency-Key` и исходные параметры. Изменение параметров с тем же ключом считается конфликтом. |
| Kafka повторно доставила команду | Inbox учитывает идентификатор события `eventId`. На уровне платёжной операции действует отдельная проверка `operationId`. |
| Два перевода одновременно используют одну пару счетов | [Репозиторий счетов](../payment-service/src/main/java/com/getquer/paycore/payment_service/account/repository/JdbcAccountRepository.java) выбирает строки в порядке UUID с `FOR NO KEY UPDATE`. Для обоих направлений порядок блокировки одинаков. |
| Одна из частей перевода завершилась ошибкой | Транзакция PostgreSQL откатывает изменения обоих счетов. |
| Kafka подтвердила отправку, а сохранение отметки о публикации не удалось | Возможна повторная публикация. Потребители должны учитывать дубликаты. |

У сервисов нет общей транзакции между PostgreSQL и Kafka. Поэтому успешная операция может уже отображаться в Payment Service, пока Transfer Service ещё ожидает результат. Гарантия однократной доставки сообщений по всей цепочке отсутствует.

## Публикация и повторные попытки

| Очередь | Как обрабатывается |
| --- | --- |
| Transfer, новые команды | Четыре воркера выбирают до 20 событий каждый по `created_at, event_id`. Планировщик ждёт завершения группы и делает паузу 2 мс. |
| Transfer, повторы | Отдельный пул из четырёх воркеров выбирает до 20 событий на воркер по `next_retry_at, event_id`. Пауза между проходами 10 с. Ошибка отправки откладывает следующее получение на 5 с. |
| Обработка Inbox | Payment Service проверяет готовые события каждые 5 секунд. Бизнес-отказы, включая нехватку средств, и постоянные ошибки данных завершают обработку сразу. При недоступности БД и временных сбоях блокировок счётчик сохраняется. Для остальных ошибок пятая неудача переводит событие в `FAILED`. |
| Payment, результаты | Один воркер резервирует до 20 доступных записей по `created_at, event_id`. Пауза после прохода по умолчанию 10 мс. |
| Чтение результатов | Для повторяемых ошибок Kafka Consumer настроены три повтора с паузой 1 секунду. Для необрабатываемых результатов предусмотрен топик `payment-results.DLT`. |

В обоих сервисах `FOR UPDATE SKIP LOCKED` позволяет пропустить уже заблокированные строки. Транзакция захвата завершается до отправки в Kafka. Срок резервирования — 60 с. Transfer проверяет прежний `next_retry_at` перед сменой статуса, Payment сверяет `locked_until` перед отметкой публикации. Если после отправки процесс упал, сообщение может попасть в Kafka повторно. Пример из [испытаний со сбоями](../load-tests/results/2026-12-21-workers4/README.md) показывает, как Inbox обработал дубль.

В Payment выборка и выдача пачки отсортированы отдельно. Это сохраняет приоритет старых доступных событий внутри пачки. При нескольких воркерах и повторных попытках порядок завершения может отличаться. Индексы и условия отбора приведены в миграциях [Payment](../payment-service/src/main/resources/db/changelog/011-outbox-oldest-first.sql) и [Transfer](../transfer-service/src/main/resources/db/changelog/006-outbox-polling-indexes.sql).

Параметры можно проверить в [планировщиках Transfer Service](../transfer-service/src/main/java/com/getquer/paycore/transfer_service/outbox/), [обработчике результатов](../transfer-service/src/main/java/com/getquer/paycore/transfer_service/consumer/PaymentResultListener.java) и [Inbox Payment Service](../payment-service/src/main/java/com/getquer/paycore/payment_service/inbox/).

## Ограничения

Локальный стенд использует один брокер с фактором репликации 1. Остановка брокера проверяет восстановление после перезапуска, но не отказоустойчивость кластера. В API нет авторизации. Подключения SSE находятся в памяти одного экземпляра Notification Service.

[К обзору проекта](../README.md)
