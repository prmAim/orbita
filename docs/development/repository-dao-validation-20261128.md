# Repository/DAO: account и operations — 28 ноября 2026

## Объём и состояние

Первая часть этапа 4 [плана](architecture-transition.md) реализована и развёрнута:
доступ к данным AccountReadService, AccountProjection и MigrationService выделен
за интерфейсы репозиториев. Базовый коммит —
`f9fd23a0d25f08b6ba8665b1d6f5ba8d5b1ab2ad`; проверено грязное рабочее дерево,
включающее ранее реализованные разделение поставки и DTO. Сам SHA не описывает
весь проверяемый diff.

Предыдущие изменения пользователя сохранены. Новых миграций, библиотек и версий
стека нет. Контроллеры и Request/Response DTO на этом этапе не менялись.
После полного тестового прогона по отдельной команде владельца образы пересобраны
и рабочий backend обновлён. Интеграционные и авторизованные эксплуатационные
проверки выполнялись на отдельных БД. BackupService и настройки backup не
изменялись; операции с рабочими архивами вручную не выполнялись.

## Границы

| Порт | Адаптер | Ответственность |
| --- | --- | --- |
| `account.AccountReadRepository` | `account.persistence.JdbcAccountReadRepository` | Документы JSONB, пагинация и связи, freshness, revision, блокировка счёта, восстановление выбранного счёта |
| `account.AccountLedgerRepository` | `account.persistence.JdbcAccountLedgerRepository` | Типизированные локальные факты для проекции, журнал, отпечаток локальной ревизии |
| `operations.MigrationRepository` | `operations.persistence.JdbcMigrationRepository` | Допуск экспорта, граница и упорядоченный префикс журнала, запись и список проверок переноса |

Прежний AccountReadStore заменён интерфейсом и JDBC-адаптером. Общий JSON codec
вынесен в AccountDocumentCodec с прежним режимом BigDecimal. JDBC ResultSet,
Timestamp, мапперы строк и имена колонок принадлежат адаптерам. AccountProjection
работает с record-типами локальных фактов, сохраняя прежние вычисления.
JSONB-документы не переводились в новую схему: их Map-представление сохраняется
внутри модели чтения, за типизированной HTTP-границей DTO.

Репозитории не принимают произвольные SQL-строки от сервисов. Hash-протокол
migration остаётся в сервисе; callback репозитория передаёт типизированные записи
в порядке id, не выдавая наружу JDBC-ресурсы или ленивый Stream.

## Карта транзакций

| Сценарий | Сохранённая граница |
| --- | --- |
| Account refresh | Сначала выбор сохранённых ID и чтение брокера; затем `REPEATABLE READ`, advisory-lock по счёту, запись наблюдений/freshness, построение проекций и revision одним commit |
| Account page/exact/journal | `REPEATABLE READ`, блокировка счёта, необходимое обновление проекций, затем согласованное чтение |
| Account cash event | Блокировка счёта, сохранение согласованного/частичного наблюдения и freshness в общей транзакции |
| Конфликт account | Сервис сохраняет прежние максимум три попытки при ConcurrencyFailureException |
| Export manifest | Проверка допуска и независимое чтение исполнения до read-only `REPEATABLE READ`; граница и отпечаток журнала читаются из одного снимка |
| Compare manifest | Валидация и независимое чтение до снимка; сравнение в read-only снимке, запись результата после завершения снимка |

