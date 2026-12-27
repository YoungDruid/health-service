#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
k() { kubectl --context=minikube -n profile-bff "$@"; }
if [[ "${PREBUILT:-0}" != 1 ]]; then
  mvn clean package
  minikube -p minikube image build -t profile-bff:dev .
fi
kubectl --context=minikube create namespace profile-bff --dry-run=client -o yaml | kubectl --context=minikube apply -f -
k apply -f k8s/app/configmap.yaml
if ! k get secret health-service-secret >/dev/null 2>&1; then
  kubectl --context=minikube -n profile-bff create secret generic health-service-secret \
    --from-literal=DB_USERNAME=appuser --from-literal=DB_PASSWORD="$(openssl rand -hex 24)"
fi
k apply -f logging/postgres.yaml
k rollout status deployment/users-db --timeout=6m
k delete job database-migration --ignore-not-found
k apply -f k8s/migration
k wait --for=condition=complete job/database-migration --timeout=6m
if k get deployment/profile-bff >/dev/null 2>&1; then
  k apply -f auth/app.yaml
  k rollout restart deployment/profile-bff
else
  k apply -f auth/app.yaml
fi
k rollout status deployment/profile-bff --timeout=9m
