# Этап 5, часть 4: Repository/DAO ручной сверки и приёмки

Дата: 29.11.2026, Asia/Yekaterinburg. Область: ManualReconciliationService и
AcceptanceService, тесты и документация. Рабочие контейнеры, данные и backup
в рамках этого изменения не обновляются.

## Реализация

Добавлены два типизированных порта в модуле copy и реализации в copy.persistence:

- ManualReconciliationRepository / JpaManualReconciliationRepository:
  receipts, проверка исполнений программы и незавершённых намерений,
  блокировка/запись позиции, история циклов и запись журнала.
- AcceptanceRepository / JpaAcceptanceRepository: исходные исполнения,
  теневые проверки и сохранённая независимая история, префикс исходной заявки,
  кандидаты live-приёмки и журнал подтверждений.

Перенесены 12 JPQL-запросов (5 manual, 7 acceptance), find, persist и
PESSIMISTIC_WRITE позиции. Нативный SQL/JDBC здесь не добавляется: операции
выражены через JPA/Hibernate. Условия, параметры, сортировка и лимиты сохранены.
Ограниченные выборки первого исполнения и истории закрывают getResultStream
через try-with-resources внутри адаптера, не передавая поток через порт.

Принадлежность ручной сделки, приоритет уменьшения manualLots перед copiedLots,
выбор единственного исходного цикла, проверка независимых свидетельств,
арифметика и оценка стоимости в RUB остаются в сервисах. JSON независимой
истории по-прежнему интерпретирует AcceptanceService. DTO, Replay, View,
контроллеры, схема, конфигурация и зависимости не менялись.

Порты пока работают с существующими управляемыми сущностями, сохраняя dirty
checking и identity map. Отделение JPA-моделей от доменных объектов остаётся
продолжением этапа 5. Все четыре новых типа включены в AlgorithmVersion:
при последующем развёртывании потребуется новая теневая квалификация BUY/SELL.

## Транзакции и порядок действий

| Сценарий | Сохранённая граница |
| --- | --- |
| Ручная история | mirrorHistory вне TransactionTemplate; неполная история не применяется |
| Ручная сделка | Отдельная прежняя транзакция на сделку; control.gate, receipt/dedup, проверки программы и активных намерений, затем PESSIMISTIC_WRITE позиции |
| Результат ручной сверки | Позиция, receipt и MANUAL_TRADE_RECONCILED фиксируются вместе; пауза инструмента не снимается |
| Теневая проверка | Короткие прежние чтения исполнения, версии и сохранённой истории; при необходимости broker history вне транзакции записи |
| Запись shadow | Расчёт префикса, ShadowCheck, флаги квалификации и SHADOW_CHECK в прежней транзакции |
| Live-приёмка | Чтение кандидатов отдельно; reconcile/instrument/commission/RUB-проверка до транзакции записи; подтверждение состояния и обе записи журнала фиксируются вместе |
| Replay | Прежние транзакции чтения и внешний history; результат только для чтения, без намерений и отправок |

Адаптеры @Repository не открывают собственных транзакций, не добавляют flush
или новый уровень изоляции. Блокировки управления остаются в прежних местах.
Не добавлялась общая транзакция вокруг обращения к брокеру.

