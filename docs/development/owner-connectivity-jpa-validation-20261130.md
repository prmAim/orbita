# JPA владельца и состояния связи, разделение SSE/LISTEN

Дата: 30 ноября 2026 года. Объём согласован владельцем после аудита SQL.
API, схема Flyway, публичные порты и транзакционные аннотации сервисов сохранены.
Backup, его настройки и реализация не изменялись. Первоначальные тесты используют
отдельные синтетические БД; последующее рабочее развёртывание описано отдельно.

## Изменения и оставшийся SQL

| Операция | Реализация | Сохраняемое свойство |
| --- | --- | --- |
| Чтение хеша/generation | Скалярные JPQL-запросы | Свежие значения без entity из persistence context |
| Блокировка/смена пароля | JPQL bulk update | Атомарное `generation+1`, время транзакции БД, nullable hash |
| Сигнал отзыва | JDBC `pg_notify` | Общий commit с паролем; rollback не доставляет событие |
| Чтение singleton связи | JPA `PESSIMISTIC_WRITE` | Блокировка строки до завершения внешней транзакции |
| Потеря/восстановление/сброс связи | JPQL bulk update | Парные поля обновляются одной командой; последующее чтение свежее |
| Чтение режима управления | Скалярный JPQL с COMMIT flush mode | Не сбрасывает ожидающие изменения ControlState |
| Журнал сброса связи | JPA persist/flush существующей JournalEntryEntity | Немедленная видимость JDBC и ошибка внутри сценария |
| Инициализация singleton | JDBC `INSERT ... ON CONFLICT DO NOTHING` | Конкурентное создание не прерывает транзакцию unique violation |
| Канал отзыва | JDBC LISTEN и PGConnection в web.persistence | Выделенное соединение, heartbeat, переподключение, закрытие |

`OwnerCredentialEntity` и `BrokerConnectivityEntity` находятся только в
persistence. `generation` не стал `@Version`. Репозиторий связи возвращает
неизменяемый снимок и detach-ит entity после чтения; это не освобождает блокировку
PostgreSQL. Никакого общего `clear()` persistence context не добавлено.
Явный flush журнала также сбрасывает ожидающие JPA-изменения той же транзакции;
отдельного commit или новой транзакции он не создаёт. Чтение режима и bulk
обновления, в отличие от записи журнала, не запускают auto-flush.

`AccessEvents` остаётся контроллером `/api/access-events`: события `ready` /
`connected`, `access-revoked` / `locked`, heartbeat-комментарий и проверка
generation сохранены. `AccessRevocationEvents` — порт без HTTP и JDBC,
`PostgresAccessRevocationEvents` — его инфраструктурная реализация.
Исключение контроллера из ArchitectureTest удалено, добавлена запрещённая
контрольная зависимость `AccessEvents -> PGConnection`.

## Карта транзакций

- `OwnerCredentials.lock/replace`: прежний `@Transactional`; JPQL update,
  чтение generation и JDBC notify используют общий JpaTransactionManager и
  DataSource. CLI по-прежнему сначала отдельно фиксирует блокировку.
- `BrokerConnectivityService`: прежний TransactionTemplate с участием во
  внешней транзакции. Блокировка singleton, очередь, журнал и состояние связи
  откатываются совместно; обёртка BrokerPersistenceFailure сохранена.
- LISTEN использует отдельное соединение; оно получает только зафиксированные
  сигналы. Переподключение не обещает воспроизведения пропущенных событий;
  новая SSE-подписка по-прежнему проверяет актуальную generation.

## Проверки

Предварительная проверка схемы 21, JDK 25.0.1, Maven 3.10.0 и Docker 29.9.3 — PASS.
Первый целевой прогон: 22 архитектурных теста и 26 интеграционных — PASS,
без ошибок и пропусков. После него добавлены отдельные проверки ожидания
блокировки до внешнего commit и переподключения/закрытия LISTEN.

Полный `spotless:check verify`: PASS, `BUILD SUCCESS`, 30 ноября 2026 года,
11:52:35 +05:00, длительность 12:26. Всего **723 теста**: 400 unit/контрактных
в 32 классах и 323 интеграционных в 29 классах; failures/errors/skipped/flaky — 0.
По сравнению с предыдущим полным прогоном добавлены девять интеграционных
проверок и одна отрицательная архитектурная проверка. Прежние тесты backup
вошли в общий набор без изменений и выполнялись только на синтетических данных;
это не приёмка или изменение замороженного backup.

Изолированный Compose-прогон `orbita-split-check-76bd4e1099eb`: PASS, все 8 групп;
стенд и его временные тома удалены штатной очисткой (`cleanup=true`). Проверены
раздельная поставка и порты, frontend/MIME/заголовки, анонимный доступ и CSRF,
login/API/команда управления, SSE и отзыв, logout, состав backend-образа и
замена backend с сохранением тестовой БД. Рабочие контейнеры не пересоздавались.
Все 316 классов `ru.orbita` в извлечённом JAR совпали побайтово с Maven-сборкой.

