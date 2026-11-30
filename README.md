# Orbita

Локальное приложение независимого пропорционального повторения исполненных
сделок между собственными счетами Т-Банка. Сервер: Java 25, Spring Boot 4.1.2,
PostgreSQL 17.11 и Hibernate. Интерфейс написан на TypeScript.

В репозитории находятся постоянный журнал, расчёт, управление режимами,
адаптер официального Invest API SDK 1.51, уведомления Telegram и резервное
копирование. Реальные счета и торговая приёмка пока не проверены. Допуск к
отправке требует подтверждённых данных счёта, комиссии, времени, теневой
проверки покупки и продажи и отдельного разрешения владельца.

Запуск в Docker, первоначальный пароль и восстановление описаны в
[инструкции приложения](docs/operations/local-application.md). Архитектура — в
[описании модулей](docs/architecture/application.md), доказательства сценариев —
в [матрице приёмки v0.147](docs/acceptance/scenarios-v0.147.md).
Решение о сессии веб-интерфейса: [ADR-0001](docs/adr/0001-local-web-session.md).
Принятая целевая архитектура раздельных frontend/backend/db и слоёв DTO/Repository:
[ADR-0003](docs/adr/0003-deployment-and-application-boundaries.md).
[Поэтапный план перехода](docs/development/architecture-transition.md) описывает
этапы изменений: поставка разделена на frontend, backend (`app`) и `db`;
DTO, Repository/DAO и доменные компоненты выделены; границы закреплены
автоматическими проверками. Backup остаётся вне перехода.
Разделы «Активы», «Инструменты» и «Операции» описаны в
[архитектуре панели](docs/architecture/panel-foundation.md); источники данных —
в [контракте SDK](docs/architecture/account-read.md) и
[модели чтения/HTTP](docs/architecture/account-read-model.md).
Результаты проверки интерфейса v0.149 — в
[отдельном отчёте](docs/acceptance/interface-v0.149.md), воспроизводимый
временный набор — в [сквозном сценарии](docs/acceptance/interface-preview.md).
Для проверки владельцем предусмотрен [чек-лист по всем вкладкам](docs/acceptance/manual-checklist-v0.149.md)
с контрольными значениями и местом для результатов и замечаний.
Полная [сверка R01–R127](docs/acceptance/requirements-audit-v0.149.md)
отделяет реализацию от покрытия тестами; [оставшиеся работы](docs/acceptance/remaining-work-v0.149.md)
перечислены с приоритетами и критериями завершения.

Существующие Python CLI для проверки AI-окружения и чтения исполнений
сохранены и устанавливаются отдельно через `uv`.

## Проверка подключения Python-инструментов

Из корня проекта после установки окружения:

```powershell
uv run --offline --no-sync orbita-check
uv run --offline --no-sync orbita-check --mode local
uv run --offline --no-sync orbita-check --mode live
```

- `offline`: граф и проверка данных с fake-моделью; без сети и ключей.
- `local`: fake-модель и сохранение/обратное чтение трассы в локальном Langfuse.
- `live`: один короткий платный запрос к `gpt-6-luna` через Responses API и трасса.

`--offline` ограничивает сеть менеджера uv, а не приложения: для `live` нужен
интернет. `--no-sync` использует готовую `.venv` без пересборки и не проверяет
её соответствие lockfile. После перезагрузки переустановка не требуется.

## Конфигурация Python-инструментов

Настройки загружаются из `.env` в текущем каталоге; шаблон — `.env.example`.
Секреты не входят в Git, журналы или отчёты. Приложение — `orbita`, окружение —
`development`, Langfuse — `http://localhost:3000`, отдельный проект `orbita`.
По решению владельца постоянно используется существующий ключ OpenAI из
setupAIv2/Fortune. Его значение сохранено локально в `.env` Orbita: при работе
приложение не читает другие репозитории. При ротации общего ключа обновите
его во всех использующих проектах.

Отдельные ключи Langfuse ограничивают доступ проектом Orbita. Общий администратор
Langfuse имеет доступ ко всем проектам. LangSmith Cloud не подключён;
его SDK остаётся зависимостью LangChain, трассировка LangSmith явно отключена.

## Структура

