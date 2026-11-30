# Завершение отделения моделей copy от JPA — 29.11.2026

Десятая и одиннадцатая части этапа 5 выполнены последовательно по команде
владельца продолжать до завершения оставшихся классов. API, схема БД,
бизнес-алгоритмы и границы транзакций сохраняются. Backup не изменён.
Рабочее развёртывание выполнено позднее по отдельной команде владельца,
результаты ниже. Живая торговая приёмка — NOT_RUN.

## Десятая часть: исполнения брокера и теневые проверки

- `copy.BrokerFillEntity` заменён доменным `copy.BrokerFill` и отображением
  `copy.persistence.BrokerFillEntity`. Старое имя JPQL BrokerFillEntity сохранено.
- `ShadowCheck` остаётся доменным объектом с прежним View; отображение находится
  в `copy.persistence.ShadowCheckEntity`, имя JPQL ShadowCheck сохранено.
- JpaTradingRepository и JpaAcceptanceRepository возвращают доменные объекты.
  Сохраняются identity, dirty checking изменений после persist, query auto-flush,
  изменяемость списков, сортировки и лимиты. Алгоритм TradingService изменён
  только в ссылках на переименованный тип. ShadowCheckResponse не менялся.
- Сохранены broker_fill, shadow_check, nullable, precision/scale (38/9 и 150/100),
  внешние ключи и уникальность intent/trade. Версии @Version не добавлялись.

Целевой прогон этой части: BUILD SUCCESS 29.11.2026 в 21:47:34 +05:00,
102 unit/контрактных теста и 3 PostgreSQL-теста FillShadowDomainIT, без ошибок
и пропусков. Проверены все поля, точность чисел, nullable-свидетельства,
identity, aggregate auto-flush, общий rollback и отклонение дубликата intent/trade.

## Одиннадцатая часть: alias и составной ключ

- Доменная модель — `SourceExecutionAlias`, доменный ключ —
  `SourceExecutionAliasId` без JPA-аннотаций, с прежними equals/hashCode.
- ORM-классы — `copy.persistence.SourceExecutionAliasEntity` и
  `SourceExecutionAliasKey`. Последний — отдельный Serializable @Embeddable
  с явным FIELD access, публичным пустым конструктором и equals/hashCode по
  accountId/aliasTradeId. Преобразование ключа выполняется внутри адаптера.
- Сохранены JPQL-имя SourceExecutionAliasEntity и путь id.accountId,
  таблица source_execution_alias, колонки составного ключа, длина fingerprint,
  ограничения и FK с ON DELETE CASCADE. Миграции не менялись.
- В CopyService и CopyRepository обновлены только ссылки на доменный тип;
  алгоритмы сопоставления, конфликтов, дедупликации и слияния сохранены.

AliasDomainIT проверяет составной ключ, одинаковый alias trade на разных счетах,
identity и post-persist изменения, общий rollback, отклонение дубликата ключа,
каскадное удаление и откат вместе с исходным исполнением. AliasDomainTest
проверяет равенство и использование доменного ключа в HashMap без Spring/БД.
CopyLifecycleIT покрывает существующие сценарии alias и восстановления.

Целевой прогон второй части: BUILD SUCCESS 29.11.2026 в 21:51:00 +05:00,
110 unit/контрактных и 94 интеграционных теста (4 AliasDomainIT и
90 CopyLifecycleIT), без ошибок и пропусков.

## Итоговые границы и проверки

Полный `spotless:check verify` завершён 29.11.2026 в 22:04:32 +05:00:
**BUILD SUCCESS**, exit 0, длительность 13:18. Предварительные проверки схемы 21
и окружения — PASS; использованы JDK 25.0.1, Maven 3.10.0 offline и Docker 29.9.3.
Отдельный каталог сборки — `.scratch/final-copy-domain/maven`.

| Проверка | Результат |
| --- | --- |
| Полный Surefire: 26 классов | 338 тестов, PASS |
| Полный Failsafe/PostgreSQL: 28 классов | 311 тестов, PASS |
| Ошибки / падения / пропуски / flaky в XML | 0 / 0 / 0 / 0 |
| Spotless, git diff --check, локальные ссылки документации | PASS |
| Обновление рабочих контейнеров | PASS, отдельная проверка ниже |
| Живая торговая приёмка | NOT_RUN |

Итого **649 тестов**. Целевые прогоны входят в итоговый набор и повторно
не прибавляются. Логи — fill-shadow.log, alias.log, verify.log; сводка XML —
test-summary.json в `.scratch/final-copy-domain/`.
JAR — `.scratch/final-copy-domain/maven/orbita-0.0.1-SNAPSHOT.jar`;
SHA-256: `2ebf40ba8d63c12e555cbcce21173f7e8856f32e53d3ab2998c3f44a62e23d6c`.
Существующие тесты backup выполнены без изменений на изолированных данных;
рабочие данные, настройки и архивы не затрагивались. Во время тестов рабочие
контейнеры не обновлялись.

