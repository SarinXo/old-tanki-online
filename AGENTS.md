# AGENTS.md

Работу вести в текущей ветке в корне проекта!
Коммиты создавать только по просьбе! 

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
- команда `init_shots_data` генерируется сервером на лету из `data/json/turrets.json` + `data/json/specialTurrets.json` (`WeaponsFactory.getJSONList()`); значения — контракт клиента, менять только через JSON-и, синхронно с клиентом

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

### Конфиги оружия (пушки)

Единственный источник данных о пушках — JSON-и в `src/main/resources/data/json/`:
`turrets.json` (обычные) и `specialTurrets.json` (спецпушки). По одному item на пушку; `.cfg`-файлы пушек (`data/config/equipment/weapons`) удалены — править характеристики нужно только в JSON.

Ключевое поле item — `mods[]`, массив per-mod данных (обычные пушки — m0–m3, спецпушки — обычно только m0):

- wire-ключи (`reload`, `auto_aiming_down`, `auto_aiming_up`, `num_rays_down`, `num_rays_up`, `max_damage_radius`, `min_damage_radius`, `min_damage_percent`, `has_wwd`, `special_entity`) — из них на лету собирается `init_shots_data` (`WeaponsFactory.getJSONList()`) и строятся боевые сущности и wwd;
- боевые ключи, ранее жившие в `.cfg` (`min_damage`, `max_damage`, `impactCoeff`, `kickback`, `turretRotationSpeed`, `charingTime`, `weakeningCoeff`, `coolingSpeed`, `frezee_speed` и т.п.);
- `display_props` — переопределения отображаемых строк гаража для значений, которые не выводятся из `mods`.

Отображение в гараже:

- обычные пушки — props генерируются на лету из `mods` (`WeaponPropsBuilder`);
- спецпушки — props берутся как есть из `propertys_m0..m3` в том же item; при правке боевых характеристик спецпушки эти поля нужно обновлять вручную.

Перезагрузка: консольная команда `rf` перечитывает `WeaponsFactory` (wire + сущности); обновление props в гараже (`GarageItemsLoader`) — только после перезапуска сервера.

Ключи и значения wire — контракт клиента: переименовывать и удалять ключи нельзя, менять значения синхронно с клиентом.

### Конфиги корпусов

Единственный источник данных о корпусах — те же JSON-и в `src/main/resources/data/json/`:
`hulls.json` (обычные) и `specialHulls.json` (спецкорпуса). `.cfg`-файлы корпусов (`data/config/equipment/hulls`) удалены — править характеристики нужно только в JSON.

- `mods[]` в каждом item — боевые параметры по модификациям (ключи `mass`, `power`, `speed`, `turn_speed`, `hp`): обычные корпуса — m0–m3, спецкорпуса — только m0 (как было в `.cfg`). Читает `HullsFactory`, ключ `<id>_m<N>`;
- `propertys_m0..m3` (armor/speed/turn_speed) — витрина гаража, ручные строки; они осознанно не выводятся из `mods` (например, у `wasp` витринная скорость не равна боевой), при правке боевых характеристик эти поля обновлять вручную.

Перезагрузка: консольная команда `rf` перечитывает и `HullsFactory`.

### Как править конфиги, чтобы изменения попали в игру и в гараж

Все характеристики оборудования — в `src/main/resources/data/json/*turrets*.json` и `*hulls*.json`. Что и куда править:

| Что меняешь | Где в item | Где увидишь |
|-------------|-----------|-------------|
| боевые параметры пушки (урон, перезарядка, разброс, спец-поля) | `mods[]` в `turrets.json` / `specialTurrets.json` | в бою |
| боевые параметры корпуса (mass, power, speed, turn_speed, hp) | `mods[]` в `hulls.json` / `specialHulls.json` | в бою |
| витрину гаража (строки armor/speed/turn_speed, урон и т.п.) | `propertys_m0..m3` (у обычных пушек — генерируются из `mods`, у спецпушек и всех корпусов — руками; переопределение — `display_props`) | в гараже |
| цены и ранги покупки | `price_m*`, `rang_m*` | в гараже |

Когда изменения вступают в силу:

