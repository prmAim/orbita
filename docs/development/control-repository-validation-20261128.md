# Этап 5: Repository/DAO управления и кандидатов коэффициента

Дата: 28 ноября 2026 года. Первая часть [этапа 5](architecture-transition.md).
Изменение ограничено ControlService, CapitalCandidateService и непосредственно
связанными репозиториями, отпечатком алгоритма и проверками.

## Границы и сохранённое поведение

ControlService использует ControlRepository с JpaControlRepository в
`control.persistence`. В адаптер перенесены EntityManager, pessimistic locks,
JPQL/native queries и создание JournalEntry. Правила управления, допуска,
паузы и принятия коэффициента остаются в сервисе.

CapitalCandidateService использует CapitalCandidateRepository с
JdbcCapitalCandidateRepository. Порт принимает типизированные Candidate,
Values и Confirmation, возвращает Optional принятого значения и число
условно изменённых строк. В сервисе остаются точный Rational, processId,
проверка временного окна и формирование Receipt после подтверждения commit.
Преобразование Instant в JDBC Timestamp и раздельные секунды/наносекунды
скрыто в адаптере. Точность и nullable-поля сохранены.

HTTP DTO, публичные Status/Gate/Attempt/Receipt/Values, схема и версии
зависимостей не меняются. Рестарт и markRestored сохраняют прежние сценарии;
это перенос их обращений к журналу, без изменений реализации backup.

Промежуточная граница этого шага: ControlRepository возвращает существующие
управляемые JPA-сущности ControlState и InstrumentState. Dirty checking,
identity map и автоматический flush сохранены. Они используются только внутри
транзакции и не выдаются через HTTP. Отделение сущностей от доменного ядра
остаётся незавершённой частью этапа 5; текущая граница не объявляется полностью
независимой от ORM моделью. Остальное торговое ядро пока не рефакторилось.

## Транзакции и запросы

| Сценарий | Сохранённое свойство |
| --- | --- |
| Команды управления | TransactionTemplate сервиса; блокировка singleton PESSIMISTIC_WRITE с прежним timeout hint 5000; dirty checking и журнал в одной транзакции. |
| Инструменты | Сначала блокировка singleton, затем инструмента; отсутствие строки обрабатывается созданием сущности под общей блокировкой. Порядок instrumentId сохранён. |
| Чтение брокерского капитала | Выполняется до общей блокировки принятия; сетевые запросы не перенесены в репозиторий. |
| Запись кандидата | Собственный REQUIRES_NEW в сервисе. Числа фиксируются как UNACCEPTED; действующая ссылка не меняется. |
| Квитанция commit | Считывается после возврата TransactionTemplate.execute; flush и вызов insert не заменяют успешный commit. |
| Принятие | Общая блокировка управления удерживается при записи, проверке и принятии; qualify и activeCapitalCandidateId фиксируются одной внешней JPA/JDBC-транзакцией. |
| Откат принятия | Внешний rollback откатывает QUALIFIED и указатель; ранее зафиксированный UNACCEPTED сохраняется. |
| Ошибки и восстановление | Условия id/generation/processId/status, отклонение pending и очистка прерванной попытки сохранены. |
| Дедупликация ошибки пересчёта | MAX(id) по-прежнему выполняется native query через EntityManager, сохраняя auto-flush перед определением границы журнала; проверка префикса текста остаётся в сервисе. |

