# Доменные записи получения без JPA — 29.11.2026

Девятая часть этапа 5: IncomingReceipt и MirrorTradeReceipt отделены от JPA.
API, схема БД, алгоритмы сервисов и границы транзакций сохранены. Backup не изменён.
Развёртывание выполнено позднее по отдельной команде владельца, результаты ниже.
Живая торговая приёмка — NOT_RUN.

## Реализация

Доменные классы остаются в copy и больше не зависят от Jakarta Persistence.
Отображения перенесены в copy.persistence.IncomingReceiptEntity и
MirrorTradeReceiptEntity. Сохранены JPQL-имена IncomingReceipt/MirrorTradeReceipt,
таблицы incoming_receipt/mirror_trade_receipt, ключи, nullable и все поля.
Версий @Version у исходных сущностей не было; новые колонки не добавлялись.
Миграции, HTTP DTO и зависимости не менялись.

Как в предыдущих частях, entity владеет исходным доменным экземпляром,
а Hibernate использует property access. Изменения после persist участвуют
в dirty checking; чтения в одном persistence context возвращают тот же объект.
JpaCopyRepository, JpaSourceFeedRepository и JpaManualReconciliationRepository
преобразуют entity в domain внутри адаптера. Списки остаются изменяемыми.
Агрегатные запросы JpaPositionRecoveryRepository сохранены без изменений.

Оба пути удаления IncomingReceipt получают managed entity по прежнему id
в текущем persistence context. Явный flush остаётся только в
removeReceiptAndFlush; removeReceipt использует прежний момент flush/commit
вызывающей транзакции. Слияние записей получения и выбор раннего времени
остаются в CopyService, дедупликация — в существующих сервисах.
Новых транзакций, save/merge, listeners или commit-hooks нет.

Доменные и persistence-классы включены в AlgorithmVersion. После будущего
развёртывания потребуется штатная повторная shadow-квалификация BUY/SELL.
Архитектурная проверка запрещает ORM/JDBC/persistence-зависимости обеих моделей.

## Проверки

Предварительная проверка окружения и совместимости демонстрационных данных
со схемой 21 — PASS (JDK 25.0.1, Maven 3.10.0 offline, Docker 29.9.3).
Целевой прогон завершён 29.11.2026 в 21:21:12 +05:00: 96 unit/контрактных
и 4 PostgreSQL-теста, без ошибок и пропусков, BUILD SUCCESS.
Первоначальная неоднозначность вывода типов AssertJ в новом тесте устранена
до успешного прогона; производственная реализация при этом не менялась.
Полный `spotless:check verify` завершён 29.11.2026 в 21:33:58 +05:00:
**BUILD SUCCESS**, exit 0, длительность 12:32. Сборка выполнялась offline
в отдельном каталоге `.scratch/receipt-domain/maven`.

| Проверка | Результат |
| --- | --- |
| Полный Surefire: 25 классов | 324 теста, PASS |
| Полный Failsafe/PostgreSQL: 26 классов | 304 теста, PASS |
| Ошибки / падения / пропуски / flaky в XML | 0 / 0 / 0 / 0 |
| Spotless, git diff --check и локальные ссылки документации | PASS |
| Обновление рабочих контейнеров | PASS, отдельная проверка ниже |
| Живая торговая приёмка | NOT_RUN |

Итого **628 тестов**; целевые проверки входят в это число и повторно не
прибавляются. Логи — `.scratch/receipt-domain/targeted.log` и `verify.log`,
сводка XML — `.scratch/receipt-domain/test-summary.json`.
JAR — `.scratch/receipt-domain/maven/orbita-0.0.1-SNAPSHOT.jar`;
SHA-256: `abe3a1cfeeb7d3c84e4cd441e3fd5a57385dfcb80df2248dc17c399e08d0c17e`.

ReceiptDomainIT проверяет на PostgreSQL:

- round-trip всех полей, микросекундные timestamps и возврат nullable-полей в null;
- identity между Copy/SourceFeed, изменения после persist, query auto-flush
  для агрегатов восстановления и изменяемость списка;
- общий rollback обновлений обеих моделей и новых строк после flush;
- удаление с flush до замены с тем же id, rollback и успешный commit замены;
- rollback и commit удаления без явного flush в адаптере.