- **Бой** — после `rf` в консоли сервера или после рестарта. `rf` пересоздаёт сущности (`WeaponsFactory`/`HullsFactory`); новые параметры получают игроки, входящие в бой после перезагрузки, уже идущие бои живут со старыми объектами.
- **Гараж** — только после **рестарта сервера**: витрину читает `GarageItemsLoader` один раз при старте, `rf` его не перечитает. Клиент получает витрину по `get_garage_data` из памяти `GarageItemsLoader.items`.
- Перезагрузка данных клиентом не кэшируется между серверами — клиент запрашивает данные заново при каждом входе/открытии гаража, поэтому после рестарта сервера ничего чистить на стороне клиента не нужно.

Простой рецепт: поправил `mods` и хочешь проверить в бою — `rf` достаточно; поправил витрину/цены — рестарт сервера.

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

## Правила изменения

- Много файлов декомпилировано CFR. Не делай массовый рефакторинг и переименования без необходимости.
- Не трогай синтетические поля `$SWITCH_TABLE$...`, если не понимаешь, как они используются.
- Сохраняй имена команд, типы и JSON-ключи: клиент жёстко ожидает текущий контракт.
- Не меняй `ProtocolTransfer.num` на `aes.length()`: клиент использует сдвиг `key + 1`.
- Не редактируй `dependency-reduced-pom.xml` — он генерируется `maven-shade-plugin`.
- Не коммить `target/`, `.idea/`, `*.iml`, `server.out.log`, `server.err.log`.
- Клиент `client/` — готовые бинарники. Менять их только если задача явно про клиент.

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


## Частые задачи

### Поменять порт сервера
- `src/main/resources/config/netty.cfg`
- `client/socket.cfg`

### Добавить предмет в магазин
- `src/main/resources/data/json/turrets.json` / `hulls.json` / `colormaps.json` / `inventory.json` / `effects.json`
- проверить `GarageItemsLoader` и `JSONUtils`

### Изменить характеристики пушки
- боевые характеристики (урон, скорострельность, разброс и т.д.) — `mods` в `src/main/resources/data/json/turrets.json` / `specialTurrets.json`
- отображение в гараже обычных пушек пересчитается само (`WeaponPropsBuilder`); у спецпушек — обновить `propertys_m0..m3` в том же item
- после правки: консольная `rf` перечитает wire и сущности; для обновления гаража — перезапуск сервера
- подробности: раздел «Конфиги оружия (пушки)» выше

### Изменить характеристики корпуса
- боевые параметры (mass, power, speed, turn_speed, hp) — `mods` в `src/main/resources/data/json/hulls.json` / `specialHulls.json`
- отображение в гараже (`armor`/`speed`/`turn_speed`) — вручную в `propertys_m0..m3` того же item (осознанно не выводится из `mods`)
- после правки: консольная `rf` для боя; для витрины гаража — перезапуск сервера
- подробности: разделы «Конфиги корпусов» и «Как править конфиги…» выше

### Изменить экономику боя
- фонд: `TankKillModel.addFund`
- опыт/очки: `TanksServices.addScore`, `PlayerStatistic.addScore`
- бонусы: `BonusesSpawnService`
- призы: `BattlePrizeCalculate`

### Изменить карту
- XML карты в `src/main/resources/data/maps/`
- конфиг карты в `src/main/resources/data/json/mapsConfig.json`
- парсер: `gtanks.battles.maps.MapsLoader`

### Администрирование

#### Консольные команды сервера

| Команда | Описание |
| --- | --- |
| `help` | Список консольных команд. |
| `online` | Текущий и максимальный онлайн. |
| `rf` | Перезагрузить фабрики оружия/корпусов и промокоды. |
| `restart` | Перезапустить сервер. |
| `setcry <nickname> <value>` | Установить точное значение кристаллов (не прибавляет). |
| `spawngold [count]` | Заспавнить золотые ящики во всех активных боях с игроками (1..100, по умолчанию 1). |
| `spawngold <nickname> [count]` | Заспавнить золотые ящики только в бою указанного игрока. |
| `spawncry [count]` | Заспавнить ящики с кристаллами во всех активных боях с игроками (1..100, по умолчанию 1). |
| `spawncry <nickname> [count]` | Заспавнить ящики с кристаллами только в бою указанного игрока. |

