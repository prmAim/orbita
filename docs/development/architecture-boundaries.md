# Проверяемые архитектурные границы

Пакеты сохраняют предметную структуру; слой определяется назначением класса,
а не переносом всего приложения в общие каталоги controller/service/repository.
Решение — [ADR-0003](../adr/0003-deployment-and-application-boundaries.md).
Границы обязательны для будущих изменений согласно разделу «Обязательность
и порядок изменения» ADR. Требования связаны со
[спецификацией #10](https://github.com/prmAim/orbita/issues/10),
[Issue #59](https://github.com/prmAim/orbita/issues/59) и
[PR #58](https://github.com/prmAim/orbita/pull/58).

## Автоматические ограничения

`ArchitectureTest` обходит все production `.class` под `ru.orbita`, включая
вложенные классы, из фактического каталога сборки. Spring и БД не запускаются.
Class-File API JDK 25 читает ссылки на классы, дескрипторы и generic-сигнатуры
из constant pool. Проверяются также ссылки из аннотаций и тел методов.
Новые классы автоматически попадают в обход; список проверяемых файлов
не фиксируется вручную.

| Граница | Ограничение |
| --- | --- |
| Все классы вне persistence | Запрещены ORM/JDBC, драйвер PostgreSQL, Flyway и конкретные реализации persistence |
| Controller по имени или аннотации | Запрещено обращаться к Repository напрямую; HTTP делегирует сценарию |
| Application и порты Repository | Запрещена зависимость от HTTP API/DTO; сервис управляет сценарием и транзакцией |
| Домен copy, модели control, CapitalEvidenceRules, ExactRub и JournalEntry | Запрещены HTTP, Spring, ORM/JDBC, прикладные сервисы и репозитории |

Application включает `*Service`, `@Service`, DurableSourceFeedJournal,
OrderEvidenceJournal, AccountProjection, OwnerCredentials, RubValuation и
TimeAuthority. Корневые классы copy, кроме сценариев и портов, считаются
доменными. Новые доменные типы в других предметных модулях необходимо включать
в доменную классификацию теста; универсальный запрет ORM/JDBC действует и без этого.

`ArchitectureGuardTest` проверяет запрещённые и разрешённые зависимости,
новые/вложенные классы, точность исключений и разбор скомпилированной фикстуры
с generic, массивом, аннотацией и вызовом JDBC. Существующие
RepositoryBoundaryTest, DomainRulesBoundaryTest и HttpDtoContractTest сохранены.

## Узкие инфраструктурные разрешения

- `AlgorithmVersion` может ссылаться на классы persistence для отпечатка
  установленного алгоритма. Разрешение не снимает запрет прямых ORM/JDBC API.
- `AccessEvents` — HTTP/SSE-контроллер без доступа к БД. PostgreSQL LISTEN
  находится в `web.persistence.PostgresAccessRevocationEvents` за портом
  `AccessRevocationEvents`; отдельного исключения для контроллера больше нет.
- `SourceExecutionFeed` может распознавать только
  `jakarta.persistence.PersistenceException` в цепочке причин. Это сохраняет
  отказ при недостоверном сохранении свидетельства; EntityManager ему запрещён.
- `PostgresTimestampPrecision` — чистое преобразование точности времени без
  I/O; историческое имя пакета persistence не превращает его в адаптер БД.
- BackupService, BackupSettings и BackupWorker перечислены по точным именам
  как замороженная область. Исключение не действует на весь operations или на
  новые классы с похожими именами. Прежний BackupService.View в `/api/backups`
  сохранён; изменение backup остаётся отдельной задачей.

Ссылки, создаваемые только через reflection, динамический SQL или конфигурацию,
статическая проверка не доказывает. Разбор UTF-8 констант консервативен:
строковый литерал в формате дескриптора тоже может вызвать запрет. Это не повод
расширять исключение на весь пакет. Контракты HTTP и поведение транзакций
проверяются отдельными тестами и PostgreSQL-регрессиями.

## Запуск и CI

Из `backend/`, JDK 25:

```powershell
.\mvnw.cmd --batch-mode --no-transfer-progress -Dtest=ArchitectureTest,ArchitectureGuardTest,RepositoryBoundaryTest,DomainRulesBoundaryTest,HttpDtoContractTest spotless:check test
```

Полный `spotless:check verify` также включает эти тесты и интеграционные проверки.
Перед сборкой выполнить [предварительные проверки](checks.md); локально можно
использовать найденный offline Maven и отдельный `orbita.build.directory`.

В Java workflow отдельный job `architecture` выполняет быструю проверку без БД.
Итоговый `verify` требует его успешности вместе с frontend и deployment, затем
выполняет полный Maven verify. Для изменений только `docs/acceptance/*.md`
сохранён прежний облегчённый режим; архитектурные и CI-изменения запускают полный.
Изменение workflow локально не доказывает его успешный запуск на GitHub.
Результаты локальных тестов и изолированной поставки — в
[протоколе этапа 6](architecture-boundaries-validation-20261129.md).

Проверки поставки, обновление рабочих контейнеров и живая торговая приёмка —
разные этапы. Порядок безопасного обновления описан в
[эксплуатационной инструкции](../operations/local-application.md).