Основание — [ADR-0002](../adr/0002-timed-capital-candidates.md). По документации
Spring Framework 7.0, полученной через Context7 (выдана версия 7.0.5),
[JdbcTemplate участвует в транзакции через DataSourceUtils](https://github.com/spring-projects/spring-framework/blob/v7.0.5/framework-docs/modules/ROOT/pages/data-access/jdbc/connections.adoc),
а [REQUIRES_NEW использует отдельную физическую транзакцию](https://github.com/spring-projects/spring-framework/blob/v7.0.5/framework-docs/modules/ROOT/pages/data-access/transaction/declarative/tx-propagation.adoc).
Новые менеджеры транзакций и транзакционные аннотации адаптеров не добавлены.

Запросы переносятся без смены реализации: JPA остаётся JPA, JDBC остаётся JDBC.
Точное разделение durable numeric write и принятия сохраняется; оно не означает,
что любое сохранение числа требует прямого SQL. Возможная смена технологии
должна отдельно доказать те же commit, flush, блокировки и условия принятия.

AlgorithmVersion теперь включает оба новых порта, оба адаптера и их вложенные
типы. Иначе последующее изменение перенесённого SQL не меняло бы отпечаток
алгоритма. После будущей установки новой сборки прежняя теневая квалификация
перестанет совпадать с текущей версией — штатная защита сохранена.

## Проверки

Preflight подтвердил JDK 25.0.1, Maven 3.10.0 и Docker Engine 29.9.3;
проверка совместимости демонстрационных данных прошла для схемы 21.
Сопоставлены 4 уникальных SQL/JPQL-запроса ControlService и 6 запросов
CapitalCandidateService: текст не изменён. После освобождения места владельцем
запущен штатный `spotless:check verify`; тесты и упаковка не пропускаются.

| Проверка | Результат |
| --- | --- |
| Spotless и целевые unit/контрактные тесты | PASS: RepositoryBoundaryTest 16, AlgorithmVersionTest 4, HttpDtoContractTest 20 |
| Целевые PostgreSQL-тесты | PASS: ControlRepositoryTransactionsIT 2, AbandonedCapitalIT 4, CapitalTimingIT 24, CommitRecoveryIT 15 |
| Целевой verify | Exit code 0, 40 unit/контрактных + 45 интеграционных, failures/errors/skipped = 0 |
| Полный spotless:check verify | PASS: 260 unit/контрактных тестов в 22 классах и 283 интеграционных в 23 классах |
| Упаковка исполняемого Boot JAR | PASS |
| Итоговый diff и локальные ссылки документации | PASS |

Полный запуск завершён 28 ноября в 23:14:42 +05:00 за 13:01, exit code 0.
Surefire/Failsafe XML подтверждают failures/errors/skipped/flakes = 0.
Результаты — `test-summary.json`, логи — `targeted.log`, `verify-final.log`,
проверка неизменности запросов — `sql-parity.log`. Исполняемый JAR сохранён
в `.scratch/control-repositories/maven/orbita-0.0.1-SNAPSHOT.jar`.

Команды выполнялись кэшированным Maven с `--offline --batch-mode --no-transfer-progress`,
`-f backend/pom.xml`, отдельным `-Dorbita.build.directory=<workspace>/.scratch/control-repositories/maven`.
В целевом запуске использовались `-Dtest=RepositoryBoundaryTest,HttpDtoContractTest,AlgorithmVersionTest`
и `-Dit.test=ControlRepositoryTransactionsIT,CapitalTimingIT,AbandonedCapitalIT,CommitRecoveryIT`.
Полный запуск не содержит фильтров тестов или skip-параметров и включает упаковку
исполняемого Boot JAR. Предложенный из-за нехватки места пропуск repackage не применялся.

Добавлены проверки общего rollback JPA-состояния, журнала и JDBC-outbox после
flush, независимого commit кандидата и атомарного отката qualify/указателя.
Архитектурная проверка расширена на два сервиса и два порта; она запрещает
прямые JDBC/JPA API и зависимости от адаптеров, но не доказывает независимость
сохраняемых сущностей от ORM. Отдельный тест изменяет ресурс байткода каждого
нового порта/адаптера и проверяет изменение AlgorithmVersion.

Существующие CapitalTimingIT, AbandonedCapitalIT, CommitRecoveryIT и
CopyLifecycleIT проверяют задержки/неопределённый исход commit, пятисекундное
окно, границу 02:00 МСК, общий порядок блокировок, остановку и восстановление.
HttpDtoContractTest сохраняет прежние эталонные ответы.

Локальные артефакты: `.scratch/control-repositories/`. На момент завершения
рефакторинга рабочие контейнеры не обновлялись; последующее развёртывание
по отдельной команде владельца описано ниже. Backup, его настройки и архивы
не изменены. Внешний брокер/Telegram и удалённый CI — NOT_RUN.
Прежние BackupLifecycleIT и RestoreStateIT выполнены в составе полного набора
без изменений, только на временных файлах и изолированных тестовых БД.

## Обновление рабочих контейнеров

28 ноября 2026 года выполнена Compose-сборка app/frontend/db. Прежние образы
сохранены как `orbita-app:before-stage5-part1-20261128` и
`orbita-frontend:before-stage5-part1-20261128`. Продуктовый код после успешного
полного `verify` с 260 unit/контрактными и 283 интеграционными тестами не менялся.

Готовые образы прошли `tools/check_split_deployment.py --backend-image orbita-app:latest --frontend-image orbita-frontend:latest`.
Изолированный проект `orbita-split-check-ee4acfb2038d` подтвердил все восемь
групп проверок: публикацию порта только frontend, статику/MIME/защитные заголовки,
защиту API и CSRF, вход/сессию/чтение API/управляющую команду, SSE и отзыв
сессии, выход, состав backend и сохранение тестовой БД при замене backend.
`passed=true`, `cleanup=true`: временные контейнеры и тома удалены сценарием.

Все 270 class-файлов приложения `ru.orbita` внутри контейнерного JAR побайтово
совпали с локально скомпилированными классами, прошедшими полный Maven-набор.
JAR SHA-256: `b191719b5f2592d07378989bb12d0256281d173e1cc9df5d8670fe056a4c070f`.
App-образ: `sha256:d874763264581e79631171550436b8a5734f65832abacb5cf7a8400177472fc1`.

Команда рабочего обновления: `compose up -d --no-build --no-deps app frontend`
с прежними project/env/override. Пересоздан только app, неизменившийся frontend
оставлен работающим. PostgreSQL сохранил идентификатор контейнера и время запуска.
Том `orbita_database`, монтирования backend, включая `orbita_backups` и `/usb`,
сохранены. Контрольные суммы переменных окружения всех трёх сервисов до/после
совпали; значения секретов в отчёт не записывались. Backup не изменён и вручную
не запускался. Flyway подтвердил актуальность схемы без новых миграций.

После обновления рабочий JAR совпал с проверенным на изолированном стенде.
Backend успешно запущен, ошибок ERROR в журнале запуска нет; frontend и БД
healthy. Через `http://127.0.0.1:8086` проверены `/` и `/api/csrf` (HTTP 200),
сохранение полей CSRF и защита `/api/status`, `/api/notifications` (HTTP 401 без
входа). Авторизованные сценарии проверены на изолированном стенде с тем же JAR;
торговые команды в рабочем приложении не выполнялись.

После замены backend нужен повторный вход. Новая версия AlgorithmVersion
требует повторной теневой квалификации покупки/продажи перед торговлей;
прежние записи квалификации не переписывались и автоматически не подтверждались.
Это штатная защита версии алгоритма, а не потеря данных.

Артефакты обновления: `.scratch/control-repositories/deployment/` —
`build.log`, `smoke.log`, `start.log`, `before.json`, `artifact.json`,
`runtime.json`, `http.json`, `startup-evidence.log`. Изолированный протокол и JAR:
`.scratch/deployment-split/orbita-split-check-ee4acfb2038d/`.
