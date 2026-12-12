# Черновик pull request · Добавить GET /hello

Исходная ветка `codex/example-hello`. Целевая ветка `master` с базовой версией фреймворка.

## Что меняется

- В точке сборки приложения регистрируется `GET /hello` через `WebServer.route`.
- Обработчик отвечает `200 OK` и возвращает `Hello, Friends Service!` в UTF-8.
- HTTP-тест отправляет запрос реальному серверу и проверяет статус и тело ответа.
- README пополняется описанием маршрута и примером запроса.

## Как проверить

```bash
docker compose up --wait db
FRIENDS_DB_TEST=true bash ./gradlew assemble checkstyleMain checkstyleTest jacocoTestCoverageVerification
bash ./gradlew run
```

```bash
curl -i http://localhost:8080/hello
```

Ожидается статус `200` и тело `Hello, Friends Service!`.

## Как открыть пример на GitHub

Когда базовый коммит окажется в `master` на GitHub, примените [патч примера](example-hello.patch)
из корня чистого рабочего дерева и отправьте ветку. Команда `gh` требует установленный GitHub CLI и вход в аккаунт.

```bash
git switch master
git switch -c codex/example-hello
git apply --check docs/example-hello.patch
git apply docs/example-hello.patch
git add README.md src/main/java/ru/vovandiya/friends/FriendsService.java src/test/java/ru/vovandiya/friends/FriendsServiceTest.java
git commit -m "Add example hello route"
git push -u origin codex/example-hello
gh pr create --draft --base master --head codex/example-hello --title 'Добавить GET /hello' --body 'Демонстрирует WebServer.route. Проверка — Gradle test и GET /hello, ожидается 200 и Hello, Friends Service!'
```
