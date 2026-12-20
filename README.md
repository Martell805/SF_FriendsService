# SF Friends Service

## Запуск

Нужен JDK 21. Gradle Wrapper скачивает нужную версию Gradle при первом запуске.

```bash
bash ./gradlew run
curl -i http://localhost:8080/health
```

В PowerShell запустите `.\gradlew.bat run` и в другом терминале выполните
`curl.exe -i http://localhost:8080/health`.
Для другого порта передайте `--args="9090"` задаче `run`.

| Метод и путь | Ответ |
| --- | --- |
| `GET /health` | `200 OK`, текст `OK` в UTF-8 |

## Регистрация и рефералы

Нужна база PostgreSQL из `docker compose up --wait db`. Тела запросов и ответов — JSON в UTF-8.
Ошибки приходят как `{"error": "<код>", "message": "<описание>"}`.

| Метод и путь | Параметры | Успешный ответ | Ошибки |
| --- | --- | --- | --- |
| `POST /users` | JSON `login`, необязательный `referralCode` | `200 OK`, `{id, login, referralCode, inviterId?}` | `400 invalid_json`, `400 invalid_login`, `400 invalid_referral_code`, `400 unknown_referral_code`, `409 login_taken` |
| `GET /users/me` | Заголовок `X-User-Id` | `200 OK`, `{id, login, referralCode}` | `401 unauthorized` |
| `GET /users/me/invitees` | Заголовок `X-User-Id` | `200 OK`, `{count, invitees: [{id, login}]}` | `401 unauthorized` |

`POST /users` выдаёт постоянный код формата `[A-Z0-9]{8}`. С `referralCode` пользователь и приглашение создаются
в одной транзакции, а в ответе появляется `inviterId`. Заголовок `X-User-Id` обязателен для защищённых маршрутов;
отсутствующий или неизвестный ID даёт `401`.

## Веб-фреймворк

Пакет `ru.vovandiya.friends.web` оборачивает `HttpServer` из модуля JDK `jdk.httpserver`.
ТЗ запрещает комплексные серверные фреймворки, включая Spring, Quarkus и Micronaut,
и допускает специализированные библиотеки для JSON и работы с БД. Зарегистрируйте обработчики
в точке сборки приложения до вызова `start()`.

```java
WebServer server = new WebServer(new InetSocketAddress(8080));
server.route("GET", "/health", request -> Response.text(200, "OK"));
server.start();
```

- `WebServer` выбирает обработчик по HTTP-методу и точному пути. Строка запроса не влияет на маршрутизацию.
  Закрывайте сервер через `close()` или `try` с ресурсами. При указании порта `0` метод `port()` возвращает порт после `start()`.
- `Handler` получает `Request` и возвращает `Response`. В запросе доступны метод, URI, заголовок по имени
  и поток тела. Тело запроса доступно во время выполнения обработчика.
- `Response.text(status, body)` возвращает текст UTF-8. Конструктор `Response` принимает также `Content-Type`.
- Для неизвестного пути сервер возвращает `404`. Для неподдерживаемого метода он возвращает `405`
  с заголовком `Allow`. Исключение из обработчика преобразуется в `500`.

[Пример pull request](docs/example-pull-request.md) добавляет `GET /hello`, HTTP-тест и описание маршрута.

## PostgreSQL

Установите Docker с Compose и запустите базу из корня проекта.

```bash
docker compose up --wait db
docker compose exec db psql -U friends -d friends -c '\dt'
```

PostgreSQL 17 по умолчанию слушает `127.0.0.1:5432`. Локальные значения имени базы, пользователя и пароля — `friends`.
Для других значений задайте `FRIENDS_DB_PORT`, `FRIENDS_DB_NAME`, `FRIENDS_DB_USER` и `FRIENDS_DB_PASSWORD`
в окружении Compose и приложения. `Database.fromEnvironment()` дополнительно читает `FRIENDS_DB_HOST`.
`docker compose down` останавливает сервис с сохранением данных. Схема из [db/schema.sql](db/schema.sql) выполняется
при первом запуске с пустым томом. Для следующих изменений схемы добавляйте миграции для существующих баз.

Для демонстрации загрузите [db/demo-data.sql](db/demo-data.sql) один раз в чистую базу. Скрипт выведет реальные числовые
ID для соответствия обозначениям U1–U5 из ТЗ.

```bash
docker compose exec -T db psql -v ON_ERROR_STOP=1 -U friends -d friends < db/demo-data.sql
```

В PowerShell передайте файл через `Get-Content -Raw db/demo-data.sql | docker compose exec -T db psql -v ON_ERROR_STOP=1 -U friends -d friends`.

### JDBC-сервисы

Хранилища в пакете `ru.vovandiya.friends.db` используют одно соединение из `Database.transaction(...)`.
Передавайте его во все хранилища, которые участвуют в операции. При исключении транзакция откатится.
Например, сервис регистрации может создать пользователя и записать приглашение так.

