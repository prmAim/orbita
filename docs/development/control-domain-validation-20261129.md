# Отделение доменных состояний control от JPA — 29.11.2026

Продолжение этапа 5: `ControlState` и `InstrumentState`. API, Flyway-схема,
транзакционные границы и backup остаются без изменений. По следующей команде
владельца рабочие контейнеры обновлены 29.11.2026; результаты приведены ниже.
Живая торговая приёмка NOT_RUN.

## Реализация

`control.ControlState` и `control.InstrumentState` — обычные Java-объекты без
JPA/Spring-зависимостей. Проверки работающего режима и shadow-квалификации
перенесены из ControlService в ControlState без изменения условий. Остальные
переходы пока координируются ControlService; эта задача не завершает выделение
всех доменных правил торгового ядра.

Новые `control.persistence.ControlStateEntity` и `InstrumentStateEntity`
содержат всё ORM-отображение. Сохраняются имена сущностей JPQL, таблицы,
колонки, числовые precision/scale, nullable и `@Version`. Технический singleton
id и version не входят в ControlState; version не входит в InstrumentState.
Идентификатор инструмента остаётся частью предметного состояния.

JPA-сущность владеет одним доменным объектом. Hibernate читает и записывает
его свойства через property access: `@Id` и остальные mapping-аннотации
расположены на getter-методах entity. Это позволяет сохранить один экземпляр
домена при повторном чтении в текущем persistence context и обычный dirty
checking при query auto-flush и commit. Отдельных кэшей, listeners, ручного
beforeCommit, merge или дополнительных транзакций не вводится.

Порт ControlRepository возвращает только доменные состояния. Их изменения
отслеживаются в транзакции вызывающего сценария; экземпляры нельзя переносить
между транзакциями и потоками. JPA-сущности наружу из адаптеров не выдаются.
JpaTradingRepository также читает InstrumentStateEntity и возвращает её
доменное состояние; прямой поиск прежнего класса как entity устранён.

Блокировки сохранены: PESSIMISTIC_WRITE control с прежним timeout 5000,
PESSIMISTIC_WRITE существующего instrument; создание instrument после
блокировки control. Вложенные вызовы продолжают видеть текущие изменения.
Протокол отдельных commit кандидатов капитала по ADR-0002 не меняется.
Публичные HTTP DTO и их JSON-форма сохранены.

Доменные классы и обе entity включены в AlgorithmVersion, архитектурная
проверка запрещает ORM и persistence-зависимости в обеих доменных моделях.
Повторная shadow-квалификация потребуется после будущего обновления образов;
автоматическое подтверждение приёмки не выполняется.

## Проверки

Полный `spotless:check verify`: **BUILD SUCCESS**, exit code 0,
29.11.2026 20:09:12 +05:00, длительность 13:06. Фильтров и skip-флагов нет.

| Проверка | Результат |
| --- | --- |
| Demo/Flyway compatibility | PASS, schema 21, миграции не изменены |
| Окружение | PASS, JDK 25.0.1, Maven 3.10.0 offline, Docker Engine 29.9.3 |
| Surefire | PASS, 300 тестов в 23 классах |
| Failsafe | PASS, 292 теста в 23 классах |
| Failures / errors / skipped / flaky | 0 / 0 / 0 / 0 в обоих наборах |
| Spotless, git diff --check, локальные ссылки документации | PASS |
| Обновление рабочих контейнеров / живая торговля | PASS (отдельный шаг ниже) / NOT_RUN |

Итого **592 теста**. В полном наборе прошли ControlRepositoryTransactionsIT (6),
CapitalTimingIT (24), CommitRecoveryIT (15), CopyLifecycleIT (90),
OrderEvidenceIT (41), OrderEvidenceRestartIT (12), HTTP-контракты и
эксплуатационные регрессии. Существующие backup-тесты выполнялись без изменений
на изолированных данных; рабочие контейнеры, данные и архивы не затрагивались.

Boot JAR: `.scratch/control-domain/maven/orbita-0.0.1-SNAPSHOT.jar`.
SHA-256: `0de839a381cca246b8e1b00bbc5277edcfa9a4b28a8db68aa56fc3a9fba4eb8a`.
Полный журнал — `verify.log`, сводка XML — `test-summary.json`, исходные отчёты —
`maven/surefire-reports` и `maven/failsafe-reports` в каталоге доказательств.

- Unit-тесты проверяют режимы и необходимость обеих сторон shadow-квалификации
  для текущего алгоритма без Spring и БД.
