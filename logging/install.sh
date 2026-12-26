#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
k() { kubectl --context=minikube -n logging "$@"; }
mvn -q clean package
minikube -p minikube image build -t health-service:efk .
kubectl --context=minikube create namespace logging --dry-run=client -o yaml | kubectl --context=minikube apply -f -
k apply -f k8s/app
k apply -k logging
for object in deployment/users-db statefulset/elasticsearch daemonset/fluent-bit; do
  k rollout status "$object" --timeout=10m
done
k delete job database-migration --ignore-not-found
k apply -f k8s/migration
k wait --for=condition=complete job/database-migration --timeout=6m
k logs job/database-migration
k apply -k k8s
k rollout restart deployment/health-service
k rollout status deployment/health-service --timeout=10m
k rollout status deployment/kibana --timeout=10m
k get pods