Локальные доказательства (игнорируемый `.scratch`, без секретов в протоколе):
`sql-finalization/verify.log`, `sql-finalization/packaged-classes.json`,
`deployment-split/orbita-split-check-76bd4e1099eb/summary.json` и `docker.log`.
Сравнение с исходниками перед работой подтвердило отсутствие изменений
OwnerCredentials, BrokerConnectivityService, миграций и backup. `git diff --check`
и проверка локальных ссылок обновлённой документации — PASS.

Добавленные регрессии проверяют атомарный конкурентный generation, свежесть
чтений, время БД, отсутствие notify до commit, общий rollback, единственное
уведомление при конкурентной потере связи, конкурентную инициализацию singleton,
блокировку до commit, режим управления без auto-flush и жизненный цикл LISTEN.
Существующие тесты проверяют login/401/CSRF/logout/SSE, сброс пароля,
восстановление связи, доставку уведомлений и ошибки сохранения.

На момент исходной проверки рабочее развёртывание не выполнялось; последующее
обновление по команде владельца описано ниже. Remote CI: NOT_RUN. Живая торговля
и приёмка backup не выполнялись. Переход остальных SQL-адаптеров не заявляется
завершённым.

## Рабочее развёртывание 30 ноября 2026 года

По отдельной команде владельца пересобраны образы app/frontend с прежними
Compose-параметрами и override существующих ресурсов. Перед началом все три
контейнера Orbita были остановлены. Существующий контейнер PostgreSQL запущен
через `docker start`, без пересоздания; затем обновлён app и запущен frontend
через `up -d --no-build --no-deps app frontend`. Frontend сохранил прежний
контейнер. Прежние образы сохранены тегами
`orbita-app:before-owner-connectivity-20261130` и
`orbita-frontend:before-owner-connectivity-20261130`.

- Backend image: `sha256:a343e5df77260876a5026c72b8886b20b48ad326891c41d9313f29f42309a0f3`.
- JAR SHA-256: `191e3e270e024a2aced70c3934773626804181b004c25609e0d888fd90391c2b`.
- Все 316 классов приложения в образе совпали с полной проверенной сборкой
  (723 теста); исходники приложения при развёртывании не менялись.
- Повторный изолированный стенд `orbita-split-check-557fb5402bf7` с готовыми
  образами: 8 групп PASS, штатная очистка PASS. Вход, CSRF, SSE-отзыв и logout
  проверены на синтетической БД без смены рабочего пароля.
- Рабочий backend сообщил `Started OrbitaApplication` в 12:03:13 +05:00.
  Все три контейнера запущены, frontend/db healthy; схема остаётся 21.
  SHA-256 JAR внутри работающего контейнера совпал с проверенным артефактом;
  в PostgreSQL подтверждено одно активное соединение `LISTEN orbita_access_changed`.
- Рабочий адрес: <http://127.0.0.1:8086>. `/` и `/api/csrf` — 200;
  `/api/status` и `/api/notifications` без входа — 401.
- Количества и контрольные суммы 13 таблиц, включая owner_credential,
  broker_connectivity и торговые данные, совпали до/после. Все прежние строки
  journal_entry до зафиксированной границы также сохранились без изменений.
- ID контейнера БД, источники и параметры монтирований всех сервисов и хеши
  их окружения сохранены. Настройки backup и его монтирования не изменены;
  команды создания/восстановления/удаления резервных копий не запускались.

Доказательства: `.scratch/sql-finalization/deployment/` (build/start/smoke логи,
artifact/runtime/http, data-before/after и journal-before/after), а также
`.scratch/deployment-split/orbita-split-check-557fb5402bf7/summary.json`.
Повторный вход реального владельца не выполнялся: его пароль не запрашивался
и не сбрасывался. После пересоздания backend потребуется войти заново.

## Документация библиотек

Перед реализацией запрошен Context7: Hibernate ORM 7.4.13, refresh/locking,
bulk updates и COMMIT flush mode; Spring JpaTransactionManager для совместного
JPA/JDBC-доступа. Для Spring 7.0.10 отдельная версия не индексирована, получена
текущая документация; совместимость проверяется тестами на зависимостях проекта.

- [Hibernate: persistence context и блокировки](https://github.com/hibernate/hibernate-orm/blob/7.4.13/documentation/src/main/asciidoc/introduction/Interacting.adoc).
- [Hibernate: flush modes](https://github.com/hibernate/hibernate-orm/blob/7.4.13/documentation/src/main/asciidoc/userguide/chapters/flushing/Flushing.adoc).
- [Spring: JpaTransactionManager](https://github.com/spring-projects/spring-framework/blob/main/spring-orm/src/main/java/org/springframework/orm/jpa/JpaTransactionManager.java).
