# AGENTS.md

## Назначение проекта

`tanki-online-old` — Java-сервер для старого Flash-клиента игры GTanks / Tanki Online.

Репозиторий содержит:
- серверную часть на Java 17;
- готовый Flash-клиент в `client/` (без исходников);
- легаси-окружение для MySQL 8 в `environment/` (не используется).

Сервер общается с клиентом по собственному текстовому протоколу через Netty 3. Клиент — чёрный ящик: его ожидания по командам и JSON являются источником истины.

## Технологии

- Java 17
- Maven
- H2 (файловая, `data/gtanks.mv.db`)
- Hibernate 5.6 + HikariCP
- Netty 3.10.5 (`org.jboss.netty`, не Netty 4)
- Планировщик: `ScheduledThreadPoolExecutor` (Quartz вырезан)
- json-simple
- Log4j 1.x
- RMI только для server-tools (удалённый `restart`); платежи вырезаны
- Discord-бот вырезан (пакет `gtanks.discord` и зависимость JDA удалены из проекта)
- Почта вырезана (javax.mail, `EmailHandler` и email-команды лобби удалены); поле `email` в БД осталось, но не используется
- Зашитые админ-логины вырезаны: админ — только через `user_type = ADMIN` в БД (`0=DEFAULT, 1=MODERATOR, 2=ADMIN, 3=TESTER, 4=SPECTATOR`)
- `data/json/initShotsData.json` — контракт выстрелов для клиента (`init_shots_data`), читается через `ShotsDataProvider`; менять синхронно с клиентом

## Структура проекта

```text
environment/               # ЛЕГАСИ (MySQL 8) — не используется сервером
  docker-compose.yml
  db/init.sql

src/main/java/gtanks/
  main/                     # entrypoint, Netty, БД, конфигурация
  auth/                     # логин, регистрация, капча
  lobby/                    # лобби, чат, список боёв, гардероб
  battles/                  # боевая логика, танки, оружие, бонусы, CTF/DOM
  users/                    # User, Garage, Karma, группы, локации
  services/                 # сервисы: счёт, кристаллы, подарки, бан
  system/                   # таймеры, daily bonus, restart, консоль
  configurator/             # загрузка .cfg-конфигов и OSGi-реестр
  json/                     # JSON-контракты для клиента
  logger/                   # логирование и remote-логи
  rmi/                      # RMI-сервер
  utils/                    # ResourceUtils, RankUtils, StringUtils

src/main/resources/
  config/                   # hibernate.cfg.xml, netty.cfg, log4j
  data/                     # JSON оружия/корпусов, карты, группы, капча
  db/                       # h2-init.sql — H2-схема (применяется при старте)

client/                     # готовый Flash-клиент
data/                       # файл БД H2 (gtanks.mv.db), в git не хранится
target/                     # build output, в git не хранится
dependency-reduced-pom.xml  # генерируется maven-shade, не редактировать
```

## Сборка и запуск

### 1. База данных

Ничего поднимать не нужно — файловая H2:
- файл БД: `data/gtanks.mv.db` (создаётся автоматически при первом старте);
- схема `src/main/resources/db/h2-init.sql` применяется при старте автоматически.

Полный сброс данных: остановить сервер и удалить `data/gtanks.mv.db`.

### 2. Сборка сервера

Нужен JDK 17:

```bash
mvn -Dmaven.test.skip=true package
```

Если `mvn` нет в PATH, можно использовать встроенный Maven IDEA:

```powershell
$env:JAVA_HOME = "C:\Users\<user>\.jdks\corretto-17.0.12"
& "C:\Program Files\JetBrains\IntelliJ IDEA 2026.2.1\plugins\maven-plugin\lib\maven3\bin\mvn.cmd" `
  -Dmaven.test.skip=true package
