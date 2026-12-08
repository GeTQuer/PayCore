# PayCore — Идеи развития и масштабирования

Документ для фиксации архитектурных улучшений, задач на масштабирование и технического долга по сервисам PayCore.

---

## Масштабирование

### 1. Горизонтальное масштабирование Outbox в `payment-service` (lease `locked_until` + `SKIP LOCKED`)

**Контекст:**
Сейчас в `payment-service` (`OutboxPublisher` + `JdbcOutboxRepository`) используется `SELECT ... WHERE published_at IS NULL ... FOR UPDATE SKIP LOCKED` внутри короткой транзакции, после чего блокировка сразу снимается, а `published_at` остаётся `NULL` до завершения отправки в Kafka. Для одного инстанса с `@Scheduled(fixedDelay = 5_000)` это работает, но при запуске 2+ инстансов (или нескольких потоков) воркеры будут забирать одни и те же строки и слать дубликаты в Kafka.

**Решение (паттерн claim-and-release с lease):**
1. Добавить миграцию Liquibase в `payment-service`:
   - колонка `locked_until TIMESTAMPTZ DEFAULT NULL` в `outbox_events`;
   - частичный индекс для быстрого поллинга:
     ```sql
     CREATE INDEX idx_outbox_events_unpublished_locked
         ON outbox_events (locked_until, event_id)
         WHERE published_at IS NULL;
     ```
2. Заменить `findToPublish()` на атомарный `claimToPublish()` одним SQL-запросом в PostgreSQL:
   ```sql
   UPDATE outbox_events
   SET locked_until = CURRENT_TIMESTAMP + INTERVAL '60 seconds'
   WHERE event_id IN (
       SELECT event_id
       FROM outbox_events
       WHERE published_at IS NULL
         AND (locked_until IS NULL OR locked_until <= CURRENT_TIMESTAMP)
       ORDER BY event_id
       LIMIT 20
       FOR UPDATE SKIP LOCKED
   )
   RETURNING event_id, operation_id, status, last_error, published_at;
   ```
3. В `markPublishedAt(UUID eventId)` сбрасывать `locked_until`:
   ```sql
   UPDATE outbox_events
   SET published_at = CURRENT_TIMESTAMP,
       locked_until = NULL
   WHERE event_id = ?
     AND published_at IS NULL;
   ```

**Плюсы:**
- Линейное масштабирование на N инстансов/воркеров без дублей и без конфликтов оптимистической блокировки.
- Автоматическое восстановление (at-least-once): если воркер упал посреди батча, через 60 секунд `locked_until` истечёт, и другой инстанс доотправит зависшие события.
- Lease (`60s`) больше максимального времени обработки батча (`20 событий × 2s = 40s`), поэтому активный батч не перехватывается раньше времени.
