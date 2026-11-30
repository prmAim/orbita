# Этап 5, часть 2: Repository/DAO для CopyService и TradingService

Дата: 28 ноября 2026, Asia/Yekaterinburg. Область — исходники backend и проверки.
Рабочие контейнеры, пользовательские данные и backup не изменяются.

## Изменения и сохранённые свойства

- `CopyRepository` и `copy.persistence.JpaCopyRepository` инкапсулируют
  исполнения, aliases/receipts, новые намерения, журнал и выборки представлений.
- `TradingRepository` и `copy.persistence.JpaTradingRepository` инкапсулируют
  очередь, блокировки намерений/позиций, резервы, исполнения брокера и allocations.
- Сервисы не используют EntityManager, JPQL или конкретные адаптеры. Бизнес-правила
  и HTTP Request/Response DTO остаются прежними; схема, зависимости и конфигурация
  не меняются. CRUD, max/count/sum, keyset pagination и блокировки реализованы JPA;
  специализированный JDBC или native SQL здесь не требуются.
- Порты возвращают существующие управляемые сущности. Это промежуточная граница:
  identity map и dirty checking сохраняются, доменная модель ещё не отделена от JPA.
  Нет общего `save(Object)`, передачи запросов или ORM API через порты.
- Новые порты, адаптеры и вложенный QueuePosition включены в AlgorithmVersion.
  При последующем развёртывании потребуется новая теневая квалификация BUY/SELL;
  прежняя квалификация не переносится автоматически.

## Карта транзакций

| Сценарий | Сохранённая граница |
| --- | --- |
| accept / acceptRecovered / retryPending | TransactionTemplate сервиса; блокировка управления до принятия коэффициента; исполнение, намерение и журнал в одной транзакции |
| Слияние raw/canonical | remove + flush в прежних точках перед продолжением приёмки; замена receipt не получает отдельного commit |
| Чтение представлений | Выборка и преобразование в существующие View внутри прежней транзакции |
| discardUnsent | MANDATORY; участвует в транзакции вызывающего сценария остановки |
| Readiness | Короткие транзакции снимков и курсора; сетевые preflight вне транзакции; лимиты 100/128 и порядок prioritySequence/UUID сохранены |
| Подготовка отправки | Блокировка управления, затем PESSIMISTIC_WRITE намерения; резервы, permit и SEND_STARTED фиксируются до PostOrder |
| Подготовка отмены | CANCEL_STARTED/cancellationPending фиксируются до вызова отмены; восстановление known-unsent сохранено |
| Сверка / комиссии / retry HALTED | Прежние TransactionTemplate, блокировки, порядок журнала и dirty checking; дедупликация fills и retry сохранена |

