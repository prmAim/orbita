# Завершение архитектурного перехода: остаток и приёмка

30 ноября 2026 года владелец поручил завершить согласованный план целиком,
включая оставшийся SQL, проверки, рабочее обновление и ревью/PR. Backup исключён.

## Полная инвентаризация production SQL вне backup

| Область | Обычные операции: перенос | Сохраняемые исключения |
| --- | --- | --- |
| AccountLedgerRepository | Девять чтений фактов/журнала → JPQL-проекции существующих entity | localRevision: PostgreSQL JSONB-агрегация всего состояния в одном snapshot, прежний MD5/формат |
| AccountReadRepository | documents, hide, page/count, exact, чтение freshness/revision/accounts и активных intent → JPA/JPQL | advisory xact lock; условный upsert JSONB; freshness upsert с атомарным сохранением last_success_at; revision upsert; JSONB containment, CASH bankAt/cast, BANK_ORDER status |
| MigrationRepository | liveAccepted, max journal, обход журнала, запись/список verification → JPA/JPQL | Нет; поток закрывается внутри адаптера, snapshot остаётся в сервисе |
| CapitalCandidateRepository | insert/read и условные переходы → JPA/JPQL | Нет; ADR-0002, REQUIRES_NEW и подтверждение фактического COMMIT сохраняются |
| JpaControlRepository | native max(id) → JPQL с прежней видимостью ожидающих записей | Нет |
| JpaOrderEvidenceRepository | Обычные операции уже JPQL | history/latestReason/links: JSONB paths, MATERIALIZED для отделения JSON от прочего текста журнала, DISTINCT ON и корреляция идентификаторов |
| JpaNotificationRepository | Выполнено, 20 методов JPA/JPQL | JdbcNotificationQueueDao: lockCandidate и lockInterrupted, SKIP LOCKED |
| JpaOwnerCredentialRepository | Выполнено | pg_notify, общий commit с изменением credentials |
| JpaBrokerConnectivityRepository | Выполнено | Конкурентное создание singleton ON CONFLICT DO NOTHING |
| PostgresAccessRevocationEvents | Отделён от HTTP | LISTEN/PGConnection, выделенное соединение |

Upsert read model сохраняет поведение конкурентного создания/замены одной записи
без unique violation и полного отката транзакции. Перенос чтений JSON-документа
на JPA не требует переписывания этих атомарных записей. Не считать произвольные
CRUD или наличие RETURNING достаточным основанием SQL-исключения.

## Последовательность до закрытия

1. Выполнить перечисленные переносы, обновить отпечаток алгоритма для капитала.
2. Проверить регрессии snapshot/flush/rollback, точность numeric/JSON, пагинацию,
   подтверждение COMMIT и полный набор тестов. Изолированная Compose-проверка.
3. Зафиксировать изменения всего ранее согласованного архитектурного перехода
   в Git с явной историей: прежние этапы пока незакоммичены, PR только последнего
   адаптера не отражал бы его зависимостей. Исключить локальные данные и секреты.
4. Провести независимое code-review по Standards и Spec; исправить подтверждённые
   дефекты и повторить необходимые проверки. Создать PR и проверить remote CI.
5. Обновить рабочие app/frontend с прежними томами, env и override; сохранить
   данные, проверить HTTP и фактический артефакт, записать доказательства.
6. Отметить фактический итог, открытые ограничения и ссылку на PR. Не выдавать
   автоматические проверки за живую торговую приёмку. Merge отдельно не разрешён.

Статус: инвентаризация, реализация, полный verify (733 PASS), независимое ревью
и рабочая поставка завершены. Исходный код прошёл remote CI; окончательный
HEAD проверяется через PR #58. Открытых задач реализации нет, merge не выполнен.
Текущие результаты: [итоговый протокол](architecture-completion-validation-20261130.md).