Новые адаптеры не добавляют `@Transactional`, `REQUIRES_NEW` или новый менеджер.
JdbcTemplate продолжает участвовать в транзакции сервисного TransactionTemplate
через общий DataSource и штатный JpaTransactionManager/Hibernate.
Перед реализацией это сверено через Context7 с документацией
[Spring JDBC connections](https://docs.spring.io/spring-framework/reference/data-access/jdbc/connections.html)
и [JPA transactions](https://docs.spring.io/spring-framework/reference/data-access/orm/jpa.html).

## SQL и сохранение поведения

Сверка исходников до переноса и трёх адаптеров подтвердила совпадение всех
**32 SQL-фрагментов** с нормализацией пробелов: отсутствующих или добавленных нет.
Фильтры, порядок, параметры, update/insert, структура JSONB и гранулярность
запросов сохранены. Это дополнение к тестам, не замена проверки поведения.

Специализированный PostgreSQL остаётся в адаптерах: advisory transaction lock,
JSONB containment/агрегация, условный upsert и прежнее вычисление revision.
Обычные чтения/записи, включая migration, пока также перенесены на прежнем JDBC.
Это промежуточный шаг согласованного плана, а не утверждение, что CRUD требует
native SQL. Выбор JPA/JPQL для подходящих операций — отдельное изменение.

## Проверки

Адресный `verify`: **27 unit/контрактных тестов и 29 интеграционных**,
failures/errors/skipped — **0**. Выполнены HttpDtoContractTest,
RepositoryBoundaryTest, MigrationJournalFingerprintTest, RepositoryTransactionsIT,
AccountReadIT, AccountLocalReadIT и MigrationVerificationIT.

Новые проверки подтверждают:

- совместный rollback документов account, revision, freshness и migration proof
  под реальным менеджером транзакций приложения;
- один `REPEATABLE READ` снимок для разных репозиториев при конкурентном commit;
- сериализацию одного счёта без блокировки другого и освобождение lock при commit;
- отсутствие зависимостей от JDBC/JPA и конкретных адаптеров у сервисов и портов;
- фиксированный SHA-256 журнала с прежним порядком полей, null-маркером,
  длиной UTF-8 и отличием null от пустой строки.

Полный `spotless:check verify` завершился **BUILD SUCCESS**, exit code 0:
**246 unit-тестов в 21 классе и 278 интеграционных тестов в 22 классах**.
Failures/errors/skipped — **0**, flakes — **0**. Итог сверён с XML
Surefire/Failsafe и `failsafe-summary.xml`. Продолжительность 11:57,
завершение — 28 ноября 2026 в 20:53:03 (Asia/Yekaterinburg).
Проверка demo schema 21, TypeScript typecheck, SQL parity и `git diff --check`
также прошли. Полный прогон включал существующие регрессии торгового ядра,
уведомлений, рестарта и доступа владельца; внешние сервисы использовались
только через имитаторы.

## Доказательства и дальнейший объём

Локальные игнорируемые артефакты: `.scratch/repository-dao/preflight.log`,
`targeted.log`, `verify-final.log`, `sql-parity.log`, `test-summary.json`, `maven/surefire-reports/`
и `maven/failsafe-reports/`. Воспроизведение — по [порядку проверок](checks.md)
с JDK 25, отдельным build-directory и штатным `spotless:check verify`.

Оставшаяся часть этапа 4: доступ к данным NotificationService,
BrokerConnectivityService и OwnerCredentials. Торговое ядро относится к этапу 5.
Живая торговля, внешняя доставка и новая реализация backup в этот объём не входят.

## Обновление рабочих контейнеров

28 ноября 2026 года штатная Compose-сборка frontend/app/db прошла успешно.
Сохранены прежние образы `orbita-app:before-dao-20261128` и
`orbita-frontend:before-dao-20261128`. Продуктовый код после успешного полного
`verify` не менялся.

Перед рабочим обновлением новые образы проверены
`tools/check_split_deployment.py --backend-image orbita-app:latest --frontend-image orbita-frontend:latest`.
Проект `orbita-split-check-490e0b708e15` прошёл все восемь групп проверок:
публикация порта только frontend; статика и защитные заголовки; защита анонимных
запросов; вход, сессия, CSRF, чтение API и управляющая команда; SSE и отзыв сессии;
выход; состав backend-образа; сохранение тестовой БД и связи через proxy при
пересоздании backend. Тестовые контейнеры и тома очищены самим сценарием.

Рабочая команда `compose up -d --no-build --no-deps app frontend` использовала
прежние project/env/override. Пересоздан только app: образ frontend не изменился,
поэтому Compose оставил его работающим. Контейнер PostgreSQL не пересоздавался:
его идентификатор до/после совпал. Том `orbita_database` сохранён; монтирования
backend, включая `orbita_backups` и `/usb`, совпали полностью. Совпадение SHA-256
упорядоченного списка переменных окружения подтверждает неизменность настроек
backend, включая backup, без сохранения значений секретов в отчёте.
Flyway подтвердил актуальность схемы: миграции не потребовались.

Новый рабочий app-образ:
`sha256:bbe4847a8efedadf6914a30e658513dd4575af355ce4b5a3088033452724a0ec`.
Хеш JAR внутри него совпал с проверенным на изолированном стенде:
`6fb5e2aa9498c1b0ced07d4a325c530014dd894fceea31f0c98e881d22086267`.
В JAR присутствуют три новых JDBC-адаптера; прежний `AccountReadStore` отсутствует.

После запуска frontend и PostgreSQL healthy, backend успешно запущен.
`http://127.0.0.1:8086/` и `/api/csrf` отвечают 200; CSRF содержит прежние поля
`parameterName`, `headerName`, `token`. `/api/status` без входа возвращает 401.
Авторизованные сценарии проверены на изолированном стенде с тем же JAR;
в рабочем приложении пароль владельца не менялся, торговые команды не выполнялись.
После пересоздания backend владельцу потребуется повторный вход.

Артефакты обновления: `.scratch/repository-dao/deployment/build.log`, `smoke.log`,
`start.log`, `runtime.json` (образы, хеш JAR, сохранение БД/настроек/монтирований),
`http.json` (статусы и имена полей без токена). Протокол изолированного стенда:
`.scratch/deployment-split/orbita-split-check-490e0b708e15/summary.json`.
