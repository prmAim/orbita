# Закрепление архитектурных границ — 29.11.2026

Этап 6 согласованного перехода. После отдельного разрешения владельца рабочий
backend обновлён 29.11.2026; существующие данные сохранены. Backup-код,
настройки и архивы не изменялись. API, схема 21 и транзакционные границы сохранены.

## Изменения

- ArchitectureTest проверяет production-байткод, включая вложенные классы;
  ArchitectureGuardTest содержит отрицательные и положительные примеры границ.
  Область действия и точечные разрешения описаны в
  [правилах](architecture-boundaries.md).
- Устранена обнаруженная зависимость сценариев от JPA через JournalEntry:
  доменный объект отделён от JournalEntryEntity в journal.persistence.
  Сохранены JPQL-имя JournalEntry, таблица journal_entry, journal_seq,
  allocationSize=1, колонки и ограничения. Адаптеры возвращают исходные
  доменные объекты, ID доступен вызывающему коду после persist; преобразование
  native-query результатов выполняется внутри адаптера. SQL/JPQL не изменён.
- Все семь адаптеров записи журнала используют новое отображение; прежний
  appendAndFlush сохранил явный flush. Прикладные сервисы и порты не изменялись.
  AlgorithmVersion учитывает JournalEntry и JournalEntryEntity, поэтому будущая
  поставка требует штатной повторной shadow-квалификации.
- Добавлен CI job architecture без БД; итоговый verify требует его успешности.
  Полный Maven verify, отдельные сборки frontend и изолированная поставка
  сохранены. Облегчённый режим остаётся только для docs/acceptance.
- Обновлены README, описание архитектуры, проверки и инструкция обновления
  разделённой поставки с сохранением данных. Старая инструкция перехода с
  объединённого образа явно обозначена исторической. Активная сборка frontend
  пишет только frontend/dist; Maven и Docker сохраняют защитное исключение
  прежнего static-каталога, чтобы старые локальные артефакты не попали в JAR.

## Проверки

Предварительные проверки: schema 21, JDK 25.0.1, Maven 3.10.0 offline и Docker
Engine 29.9.3 — PASS. Новые зависимости не добавлялись.

| Проверка | Результат |
| --- | --- |
| Целевой Maven verify | PASS: 148 unit/контрактных и 44 интеграционных теста |
| JournalDomainIT | 3 PASS: ID/identity/dirty checking/reload, rollback после flush, NOT NULL |
| OrderEvidenceIT | 41 PASS: сохранение и применение свидетельств |
| CI YAML и фактический Bash gate | PASS: 162 комбинации success/failure/skipped |
| Python test_verification_tools.py | 15 PASS |
| Полный spotless:check verify | PASS: 399 unit/контрактных + 314 интеграционных = 713 тестов |
| Ошибки / падения / пропуски / flaky в XML | 0 / 0 / 0 / 0 |
| git diff --check / локальные ссылки документации | PASS |
| Изолированная поставка | PASS: восемь групп, временные ресурсы очищены |
| Удалённый GitHub Actions | NOT_RUN: push не выполнялся |
| Обновление рабочих контейнеров | PASS: 29.11.2026, подробности ниже |
| Живая торговля | NOT_RUN |

Целевой прогон завершился 29.11.2026 в 22:53:23 +05:00, exit 0.
Полный verify завершился **29.11.2026 в 23:07:12 +05:00**, BUILD SUCCESS,
exit 0, длительность **13:28**. Surefire: 32 класса; Failsafe: 29 классов.
Сводка XML — `.scratch/architecture-boundaries/test-summary.json`.
Целевой прогон не прибавляется к 713 тестам полного набора.
Существующий BackupLifecycleIT выполнен без изменений на изолированных данных;
рабочие архивы и настройки не затрагивались. На этапе реализации ID и время запуска рабочих
app/frontend/db совпали с протоколом предыдущего развёртывания
(`working-containers.json`); новая версия туда не устанавливалась.

Изолированный проект `orbita-split-check-5e972d9aa97a` собран из текущих
исходников: проверены frontend, авторизация/CSRF, API, SSE, отзыв сессии,
состав образа и сохранение тестовой БД при замене backend. Все **310 классов**
ru.orbita из контейнерного JAR побайтово совпали с локальной Maven-сборкой.
SHA-256 JAR: `e6779cc03c93b21e9bd7dd9f85b6a069dbe260a1249f00fa4e5ce931110c7078`.
Протокол: `.scratch/deployment-split/orbita-split-check-5e972d9aa97a/summary.json`;
сравнение классов — `.scratch/architecture-boundaries/artifact.json`.

Первичные проверки выявили несовместимость типов результата native JPA Query,
регистрацию отрицательной @Entity-фикстуры Hibernate и пропущенное обёртывание
записи журнала в control-адаптере. Все три причины исправлены до успешного
целевого прогона; финальные результаты не включают неуспешные попытки.