В корневом пакете copy больше нет JPA-моделей. Автоматическая проверка
сканирует все производственные class-файлы этого пакета и запрещает JPA,
Hibernate, JDBC и copy.persistence. Она дополняет проверки отдельных классов.
Все восемь новых/отделённых доменных и persistence-типов включены в
AlgorithmVersion; после будущей поставки нужна повторная shadow-квалификация.

Строковые литералы запросов/параметров всех copy-адаптеров сравнены с локальным
снимком до изменений: PASS. Новых транзакций, save/merge, listeners,
commit-hooks и кэшей нет. Схема и зависимости не менялись.

Документация Hibernate 7.4.13 получена через Context7 resolve/query:
[доступ к свойствам](https://github.com/hibernate/hibernate-orm/blob/7.4.13/documentation/src/main/asciidoc/introduction/Entities.adoc)
и [составные ключи](https://github.com/hibernate/hibernate-orm/blob/7.4.13/documentation/src/main/asciidoc/userguide/chapters/domain/identifiers.adoc).

Отделение перечисленных JPA-моделей copy завершено. Это не означает закрытия
всего этапа 5: остаётся итоговая проверка размещения доменных правил в сервисах
и критериев этапа. Этап 6 охватывает общие архитектурные ограничения проекта,
CI и эксплуатационную документацию; здесь добавлена только проверка границы copy.

Доказательства: `.scratch/final-copy-domain/`. Связанные документы:
[план](architecture-transition.md), [архитектура](../architecture/application.md),
[проверки](checks.md).

## Пересборка и обновление контейнеров

Выполнено 29.11.2026 по отдельной команде владельца. Новый backend успешно
запущен в **22:08:49 +05:00**. Образы app/frontend/db пересобраны; в рабочем
стеке пересоздан только app. PostgreSQL и frontend не перезапускались.

- Изолированный проект `orbita-split-check-3bc9a3b47d81`: **PASS**, восемь групп
  проверок — публикация порта, frontend/заголовки, защита API и CSRF,
  login/read/control DTO, SSE и отзыв сессий, logout, состав backend и замена
  backend с сохранением БД и proxy. Временные ресурсы удалены, `cleanup=true`.
- **299 ru.orbita class-файлов** контейнерного JAR побайтно совпали с локальной
  сборкой, прошедшей 649 тестов. Исходники после verify не менялись; полный набор
  повторно не запускался. Штатная Docker-упаковка использует skipTests;
  доказательство проверки — полный verify выше и совпадение исполняемых классов.
- App running, frontend/db running и healthy. Идентификатор и StartedAt БД
  сохранены. Mounts и хеши окружения всех трёх сервисов совпали до/после.
- Количества строк и контрольные суммы полного содержимого **12 таблиц** совпали:
  broker_fill, shadow_check, source_execution_alias, source_execution,
  incoming_receipt, copy_intent, mirror_position, mirror_trade_receipt,
  holding_allocation, owner_credential, control_state, instrument_state.
  Значения строк не выводились.
- Рабочие HTTP-проверки: `/` и `/api/csrf` — 200; анонимные `/api/status`
  и `/api/notifications` — 401. Поля CSRF headerName/parameterName/token сохранены.
- Flyway: схема 21 актуальна, миграции не требуются. Ошибок запуска в логе нет.
  Тома БД, backup и USB bind сохранены; backup-код, настройки и архивы не менялись,
  ручные backup-операции не запускались.

Проект: [http://127.0.0.1:8086](http://127.0.0.1:8086).
После пересоздания backend нужен новый вход; новый AlgorithmVersion требует
штатной повторной shadow-квалификации BUY/SELL. Торговые команды и live-приёмка
в рабочем приложении не выполнялись.

Образ app: `sha256:06ac1e8a265dac6cbef3be8876d159fa32629cfef3e0a93c2d42069af78b8282`.
SHA-256 контейнерного JAR: `05bf7efd8257003fb52d89575ca065008f86bb101543c5054f1bd5af1ee0bd8e`.
Предыдущие образы сохранены тегами `orbita-app:before-final-copy-domain-20261129`
и `orbita-frontend:before-final-copy-domain-20261129`.

Доказательства: `.scratch/final-copy-domain/deployment/` — build.log, smoke.log,
start.log, startup.log, before.json, artifact.json, runtime.json, http.json,
data-before.json и data-after.json. Изолированный отчёт:
`.scratch/deployment-split/orbita-split-check-3bc9a3b47d81/summary.json`.