Адаптеры помечены `@Repository`, но не `@Transactional`: используются общий
транзакционный EntityManager и трансляция persistence exceptions. Применённые
свойства сверены через Context7 с документацией Spring Framework 7.0.5
(доступная версия ветки 7.0; в проекте Spring Boot 4.1.2 / Framework 7.0.10,
совместимость фактической конфигурации проверяется интеграционными тестами):
[transactional EntityManager](https://github.com/spring-projects/spring-framework/blob/v7.0.5/framework-docs/modules/ROOT/pages/data-access/orm/jpa.adoc),
[exception translation](https://github.com/spring-projects/spring-framework/blob/v7.0.5/framework-docs/modules/ROOT/pages/data-access/orm/general.adoc).
Ошибки репозитория не перехватываются адаптером и выходят из транзакции сервиса.
Существующий PersistenceBoundary по-прежнему пробрасывает ошибки долговечного
наблюдения BrokerPersistenceFailure из вызовов брокерского адаптера.

## Проверки

Статус полного прогона: **PASS**. `spotless:check verify` завершился
`BUILD SUCCESS` 28.11.2026 в 23:45:28 +05:00, длительность 12 минут 31 секунда.
268 unit/контрактных тестов (22 класса) и 284 интеграционных теста (23 класса):
ошибок, падений, пропусков и flaky-повторов 0 по XML-отчётам Surefire/Failsafe.
Boot JAR упакован. Параметры пропуска тестов или упаковки не использовались.

- Preflight: JDK 25.0.1, Maven 3.10.0, Docker Engine 29.9.3 — PASS.
- `check_demo_schema.py`: схема 21, guards Generate/Remove — PASS.
- Целевые unit/контрактные проверки: 48, ошибок/пропусков 0 — PASS.
  RepositoryBoundaryTest проверяет 20 сервисов/портов, AlgorithmVersionTest —
  8 persistence-артефактов, HttpDtoContractTest — 20 контрактных сценариев.
- Сверка исходных запросов: все 8 строк Copy и 18 строк/фрагментов Trading
  сохранены дословно, включая динамическую пагинацию. Параметры, лимиты,
  блокировки и транзакционные вызовы проверены по diff.
- Новая регрессия `CopyLifecycleIT.copyAcceptanceAndDiscardParticipateInCallerRollbackAfterQueryFlush`:
  исполнение/намерение/журнал откатываются вместе после query flush; discardUnsent
  откатывает изменение намерения и уведомления вместе с внешней транзакцией.
  Весь CopyLifecycleIT: 88 тестов — PASS; CommitRecoveryIT: 15 — PASS;
  CapitalTimingIT: 24 — PASS; OrderEvidenceIT: 39 — PASS.
- Существующие CopyLifecycleIT проверяют дубликаты stream/snapshot, aliases,
  сохранение первого receipt, частичные исполнения и восстановление после
  потерянного ответа. CommitRecoveryIT проверяет сбои commit до/после фиксации,
  барьеры отправки/отмены и отсутствие повторных брокерских действий.

Локальные артефакты: `.scratch/copy-trading-repositories/targeted.log`,
`verify-final.log`, `test-summary.json`, `maven/surefire-reports`,
`maven/failsafe-reports`, `maven/orbita-0.0.1-SNAPSHOT.jar`.
Первый полный запуск остановлен при ревью перенесённого запроса reservedLots;
опечатка исправлена до повторного полного запуска. Остановленный прогон
не считается успешной проверкой; журнал сохранён как `verify-interrupted.log`.

## Границы результата

На момент завершения рефакторинга Docker rebuild/deployment не выполнялись;
последующее обновление по отдельной команде владельца описано ниже.
Живая торговая приёмка — **NOT_RUN**.
Тесты используют изолированные БД и симуляторы; реальных заявок нет.
Backup не рефакторился; существующие backup-тесты входят в общий набор без
изменения их реализации и не работают с пользовательскими архивами.
Остальные сервисы сверки, восстановления, свидетельств и приёмки, а также
отделение JPA-сущностей от доменных объектов остаются продолжением этапа 5.

## Развёртывание части 2 этапа 5

28.11.2026 образы app/frontend/db пересобраны штатным Compose. Прежние образы
сохранены тегами `orbita-app:before-stage5-part2-20261128` и
`orbita-frontend:before-stage5-part2-20261128`. Продуктовый код после полного
`spotless:check verify` с 552 тестами не менялся. Dockerfile выполняет упаковку
с прежним `-DskipTests`; это не новый прогон тестов: проверенная выше полная
сборка не пропускала тесты, а идентичность приложения в образе подтверждена
побайтовым сравнением всех 274 class-файлов `ru.orbita` с её результатом.

Изолированный запуск `tools/check_split_deployment.py --backend-image orbita-app:latest --frontend-image orbita-frontend:latest`
в проекте `orbita-split-check-ea81ac9d837f` — **PASS**, все восемь групп:
публикация порта только frontend, статика/MIME/защитные заголовки, защита API/CSRF,
вход/сессия/чтение API/авторизованная управляющая команда, SSE/отзыв сессии,
выход, состав backend с клиентами PostgreSQL, сохранение тестовых данных
и связности proxy при замене backend. `passed=true`, `cleanup=true`:
временные контейнеры и тома стенда удалены самим проверочным сценарием.

Образ app: `sha256:e837f4b3edd355a8d49551fbcf3d230d2313f314e3a5dfc9f48d5134ab2fdd2d`.
JAR SHA-256: `a82ce1b583df113b4b84441f35abf265b75120e1f9ae77622903279ab1d43ecc`.
Рабочий JAR после установки имеет ту же контрольную сумму.

Рабочее обновление: `docker compose --project-name orbita --project-directory deploy -f deploy/compose.yaml -f .scratch/orbita-compose-existing-resources.override.yaml up -d --no-build --no-deps app frontend`.
Пересоздан только app; frontend продолжил работу. PostgreSQL сохранил ID
контейнера и время запуска. Существующие тома, включая `orbita_database`,
монтирования `orbita_backups` и `/usb`, а также контрольные суммы окружения
всех трёх сервисов совпали до/после. Секреты в протокол не записывались.
Рабочие данные не сбрасывались, тома не удалялись. Backup не менялся и вручную
не запускался; его действующие настройки сохранены.

Backend успешно запущен 28.11.2026 в 23:50:27 +05:00, ERROR в журнале запуска
не обнаружены. Frontend и БД healthy. Flyway подтвердил схему 21 без новых
миграций. Через `http://127.0.0.1:8086` проверены `/` и `/api/csrf` — HTTP 200,
поля CSRF сохранены; `/api/status` и `/api/notifications` без входа — HTTP 401.
Авторизованные сценарии проверены на изолированном стенде с тем же JAR;
торговые команды на рабочих данных не выполнялись.

После обновления нужен повторный вход. Изменение AlgorithmVersion требует
новой теневой квалификации BUY/SELL перед торговлей; прежние записи не
переписывались и автоматически не подтверждались.

Артефакты: `.scratch/copy-trading-repositories/deployment/` — `build.log`,
`smoke.log`, `start.log`, `before.json`, `artifact.json`, `runtime.json`,
`http.json`, `startup-evidence.log`; изолированный протокол и JAR —
`.scratch/deployment-split/orbita-split-check-ea81ac9d837f/`.