```java
User user = database.transaction(connection -> {
    User created = new Users(connection).tryCreate(login, generatedCode).orElseThrow();
    new Referrals(connection).add(new Referral(inviterId, created.id()));
    return created;
});
```

- `Users` создаёт пользователя и ищет по ID или реферальному коду. `tryCreate` возвращает пустой `Optional`
  при конфликте кода, и вызывающий сервис может повторить генерацию в той же транзакции.
- `Referrals` записывает приглашение, находит пригласившего и возвращает список приглашённых с ID и логинами.
- `FriendRequests` создаёт и читает заявки, ищет открытую заявку между двумя пользователями и сохраняет решение
  получателя. В случае пустого результата `decide` используйте `findById`, чтобы определить причину и ответ по ТЗ.
- `Friendships` добавляет, проверяет и удаляет связь и возвращает список друзей. Порядок пары ID не влияет на результат.
  При принятии заявки сохраните решение и создайте дружбу в одной транзакции. При повторном решении работать со связью не нужно.

## Заявки в друзья

Маршруты используют тот же заголовок `X-User-Id` и формат ошибок, что и `GET /users/me`.
В POST передавайте `Content-Type: application/json` и объект с одним полем (до 1024 байт).
Значение поля — положительное целое число в диапазоне Java `long`. ID отправителя берётся из заголовка.

| Метод и путь | Параметры | Ответ `200 OK` |
| --- | --- | --- |
| `POST /friend-requests` | `{"recipientId":2}` | Заявка `pending`. Повтор возвращает тот же ID |
| `GET /friend-requests/incoming` | Без тела | Только свои входящие `pending` по возрастанию ID |
| `POST /friend-requests/accept` | `{"requestId":1}` | Заявка `accepted` |
| `POST /friend-requests/reject` | `{"requestId":1}` | Заявка `rejected` |

POST возвращает объект заявки. GET возвращает количество и массив таких объектов.

```json
{"count":1,"requests":[{"id":1,"senderId":1,"recipientId":2,"status":"pending"}]}
```

- `400` — `invalid_json` (формат тела), `invalid_id` (значение ID) или `self_request` (отправка себе).
- `401 unauthorized` — заголовок отсутствует, некорректен или пользователь не найден.
- `403 not_recipient` — решение пытается принять другой пользователь.
- `404` — `recipient_not_found` или `request_not_found`.
- `409` — `incoming_request_exists` (встречная заявка), `already_friends` или `decision_conflict` (смена решения).

Принятие заявки и создание дружбы выполняются в одной транзакции. Повтор решения возвращает `200`
без изменения данных, в том числе после удаления дружбы. После отклонения можно создать новую заявку.
Реферальная связь сохраняется при любом решении.

### Проверка через PowerShell

Запустите БД и приложение. В другом терминале зарегистрируйте двух пользователей и передайте полученные ID
в маршруты заявок. При каждом запуске примера создаётся новая пара пользователей.

```powershell
$base = 'http://localhost:8080'
$post = @{ Method = 'Post'; ContentType = 'application/json' }
$key = [guid]::NewGuid().ToString('N')
$a = Invoke-RestMethod "$base/users" @post -Body (@{ login = "a-$key" } | ConvertTo-Json)
$body = @{ login = "b-$key"; referralCode = $a.referralCode } | ConvertTo-Json
$b = Invoke-RestMethod "$base/users" @post -Body $body
$sender = @{ 'X-User-Id' = "$($a.id)" }
$recipient = @{ 'X-User-Id' = "$($b.id)" }
$url = "$base/friend-requests"
$body = @{ recipientId = $b.id } | ConvertTo-Json
$pending = Invoke-RestMethod $url @post -Headers $sender -Body $body
Invoke-RestMethod "$url/incoming" -Headers $recipient
$decision = @{ requestId = $pending.id } | ConvertTo-Json
Invoke-RestMethod "$url/accept" @post -Headers $recipient -Body $decision
Invoke-RestMethod "$url/incoming" -Headers $recipient
```

До принятия ожидается `count = 1`, после — `count = 0`. Для проверки отказа замените `/accept` на `/reject`.

## Список друзей

Оба маршрута определяют текущего пользователя по заголовку `X-User-Id`. Тело запроса не требуется.

| Метод и путь | Параметры | Успешный ответ | Ошибки |
| --- | --- | --- | --- |
| `GET /friends` | Без параметров | `200 OK`, `{"count":1,"friends":[{"id":2,"login":"bob"}]}` | `401 unauthorized` |
| `DELETE /friends` | В строке запроса `?friendId=2` | `204 No Content` без тела, в том числе при повторе | `400 invalid_id`, `401 unauthorized` |