- PostgreSQL round-trip проверяет каждое поле control, включая UUID, nullable
  timestamps и точные числовые значения, сохранение identity, query auto-flush
  и увеличение версии после commit.
- Instrument-регрессия проверяет identity, сохранение флагов/причины, версию,
  rollback изменений и rollback создания новой строки.
- Два конкурентных сценария подтверждают блокирование второй транзакции на
  control/instrument до commit первой и чтение сохранённого доменного изменения.
- Существующие проверки общего rollback state/journal/outbox и независимого
  commit кандидата капитала сохраняются.

Целевой `spotless:apply spotless:check verify`: PASS, 80 unit/контрактных и
6 PostgreSQL-тестов, ошибок и пропусков нет. Первый прогон выявил ошибку новой
фикстуры: случайный activeCapitalCandidateId нарушал существующий внешний ключ.
Фикстура исправлена созданием кандидата через штатный CapitalCandidateService;
схема и бизнес-код для обхода ограничения не менялись. Исходный лог сохранён
в `fixture-first.log`, повторный успешный — в `targeted.log`.

Доказательства находятся в игнорируемом `.scratch/control-domain/`.
Перед реализацией Context7 resolve/query проверили
[property access Hibernate](https://github.com/hibernate/hibernate-orm/blob/7.4.13/documentation/src/main/asciidoc/userguide/chapters/domain/access.adoc).
Получена документация 7.4.13, совпадающая с Hibernate 7.4.13.Final в сборке.
Версии зависимостей не менялись.

Связанные документы: [план](architecture-transition.md),
[архитектура](../architecture/application.md), [порядок проверок](checks.md).

## Пересборка и обновление рабочего стека

Выполнено 29.11.2026 по отдельной команде владельца. Backend успешно запущен
в **20:21:01 +05:00**. Compose пересобрал образы app/frontend/db; в рабочем стеке
пересоздан только app. PostgreSQL и frontend продолжили работу без перезапуска.

- Изолированный стенд `orbita-split-check-6539766eafb6`: **PASS**, восемь групп
  проверок — публикация порта, frontend/заголовки, анонимный доступ и CSRF,
  login/read/control DTO, SSE и отзыв сессии, logout, состав backend и замена
  backend с сохранением БД/proxy. Временные ресурсы удалены, `cleanup=true`.
- **288 ru.orbita class-файлов** контейнерного JAR побайтно совпали с локальной
  сборкой, прошедшей 592 теста. Исходники после verify не менялись; полный набор
  повторно не запускался. Docker использовал штатную упаковку с skipTests;
  доказательство тестирования — полный verify выше и совпадение классов.
- Контейнер app running; frontend и db running/healthy. Идентификатор и StartedAt
  БД сохранены; mounts и хеши окружения всех трёх сервисов совпали до/после.
- **11 таблиц** сохранили количества строк и контрольные суммы полного содержимого:
  control_state, instrument_state, source_execution, source_execution_alias,
  incoming_receipt, copy_intent, broker_fill, mirror_position, mirror_trade_receipt,
  holding_allocation, owner_credential. Значения строк не выводились.
- HTTP через рабочий frontend: `/` и `/api/csrf` — 200; анонимные `/api/status`
  и `/api/notifications` — 401. CSRF сохраняет поля headerName/parameterName/token.
- Flyway: схема актуальна, миграции не требуются; ошибок запуска в логе нет.
  Тома данных, backup и USB bind сохранены. Backup-код, настройки и архивы
  не менялись; ручные backup-операции не запускались.

Проект: [http://127.0.0.1:8086](http://127.0.0.1:8086).
После пересоздания backend нужен новый вход; новая версия AlgorithmVersion
требует штатной повторной shadow-квалификации BUY/SELL. Торговые команды и
live-приёмка в рабочем приложении не выполнялись.

Образ app: `sha256:ab1ed4c75db65618067b3c211dd49f65de7c35a1b002d271f112107ce602998b`.
SHA-256 контейнерного JAR: `da1ed545ddc91553c8cd23367936d51bde61b9787368acade006cd85951c7fe5`.
Предыдущие образы сохранены тегами `orbita-app:before-control-domain-20261129`
и `orbita-frontend:before-control-domain-20261129`.

Доказательства: `.scratch/control-domain/deployment/` — build.log, smoke.log,
start.log, startup.log, before.json, artifact.json, runtime.json, http.json,
data-before.json и data-after.json. Изолированный отчёт:
`.scratch/deployment-split/orbita-split-check-6539766eafb6/summary.json`.
