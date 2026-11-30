# Доменные CopyIntent и MirrorPosition без JPA — 29.11.2026

Продолжение этапа 5. Область: намерение повторения и позиция счёта повторения.
API, бизнес-правила, схема БД и границы транзакций сохраняются. Backup не изменён.
По следующей команде владельца рабочие контейнеры обновлены 29.11.2026;
результаты приведены ниже. Живая торговая приёмка NOT_RUN.

## Реализация

`CopyIntent` и `MirrorPosition` больше не содержат ORM-аннотаций и технического
version. Идентификаторы намерения/инструмента остаются в предметной модели.
В `copy.persistence` добавлены `CopyIntentEntity` и `MirrorPositionEntity`:
имена сущностей JPQL, таблицы, nullable, precision/scale, id и `@Version`
сохранены. Миграции и зависимости не менялись.

Как в control, entity владеет доменным объектом и использует property access.
При создании оборачивается исходный экземпляр, поэтому последующие изменения
в том же сценарии видны dirty checking. При повторном чтении через разные
репозитории возвращается тот же доменный объект текущего persistence context.
Дополнительных транзакций, merge, listeners и commit-hooks нет.

Адаптированы семь репозиториев: Copy, Trading, Reconciliation, PositionRecovery,
ManualReconciliation, Acceptance и OrderEvidence. Сохранены тексты запросов,
параметры, сортировки, лимиты, PESSIMISTIC_WRITE и точки flush. Маппинг списков
возвращает изменяемые списки, необходимые алгоритму восстановления циклов.
Технические entity не выходят через порты; прочие модели copy пока остаются JPA.

Фабрика CopyIntent принимает обычный record Execution вместо SourceExecutionEntity.
PositionRecoveryService преобразует исходное исполнение в эти данные на границе
сценария. Расчёт первоначального BUY-резерва, уменьшение резерва после исполнения,
проверка положительного числа лотов и внешние View/HTTP DTO сохранены.
Вложенные View и их существующие JSON-аннотации остаются для совместимости API;
это изменение отделяет ORM, а не завершает очистку всех представлений.

Обе модели, вложенный Execution и новые entity включены в AlgorithmVersion.
Архитектурные тесты проверяют отсутствие ORM/persistence-зависимостей у моделей.
Порядок SEND_STARTED/CANCEL_STARTED до внешнего вызова, REQUIRES_NEW приёма
свидетельств и протокол кандидатов капитала ADR-0002 не меняются.

## Проверки

Полный `spotless:check verify`: **BUILD SUCCESS**, exit code 0,
29.11.2026 в 20:46:52 +05:00, длительность 12:58. Фильтров и skip-флагов нет.

| Проверка | Результат |
| --- | --- |
| Совместимость demo/Flyway | PASS, schema 21 |
| Окружение | PASS, JDK 25.0.1, Maven 3.10.0 offline, Docker Engine 29.9.3 |
| Целевой прогон | PASS, 87 unit/контрактных + 94 интеграционных |
| Полный Surefire | PASS, 309 тестов в 24 классах |
| Полный Failsafe | PASS, 296 тестов в 24 классах |
| Failures / errors / skipped / flaky | 0 / 0 / 0 / 0 в обоих наборах |
| Spotless, git diff --check, локальные ссылки | PASS |
| Рабочее развёртывание / живая торговля | PASS (отдельный шаг ниже) / NOT_RUN |

Итого **605 тестов**. В полном наборе прошли CopyDomainIT (4), CopyLifecycleIT (90),
CapitalTimingIT (24), CommitRecoveryIT (15), OrderEvidenceIT (41),
OrderEvidenceRestartIT (12), HTTP-контракты и эксплуатационные регрессии.
Существующие backup-тесты выполнялись без изменения их исходников на изолированных
данных. Рабочие контейнеры, данные владельца и архивы не изменялись.

Boot JAR: `.scratch/copy-domain/maven/orbita-0.0.1-SNAPSHOT.jar`,
SHA-256 `7ff5d75315f7881a927ef26f664fdc0b4b0cdf47629ef4ba2316d879513b0148`.
Логи: `targeted.log`, `verify.log`; сводка XML: `test-summary.json`;
исходные отчёты: `maven/surefire-reports`, `maven/failsafe-reports` в каталоге
доказательств. После будущего обновления образов потребуется штатная повторная
shadow-квалификация для нового AlgorithmVersion; автоматическая приёмка не выполнялась.