- `setcry`: логика `TanksServices.setCrystall(nickname, value)`.
  - Онлайн-игрок в лобби/гараже получает `lobby;add_crystall;<value>`.
  - Онлайн-игрок в бою получает `battle;set_cry;<value>`.
  - Значение сразу сохраняется в БД; офлайн-игроку применится при следующем входе.
  - Отрицательное значение и несуществующий ник отклоняются.
  - Внешний CLI через RMI: `java -cp target/server.jar gtanks.rmi.client.AdminCli setcry <nickname> <value>`.
  - RMI: `ServerTools.setCrystall(String, int)`, порт `1099`, имя `tools`.
- `spawngold`/`spawncry`: без ника спавнят во всех боях с игроками, с ником — только в бою этого игрока. Если игрок не найден или не в бою, выводится сообщение.
- Ручной спавн золота (`spawngold` в консоли и `/spawngold` в чате) воспроизводит штатный ивент: отправляется `battle;gold_spawn` (надпись и звук), а ящики появляются через случайную задержку 10–23 с.
- В одном бонусном регионе карты может быть только один активный бонус; при занятости региона спавн пропускается (освобождается после подбора/исчезновения).

#### Админ-команды в чате

Вводятся с `/`; доступны пользователям с `user_type` выше `DEFAULT`, если команда разрешена в `src/main/resources/data/groups/<group>.group` (`admin`, `moderator`, `tester`; `admin.group` содержит все админ-команды).

**Бой и наблюдатель:**

| Команда | Описание |
| --- | --- |
| `/system <text>` | Системное сообщение в чат боя. |
| `/addcry <n>` | Добавить кристаллы себе (только бой). |
| `/addscore <n>` | Добавить опыт себе, отрицательное отклоняется (только бой). |
| `/spawngold <count>` | Заспавнить золотые ящики в текущем бою. |
| `/spawncry <count>` | Заспавнить ящики с кристаллами в текущем бою. |
| `/addfund <n>` | Добавить fund в текущий бой. |
| `/finishbattle` | Завершить/перезапустить бой. |
| `/spects` | Показать наблюдателей. |
| `/kick <nickname>` | Кикнуть игрока. |
| `/muts <nickname>` | Показать аккаунты с тем же IP. |
| `/getip <nickname>` | Показать IP игрока. |
| `/online` | Показать онлайн и игроков в боях. |
| `/w <nickname> <reason>` | Предупреждение игроку. |
| `/blockgame <nickname> <reason_id>` | Навсегда заблокировать игру и кикнуть (`reason_id` 0–6). |
| `/unblockgame <nickname>` | Разблокировать игру. |
| `/unban <nickname>` | Разблокировать чат. |
| `/banminutes`, `/banhour`, `/banday`, `/banweek`, `/banmonth`, `/banhalfyear`, `/banforever` `<nickname> <reason>` | Бан чата на срок. |

**Лобби (дополнительно):**

| Команда | Описание |
| --- | --- |
| `/help` | Показать группу и доступные команды. |
| `/system <text>` | Системное сообщение во все лобби. |
| `/warn <text>` | Предупреждение/системное сообщение во все лобби. |
| `/addcry <n>` | Добавить кристаллы себе. |
| `/addscore <n>` | Добавить опыт себе. |
| `/clear` | Очистить чат лобби. |
| `/clean <nickname>` | Удалить сообщения игрока. |
| `/cleant <text>` | Удалить сообщения с указанным текстом. |
| `/stop` / `/start` | Остановить / запустить чат. |
| `/cb <map_id> <maxPeople> <minRank> <maxRank> <time> <name...> <kills>` | Создать DM-бой. |
| `/cbtdm <map_id> <maxPeople> <minRank> <maxRank> <time> <name...> <kills>` | Создать TDM-бой. |
| `/cbctf <map_id> <maxPeople> <minRank> <maxRank> <time> <name...> <flags>` | Создать CTF-бой. |
| `/cbdom <map_id> <maxPeople> <minRank> <maxRank> <time> <name...> <points>` | Создать DOM-бой. |
| `/rbattle <battleId>` | Удалить/завершить бой через 4 секунды. |
| `/battleinfo <battleId>` | Показать информацию о бое. |
| `/banip <nickname>` | Забанить IP и кикнуть. |
| `/unbanip <nickname>` | Разбанить IP. |
| `/kick`, `/muts`, `/getip`, `/online`, `/w`, `/blockgame`, `/unblockgame`, `/unban`, `/ban*` | Общие команды модерации. |

`/code <promocode>` — обычная команда игрока в лобби, не админская.