- `backend/`: Maven Wrapper, Spring Boot, доменные модули и миграции PostgreSQL.
- `frontend/`: TypeScript, стили и сборка локального интерфейса.
- `deploy/`: Docker Compose и процедуры запуска/восстановления.
- `src/orbita/`: настройки, модель, граф, трассировка и CLI.
- `tests/`: проверки графа, конфигурации, маршрута локального API и offline-набора.
- `tools/`: автономная установка, lockfile сборочных зависимостей и офлайн-имитаторы Wayfinder (`simulate_*.py`).
- `docs/operations/`: эксплуатационные инструкции и результаты приёмки.
- `.github/workflows/ci.yml`: проверки без секретов и внешней модели.

Python 3.13.18, uv 0.13.7; точные версии пакетов сохранены в `uv.lock`.
Сборочный backend Hatchling 1.33.0 и зависимости закреплены отдельно.
Для обычной установки с доступом к PyPI: `uv sync --locked`.
Для установки без сети используйте инструкцию ниже.

## Проверки разработки

Перед сборкой выполните [диагностику окружения и проверку схемы](docs/development/checks.md).
Команды работают без установки зависимостей Python и сетевых загрузок:

```powershell
python tools/check_demo_schema.py
python tools/check_dev_environment.py --java-home "<каталог JDK 25>"
```

Интерфейс собирается независимо в `frontend/dist` (Node.js и npm):

```powershell
cd frontend
npm ci
npm run typecheck
npm run build
cd ..
```

Статика остаётся в игнорируемом `frontend/dist` и не включается в JAR.
Независимая проверка Java (JDK 25 и Docker для интеграционных проверок):

```powershell
cd backend
.\mvnw.cmd clean spotless:check verify
cd ..
```

Для изменения форматирования: `.\mvnw.cmd spotless:apply`.

Границы domain/application/HTTP/persistence автоматически проверяются в Maven
и отдельном CI job: [правила и быстрый запуск](docs/development/architecture-boundaries.md).
Порядок обновления с сохранением данных — в
[эксплуатационной инструкции](docs/operations/local-application.md).
При параллельной разработке передавайте отдельный абсолютный каталог
`-Dorbita.build.directory=...` каждому сборочному процессу.
TypeScript: из `frontend/` выполнить `npm ci`, `npm run typecheck`, `npm run build`.

Сквозная проверка трёх сервисов: `python tools/check_split_deployment.py`.
Она создаёт новый изолированный Compose-проект с синтетической БД и удаляет
только его контейнеры и тома. Подробности — в [порядке проверок](docs/development/checks.md).

Python:

```powershell
uv run --offline --no-sync python -m unittest discover -s tests -v
uv run --offline --no-sync ruff check src tests tools
uv run --offline --no-sync ruff format --check src tests tools
```

## Документация

- [Локальная проверка исполнения по задаче №6](docs/operations/subscriber-execution-check.md).
- [Термины пропорционального повторения сделок](GLOSSARY.md).
- [Карта Wayfinder: независимое пропорциональное повторение сделок](https://github.com/prmAim/orbita/issues/1).
- [Текущая спецификация повторения сделок](https://github.com/prmAim/orbita/issues/10) — правила, сценарии приёмки и задачи реализации.
- [Технический протокол сверки и хранения v0.1](https://github.com/prmAim/orbita/issues/11#issuecomment-6725242827) — исходный проект. Офлайн-имитаторы в `tools/` воспроизводят отдельные сценарии на синтетических данных. Для первой версии [выбран PostgreSQL](https://github.com/prmAim/orbita/issues/17).
- [Проект протокола комиссии и доступных ресурсов v0.2](https://github.com/prmAim/orbita/issues/3#issuecomment-6725611872) — формулы, резервы и открытые условия проверки API/тарифа.
- [Проектный протокол времени и возраста исполнений v0.1](https://github.com/prmAim/orbita/issues/15#issuecomment-6725904900) — правила времени и сбоев, требования к проверке часов на целевом ПК.
- [Запуск и остановка локальных сервисов](docs/operations/local-services.md).
- [Автономная установка и восстановление](docs/operations/offline-environment.md).
- [Приёмка подключения](docs/operations/acceptance-2026-11-08.md).

Основа адаптирована из Fortune, включая исправление Windows proxy для локального
API Langfuse. Код Orbita независим: изменения других проектов не применяются
автоматически. Установочные файлы `.offline/` исключены из Git — сохраните их
вместе с исходниками и отдельно защищёнными секретами на резервный носитель.
