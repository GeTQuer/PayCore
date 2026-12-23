# API PayCore

Базовый путь сервисов — `/api/v1`. Для запросов с телом используйте `Content-Type: application/json`. Идентификаторы передаются в формате UUID, суммы — положительными числами с точностью до двух знаков после запятой.

## Transfer Service · порт 8081

Все три POST требуют `currency` (`RUB`, `USD` или `EUR`). Payment Service проверяет валюту по счетам. Все три POST возвращают `202` и созданный сервером `operationId`. Для безопасных повторов передайте заголовок `Idempotency-Key` (UUID). Повтор с тем же ключом и реквизитами возвращает исходную операцию. Изменение типа, валюты, суммы или счетов даёт `409`. Без ключа каждый POST создаёт новую операцию.

| Метод | Путь | Поля JSON или результат |
| --- | --- | --- |
| POST | `/transfers/deposit` | `recipientUuid`, `amount`, `currency` |
| POST | `/transfers/withdraw` | `senderUuid`, `amount`, `currency` |
| POST | `/transfers/transfer` | `senderUuid`, `recipientUuid`, `amount`, `currency` |
| GET | `/transfers/{operationId}` | Состояние команды, реквизиты и поле `errorMessage` |

## Payment Service · порт 8080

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

## Notification Service · порт 8082

| Метод | Путь | Результат |
| --- | --- | --- |
| GET | `/notifications?ownerId={uuid}&page=0&size=20` | История от новых к старым, размер страницы от 1 до 100 |
| GET | `/notifications/stream?ownerId={uuid}` | Поток SSE новых уведомлений после коммита |
| PATCH | `/notifications/{id}/read?ownerId={uuid}` | 204 при успешной отметке, 404 для отсутствующего или чужого уведомления |

В учебном API клиент указывает UUID владельца счёта. Авторизация пока отсутствует. Подключения SSE хранятся в памяти одного экземпляра сервиса. При подключении и переподключении загружайте историю и объединяйте записи по `id`.

[Пример перевода в PowerShell](transfer.md) · [К обзору проекта](../README.md)