Windows sandbox препятствовал запуску Git Bash и работе временных каталогов
Python. Проверки повторены с разрешённым доступом. Для Python-теста временного
Git-репозитория задан process-local GIT_CONFIG_COUNT=0: восстановление os.environ
в фикстуре теряло унаследованное пустое GIT_CONFIG_VALUE_0. Настройки рабочего
репозитория и пользователя не менялись; тест после этого прошёл.

Локальные доказательства: `.scratch/architecture-boundaries/` — targeted.log,
verify.log, deployment.log, ci-gate.json, verification-tools.log и source-review.diff.
Снимок before-src позволяет отделить изменения этой части от ранее выполненных
незакоммиченных этапов. Backup-файлы сравнены побайтово с этим снимком.
Дополнительная проверка invariants.json подтвердила неизменность строк запросов
во всех семи изменённых адаптерах, всех исходников сервисов и ресурсов/миграций.

## Источники и ограничения

Context7 resolve/query использован для Spring/JPA (flush и транзакции) и
[GitHub Actions needs/result](https://docs.github.com/en/actions/reference/workflows-and-actions/workflow-syntax).
По Class-File API подходящего материала в Context7 не найдено; использована
официальная [JavaDoc JDK 25](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/lang/classfile/ClassFile.html)
и документация ConstantPool/Utf8Entry. Источник Spring из Context7 относится
к main; совместимость с версиями проекта подтверждается сборкой и тестами,
версии зависимостей не менялись.

Статические границы не доказывают динамическое поведение reflection или SQL.
Локальные проверки не означают успешный удалённый CI или живую торговую приёмку.
Критерии этапа 6 реализованы и подтверждены локально. Обновление рабочей поставки
подтверждено ниже; штатная живая приёмка остаётся отдельным действием. Проверка
нового workflow на GitHub ожидает публикации изменений. Backup остаётся заморожен.
Связанные документы: [план](architecture-transition.md),
[архитектура](../architecture/application.md),
[эксплуатация](../operations/local-application.md).

## Обновление рабочей поставки — 29.11.2026

По отдельному поручению владельца пересобраны образы app, frontend и db.
Новый изолированный прогон `orbita-split-check-53cb9531446f` прошёл все восемь
групп проверки поставки; очистка только его временных ресурсов — PASS.
Проверены интерфейс, MIME и защитные заголовки, авторизация/CSRF, чтение API,
команда управления, SSE и отзыв сессии, logout, состав backend и сохранение
тестовой БД/связи proxy при пересоздании backend. Backup на стенде отключён.

Все **310 классов ru.orbita** из проверенного образа побайтово совпали с локальной
сборкой, прошедшей **713 тестов**. Полный verify повторно не запускался;
штатная упаковка Dockerfile использует `-DskipTests`, а связь образа с результатом
тестов подтверждена сравнением классов и новым изолированным прогоном.

- Образ backend: `sha256:12e3d2ca5f5ae094e3e97feb3e80493ca10385919ca30a58aca8a841601e0feb`.
- SHA-256 контейнерного JAR: `e6779cc03c93b21e9bd7dd9f85b6a069dbe260a1249f00fa4e5ce931110c7078`.
- Backend завершил запуск **29.11.2026 в 23:11:25 +05:00**.
- Рабочее обновление: проект `orbita`, штатный compose и прежний локальный
  override существующих ресурсов; `up -d --no-build --no-deps app frontend`.
  Пересоздан только app, frontend остался запущен.
- ID и время запуска БД не изменились. Все источники томов и хеши окружения
  app/frontend/db совпали до и после обновления; frontend и db — healthy.
- Flyway подтвердил актуальность схемы, миграции не выполнялись;
  в проверенных стартовых логах нет ERROR.
- Количества строк и контрольные суммы полного содержимого 12 таблиц совпали:
  source_execution, source_execution_alias, incoming_receipt, copy_intent,
  broker_fill, shadow_check, mirror_position, mirror_trade_receipt,
  holding_allocation, owner_credential, control_state, instrument_state.
- Дополнительно совпали количество и контрольная сумма всех записей
  journal_entry до зафиксированного перед обновлением максимального ID.
  Новые записи штатного запуска не входят в эту проверку сохранности прежнего журнала.
- Рабочие `/` и `/api/csrf` — 200; анонимные `/api/status` и
  `/api/notifications` — 401. Контракт CSRF сохранил прежние три поля.

Приложение: [http://127.0.0.1:8086](http://127.0.0.1:8086).
Предыдущие образы сохранены с тегом `before-stage6-20261129`.
Настройки, подключения томов и архивы backup не менялись; ручные backup-операции
не выполнялись. После замены backend требуется повторный вход; перед торговлей —
штатная повторная shadow-квалификация. Настоящие заявки не отправлялись.

Доказательства: `.scratch/architecture-boundaries/deployment/` — build.log,
smoke.log, start.log, startup-summary.log, artifact.json, before.json,
runtime.json, http.json, data-before.json, data-after.json, journal-before.json
и journal-after.json. Изолированный прогон:
`.scratch/deployment-split/orbita-split-check-53cb9531446f/summary.json`.
Семантика обновления сверена через Context7 resolve/query с
[Docker Compose up](https://github.com/docker/compose/blob/main/docs/reference/compose_up.md).