Существующие проверки HTTP-контрактов, жизненного цикла копирования,
сверки и восстановления прошли в полном verify. Рабочие данные не использовались.
Существующие тесты backup выполнены без изменений на изолированных данных;
рабочие настройки и архивы не затрагивались. При прогоне тестов рабочие
контейнеры не обновлялись.
Строковые литералы запросов/параметров Copy, SourceFeed, ManualReconciliation
и PositionRecovery сравнены с локальным снимком до изменений: PASS.
Локальные артефакты: `.scratch/receipt-domain/`.

Через Context7 resolve/query проверены
[property access](https://github.com/hibernate/hibernate-orm/blob/7.4.13/documentation/src/main/asciidoc/userguide/chapters/domain/access.adoc)
и [flush Hibernate 7.4.13](https://github.com/hibernate/hibernate-orm/blob/7.4.13/documentation/src/main/asciidoc/introduction/Interacting.adoc),
соответствующего Hibernate 7.4.13.Final проекта.

Остаток разделения JPA-моделей copy: BrokerFillEntity, ShadowCheck и
SourceExecutionAliasEntity/SourceExecutionAliasId. Это следующие отдельные части;
весь этап 5 ещё не закрыт.

Связанные документы: [план](architecture-transition.md),
[архитектура](../architecture/application.md), [проверки](checks.md).

## Пересборка и обновление контейнеров

Выполнено 29.11.2026 по отдельной команде владельца. Новый backend успешно
запущен в **21:40:03 +05:00**. Образы app/frontend/db пересобраны; в рабочем
стеке пересоздан только app. PostgreSQL и frontend не перезапускались.

- Изолированный проект `orbita-split-check-7f59f45658e1`: **PASS**, восемь групп
  проверок — публикация порта, frontend/заголовки, защита API и CSRF,
  login/read/control DTO, SSE и отзыв сессий, logout, состав backend и замена
  backend с сохранением БД и proxy. Временные ресурсы удалены, `cleanup=true`.
- **295 ru.orbita class-файлов** контейнерного JAR побайтно совпали с локальной
  сборкой, прошедшей 628 тестов. Исходники после verify не менялись; полный набор
  повторно не запускался. Штатная Docker-упаковка использует skipTests;
  доказательство проверки — полный verify выше и совпадение исполняемых классов.
- App running, frontend/db running и healthy. Идентификатор и StartedAt БД
  сохранены. Mounts и хеши окружения всех трёх сервисов совпали до/после.
- Количества строк и контрольные суммы полного содержимого **11 таблиц** совпали:
  incoming_receipt, mirror_trade_receipt, source_execution, source_execution_alias,
  copy_intent, broker_fill, mirror_position, holding_allocation, owner_credential,
  control_state, instrument_state. Значения строк не выводились.
- Первый запрос `/api/csrf` во время старта backend получил 502. После записи
  Started OrbitaApplication повторная проверка прошла: `/` и `/api/csrf` — 200;
  анонимные `/api/status` и `/api/notifications` — 401. Поля CSRF сохранены.
- Flyway: схема 21 актуальна, миграции не требуются. Ошибок запуска в логе нет.
  Тома БД, backup и USB bind сохранены; backup-код, настройки и архивы не менялись,
  ручные backup-операции не запускались.

Проект: [http://127.0.0.1:8086](http://127.0.0.1:8086).
После пересоздания backend нужен новый вход; новый AlgorithmVersion требует
штатной повторной shadow-квалификации BUY/SELL. Торговые команды и live-приёмка
в рабочем приложении не выполнялись.

Образ app: `sha256:b6620d33c989c8974dffd31b2abe8c596bed0d6510da79d5c5bd6c4c969bc192`.
SHA-256 контейнерного JAR: `71df5a573a80b9458268915836f7dcac25be6944cef4b1a21832638b1cf3204e`.
Предыдущие образы сохранены тегами `orbita-app:before-receipt-domain-20261129`
и `orbita-frontend:before-receipt-domain-20261129`.

Доказательства: `.scratch/receipt-domain/deployment/` — build.log, smoke.log,
start.log, startup.log, before.json, artifact.json, runtime.json, http.json,
data-before.json и data-after.json. Изолированный отчёт:
`.scratch/deployment-split/orbita-split-check-7f59f45658e1/summary.json`.
