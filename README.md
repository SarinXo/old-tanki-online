# GTanks — локальный запуск сервера

Небольшая шпаргалка, как поднять сервер и клиент на своей машине.

## Требования
- Java 17 (например, Corretto 17)
- Docker + Docker Compose
- Клиент `client` (лежит в корне репозитория)

## 1. База данных

База — **файловая H2**, не требует Docker/MySQL:

- файл БД создаётся автоматически: `data/gtanks.mv.db`;
- схема лежит в `src/main/resources/db/h2-init.sql` и применяется при каждом старте сервера (идемпотентно);
- никаких ручных шагов — просто запусти сервер.

Запуск:

```bash
java -jar target/server.jar
```

Бэкап базы:

```bash
java -cp target/server.jar org.h2.tools.Script -url "jdbc:h2:file:./data/gtanks" -user sa -script backup.sql
```

> Легаси-вариант на MySQL 8 (`environment/`, docker compose, `db/init.sql`) оставлен в репозитории, но сервером не используется.

## 2. Сборка сервера

Собирается в `target/server.jar` через Maven (JDK 17):

```bash
mvn -DskipTests package
```

Если используется встроенный Maven из IntelliJ IDEA, путь примерно такой:

```powershell
$env:JAVA_HOME = "C:\Users\<user>\.jdks\corretto-17.0.12"
& "C:\Program Files\JetBrains\IntelliJ IDEA 2026.2.1\plugins\maven-plugin\lib\maven3\bin\mvn.cmd" -DskipTests package
```

## 3. Запуск сервера

```bash
java -jar target/server.jar
```

или просто:

```powershell
start.bat
```

При успешном старте в логе будет:

```text
[Netty] Server run on port: 15050
```

## 4. Запуск клиента

1. Открой `client/GlobalSettings.exe`
   → «Дополнительно» → «Настройка доверенной папки…» → добавь папку клиента.
2. Убедись, что `client/socket.cfg` указывает на сервер:

```json
{ "ip": "127.0.0.1", "port": 15050 }
```

3. Запусти `flashplayer_32.exe` и перетащи в окно `GTloader.swf`.

## 5. Типичные проблемы

- **Бесконечная загрузка / SQL-ошибка с `rank`**
  В MySQL 8 `rank` — зарезервированное слово. В `src/main/resources/config/hibernate.cfg.xml` должно быть:

  ```xml
  <property name="hibernate.globally_quoted_identifiers">true</property>
  ```

  После изменения конфига сервер нужно пересобрать.

- **Ошибка `SystemConsoleHandler ... No line found`**
  Возникает при фоновом запуске сервера с перенаправлением вывода в файл. Безвредно и на игру не влияет.

- **Порт занят**
  Проверь, что ничего не слушает `15050`, либо поменяй порт в `src/main/resources/config/netty.cfg` и в `socket.cfg` клиента.

## 6. Администрирование

### Установить кристаллы игроку

Команда `setcry` устанавливает точное значение кристаллов (не прибавляет):

```text
setcry <nickname> <value>
```

В консоли запущенного сервера:

```text
setcry qwer 5000
```

Внешне из другого терминала (через RMI, работает даже при запуске сервера без интерактивной консоли):

```powershell
java -cp target/server.jar gtanks.rmi.client.AdminCli setcry qwer 5000
```

- Онлайн-игрок в лобби/гараже сразу получает `lobby;add_crystall;<value>`.
- Онлайн-игрок в бою сразу получает `battle;set_cry;<value>`.
- Значение сразу сохраняется в БД и не сбрасывается при выходе/рестарте.
- Для офлайн-игрока значение сохраняется в БД и применится при следующем входе.
- Отрицательное значение или несуществующий ник отклоняются без падения сервера.

## 7. Полезное

- Логи сервера: консольный вывод (или `server.out.log` / `server.err.log` при фоновом запуске).
- Конфиг порта: `src/main/resources/config/netty.cfg`
- Конфиг БД: `src/main/resources/config/hibernate.cfg.xml`
