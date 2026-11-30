# Repository/DAO журналов источника и свидетельств — 29.11.2026

Пятая часть этапа 5: `DurableSourceFeedJournal` и `OrderEvidenceJournal`.
Исходники проверены локально и на изолированных PostgreSQL-тестах. По следующей
команде владельца 29.11.2026 образы пересобраны и рабочие контейнеры запущены;
результаты развёртывания приведены ниже. Живая торговая приёмка NOT_RUN.

## Изменения и сохранённые свойства

| Прикладной компонент | Порт и адаптер | Ответственность адаптера |
| --- | --- | --- |
| DurableSourceFeedJournal | SourceFeedRepository / copy.persistence.JpaSourceFeedRepository | Выборка исполнений без времени, поиск и запись первой отметки поступления |
| OrderEvidenceJournal | OrderEvidenceRepository / copy.persistence.JpaOrderEvidenceRepository | Приём и выборка записей, история попытки, барьер отмены, причины, связи и маркер применения |

Порты типизированы; общего DAO с произвольными SQL или классами сущностей нет.
Как в предыдущих частях, порты пока используют существующие managed entities:
выделение независимой доменной модели остаётся отдельным шагом плана.
HTTP DTO, маршруты, форматы JSON-конверта версии 1 и protobuf stages не меняются.
Версии зависимостей, Flyway и конфигурация поставки не меняются. Backup не затронут.

Транзакции остаются в журналах и вызывающих сервисах. Адаптеры `@Repository`
используют общий EntityManager текущей транзакции и не открывают собственных:

- `receive` по-прежнему выполняет persist + flush в `receiptTx` с REQUIRES_NEW;
  receipt фиксируется до обработки и сохраняется при откате внешней транзакции.
- Маркер применения, причина квалификации/инвалидации и связь заявок записываются
  в транзакции обработки. Разбор JSON, восстановление protobuf и бизнес-проверки
  соответствия intent остаются в журнале.
- `highWater` и `pending` сохраняют TransactionTemplate; pending выбирает
  `(after, through]`, исключает применённые записи, сортирует по id и ограничен 200.
- Поиск связей сохраняет предел 201 для обнаружения чрезмерной неоднозначности;
  решение при >200 кандидатах и проверка единственности UUID остаются в журнале.
- `firstReceived` сохраняет порядок control.gate → поиск → создание; первая
  отметка и квалифицированное окно не перезаписываются при повторном поступлении.
  `withStreamAdmission` сохраняет блокировку control в своей транзакции.

Перенесены без изменения текстов четыре JPQL и три native-запроса из
OrderEvidenceJournal, один JPQL из DurableSourceFeedJournal. PostgreSQL SQL
нужен в адаптере для JSONB-путей внутри существующего журнала, MATERIALIZED CTE
и DISTINCT ON: история попытки с привязкой потоковых trade IDs, последняя причина
и последние связи по UUID. Это не обычный CRUD и не основание переносить
сериализацию или правила корреляции в DAO. Именованные параметры сохранены.

Четыре новых типа порта/адаптера включены в AlgorithmVersion. После будущего
обновления контейнеров прежняя shadow-квалификация будет пересмотрена штатным
механизмом; автоматически подтверждать BUY/SELL или live-приёмку нельзя.

## Проверки

Полный `spotless:check verify` завершился **BUILD SUCCESS**, exit code 0,
29.11.2026 в 19:42:59 +05:00; длительность 13:18. Фильтров и skip-флагов нет.

| Проверка | Результат |
| --- | --- |
| Совместимость demo/Flyway | PASS, schema 21 |
| Окружение | PASS, JDK 25.0.1, Maven 3.10.0 offline, Docker Engine 29.9.3 |
| Целевой прогон | PASS, 72 unit/контрактных + 53 интеграционных |
| Полный Surefire | PASS, 292 теста в 22 классах |
| Полный Failsafe | PASS, 288 тестов в 23 классах |
| Failures / errors / skipped / flaky | 0 / 0 / 0 / 0 в обоих наборах |
| Spotless, git diff --check, локальные ссылки документации | PASS |
| Сравнение текстов запросов до/после | PASS, 1 + 9 строковых фрагментов для восьми запросов |
| Рабочее развёртывание / живая торговля | PASS (отдельный шаг ниже) / NOT_RUN |

Итого **580 тестов**. Включены CopyLifecycleIT (90), CapitalTimingIT (24),
CommitRecoveryIT (15), OrderEvidenceIT (41) и OrderEvidenceRestartIT (12).
Существующие эксплуатационные тесты выполнялись без изменения их исходников
на изолированных данных; рабочие контейнеры, пользовательские тома и архивы
не изменялись при тестировании. Схема и исходники backup не имеют изменений.

Boot JAR: `.scratch/evidence-journal-repositories/maven/orbita-0.0.1-SNAPSHOT.jar`,
SHA-256 `b49bccfdb61517c14219ffda1f38571be7a25a5d578f7f005f57900c286f0054`.
Полный лог `verify.log`, сводка XML `test-summary.json`, исходные отчёты в
`maven/surefire-reports` и `maven/failsafe-reports` внутри каталога доказательств.