Новые unit-тесты без Spring/БД проверяют создание намерения, положительные лоты,
сохранение приоритета, вычисление BUY-резерва и отказ от освобождения недоказанного
старого резерва. PostgreSQL-тесты проверяют:

- round-trip всех полей намерения и позиции, включая точные числа, UUID,
  timestamps, возврат nullable-значений в null;
- identity между адаптерами после persist, изменения после persist и query flush;
- сохранение изменяемости списка восстановления;
- увеличение версий после commit, общий rollback двух моделей и новых строк;
- блокирование конкурентной транзакции на intent/position до commit первой.

Строковые литералы запросов/параметров всех восьми существующих copy-адаптеров
сравнены с локальным снимком до изменения: PASS. SourceFeed не требовал изменений.
Доказательства — `.scratch/copy-domain/`.

Перед реализацией через Context7 resolve/query проверен
[property access Hibernate 7.4.13](https://github.com/hibernate/hibernate-orm/blob/7.4.13/documentation/src/main/asciidoc/userguide/chapters/domain/access.adoc),
соответствующий Hibernate 7.4.13.Final проекта.

Связанные документы: [план](architecture-transition.md),
[архитектура](../architecture/application.md), [проверки](checks.md).

## Пересборка и обновление контейнеров

Выполнено 29.11.2026 по отдельной команде владельца. Новый backend успешно
запущен в **20:50:28 +05:00**. Образы app/frontend/db пересобраны; в рабочем
стеке пересоздан только app. PostgreSQL и frontend не перезапускались.

- Изолированный проект `orbita-split-check-e683bd1bc120`: **PASS**, восемь групп
  проверок — публикация порта, frontend/заголовки, защита API и CSRF,
  login/read/control DTO, SSE и отзыв сессий, logout, состав backend и замена
  backend с сохранением БД и proxy. Временные ресурсы удалены, `cleanup=true`.
- **291 ru.orbita class-файл** контейнерного JAR побайтно совпал с локальной
  сборкой, прошедшей 605 тестов. Исходники после verify не менялись; полный набор
  повторно не запускался. Штатная Docker-упаковка использует skipTests;
  доказательство проверки — полный verify выше и совпадение исполняемых классов.
- App running, frontend/db running и healthy. Идентификатор и StartedAt БД
  сохранены. Mounts и хеши окружения всех трёх сервисов совпали до/после.
- Количества строк и контрольные суммы полного содержимого **11 таблиц** совпали:
  copy_intent, mirror_position, source_execution, source_execution_alias,
  incoming_receipt, broker_fill, mirror_trade_receipt, holding_allocation,
  owner_credential, control_state, instrument_state. Значения строк не выводились.
- Рабочие HTTP-проверки: `/` и `/api/csrf` — 200; анонимные `/api/status`
  и `/api/notifications` — 401. Поля CSRF headerName/parameterName/token сохранены.
- Flyway: схема актуальна, миграции не требуются. Ошибок запуска в логе нет.
  Тома БД, backup и USB bind сохранены; backup-код, настройки и архивы не менялись,
  ручные backup-операции не запускались.

Проект: [http://127.0.0.1:8086](http://127.0.0.1:8086).
После пересоздания backend нужен новый вход; новая версия AlgorithmVersion
требует штатной повторной shadow-квалификации BUY/SELL. Торговые команды и
live-приёмка в рабочем приложении не выполнялись.

Образ app: `sha256:717cb09c4147da2caf68db13f06cec6618f14cd770f5991dbe56803d0eb774f4`.
SHA-256 контейнерного JAR: `b334a8254aaef1205d3bb79aeab092da37efcd884047966725e6c99901080a6b`.
Предыдущие образы сохранены тегами `orbita-app:before-copy-domain-20261129` и
`orbita-frontend:before-copy-domain-20261129`.

Доказательства: `.scratch/copy-domain/deployment/` — build.log, smoke.log,
start.log, startup.log, before.json, artifact.json, runtime.json, http.json,
data-before.json и data-after.json. Изолированный отчёт:
`.scratch/deployment-split/orbita-split-check-e683bd1bc120/summary.json`.
