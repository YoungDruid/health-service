# Аутентификация и BFF

Вариант 1. Клиент регистрируется, открывает свой профиль и редактирует имя, фамилию и телефон. Подмена ID не даёт доступа к другой записи. [Коллекция Postman](../postman/profile.postman_collection.json) и [протокол Newman](newman.txt) входят в репозиторий.

![Взаимодействие клиента, BFF и PostgreSQL](architecture.png)

## Архитектура

BFF реализован внутри Spring Boot. Он хранит состояние входа на сервере и отдаёт клиенту только поля профиля. Spring Security проверяет пароль через BCrypt с параметром сложности 12. В PostgreSQL сохраняется хеш. Имя входа и email уникальны. Регистрация не выполняет вход. При успешной аутентификации идентификатор сессии меняется, а в principal записывается ID из БД. Клиент получает HttpOnly cookie PROFILESESSION с SameSite=Strict и Path=/api. Неактивная сессия истекает через 30 минут. Выход инвалидирует сессию и удаляет cookie.

Для GET и PUT /api/profile сервер выбирает запись по ID из principal. На маршруте с явным ID сначала проверяется совпадение с principal. Чужой ID возвращает 403 до обращения к записи. DTO редактирования не содержит ID, имени входа, email и пароля. Старый маршрут /user закрыт в этой сборке. Для предыдущего задания по EFK используйте отдельную версию 9087479.

Одна реплика BFF хранит сессии в памяти. После перезапуска нужен новый вход. Для масштабирования потребуется общее хранилище сессий. PostgreSQL использует PVC, Job идемпотентно создаёт схему перед стартом. Индивидуальный пароль БД генерируется при первой установке и хранится в Secret. Ранее созданные строки без хеша не допускаются к входу.

## Установка из корня проекта

Нужны Docker, Minikube с provisioner, kubectl, JDK 17+, Maven, OpenSSL и Newman. В файле hosts должна быть запись `127.0.0.1 arch.homework` для локального port-forward. Для всех команд используется контекст minikube.

```bash
minikube start
kubectl --context=minikube create namespace profile-bff --dry-run=client -o yaml | kubectl --context=minikube apply -f -
bash auth/install.sh
kubectl --context=minikube -n profile-bff get pods,svc,pvc
```

Скрипт также создаёт namespace самостоятельно. Он собирает образ profile-bff:dev внутри Minikube. Если образ уже собран в этом профиле, используйте `PREBUILT=1 bash auth/install.sh`. Повторная установка пересоздаёт Job и перезапускает BFF.

### Прямой доступ для проверки

Оставьте команду работающей в первом терминале.

```bash
kubectl --context=minikube -n profile-bff port-forward svc/profile-bff 18080:8000
```

Во втором терминале из корня проекта выполните

```bash
newman run postman/profile.postman_collection.json --env-var baseUrl=http://arch.homework:18080 --color off
```

### Доступ через nginx-ingress

Отдельный API Gateway не требуется. Если nginx-ingress уже установлен, пропустите первую команду. Путь /api имеет приоритет над существующим маршрутом / на том же хосте.

```bash
minikube addons enable ingress
kubectl --context=minikube -n ingress-nginx rollout status deployment/ingress-nginx-controller
kubectl --context=minikube -n profile-bff apply -f auth/ingress.yaml
kubectl --context=minikube -n ingress-nginx port-forward svc/ingress-nginx-controller 18082:80
```

В другом терминале запустите `newman run postman/profile.postman_collection.json --env-var baseUrl=http://arch.homework:18082`. Если Ingress доступен на arch.homework:80, достаточно `newman run postman/profile.postman_collection.json`. Начальное значение переменной коллекции baseUrl — http://arch.homework. Для Postman импортируйте JSON, выберите адрес и запускайте всю коллекцию с включённым cookie jar.

На проверочном кластере admission webhook nginx отклонил Ingress из-за недоверенного сертификата. Подтверждённый прогон выполнен напрямую через Service. Проверка TLS webhook осталась включённой. HTTP предназначен только для локального задания. Для внешней публикации настройте HTTPS, отдельный доверенный домен и COOKIE_SECURE=true.

## Контракт и тесты

| Запрос | Результат |
|---|---|
| GET /api/auth/csrf | 200, поле token для заголовка X-CSRF-TOKEN |
| POST /api/auth/register | JSON username, email, password. 201 с ID, 409 при конфликте |
| POST /api/auth/login | Форма username и password. 204 или 401 |
| GET /api/profile или /api/profile/{id} | 200, только свой профиль |
| PUT /api/profile или /api/profile/{id} | JSON firstName, lastName, phone. 200 с сохранёнными полями |
| POST /api/auth/logout | 204, сессия закрыта |

Для POST и PUT нужен CSRF-токен текущей сессии. Обновляйте его после входа и выхода. С валидным CSRF гостевой PUT возвращает 401. Отсутствующий CSRF даёт 403 независимо от входа.

Newman генерирует случайные логины, пароли, адреса и данные профиля. Проверяет отказ гостю, отсутствие CSRF, вход, изменение и повторное чтение, выход, вход второго пользователя и отказ в обеих операциях с чужим ID. В конце первый пользователь входит снова и проверяет сохранность записи. Данные запросов и ответов печатаются через console.log с маскированием паролей и CSRF. Каждая итерация оставляет две тестовые учётные записи в учебной БД.

Локальный тест `mvn test` использует H2 и два независимых HTTP-клиента. Дополнительно проверяет неверный пароль и закрытие старого маршрута. Контрольный прогон Newman на PostgreSQL — 24 запроса, 60 проверок, 0 ошибок.