Новые PostgreSQL-регрессии в OrderEvidenceIT проверяют независимый commit receipt,
общий rollback маркера применения/причины/связи и повторный replay без второй
отправки брокеру; отдельный тест проверяет rollback первой отметки поступления
и сохранение первого окна при повторной доставке. Существующие OrderEvidenceIT
и OrderEvidenceRestartIT проверяют ошибки записи, корреляцию и replay после
перезапуска контекста. RepositoryBoundaryTest расширен на оба журнала и порта,
AlgorithmVersionTest — на четыре новых артефакта.

Локальные журналы: `.scratch/evidence-journal-repositories/`. Первая компиляция
тестов обнаружила неоднозначный overload AssertJ при вложенном generic execute;
результат вынесен в boolean, бизнес-код не менялся. Исходный лог сохранён в
`compile-first.log`, повторный целевой запуск — `targeted.log`.

Перед реализацией Context7 resolve/query проверили семантику
[REQUIRES_NEW](https://github.com/spring-projects/spring-framework/blob/main/framework-docs/modules/ROOT/pages/data-access/transaction/declarative/tx-propagation.adoc)
и участие EntityManager в JpaTransactionManager. Версия 7.0.10 отдельно не
индексируется: Context7 вернул текущую документацию; совместимость подтверждается
сборкой с закреплёнными зависимостями проекта, без их обновления.

Связанные документы: [план](architecture-transition.md),
[архитектура](../architecture/application.md), [проверки](checks.md).

## Пересборка и запуск контейнеров

Выполнено 29.11.2026 по отдельной команде владельца. Перед началом все три
рабочих контейнера были остановлены. Существующий PostgreSQL запущен командой
`docker start orbita-db-1`, без пересоздания. Backend пересоздан из нового образа,
существующий frontend запущен. Время успешного старта backend: **19:47:39 +05:00**.

- Compose build: PASS для app/frontend/db. Рабочий контейнер БД использует
  прежний образ и прежний том; пересборка образа db не означала его замену.
- Изолированный проект `orbita-split-check-5282c9af5058`: PASS, восемь групп
  проверок — frontend и заголовки, защита API/CSRF, login/read/control DTO,
  SSE и отзыв доступа, logout, состав backend, замена backend с сохранением БД
  и работоспособности proxy. Временные ресурсы удалены, `cleanup=true`.
- Все **286 ru.orbita class-файлов** контейнерного JAR побайтно совпали с локальной
  сборкой, прошедшей 580 тестов. Полный набор не перезапускался: исходники с момента
  успешного verify не изменялись. Штатная упаковка Docker использует skipTests;
  основание проверки — полный verify выше и сравнение исполняемых классов.
- Рабочий стек: app running; frontend/db running и healthy. Идентификатор
  контейнера БД сохранён. Его StartedAt изменился, поскольку он был остановлен.
  Mounts и хеши окружения всех трёх сервисов совпали с состоянием до обновления.
- Контроль сохранности: количество и контрольная сумма полного содержимого
  девяти таблиц source_execution, source_execution_alias, incoming_receipt,
  copy_intent, broker_fill, mirror_position, mirror_trade_receipt,
  holding_allocation и owner_credential совпали до/после. Значения строк в отчёт
  не выводились. Тома `orbita_database`, `orbita_backups` и USB bind сохранены.
- HTTP через рабочий frontend: `/` и `/api/csrf` — 200; анонимные `/api/status`
  и `/api/notifications` — 401. Поля CSRF: headerName, parameterName, token.
- Flyway: схема актуальна, миграции не требуются; ошибок запуска в логе нет.
  Backup-код, параметры и архивы не изменены, ручные backup-операции не запускались.

Проект: [http://127.0.0.1:8086](http://127.0.0.1:8086).
После пересоздания backend требуется новый вход; AlgorithmVersion включает
новые репозитории, поэтому нужна штатная повторная shadow-квалификация BUY/SELL.
В рабочем приложении торговые команды и live-приёмка не выполнялись.

Образ app: `sha256:df9d17058aa764d873e4090507d8f6c7d01d86ba26132e10090232b285f282e0`.
SHA-256 контейнерного JAR: `87816531e5688e3d9ae8fc3980aa496a2ae747172a26516138b34e431201711b`.
Предыдущие образы сохранены тегами `orbita-app:before-stage5-part5-20261129` и
`orbita-frontend:before-stage5-part5-20261129`.

Доказательства: `.scratch/evidence-journal-repositories/deployment/`
(`build.log`, `smoke.log`, `start.log`, `startup.log`, `before.json`, `artifact.json`,
`runtime.json`, `http.json`, `data-before.json`, `data-after.json`);
изолированный отчёт — `.scratch/deployment-split/orbita-split-check-5282c9af5058/summary.json`.
Перед запуском через Context7 проверена семантика сохранения mounted volumes и
флагов no-build/no-deps в [Docker Compose up](https://github.com/docker/compose/blob/main/docs/reference/compose_up.md).
