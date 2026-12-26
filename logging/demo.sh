#!/usr/bin/env bash
set -euo pipefail
k() { kubectl --context=minikube -n logging "$@"; }
k port-forward svc/health-service 18000:8000 >/dev/null &
api=$!
k port-forward svc/kibana-service 15601:5601 >/dev/null &
ui=$!
k port-forward svc/elasticsearch 19200:9200 >/dev/null &
es=$!
trap 'kill "$api" "$ui" "$es" 2>/dev/null || true' EXIT
base=http://127.0.0.1:18000
for url in "$base/health/" http://127.0.0.1:15601/api/status http://127.0.0.1:19200; do
  curl -fsS --retry 15 --retry-connrefused "$url" >/dev/null
done
name="demo-$(date +%s)-$$"
body=$(jq -nc --arg n "$name" '{username:$n,email:($n+"@example.org")}')
request() {
  local response code
  response=$(curl -sS -w '%{http_code}' -X "$1" "$base/user$2" -H 'Content-Type: application/json' -d "${4:-}")
  code="${response: -3}"
  echo "$1 /user$2 → $code" >&2
  [[ "$code" == "$3" ]] || exit 1
  printf '%s' "${response%???}"
}
id=$(request POST '' 200 "$body" | jq -er .id)
request GET "/$id" 200 >/dev/null
request PUT "/$id" 200 "$(jq '.firstName="Test"' <<<"$body")" >/dev/null
request POST '' 400 '{}'
# Нарушение UNIQUE в тестовой базе.
request POST '' 500 "$body"
request DELETE "/$id" 204
request GET "/$id" 404
for i in {1..30}; do
  events=$(curl -fsS 'http://127.0.0.1:19200/fluent-bit-logs-*/_search' -H 'Content-Type: application/json' -d '
  {"size":0,"query":{"bool":{"filter":[{"term":{"service.keyword":"user-service"}},{"range":{"@timestamp":{"gte":"now-1h"}}}]}},"aggs":{"events":{"terms":{"field":"event.keyword","size":50}}}}' | jq -r '.aggregations.events.buckets[].key' || true)
  missing=""
  for event in migration_started migration_completed app_started http_request user_created user_read user_updated user_deleted validation_failed user_missing database_error; do
    grep -qx "$event" <<<"$events" || missing="$missing $event"
  done
  [[ -z "$missing" ]] && break
  sleep 3
done
[[ -z "$missing" ]] || { echo "Не найдены события$missing"; exit 1; }
echo "$events"
curl -fsS -X POST 'http://127.0.0.1:15601/api/saved_objects/index-pattern/users-logs?overwrite=true' -H 'kbn-xsrf: demo' -H 'Content-Type: application/json' -d '{"attributes":{"title":"fluent-bit-logs-*","timeFieldName":"@timestamp"}}' >/dev/null
python3 "$(dirname "$0")/visualization.py" http://127.0.0.1:15601
echo "Kibana http://127.0.0.1:15601/app/discover — user_id: $id. Ctrl+C завершит port-forward."
wait
