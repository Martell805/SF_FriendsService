# SF Friends Service

Локальный REST API для регистрации по приглашению и управления дружескими связями.
Пользователь получает постоянный реферальный код. Регистрация по этому коду сохраняет приглашение.
Дружба возникает, когда получатель принимает отдельную заявку.

**Приложение запускается на компьютере под Java 21. Docker Compose поднимает только PostgreSQL 17.**
Для проверки достаточно терминала. Веб-интерфейса у сервиса нет.

[Развёртывание](#развёртывание-с-нуля) · [Настройки](#настройки) · [Демо](#проверка-сценария) · [REST API](#rest-api) · [Тесты](#тесты-и-сборка) · [Перезапуск](#остановка-и-повторный-запуск) · [Диагностика](#диагностика)

<details>
<summary>Быстрый запуск, если Git, JDK 21 и Docker с Compose уже установлены</summary>

В первом терминале выполните команды для своей системы.

**macOS и Linux**

```bash
git clone https://github.com/Martell805/SF_FriendsService.git
cd SF_FriendsService
docker compose up --wait db
bash ./gradlew run
```

**Windows PowerShell**

```powershell
git clone https://github.com/Martell805/SF_FriendsService.git
cd SF_FriendsService
docker compose up --wait db
.\gradlew.bat run
```

Во втором терминале [проверьте HTTP и запись в базу](#6-проверьте-http-и-запись-в-базу).
Если нужны стартовые данные U1–U5, загрузите их по инструкции из шага 4 до первого POST.

</details>

## Развёртывание с нуля

### 1. Установите инструменты

| Инструмент | Что установить |
| --- | --- |
| [Git](https://git-scm.com/downloads) | Клиент для клонирования репозитория |
| [JDK 21](https://adoptium.net/temurin/releases/?version=21) | Выберите **JDK 21** для своей ОС и архитектуры. Понадобятся и `java`, и `javac` |
| [Docker с Compose](https://docs.docker.com/compose/install/) | На macOS и Windows установите и запустите Docker Desktop. На Linux подойдёт Docker Engine с плагином Compose. Нужна поддержка `docker compose up --wait` |
| [curl](https://curl.se/download.html) | Для проверки HTTP из терминала. В PowerShell используйте `curl.exe` |

Gradle Wrapper из репозитория скачает Gradle 9.3.0. Образ PostgreSQL содержит клиент `psql`.
При первом запуске нужен доступ к GitHub, Docker Hub, дистрибутиву Gradle и Maven Central.
Если используется несколько JDK, выберите Java 21 в `JAVA_HOME` и добавьте её каталог `bin` в начало `PATH`.

Откройте новый терминал и проверьте установку. Команды подходят для macOS, Linux и Windows PowerShell.

```text
git --version
java -version
javac -version
docker version
docker compose version
```

Обе команды Java должны показывать версию 21. В выводе `docker version` должны быть разделы
`Client` и `Server`. Если виден только клиент, запустите Docker и дождитесь готовности движка.

### 2. Скачайте проект

```text
git clone https://github.com/Martell805/SF_FriendsService.git
cd SF_FriendsService
```

Далее выполняйте команды из этой папки. В её корне находятся [compose.yaml](compose.yaml),
[build.gradle](build.gradle), `gradlew` и `gradlew.bat`. По умолчанию нужны свободные порты
`5432` для БД и `8080` для HTTP. Если они заняты, сначала выберите [другие порты](#настройки).

### 3. Запустите PostgreSQL

В **терминале 1** выполните следующие команды. Они одинаковы для всех трёх ОС.

```text
docker compose up --wait db
docker compose ps
docker compose exec -T db psql -U friends -d friends -c "\dt"
```

Дождитесь статуса `healthy`. При первом запуске с пустым томом контейнер применит
[db/schema.sql](db/schema.sql). Последняя команда должна показать четыре таблицы в схеме `public`.

| Таблица | Какие данные в ней хранятся |
| --- | --- |
| `users` | ID, уникальный логин и уникальный реферальный код пользователя |
| `referrals` | Кто кого пригласил. У приглашённого может быть один пригласивший |
| `friend_requests` | Отправитель, получатель и статус заявки. Между двумя людьми допускается одна открытая заявка |
| `friendships` | Одна строка на пару друзей. Меньший ID хранится в `user_low`, больший в `user_high` |

### 4. При необходимости загрузите данные из ТЗ

Для обычной работы и демонстрации ниже этот шаг можно пропустить. Если нужны пользователи U1–U5,
выполните команду **один раз на новой базе до первой регистрации и запуска тестов**.
[Скрипт](db/demo-data.sql) создаст `user1`–`user5` с кодами `DEMO0001`–`DEMO0005` и выведет их ID.
Скопируйте числовые ID из результата для заголовка `X-User-Id`.

**macOS и Linux**

```bash
docker compose exec -T db psql -v ON_ERROR_STOP=1 -U friends -d friends < db/demo-data.sql
```

**Windows PowerShell**

```powershell
Get-Content -Raw .\db\demo-data.sql | docker compose exec -T db psql -v ON_ERROR_STOP=1 -U friends -d friends
```

### 5. Запустите приложение

В том же **терминале 1** выберите команду для своей ОС.

**macOS и Linux**

```bash
bash ./gradlew run
```

**Windows PowerShell**

```powershell
.\gradlew.bat run
```

Gradle скачает зависимости, скомпилирует код и запустит сервер. Оставьте терминал открытым.
Пока сервер работает, задача `:run` остаётся активной. Переходите к проверке во втором окне.

### 6. Проверьте HTTP и запись в базу

Откройте **терминал 2** в корне проекта. Запрос `GET /health` проверяет только HTTP-сервер.
Затем зарегистрируйте пользователя, чтобы проверить подключение к PostgreSQL и схему.

**macOS и Linux**

```bash
curl -i http://127.0.0.1:8080/health
curl -i -H 'Content-Type: application/json' -d '{"login":"smoke"}' http://127.0.0.1:8080/users
```

**Windows PowerShell**

```powershell
curl.exe -i http://127.0.0.1:8080/health
Invoke-RestMethod -Method Post -Uri 'http://127.0.0.1:8080/users' -ContentType 'application/json' -Body '{"login":"smoke"}'
```

Первый запрос вернёт `200 OK` и текст `OK`. Второй вернёт `200` и данные нового пользователя.
Пример ответа для пустой базы приведён ниже. Код генерируется случайно. PowerShell покажет те же поля в виде таблицы.

```json
{"id":1,"login":"smoke","referralCode":"A7K2B9MX"}
```

Сверьте ID и код с записью в PostgreSQL. Команда подходит для обеих оболочек.

```text
docker compose exec -T db psql -U friends -d friends -c "SELECT id, login, referral_code FROM users WHERE login = 'smoke';"
```

**Сервис готов**, если данные в ответе и в строке БД совпадают. Повторный запрос с логином
`smoke` вернёт `409 login_taken`. Для новой регистрации поменяйте логин.

## Настройки

Для стандартного запуска файл `.env` не требуется. Параметры читает
[Database.fromEnvironment](src/main/java/ru/vovandiya/friends/db/Database.java).
Значения ниже предназначены для локальной разработки с тестовыми данными.

| Переменная | По умолчанию | Назначение |
| --- | --- | --- |
| `FRIENDS_DB_HOST` | `127.0.0.1` | Хост PostgreSQL для Java |
| `FRIENDS_DB_PORT` | `5432` | Порт на компьютере для Java и Compose. В контейнере остаётся `5432` |
| `FRIENDS_DB_NAME` | `friends` | Имя БД, параметр `-d` в командах psql |
| `FRIENDS_DB_USER` | `friends` | Пользователь БД, параметр `-U` в командах psql |
| `FRIENDS_DB_PASSWORD` | `friends` | Пароль пользователя БД |

Задавайте переменные **до запуска Compose и Gradle**. Compose читает свой `.env`, а Java берёт
значения из окружения процесса. При работе в нескольких окнах повторите настройки в нужных терминалах.
При изменении имени базы или пользователя подставьте новые значения в команды `psql`.
Изменение переменных инициализации PostgreSQL не меняет существующие базы, роли и пароли в старом томе.

Пример запуска на портах `55432` для PostgreSQL и `9090` для HTTP. Если приложение уже работает, остановите его через `Ctrl+C` перед сменой портов. Порт приложения задаётся первым
аргументом программы. В примерах запросов замените `8080` на `9090`.

**macOS и Linux**

```bash
export FRIENDS_DB_PORT=55432
docker compose up --wait db
bash ./gradlew run --args="9090"
```

**Windows PowerShell**

```powershell
$env:FRIENDS_DB_PORT = '55432'
docker compose up --wait db
.\gradlew.bat run --args="9090"
```

Если PostgreSQL 17 уже установлен, можно использовать отдельную пустую БД без Compose.
Создайте базу и назначьте её владельцем пользователя приложения. Задайте пять переменных выше
для этого подключения. Один раз примените схему локальным клиентом `psql` с параметрами своей БД.
Например, для стандартных значений выполните следующую команду.

```text
psql -h 127.0.0.1 -p 5432 -U friends -d friends -v ON_ERROR_STOP=1 -f db/schema.sql
```

Далее запускайте Java как в шаге 5. Для работы со своей БД используйте локальный `psql` с теми же
параметрами подключения вместо `docker compose exec -T db psql`.

## Проверка сценария

Выполните один из двух примеров в **терминале 2**. Каждый запуск создаёт новую пару
пользователей. Примеры берут ID и реферальный код из ответов API, поэтому работают и без U1–U5.

### macOS и Linux

Для этого примера понадобится [jq](https://jqlang.org/download/). Установите его через
`brew install jq` на Mac с Homebrew или `sudo apt install jq` на Ubuntu. Выполняйте блоки
в одном окне Bash или Zsh.

Зарегистрируйте Анну, получите её код и передайте его при регистрации Бориса.

```bash
base=http://127.0.0.1:8080
key="$(date +%s)-$$"
json='Content-Type: application/json'

anna=$(curl -fsS -H "$json" -d "{\"login\":\"anna-$key\"}" "$base/users" | jq -er '.id')
sender="X-User-Id: $anna"
code=$(curl -fsS -H "$sender" "$base/users/me" | jq -er '.referralCode')
body=$(jq -nc --arg login "boris-$key" --arg code "$code" '{login:$login,referralCode:$code}')
boris=$(curl -fsS -H "$json" -d "$body" "$base/users" | jq -er '.id')
recipient="X-User-Id: $boris"

curl -fsS -H "$sender" "$base/users/me/invitees" | jq .
curl -fsS -H "$sender" "$base/friends" | jq .
```

Анна видит одного приглашённого и пока ни одного друга. Отправьте от неё заявку.
Посмотрите входящие Бориса, примите заявку от его имени и проверьте оба списка.

```bash
url="$base/friend-requests"
pending=$(curl -fsS -H "$sender" -H "$json" -d "{\"recipientId\":$boris}" "$url")
printf '%s\n' "$pending" | jq .
decision=$(printf '%s\n' "$pending" | jq -c '{requestId:.id}')
curl -fsS -H "$recipient" "$url/incoming" | jq .
curl -fsS -H "$recipient" -H "$json" -d "$decision" "$url/accept" | jq .
curl -fsS -H "$sender" "$base/friends" | jq .
curl -fsS -H "$recipient" "$base/friends" | jq .
```

Теперь в каждом списке по одному другу. Дважды удалите дружбу, повторите принятие
старой заявки и проверьте приглашение.

```bash
for attempt in 1 2; do
  curl -sS -o /dev/null -w 'HTTP %{http_code}\n' -X DELETE -H "$sender" "$base/friends?friendId=$boris"
done
curl -fsS -H "$recipient" -H "$json" -d "$decision" "$url/accept" | jq .
curl -fsS -H "$sender" "$base/friends" | jq .
curl -fsS -H "$recipient" "$base/friends" | jq .
curl -fsS -H "$sender" "$base/users/me/invitees" | jq .
```

Оба удаления возвращают `204`. Старая заявка остаётся в статусе `accepted`, списки друзей
пусты, Борис остаётся в списке приглашённых. Для проверки отказа отправьте новую заявку
и отклоните её от имени Бориса.

```bash
pending=$(curl -fsS -H "$sender" -H "$json" -d "{\"recipientId\":$boris}" "$url")
decision=$(printf '%s\n' "$pending" | jq -c '{requestId:.id}')
curl -fsS -H "$recipient" -H "$json" -d "$decision" "$url/reject" | jq .
curl -i -H "$recipient" -H "$json" -d "$decision" "$url/accept"
```

После `rejected` попытка изменить решение вернёт `409 decision_conflict`.

### Windows PowerShell

```powershell
$base = 'http://127.0.0.1:8080'
$post = @{ Method = 'Post'; ContentType = 'application/json' }
$key = [guid]::NewGuid().ToString('N')

$a = Invoke-RestMethod "$base/users" @post -Body (@{ login = "anna-$key" } | ConvertTo-Json)
$sender = @{ 'X-User-Id' = "$($a.id)" }
$annaProfile = Invoke-RestMethod "$base/users/me" -Headers $sender
$body = @{ login = "boris-$key"; referralCode = $annaProfile.referralCode } | ConvertTo-Json
$b = Invoke-RestMethod "$base/users" @post -Body $body
$recipient = @{ 'X-User-Id' = "$($b.id)" }
Invoke-RestMethod "$base/users/me/invitees" -Headers $sender
Invoke-RestMethod "$base/friends" -Headers $sender

$url = "$base/friend-requests"
$body = @{ recipientId = $b.id } | ConvertTo-Json
$pending = Invoke-RestMethod $url @post -Headers $sender -Body $body
Invoke-RestMethod "$url/incoming" -Headers $recipient
$decision = @{ requestId = $pending.id } | ConvertTo-Json
Invoke-RestMethod "$url/accept" @post -Headers $recipient -Body $decision
Invoke-RestMethod "$base/friends" -Headers $sender
Invoke-RestMethod "$base/friends" -Headers $recipient

$removeUrl = "$base/friends?friendId=$($b.id)"
1..2 | ForEach-Object {
    (Invoke-WebRequest -UseBasicParsing -Method Delete -Uri $removeUrl -Headers $sender).StatusCode
}
Invoke-RestMethod "$url/accept" @post -Headers $recipient -Body $decision
Invoke-RestMethod "$base/friends" -Headers $sender
Invoke-RestMethod "$base/friends" -Headers $recipient
Invoke-RestMethod "$base/users/me/invitees" -Headers $sender

$pending = Invoke-RestMethod $url @post -Headers $sender -Body $body
$decision = @{ requestId = $pending.id } | ConvertTo-Json
Invoke-RestMethod "$url/reject" @post -Headers $recipient -Body $decision
```

После принятия заявки Анна и Борис видят друг друга в списках друзей. Оба удаления
возвращают `204`, повторное принятие прежней заявки оставляет списки пустыми.
У Анны остаётся один приглашённый. Последняя заявка получает статус `rejected`.

## REST API

Базовый адрес — `http://127.0.0.1:8080`. Для POST передавайте `Content-Type: application/json`
и JSON в UTF-8. Все маршруты, кроме `GET /health` и `POST /users`, требуют заголовок
`X-User-Id` с числовым ID текущего пользователя. Он имитирует установленную личность в учебном
проекте. Сервер слушает доступные сетевые интерфейсы. Используйте доверенную локальную сеть
и синтетические данные.

| Метод и путь | Параметры | Успешный ответ | Возможные ошибки HTTP |
| --- | --- | --- | --- |
| `GET /health` | Нет | `200`, текст `OK` | — |
| `POST /users` | `{"login":"anna"}`, можно добавить `"referralCode":"DEMO0001"` | `200`, поля `id`, `login`, `referralCode` и при регистрации по коду `inviterId` | 400, 409 |
| `GET /users/me` | Нет | `200`, поля `id`, `login`, `referralCode` | 401 |
| `GET /users/me/invitees` | Нет | `200`, `count` и массив `invitees` с ID и логинами | 401 |
| `POST /friend-requests` | `{"recipientId":2}` | `200`, заявка `pending`. Повтор возвращает прежний ID | 400, 401, 404, 409 |
| `GET /friend-requests/incoming` | Нет | `200`, `count` и массив `requests` с открытыми входящими заявками | 401 |
| `POST /friend-requests/accept` | `{"requestId":1}` | `200`, заявка `accepted` | 400, 401, 403, 404, 409 |
| `POST /friend-requests/reject` | `{"requestId":1}` | `200`, заявка `rejected` | 400, 401, 403, 404, 409 |
| `GET /friends` | Нет | `200`, `count` и массив `friends` с ID и логинами по возрастанию ID | 401 |
| `DELETE /friends?friendId=2` | Один параметр `friendId`, тело пустое | `204` без тела, в том числе при повторе | 400, 401 |

Код приглашения состоит из восьми заглавных латинских букв или цифр. Использовать его можно
многократно. При регистрации по коду сервис создаёт пользователя и реферальную связь в одной транзакции.
При принятии заявки сервис также за одну транзакцию меняет статус и создаёт дружбу.

В POST для заявок передавайте объект с одним полем. Размер всего тела запроса ограничен 1024 байтами.
ID должен быть положительным целым числом в диапазоне Java `long`. Только получатель
может принять или отклонить заявку. Повтор того же решения возвращает `200`.

Так выглядит ответ `GET /friend-requests/incoming` для получателя с ID 2.

```json
{"count":1,"requests":[{"id":1,"senderId":1,"recipientId":2,"status":"pending"}]}
```

### Ошибки

Например, при попытке принять чужую заявку сервис возвращает HTTP `403` и сообщение об ошибке.

```json
{"error":"not_recipient","message":"Only the recipient can decide on a request"}
```

| HTTP | Значения поля `error` |
| --- | --- |
| 400 | `invalid_json`, `invalid_login`, `invalid_referral_code`, `unknown_referral_code`, `invalid_id`, `self_request` |
| 401 | `unauthorized` — заголовок отсутствует, ID некорректен или пользователь не найден |
| 403 | `not_recipient` — пользователь не является получателем заявки |
| 404 | `recipient_not_found` или `request_not_found` |
| 409 | `login_taken`, `incoming_request_exists`, `already_friends`, `decision_conflict` |

Для неизвестного пути HTTP-сервер возвращает `404`, для неподдерживаемого метода — `405`
с заголовком `Allow`. Необработанная ошибка сервера даёт `500`.

## Тесты и сборка

Выполняйте команды из корня проекта в терминале с теми же переменными подключения к БД.
Для быстрых тестов без PostgreSQL оставьте `FRIENDS_DB_TEST` незаданной и выполните
`bash ./gradlew test` или `.\gradlew.bat test`.

Для полной проверки запустите PostgreSQL со схемой проекта. Тесты создают временные записи
и могут сдвинуть счётчики ID. Используйте тестовую базу.

**macOS и Linux**

```bash
FRIENDS_DB_TEST=true bash ./gradlew assemble checkstyleMain checkstyleTest jacocoTestCoverageVerification
```

**Windows PowerShell**

```powershell
$env:FRIENDS_DB_TEST = 'true'
.\gradlew.bat assemble checkstyleMain checkstyleTest jacocoTestCoverageVerification
```

Ожидаемый результат — `BUILD SUCCESSFUL`. Задача `jacocoTestCoverageVerification` запускает тесты,
строит отчёт и проверяет, что тесты покрыли не менее 50% строк основного кода.

| Результат | Где смотреть |
| --- | --- |
| Тесты JUnit | `build/reports/tests/test/index.html` |
| Покрытие JaCoCo | `build/reports/jacoco/test/html/index.html` |
| Checkstyle | `build/reports/checkstyle/` |
| Архивы приложения | `build/distributions/` |

[GitHub Actions](.github/workflows/ci.yml) выполняет сборку, тесты, Checkstyle и проверку
покрытия для изменений в `master` и pull request в эту ветку.

### Запуск собранного приложения без Gradle

Чтобы перенести приложение на другой компьютер, распакуйте ZIP из `build/distributions/`
целиком. Сохраните рядом папки `bin` и `lib`. На целевой машине нужны Java 21 и доступ
к подготовленной БД из шага 3. Для настройки подключения используйте те же переменные окружения.

Остановите предыдущий экземпляр Java сочетанием `Ctrl+C`. Из корня распакованного архива
выполните `bash bin/SF_FriendsService 8080` на macOS или Linux либо
`.\bin\SF_FriendsService.bat 8080` в PowerShell. Проверьте `GET /health` и профиль ранее
созданного пользователя. Для локальной сборки без распаковки архива используйте задачу
`installDist`. Она создаст такие же папки в `build/install/SF_FriendsService/`.

## Остановка и повторный запуск

1. В терминале с Java нажмите `Ctrl+C`. Для проверки перезапуска только приложения оставьте БД работающей и повторите шаг 5.
2. Чтобы остановить и базу, выполните `docker compose stop db` из корня проекта.
3. Для следующего запуска восстановите свои переменные окружения, выполните `docker compose up --wait db` и снова запустите Java. Загружать демоданные повторно не нужно.

Для проверки сохранности данных возьмите ID из шага 6. В примере указан ID `1`. Замените
его на фактический ID пользователя `smoke` и сравните логин и код с первым ответом.
В PowerShell замените `curl` на `curl.exe`.

```bash
curl -i -H 'X-User-Id: 1' http://127.0.0.1:8080/users/me
```

Данные хранятся в именованном томе `postgres-data`. Команда `docker compose down` удаляет
контейнеры и сеть проекта, сохраняя том. **Ключ `-v` при выполнении `down` удалит и том
с данными.** Для обычного перезапуска он не нужен.

<details>
<summary>Как получить чистую базу для повторной демонстрации и сохранить старую</summary>

Остановите Java и текущую базу через `docker compose stop db`. В новом терминале из корня
проекта задайте новое имя проекта Compose. Используйте имя, под которым базу ещё не запускали.

```bash
export COMPOSE_PROJECT_NAME=sf-friends-demo-2
docker compose up --wait db
```

В PowerShell сначала выполните `$env:COMPOSE_PROJECT_NAME = 'sf-friends-demo-2'`,
затем `docker compose up --wait db`. Compose создаст отдельный том и применит схему.
Повторите шаги 4–6. Для команд Compose в других терминалах задайте то же имя проекта.

Чтобы вернуться к исходной базе, остановите Java и новую базу, откройте терминал
с исходными настройками в прежней папке проекта и повторите шаги 3 и 5.

</details>

## Диагностика

| Симптом | Что проверить |
| --- | --- |
| `Cannot connect to the Docker daemon` | Запустите Docker Desktop или службу Docker Engine. Убедитесь, что `docker version` выводит раздел `Server` |
| `unknown flag: --wait` | Обновите плагин Compose. Используйте команду `docker compose` с пробелом |
| `port is already allocated` или `Address already in use` | При ошибке запуска контейнера измените `FRIENDS_DB_PORT`. При ошибке Java выберите другой HTTP-порт в `--args` |
| Gradle не находит Java 21 | Проверьте `java -version`, `javac -version` и `JAVA_HOME`. Если задаёте `JAVA_HOME`, укажите корень JDK 21, без `bin` |
| Ошибка первой загрузки Gradle или зависимостей | Проверьте интернет, настройки прокси и доступ к `services.gradle.org` и Maven Central |
| База не переходит в `healthy` | Выполните `docker compose ps -a` и `docker compose logs --tail=80 db`. Проверьте сообщения об инициализации схемы |
| `/health` работает, но `/users` возвращает `500` | Проверьте таблицы из шага 3, хост, порт, имя БД, пользователя и пароль в окружении Java. После изменения настроек перезапустите Java |
| Таблицы отсутствуют или схема устарела | При повторном запуске с заполненным томом файл `db/schema.sql` автоматически не выполняется. Для чистого прогона создайте отдельный проект Compose. Для существующей базы подготовьте миграцию |
| `duplicate key` при загрузке U1–U5 | Проверьте содержимое `users`. Если пользователи уже есть, используйте их текущие ID |
| `401 unauthorized` | Передайте числовой ID существующего пользователя из этой БД в заголовке `X-User-Id` |

## Устройство проекта

[FriendsService](src/main/java/ru/vovandiya/friends/FriendsService.java) собирает приложение
и подключает обработчики до запуска сервера. HTTP-слой использует `jdk.httpserver` из JDK,
Jackson обрабатывает JSON, а драйвер PostgreSQL выполняет запросы через JDBC.

| Пакет | Назначение |
| --- | --- |
| [web](src/main/java/ru/vovandiya/friends/web) | `WebServer` выбирает обработчик по методу и точному пути без строки запроса. `Handler` принимает `Request` и возвращает `Response` |
| [api](src/main/java/ru/vovandiya/friends/api) | Маршруты, проверка заголовка, разбор JSON и преобразование ошибок в HTTP-ответы |
| [service](src/main/java/ru/vovandiya/friends/service) | Регистрация, генерация кодов, проверка прав и принятие решений по заявкам |
| [db](src/main/java/ru/vovandiya/friends/db) | JDBC-хранилища и транзакции. Все изменения одной операции используют общее соединение из `Database.transaction` |

[Правила для участников](AGENTS.md) · [Пример добавления маршрута и HTTP-теста](docs/example-pull-request.md) · [Запуски CI](https://github.com/Martell805/SF_FriendsService/actions)
