# JPA/JPQL для репозитория уведомлений

Дата: 30 ноября 2026 года. Владелец согласовал перенос обычных операций
NotificationRepository с сохранением двух специализированных JDBC-запросов.
Ветка `codex/notification-jpa`; предыдущие незакоммиченные изменения сохранены.

## Реализация

Единственная реализация порта — `notifications.persistence.JpaNotificationRepository`.
NotificationEntity и NotificationAttemptEntity отображают существующую схему,
не выходят из persistence и не заменяют HTTP DTO или records порта. Схема,
индексы, зависимости и публичные методы NotificationService сохранены.
`version` остаётся счётчиком прежних переходов, без `@Version`.

Из 22 методов порта 20 используют JPA/JPQL. Вставки — persist, чтения —
скалярные проекции, переходы — bulk update с прежними условиями и счётчиками.
`lock`, `lockSending`, `lockOverdueManual` используют PESSIMISTIC_WRITE только
на notification. Entity после блокировки отсоединяется от persistence context;
блокировка PostgreSQL остаётся до конца транзакции. Чтение текста не расширяет
блокировку на journal_entry.

JdbcNotificationQueueDao содержит ровно два прежних SQL-запроса:

| Метод | Сохраняемое свойство |
| --- | --- |
| lockCandidate | ORDER BY occurred_at,id, LIMIT 1, FOR UPDATE OF n SKIP LOCKED; разные фильтры автоматического и ручного выбора |
| lockInterrupted | FOR UPDATE SKIP LOCKED; null-семантика IS DISTINCT FROM; исключение просроченной ручной попытки |

`lockOverdueManual` переведён на JPA, но по-прежнему **ждёт** занятую строку,
выбирает одну попытку и сохраняет её приоритет перед более старой очередью.
Используются прежние частичные индексы; миграции не добавлены.

## Транзакции и persistence context

- publish сохраняет MANDATORY: бизнес-изменение, журнал и уведомление входят
  в одну транзакцию вызывающего сценария.
- Claim и attempt фиксируются до Telegram; сетевой вызов остаётся вне
  транзакции, завершение доставки — в следующей транзакции. Новых commit,
  TransactionTemplate или REQUIRES_NEW в production-коде нет.
- Вставки явно flush-ятся для внешних ключей и JDBC-чтений той же транзакции.
  Flush также синхронизирует остальные ожидающие JPA-изменения; это не commit.
  Чтения и bulk update используют COMMIT flush mode без неявного auto-flush.
- updateText изменяет managed JournalEntryEntity и делает flush. Этот метод
  намеренно использует entity update вместо bulk JPQL: запись журнала может
  уже принадлежать persistence context другого адаптера.
- Новая регрессия воспроизвела дефект исходного JDBC-адаптера: последующее
  dirty checking уже загруженного журнала могло восстановить старый текст.
  JPA-обновление сохраняет новый текст и соседние изменения записи.
  Общего `clear()` не добавлено.

## Проверки

Предварительные проверки схемы 21, JDK 25.0.1, Maven 3.10.0 и Docker — PASS.
Исходная JDBC-версия: регрессия устаревшего журнала воспроизвела ошибку;
остальные проверки класса прошли. Это исходный RED, а не успешная приёмка.

Расширены NotificationDeliveryIT:

- видимость вставок для JDBC и rollback вместе с состоянием управления;
- сохранение нового текста после dirty checking ранее загруженного журнала;
- точный version, отбрасывание старого claim и неизменность payload;
- два конкурентных исполнителя создают одну попытку;
- сортировка с равными временами, лимиты, отсутствующие записи и null claim;
- EXPLAIN реальных запросов: перехват SQL и JDBC bindings вместо отдельно
  написанных копий запросов. Проверяются JPA-запрос ручного восстановления и
  JDBC-запрос прерванных попыток на истории из 50 000 записей.

CapitalTimingIT использует JPA-адаптер и JpaTransactionManager в отдельной
миграционной фикстуре; ожидание блокировки не привязано к старому SQL-алиасу.
Целевой прогон после исправлений — PASS: 46 архитектурных/граничных и 76
интеграционных тестов (NotificationDeliveryIT, CapitalTimingIT,
BrokerConnectivityIT, OwnerAccessIT), без ошибок и пропусков. В первоначальной
попытке отдельной JPA-фабрике миграционной фикстуры недоставало принятой в Spring
Boot стратегии snake_case; настройка исправлена в тесте без изменения схемы.

Полный `spotless:check verify`: **PASS, BUILD SUCCESS**, 30 ноября 2026 года,
12:34:20 +05:00, длительность 13:50. Всего **728 тестов**: 400 unit/контрактных
в 32 классах и 328 PostgreSQL-интеграционных в 29 классах; failures/errors/
skipped/flaky — 0. Добавлены пять интеграционных регрессий, существующий
EXPLAIN-тест усилен перехватом фактических запросов и параметров.

Изолированный Compose-стенд `orbita-split-check-55d49bb861f7`: все 8 групп PASS,
штатная очистка PASS. Проверены отдельные сервисы/порты, frontend, анонимный
доступ, CSRF, login/API, SSE-отзыв, logout, состав backend-образа и замена
backend с сохранением тестовой БД. Рабочий Compose-проект не обновлялся.
Все 319 классов приложения в проверенном образе совпали побайтово с полной
Maven-сборкой. SHA-256 JAR:
`b65ca422af2d722986f7787ad1694d15a3f0a38c24796d5866c968a672da4dea`.
Сравнение с исходниками перед работой подтвердило неизменность сервиса,
порта, миграций и backup. `git diff --check` и локальные ссылки документации — PASS.

Локальные артефакты: `.scratch/notification-jpa/` (baseline, targeted-final,
verify, split-check логи; test-summary, source-changes и packaged-classes) и
`.scratch/deployment-split/orbita-split-check-55d49bb861f7/summary.json`.

Backup, настройки и реализация не изменяются. Прежние тесты backup входят
в полный набор без изменений и работают на синтетических данных. Рабочие
контейнеры, данные и пароль не обновляются. Развёртывание и remote CI: NOT_RUN;
живая торговая приёмка не выполняется.

## Основание выбора API

Перед реализацией Context7 предоставил документацию Hibernate ORM 7.4.13:
[persist/flush и persistence context](https://github.com/hibernate/hibernate-orm/blob/7.4.13/documentation/src/main/asciidoc/introduction/Interacting.adoc),
[bulk update](https://github.com/hibernate/hibernate-orm/blob/7.4.13/documentation/src/main/asciidoc/introduction/Tuning.adoc).
Версии библиотек не изменены.