```

Если Maven не может достучаться до Central, помогает:

```powershell
... -Djava.net.preferIPv4Stack=true package
```

Готовый артефакт: `target/server.jar`.

### 3. Запуск сервера

```bash
java -jar target/server.jar
```

При успешном старте:

```text
[Netty] Server run on port: 15050
```

### 4. Запуск клиента

1. `client/GlobalSettings.exe` → добавить папку клиента в доверенные.
2. Проверить `client/socket.cfg`:
   ```json
   { "ip": "127.0.0.1", "port": 15050 }
   ```
3. Открыть `client/flashplayer_32.exe` и перетащить в него `client/GTloader.swf`.

## Как работает сервер

### Инициализация

`gtanks.main.Main`:
1. настраивает Log4j;
2. загружает `.cfg` через `ConfigurationsLoader`;
3. инициализирует оружие, корпуса, карты, ранги, группы;
4. проверяет подключение к БД через Hibernate;
5. запускает Netty;
6. загружает капчу;
7. создаёт системные бои;
8. запускает RMI.

### Сеть

- `NettyService` слушает порт из `netty.cfg`.
- `NettyPipelineFactory` использует `StringDecoder` / `StringEncoder` UTF-8.
- `NettyUsersHandler` принимает сообщения и передаёт их в `NettyUsersHandlerController`.
- На каждое подключение создаётся `ProtocolTransfer`.
- `ProtocolTransfer.decryptProtocol`:
  - ждёт сообщения с суффиксом `end~`;
  - первым символом сообщения идёт цифровой ключ;
  - тело расшифровывается сдвигом `char - (key + num)`;
  - `num` должен оставаться `1`, потому что клиентский `Network.crypt` использует сдвиг `key + 1`;
  - полученная команда уходит в `Commands.decrypt` и дальше в `Auth` / `LobbyManager` / `BattlefieldPlayerController`.

Формат команд:

```text
type;arg1;arg2;...;end~
```

Типы: `auth`, `registration`, `garage`, `chat`, `lobby`, `lobby_chat`, `battle`, `ping`, `system`.

### Авторизация

`gtanks.auth.Auth`:
- логин и регистрация;
- капча (`enable_captcha`, `update_captcha`, `wrong_captcha`);
- `system;get_aes_data` / `set_aes_data`;
- `system;init_location`;
- проверка ника: `[a-zA-Z]\w{3,14}`;
- лимит длины ника и пароля — 50 символов;
- специальные admin-аккаунты описаны в `AdminCredentials`;
- после успешного входа отправляет `auth;accept`, `lobby;init_panel`, `update_rang_progress`, `init_effect_model`, `init_battle_select` и т.д.

### Лобби

`gtanks.lobby.LobbyManager`:
- гардероб: покупка, улучшение, установка предметов;
- список боёв и создание DM/TDM/CTF/DOM;
- вход в бой и выход из него;
- чат лобби;
- профиль, email, смена пароля;
- ежедневный бонус, подарки.

### Бой

`gtanks.battles.BattlefieldModel` — контейнер боя:
- игроки, бонусы, статистика, таймеры;
- режимы CTF/DOM;
- спавн и респавн;
- завершение и перезапуск боя.

`gtanks.battles.BattlefieldPlayerController` обрабатывает боевые команды:
- `move`, `fire`, `start_fire`, `stop_fire`;
- `activate_tank`, `suicide`;
- `attempt_to_take_bonus`;
- `activate_item`, `mine_hit`;
- флаги, DOM-точки;
- `check_md5_map`;
- античит-команды.

### Бонусы и золотые ящики

- `BonusType.GOLD` — золотые ящики.
- На картах регионы `crystal_100` попадают в `goldsRegions`.
- `BonusesSpawnService.updatedFund` спавнит золото, когда `goldFund` достигает порога.
- Частота золотых ящиков зависит от скорости роста фонда боя.
- `TankKillModel.addFund` увеличивает фонд; текущий множитель — `*2.0` (стандартный).
- Опыт/очки: `TanksServices.addScore` и `PlayerStatistic.addScore` умножают значение на 10.

## База данных

БД — **файловая H2** (`data/gtanks.mv.db`), без Docker/MySQL:

- схема: `src/main/resources/db/h2-init.sql`, применяется автоматически при старте (`HibernateService.applyH2Schema`, идемпотентно);
- `hibernate.cfg.xml`: `H2Dialect`, `jdbc:h2:file:./data/gtanks;AUTO_SERVER=TRUE`, `hbm2ddl.auto=validate`, пул — HikariCP;
- `AUTO_SERVER=TRUE` позволяет подключаться к БД из IntelliJ/DBeaver/H2 Shell одновременно с запущенным сервером (внешний клиент должен использовать драйвер H2 2.2.224 и тот же URL с `AUTO_SERVER=TRUE`, пользователь `sa`, пароль пустой);
- колонки с большим текстом (JSON гаража, `logs.message`) — `@Lob` (CLOB), иначе validate падает;
- нативные SQL-запросы в коде должны быть переносимыми (H2-синтаксис, без префикса схемы);
- легаси-MySQL (`environment/db/init.sql`, docker compose) оставлен в репо, но не используется;
- сущности `Payment` и `UserViewedNewsInfo` вырезаны (платежи и новости удалены из кода).

Важно:
- в MySQL 8 и H2 `rank` — зарезервированное слово;
- в `hibernate.cfg.xml` должно быть:
  ```xml
  <property name="hibernate.globally_quoted_identifiers">true</property>
  ```
- `hbm2ddl.auto=validate` — схему меняем только через `h2-init.sql`;
- у `User` почти все колонки в аннотациях помечены `unique=true`, но это никогда не применялось (схема всегда из SQL-файла) — не давайте Hibernate создавать схему из аннотаций.

## Правила изменения

- Много файлов декомпилировано CFR. Не делай массовый рефакторинг и переименования без необходимости.
- Не трогай синтетические поля `$SWITCH_TABLE$...`, если не понимаешь, как они используются.
- Сохраняй имена команд, типы и JSON-ключи: клиент жёстко ожидает текущий контракт.
- Не меняй `ProtocolTransfer.num` на `aes.length()`: клиент использует сдвиг `key + 1`.
- Для новых колонок с зарезервированными словами MySQL используй экранирование или глобальный quoting.
- Не редактируй `dependency-reduced-pom.xml` — он генерируется `maven-shade-plugin`.
- Не коммить `target/`, `.idea/`, `*.iml`, `server.out.log`, `server.err.log`.
- Клиент `client/` — готовые бинарники. Менять их только если задача явно про клиент.
- Discord-бот, платежи и авто-рассылка сообщений в чат (system tips) вырезаны — не возвращай их случайно.

## Проверка изменений

Автотестов и CI нет. Минимальная проверка:

1. `mvn -Dmaven.test.skip=true package`
2. `java -jar target/server.jar` (БД — файловая H2, Docker не нужен)
3. подключиться клиентом;
5. проверить логи:
   - `[Netty] Server run on port: 15050`
   - `New Connection Established`
   - `User registered` / `has been logged`
6. проверить сценарий, который менял.

## Известные проблемы

- **Бесконечная загрузка клиента** — обычно сервер упал на регистрации/входе и не отправил `auth;accept` или лобби-команды. Смотреть `server.err.log`/`server.log`.
- **SQL-ошибка с `rank`** — MySQL 8 и H2 требуют quoting; проверь `hibernate.globally_quoted_identifiers`.
- **`SystemConsoleHandler ... No line found`** — сервер запущен без stdin (фоном/с перенаправлением). Безвредно, но консольные команды не работают.
- **Maven timeout к Maven Central** — часть плагинов может отсутствовать в кэше; использовать закешированные версии/offline.
- **Netty 4 vs Netty 3** — код использует `org.jboss.netty`, не `io.netty`.
- **Schema-validation: wrong column type** — `hbm2ddl.auto=validate` строго сверяет типы: длинные текстовые колонки должны быть `@Lob`/CLOB в `h2-init.sql`, а нативные SQL-запросы — переносимыми.

## Частые задачи

### Поменять порт сервера
- `src/main/resources/config/netty.cfg`
- `client/socket.cfg`

### Поменять БД
- `src/main/resources/config/hibernate.cfg.xml` (H2: `jdbc:h2:file:./data/gtanks;AUTO_SERVER=TRUE`)
- `src/main/resources/db/h2-init.sql` — H2-схема
- легаси-MySQL: `environment/docker-compose.yml`, `environment/db/init.sql`

### Добавить предмет в магазин
- `src/main/resources/data/json/turrets.json` / `hulls.json` / `colormaps.json` / `inventory.json` / `effects.json`
- проверить `GarageItemsLoader` и `JSONUtils`

### Изменить экономику боя
- фонд: `TankKillModel.addFund`
- опыт/очки: `TanksServices.addScore`, `PlayerStatistic.addScore`
- бонусы: `BonusesSpawnService`
- призы: `BattlePrizeCalculate`

### Изменить карту
- XML карты в `src/main/resources/data/maps/`
- конфиг карты в `src/main/resources/data/json/mapsConfig.json`
- парсер: `gtanks.battles.maps.MapsLoader`

### Администрирование: установить кристаллы игроку
Команда `setcry` устанавливает точное значение кристаллов (не прибавляет):

```text
setcry <nickname> <value>
```

- **Консоль сервера** (где пишутся логи): ввести `setcry qwer 5000`.
- **Внешний CLI через RMI** (работает, даже если у сервера нет интерактивного stdin):
  ```powershell
  java -cp target/server.jar gtanks.rmi.client.AdminCli setcry qwer 5000
  ```
- Логика: `TanksServices.setCrystall(nickname, value)`.
  - Онлайн-игрок в лобби/гараже получает `lobby;add_crystall;<value>`.
  - Онлайн-игрок в бою получает `battle;set_cry;<value>`.
  - Значение сразу сохраняется в БД (не откатывается при выходе/рестарте).
  - Офлайн-игроку значение сохраняется в БД и применится при следующем входе.
  - Отрицательное значение и несуществующий ник отклоняются с сообщением.
- RMI: `ServerTools.setCrystall(String, int)`, порт `1099`, имя `tools`.
