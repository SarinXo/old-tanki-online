# GTanks — локальный запуск сервера

Небольшая шпаргалка, как поднять сервер и клиент на своей машине.

## Требования
- Java 17 (например, Corretto 17)
- Docker + Docker Compose
- Клиент `client` (лежит в корне репозитория)

## 1. База данных

Окружение лежит в папке `environment/`:

- `environment/docker-compose.yml` — MySQL 8.0, база `gtanks`, root без пароля;
- `environment/db/init.sql` — SQL-схема, которая автоматически подхватывается при первом старте.

Запуск:

```bash
cd environment
docker compose up -d
```

Проверить, что контейнер поднялся:

```bash
docker compose ps
```

Остановить базу:

```bash
docker compose down
```

Полностью сбросить данные базы:

```bash
docker compose down -v
```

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

## 6. Полезное

- Логи сервера: консольный вывод (или `server.out.log` / `server.err.log` при фоновом запуске).
- Конфиг порта: `src/main/resources/config/netty.cfg`
- Конфиг БД: `src/main/resources/config/hibernate.cfg.xml`
