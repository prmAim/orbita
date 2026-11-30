# Доменные состояния исполнения и распределения без JPA — 29.11.2026

Продолжение этапа 5: исходное исполнение и распределение скопированных лотов.
API, бизнес-правила, схема БД и границы транзакций сохраняются. Backup не изменён.
Рабочее развёртывание выполнено позднее по отдельной команде владельца;
результаты приведены ниже. Живая торговая приёмка NOT_RUN.

## Реализация

Прежний `copy.SourceExecutionEntity` разделён на доменный `copy.SourceExecutionState`
и `copy.persistence.SourceExecutionEntity`. Суффикс Entity остаётся у ORM-класса;
доменное имя не конфликтует с `BrokerGateway.SourceExecution`. Java-ссылки
в сервисах, портах, SourceCycles и тестовых фикстурах обновлены. Старое имя
JPQL SourceExecutionEntity сохранено через @Entity(name=...), тексты запросов
не менялись. Это внутреннее переименование, маршруты и HTTP DTO не меняются.

`HoldingAllocation` — доменный Java-объект; отображение перенесено в
`copy.persistence.HoldingAllocationEntity`. View и его JSON-представление сохранены.
Обе модели свободны от JPA-аннотаций. Сохраняются таблицы, id, nullable,
precision/scale и unique(account_id,trade_id). У исходных моделей не было @Version;
новых версий и колонок не добавлялось. Flyway и зависимости не менялись.

Entity владеет исходным доменным объектом и использует property access, как
в предыдущих частях этапа. После persist изменения исходного экземпляра
участвуют в dirty checking; повторные чтения в одном persistence context
возвращают тот же доменный объект. Состояние используется в текущей транзакции,
ORM-сущности наружу через порты не выдаются. Дополнительных транзакций,
merge, listeners, commit-hooks и кэшей нет.

Обновлены адаптеры Copy, Trading, Acceptance, ManualReconciliation,
PositionRecovery, Reconciliation и SourceFeed. Сохранены запросы, параметры,
порядок сортировки, лимиты и изменяемость списков. Поток выбора первого
принятого исполнения закрывается после преобразования, как прежде.

`removeExecutionAndFlush` получает соответствующую managed entity по id
в текущем persistence context, выполняет remove и явный flush в прежней точке.
Это сохраняет удаление до вставки замены с тем же уникальным ключом.
Блокировка control, порядок дедупликации/слияния alias и receipt остаются
в CopyService. Правила расчёта и восстановления циклов не менялись.
Схема, внешние ключи намерений/распределений и протокол ADR-0002 сохранены.

Обе доменные модели и оба persistence-класса включены в AlgorithmVersion.
Архитектурная проверка запрещает ORM/persistence-зависимости у доменных моделей.
Остальные модели copy, ещё не выделенные из JPA, остаются за рамками этой части.

## Проверки

Полный `spotless:check verify` завершён 29.11.2026 в 21:10:21 +05:00:
**BUILD SUCCESS**, exit 0, длительность 12:29. Выполнен offline установленными
JDK 25.0.1 и Maven 3.10.0, с отдельным build-directory
`.scratch/source-domain/maven`. Предварительные проверки окружения и
совместимости демонстрационных данных со схемой 21 — PASS.

| Проверка | Результат |
| --- | --- |
| Полный Surefire: 25 классов | 318 тестов, PASS |
| Полный Failsafe/PostgreSQL: 25 классов | 300 тестов, PASS |
| Ошибки / падения / пропуски / flaky в XML | 0 / 0 / 0 / 0 |
| Spotless и git diff --check | PASS |
| Целевой прогон перед полным verify | 93 unit/контрактных + 95 интеграционных, PASS |
| Пересборка и обновление рабочих контейнеров | PASS, отдельная проверка ниже |
| Живая торговая приёмка | NOT_RUN |

Целевой прогон включает SourceDomainTest, RepositoryBoundaryTest,
AlgorithmVersionTest, HttpDtoContractTest, SourceDomainIT, CopyLifecycleIT
и SourceTimestampRestartIT. Его результаты входят в полный прогон и не
прибавляются к итоговым **618 тестам**. Проверены HTTP-контракты, жизненный цикл
копирования, сверка, восстановление, журналы свидетельств и транзакционные
регрессии. Существующие тесты backup выполнены без изменений на изолированных
тестовых данных; рабочие данные, настройки и архивы не затрагивались.