Список содержит только текущих друзей в порядке возрастания ID. Пустой список — `{"count":0,"friends":[]}`.
Любой участник может удалить дружбу сразу у обоих. Если связи нет, ответ также будет `204`.
Приглашение по реферальному коду и статус заявки `accepted` сохраняются. Повторное принятие той же заявки
возвращает `200` без восстановления дружбы. Чтобы снова стать друзьями, нужно принять новую заявку.

- `400 invalid_id` — укажите единственный параметр `friendId` с положительным целым ID другого пользователя
  в диапазоне Java `long`.
- `401 unauthorized` — заголовок `X-User-Id` отсутствует, некорректен или пользователь не найден.

Выполните [пример с принятием заявки](#проверка-через-powershell) и продолжите в том же окне PowerShell.

```powershell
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
```

Сначала в каждом списке по одному другу. Оба удаления возвращают `204`. После повторного принятия
оба списка пусты, а в списке приглашённых у отправителя остаётся второй пользователь.

## Проверки

```bash
docker compose up --wait db
FRIENDS_DB_TEST=true bash ./gradlew assemble checkstyleMain checkstyleTest jacocoTestCoverageVerification
```

В PowerShell задайте `$env:FRIENDS_DB_TEST = 'true'` и используйте `.\gradlew.bat` с теми же задачами.
`test` запускает быстрые HTTP-тесты и при `FRIENDS_DB_TEST=true` добавляет тесты на настоящей БД.
`jacocoTestCoverageVerification` автоматически запускает тесты, строит отчёт и требует покрытия минимум 50% строк
в основном коде проекта.

[GitHub Actions](.github/workflows/ci.yml) запускает независимые джобы `build`, `test`, `checkstyle` и `coverage`
при push в `master`, открытии, переоткрытии или обновлении pull request в `master`. Джобы `test` и `coverage`
поднимают PostgreSQL через Compose. Результаты проверок и отчёт JaCoCo доступны в артефактах запуска.

[Правила для участников](AGENTS.md)

## План по ТЗ на пять частей

1. **Веб-фреймворк и CI.** Поддерживать собственный HTTP-слой на `jdk.httpserver`, Gradle, Checkstyle
   и GitHub Actions. Согласовать маршруты, форматы JSON и единую структуру ошибок. Добавить общую проверку
   тестового заголовка `X-User-Id` для защищённых операций (`401` при отсутствующем или неизвестном ID).
   Сервисы предметной области проверяют права на конкретные объекты (`403`). Регистрация открыта.
2. **Регистрация и рефералы.** Возвращать `200` при регистрации со своим ID и новым постоянным уникальным кодом
   формата `[A-Z0-9]{8}`. При коллизии кода повторять генерацию. При регистрации по коду возвращать также ID пригласившего
   и создавать пользователя и приглашение в одной транзакции. Запись о пригласившем остаётся неизменной; дружба создаётся
   при принятии заявки. Проверить `400` для неизвестного кода, `409` для занятого логина и отсутствие записей после отказа.
   Добавить чтение своего кода и списка приглашённых с ID, логином и количеством.
3. **Заявки в друзья.** Реализовать отправку и просмотр собственных входящих `pending`, принятие и отклонение получателем.
   Повторная отправка возвращает тот же ID, встречная заявка и заявка действующему другу дают `409`, заявка себе даёт `400`,
   неизвестный получатель даёт `404`. При принятии сохранять `accepted` и создавать дружбу в одной транзакции.
   При отклонении сохранять `rejected` и разрешать новую заявку. Повтор того же решения возвращает `200`, смена решения — `409`.
4. **Список друзей.** Возвращать ID и логины собственных текущих друзей. Удалять дружбу у обоих участников,
   возвращая `204` и при повторном удалении. Проверить, что история приглашения сохраняется, а повторное принятие старой заявки
   возвращает `200` без восстановления связи.
5. **Документация, развёртывание и защита.** Собрать инструкцию запуска с чистого окружения, настройки PostgreSQL
   и загрузки тестовых данных. Описать архитектуру, модель и API с примерами JSON и ошибок.
   Подготовить HTTP-запросы, ожидаемые ответы и проверки состояния БД для всех 13 сценариев §6.2,
   включая сохранность данных после перезапуска. Составить единый командный отчёт со ссылками и результатами тестов.
   Подготовить презентацию до 10 слайдов без титульного листа в PDF и PPTX, распределить выступление и вопросы,
   указать вклад участников и отрепетировать 7-минутную демонстрацию. На вопросы отведено ещё 7 минут.

Схема PostgreSQL, сущности и JDBC-сервисы подготовлены отдельно. Частям 2–4 нужно согласовать HTTP-контракты с частью 1,
а частям 3 и 4 — контракт создания и удаления дружеской связи.
Исходящие заявки, отмена `pending` с переходом в `cancelled` и параллельные конфликтующие запросы относятся к дополнительному заданию.
