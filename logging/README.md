# Централизованное логирование User CRUD

Команды выполняются из корня репозитория. Нужны Docker, Minikube с динамическим provisioner, kubectl, JDK 17+, Maven, bash, curl, Python 3 и jq. Для отдельного учебного кластера выделите Docker Desktop хотя бы 8 ГиБ памяти. Если в профиле уже работает мониторинг, проверьте свободную память и CPU.

```bash
minikube start --cpus=4 --memory=6144
kubectl --context=minikube create namespace logging --dry-run=client -o yaml | kubectl --context=minikube apply -f -
bash logging/install.sh
bash logging/demo.sh
```

Установщик также создаёт namespace при его отсутствии. Он собирает JAR и локальный образ, применяет конфигурацию БД и EFK, ждёт готовности PostgreSQL, Elasticsearch и Fluent Bit, пересоздаёт только Job database-migration и запускает приложение. Для повторного запуска используется тот же PVC и идемпотентный SQL. При обновлении ConfigMap Fluent Bit выполните `kubectl -n logging rollout restart ds/fluent-bit`.

Используйте только изолированный локальный кластер. В учебном стенде у PostgreSQL демонстрационные реквизиты, а у Elasticsearch и Kibana 7.17.28 отключена аутентификация. Эта версия выбрана для интерфейса Index Patterns. NodePort открывает доступ к логам всех namespace. Не выставляйте его в публичную сеть. Для постоянной эксплуатации нужны поддерживаемая версия, TLS, разграничение доступа и политика очистки индексов.

## Проверка

Сценарий demo.sh создаёт временного пользователя, читает и меняет запись, отправляет пустой JSON (400), повторяет INSERT с уже занятым username (500, ошибка ограничения UNIQUE), удаляет созданную запись (204) и запрашивает её снова (404). Он сверяет список событий последнего часа в Elasticsearch, создаёт шаблон через [Kibana Saved Objects API](https://www.elastic.co/guide/en/kibana/7.17/saved-objects-api-create.html) и оставляет порты открытыми до Ctrl+C. После перезапуска стенда повторите установку для новых событий миграции и старта.

Откройте [Kibana](http://127.0.0.1:15601/app/discover). Альтернатива для NodePort — `minikube service kibana-service -n logging`.

1. В Stack Management → Index Patterns откройте fluent-bit-logs-* и проверьте поле времени @timestamp. Если шаблона нет, выберите Create index pattern, введите эту маску и выберите @timestamp. Сделайте первый снимок с именем шаблона и полем времени.
2. В Discover выберите шаблон, период Last 1 hour и колонки level, event, user_id, method, path, kubernetes.pod_name. Для второго снимка примените первый запрос ниже. Для просмотра ошибок и миграций последовательно примените остальные запросы. Вместо 42 подставьте ID из demo.sh.
3. demo.sh сохраняет гистограмму «User CRUD — события по уровням». Откройте её в Visualize Library и выберите Last 1 hour. Для ручного создания в Visualize Library → Create visualization → Lens выберите тот же шаблон, период Last 1 hour и фильтр service: "user-service". Для Stacked bar задайте горизонтальную ось Date histogram по @timestamp, вертикальную Count of records, разбивку Top values по level.keyword. Сохраните как «Количество событий по уровням за час».

```text
service: "user-service" and level: (INFO or WARN or ERROR) and not path: "/health/"
service: "user-service" and level: (WARN or ERROR)
event: "user_created" and user_id: 42
component: "migration" and kubernetes.namespace_name: "logging"
event: ("app_started" or "app_stopping")
```

Для проверки штатной остановки выполните в другом терминале `kubectl -n logging rollout restart deployment/health-service` и обновите Discover. При SIGKILL приложение не успеет записать событие. При смене пода port-forward API может завершиться.

## Как проходят события

Spring Boot пишет JSON Logstash в stdout. IP относится к непосредственному клиенту TCP. Тела запросов в события не включаются. Job пишет JSON до SQL и после него, при сбое возвращает ненулевой код. Fluent Bit читает Docker/CRI на каждой ноде, исключает собственный контейнер, дополняет записи метаданными и разбирает JSON приложения и Job в namespace logging. [Выход Elasticsearch](https://docs.fluentbit.io/manual/pipeline/outputs/elasticsearch) формирует @timestamp из времени контейнерной записи и ежедневный индекс fluent-bit-logs-YYYY.MM.DD. Позиции tail и очередь сохраняются на ноде. PostgreSQL и Elasticsearch используют отдельные PVC.

```bash
kubectl -n logging get pods,pvc,svc
kubectl -n logging logs job/database-migration
kubectl -n logging logs deploy/health-service --tail=20
kubectl -n logging logs ds/fluent-bit --tail=30
kubectl -n logging get events --sort-by=.lastTimestamp
curl -s 'http://127.0.0.1:19200/_cat/indices/fluent-bit-logs-*?v'
```

## Результат проверки в Minikube

Сервис создал пользователя 1, прочитал и обновил его (200), отклонил пустой JSON (400), вернул 500 при нарушении UNIQUE, удалил запись (204) и вернул 404 при повторном чтении. Повторный запуск миграции подтвердил идемпотентность SQL. После остановки приложения Elasticsearch принял app_stopping. В [выгрузке Elasticsearch](evidence/elasticsearch.jsonl) сохранены 20 событий без запросов проверки здоровья.

[Шаблон индекса](evidence/index-patterns.jpg) · [Поле времени](evidence/fields.jpg) · [Гистограмма](evidence/levels.jpg)

![Discover с фильтром событий приложения и миграций](evidence/discover.jpg)
