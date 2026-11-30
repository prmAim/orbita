# Обновление контейнеров из main после PR #58 — 2026-11-30

## Версия и CI

Развёрнут `main` на commit `2b83d0874fdb8c5c3aa1b684fedd30d14b3fe77a`
после merge [PR #58](https://github.com/prmAim/orbita/pull/58).
Оба post-merge workflow для этого SHA завершились успешно до сборки:

- [Python checks — PASS](https://github.com/prmAim/orbita/actions/runs/46411268749).
- [Java and TypeScript checks — PASS](https://github.com/prmAim/orbita/actions/runs/46411268798).

Связанные материалы: [архитектурная задача #59](https://github.com/prmAim/orbita/issues/59),
[протокол завершения архитектуры](../development/architecture-completion-validation-20261130.md),
[эксплуатация локального приложения](../operations/local-application.md).

## Сборка и изолированная проверка — PASS

Образы `orbita-app:latest` и `orbita-frontend:latest` собраны из чистого `main`
штатным Compose. В backend JAR все 327 классов `ru/orbita` побайтово совпали
с локальной проверенной сборкой последнего HEAD PR; дерево исходников этого
HEAD совпадает с merge commit. SHA-256 JAR:
`ee181ba467d0f5acc84fa5c59845f9476b2baef74f88c3f61ed11bb2ed85117d`.
ID образа backend:
`sha256:2b0d1bf0f4605d714d8727a345c7a1b27449870f62fd6f2bb8465c84b1532f2e`.

`tools/check_split_deployment.py` проверил новые образы в отдельном проекте
`orbita-split-check-5efa79fd8fa9` с синтетической БД. Все восемь групп прошли:

1. Только frontend публикует порт хоста.
2. Модули frontend, MIME, защитные заголовки и индикатор перерасчёта.
3. Защита анонимных запросов и отказ без CSRF.
4. Вход, cookie сессии, API чтения и авторизованная команда с CSRF.
5. SSE без буферизации и отзыв сессии при блокировке пароля.
6. Выход инвалидирует доступ.
7. Backend не содержит frontend и серверных бинарников PostgreSQL;
   клиентские утилиты PostgreSQL сохранены.
8. Замена backend сохраняет БД и связь через proxy.

Изолированные ресурсы после проверки удалены штатным helper; рабочая БД
при этом не использовалась.

## Рабочее обновление — PASS

В проекте `orbita` выполнено `up -d --no-build --no-deps app frontend`
с `deploy/compose.yaml` и существующим локальным override внешних ресурсов.
Backend сообщил об успешном запуске 2026-11-30 в 16:54:32 +05:00.
Приложение доступно по адресу <http://127.0.0.1:8086>.

- Backend работает на проверенном новом образе; frontend и БД healthy.
- ID и время запуска контейнера БД не изменились; БД не пересоздавалась
  и не перезапускалась. Существующий том `orbita_database` сохранён.
- Подключения томов и хеши переменных окружения всех трёх сервисов совпали
  с состоянием до обновления. Значения секретов в отчёт не включаются.
- Контрольные суммы и количество строк совпали в 13 таблицах:
  `source_execution`, `source_execution_alias`, `incoming_receipt`,
  `copy_intent`, `broker_fill`, `shadow_check`, `mirror_position`,
  `mirror_trade_receipt`, `holding_allocation`, `owner_credential`,
  `control_state`, `instrument_state`, `broker_connectivity`.
- Префикс журнала, существовавший до обновления, сохранён без изменений.
  Обычные новые записи старта допускаются.
- Flyway проверил 19 миграций, текущая версия схемы V21; новые миграции
  не потребовались. В PostgreSQL обнаружен один idle LISTEN
  `orbita_access_changed`.
- HTTP: `/` и `/api/csrf` — 200; `/api/status` и `/api/notifications`
  без сессии — ожидаемый 401. Структура CSRF DTO сохранена.
- В проверенном журнале старта нет `ERROR` или `APPLICATION FAILED`.

Сохранены прежние образы для возможного отката:
`orbita-app:before-main-2b83d08-20261130` и
`orbita-frontend:before-main-2b83d08-20261130`.

Локальные доказательства (игнорируемые каталоги):
`.scratch/main-deploy-20261130/` и
`.scratch/deployment-split/orbita-split-check-5efa79fd8fa9/`.

## Границы проверки

Вход владельца на рабочей БД — **NOT_RUN**; пароль не менялся.
Авторизованные API, CSRF и SSE проверены на изолированном синтетическом стенде.
GUI-приёмка владельцем и реальные торговые операции — **NOT_RUN**.
Успешный запуск не является разрешением торговли и не заменяет штатную
квалификацию версии алгоритма; удаление неиспользуемой константы в PR #58
меняет байткод и может менять его fingerprint по существующим правилам.

Бизнес-правила, схема БД и конфигурация backup при этом обновлении не менялись.
Резервное копирование и восстановление не запускались; существующие настройки
и подключения backup сохранены. Этот отчёт не подтверждает работоспособность backup.