Логи: `.scratch/source-domain/targeted.log`, `verify.log`;
сводка XML: `.scratch/source-domain/test-summary.json`.
Собранный JAR: `.scratch/source-domain/maven/orbita-0.0.1-SNAPSHOT.jar`.
SHA-256: `1c6a9dd3fd8a590217cf0730adf2fbb624e11610627498e4d47d61d4b666ca8c`.
Это проверка исходников и локального артефакта. Связь с контейнерной поставкой
подтверждена отдельно побайтным сравнением классов, описанным ниже.

Новые unit-тесты проверяют расчёт границ исходных циклов на доменных объектах
без Spring/БД: новая покупка после закрытия позиции, неоднозначность BUY/SELL
с одинаковым временем и продажа без доказанной позиции.

Новые PostgreSQL-регрессии проверяют:

- round-trip всех полей, 50/100 знаков дробной части, 190-разрядные числитель
  и знаменатель, nullable-поля и timestamps;
- identity между адаптерами, изменения после persist и query auto-flush;
- совместный rollback исполнения, распределения и новых строк;
- удаление с flush перед заменой с прежним account/trade, rollback замены
  с восстановлением исходной записи и успешный commit замены;
- отклонение дубликата account/trade существующим ограничением БД.

Строковые литералы запросов/параметров восьми существующих copy-адаптеров
сравнены с локальным снимком: PASS. OrderEvidence не требовал изменения.
Доказательства — `.scratch/source-domain/`.

Перед реализацией через Context7 resolve/query проверены
[property access](https://github.com/hibernate/hibernate-orm/blob/7.4.13/documentation/src/main/asciidoc/userguide/chapters/domain/access.adoc)
и [flush](https://github.com/hibernate/hibernate-orm/blob/7.4.13/documentation/src/main/asciidoc/introduction/Interacting.adoc)
Hibernate 7.4.13, соответствующего Hibernate 7.4.13.Final проекта.

Связанные документы: [план](architecture-transition.md),
[архитектура](../architecture/application.md), [проверки](checks.md).

## Пересборка и обновление контейнеров

Выполнено 29.11.2026 по отдельной команде владельца. Новый backend успешно
запущен в **21:14:35 +05:00**. Образы app/frontend/db пересобраны; в рабочем
стеке пересоздан только app. PostgreSQL и frontend не перезапускались.

- Изолированный проект `orbita-split-check-e4b31e172666`: **PASS**, восемь групп
  проверок — публикация порта, frontend/заголовки, защита API и CSRF,
  login/read/control DTO, SSE и отзыв сессий, logout, состав backend и замена
  backend с сохранением БД и proxy. Временные ресурсы удалены, `cleanup=true`.
- **293 ru.orbita class-файла** контейнерного JAR побайтно совпали с локальной
  сборкой, прошедшей 618 тестов. Исходники после verify не менялись; полный набор
  повторно не запускался. Штатная Docker-упаковка использует skipTests;
  доказательство проверки — полный verify выше и совпадение исполняемых классов.
- App running, frontend/db running и healthy. Идентификатор и StartedAt БД
  сохранены. Mounts и хеши окружения всех трёх сервисов совпали до/после.
- Количества строк и контрольные суммы полного содержимого **11 таблиц** совпали:
  source_execution, source_execution_alias, incoming_receipt, copy_intent,
  broker_fill, mirror_position, mirror_trade_receipt, holding_allocation,
  owner_credential, control_state, instrument_state. Значения строк не выводились.
- Рабочие HTTP-проверки: `/` и `/api/csrf` — 200; анонимные `/api/status`
  и `/api/notifications` — 401. Поля CSRF headerName/parameterName/token сохранены.
- Flyway: схема 21 актуальна, миграции не требуются. Ошибок запуска в логе нет.
  Тома БД, backup и USB bind сохранены; backup-код, настройки и архивы не менялись,
  ручные backup-операции не запускались.

Проект: [http://127.0.0.1:8086](http://127.0.0.1:8086).
После пересоздания backend нужен новый вход; новый AlgorithmVersion требует
штатной повторной shadow-квалификации BUY/SELL. Торговые команды и live-приёмка
в рабочем приложении не выполнялись.

Образ app: `sha256:99d42f2791290480cd116230750c202c749d4c87283a0cb3ee47c5c5e27e206e`.
SHA-256 контейнерного JAR: `e6d07e68a47a7990ec90d8e7452f9fab1c77a0e65c63e18d85eef29380478e59`.
Предыдущие образы сохранены тегами `orbita-app:before-source-domain-20261129`
и `orbita-frontend:before-source-domain-20261129`.

Доказательства: `.scratch/source-domain/deployment/` — build.log, smoke.log,
start.log, startup.log, before.json, artifact.json, runtime.json, http.json,
data-before.json и data-after.json. Изолированный отчёт:
`.scratch/deployment-split/orbita-split-check-e4b31e172666/summary.json`.