Перед реализацией через Context7 выполнены resolve/query Spring Framework:
[shared transactional EntityManager](https://github.com/spring-projects/spring-framework/blob/main/framework-docs/modules/ROOT/pages/data-access/orm/jpa.adoc),
[exception translation](https://github.com/spring-projects/spring-framework/blob/main/framework-docs/modules/ROOT/pages/data-access/orm/general.adoc).
Документации ровно 7.0.10 в индексе нет: возвращена текущая ветка. Версии
Boot 4.1.2 / Framework 7.0.10 / Java 25 сохранены; фактическую совместимость
проверяют интеграционные тесты проекта.

## Проверки

Полный `spotless:check verify`: **PASS**, exit code 0, BUILD SUCCESS
29.11.2026 в 00:54:39 +05:00 за 14:49. По XML Surefire/Failsafe:
284 unit/контрактных теста (22 класса) и 286 интеграционных (23 класса),
failures/errors/skipped/flaky = 0. Boot JAR упакован; фильтры и skip-параметры
в полном запуске не использовались. Целевой verify — **PASS**, 64 unit/контрактных теста и
5 PostgreSQL-сценариев, ошибок и пропусков 0; завершён 29.11 в 00:39:26 +05:00.

- Preflight JDK 25.0.1 / Maven 3.10.0 / Docker Engine 29.9.3 — PASS.
- Проверка demo schema 21 — PASS.
- Сверка исходников: все 12 строк JPQL сохранены, порядок параметров,
  транзакционные вызовы, внешние обращения и блокировка позиции проверены по diff.
- RepositoryBoundaryTest расширен до 28 сервисов/портов, AlgorithmVersionTest
  до 16 persistence-артефактов; HttpDtoContractTest сохраняет 20 HTTP-сценариев.
- `CopyLifecycleIT.shadowChecksQualificationAndJournalRollbackTogetherAndReplayIsIdempotent`:
  сохранённая независимая история используется без брокера; проверки, флаги
  допуска и журнал откатываются вместе, повторное успешное применение не
  дублирует протоколы и не меняет исторические записи.
- `CopyLifecycleIT.confirmedManualSaleUsesManualLotsFirstAndOnlyThenReducesCopiedHoldingWhilePauseRemains`:
  добавлен rollback позиции, двух receipts и журнала, затем повторная сверка
  сохраняет приоритет manual/copy, дедупликацию и паузу инструмента.
- `ForeignPermitIT.laterForeignPermitUsesExactQualifiedRubCostAndFinalIndependentActualCommission`:
  добавлен общий rollback liveAccepted/firstAcceptance и журнала стоимости;
  повторная успешная приёмка не дублирует LIVE_COST_VERIFIED.
- Полные CopyLifecycleIT (90), ForeignPermitIT (3), CommitRecoveryIT (15),
  CapitalTimingIT (24), OrderEvidenceIT (39) — PASS. Проверены также остальные
  интеграционные классы, включая replay после рестарта, уведомления и доступ.
- Итоговый diff, неизменность запросов и локальные ссылки документации — PASS.

Артефакты: `.scratch/manual-acceptance-repositories/` — исходные снимки,
`parity.py`, `targeted.log`, `verify-final.log`, `test-summary.json`, результаты Maven в
`maven/surefire-reports`, `maven/failsafe-reports` и Boot JAR.

## Границы результата

На момент завершения рефакторинга Docker rebuild/deployment не выполнялись;
последующее обновление описано ниже. Живая торговая приёмка — **NOT_RUN**. Внешние
эффекты тестов выполняются на симуляторах и изолированных PostgreSQL.
Backup не рефакторился; прежние backup-тесты входят в общий набор без изменений
и не работают с пользовательскими архивами. В этапе 5 остаются журналы
свидетельств и отделение доменного ядра от JPA.

## Развёртывание части 4 этапа 5

29.11.2026 образы app/frontend/db пересобраны штатным Compose — **PASS**.
Перед сборкой сохранены снимок ID/монтирований/хешей окружения и прежние образы
с тегами `orbita-app:before-stage5-part4-20261129` и
`orbita-frontend:before-stage5-part4-20261129`. Продуктовые исходники после
полного verify с 570 тестами не менялись. Dockerfile использует прежнюю упаковку
с `-DskipTests`; это не отдельный тестовый прогон. Все 282 class-файла приложения
`ru.orbita` в образе побайтово совпали с результатом полного проверенного Maven-набора.

Изолированный запуск `tools/check_split_deployment.py --backend-image orbita-app:latest --frontend-image orbita-frontend:latest`
в проекте `orbita-split-check-c33f8ba8ef3e` — **8 групп PASS**:
публикация порта только frontend, статика/MIME/защитные заголовки, защита API/CSRF,
вход/сессия/чтение API/авторизованная команда, SSE/отзыв сессии, выход, состав
backend с клиентами PostgreSQL, сохранение тестовой БД и proxy при замене
backend. `passed=true`, `cleanup=true`; временные ресурсы стенда удалены сценарием.

App-образ: `sha256:ab8870a1c6aa248fcf6644ccc4aca88d7503f4c0ba480089792bc4c6b8667294`.
JAR SHA-256: `376c4a7a58813694e7be93fecd97f9eea22315c2cc2ef96c19bf51f20ce71c53`.
Контрольная сумма рабочего JAR совпала с проверенной на изолированном стенде.

Рабочая команда: `docker compose --project-name orbita --project-directory deploy -f deploy/compose.yaml -f .scratch/orbita-compose-existing-resources.override.yaml up -d --no-build --no-deps app frontend`.
Пересоздан только app; frontend продолжил работу. PostgreSQL сохранил ID
контейнера и время запуска. Монтирования и контрольные суммы окружения всех
трёх сервисов до/после совпали; том `orbita_database`, `orbita_backups` и
USB-монтирование сохранены. Рабочие данные не сбрасывались. Backup, его
настройки и архивы не менялись; вручную backup не запускался. Значения секретов
в отчёт не записывались.

Backend запущен 29.11.2026 в 00:59:00 +05:00; ошибок ERROR в журнале запуска
не обнаружено. Frontend и PostgreSQL healthy. Flyway подтвердил схему 21
без новых миграций. Через `http://127.0.0.1:8086` проверены `/` и `/api/csrf`
(HTTP 200), сохранение полей CSRF и защита `/api/status`, `/api/notifications`
(HTTP 401 без входа). Авторизованные сценарии проверены на изолированном стенде
с тем же JAR; торговые команды на рабочих данных не выполнялись.

После замены backend нужен повторный вход. Изменение AlgorithmVersion требует
новой теневой квалификации BUY/SELL перед торговлей; прежние записи не
переписывались и автоматически не подтверждались. Итог поставки — **PASS**.

Артефакты: `.scratch/manual-acceptance-repositories/deployment/` — `build.log`,
`smoke.log`, `start.log`, `before.json`, `artifact.json`, `runtime.json`,
`http.json`, `startup-evidence.log`; протокол стенда и JAR —
`.scratch/deployment-split/orbita-split-check-c33f8ba8ef3e/`.
