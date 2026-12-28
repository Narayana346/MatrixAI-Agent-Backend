#!/usr/bin/env bash
# Shared deploy logic for a single backend service: build + push its image via
# Jib, apply its k8s manifest, then restart the deployment to pick up the new
# :latest image. Call via the per-service deploy.sh wrapper (e.g.
# intelligence-service/deploy.sh) rather than running this directly.
set -euo pipefail

NAMESPACE="matrix-core"

usage() {
    echo "Usage: $0 <service-name>" >&2
    echo "  service-name: account-service | api-gateway | config-service | intelligence-service | workspace-service" >&2
    exit 1
}

[ $# -eq 1 ] || usage
SERVICE="$1"

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SERVICE_DIR="$ROOT_DIR/$SERVICE"
MANIFEST="$ROOT_DIR/k8s/services/$SERVICE.yaml"

[ -d "$SERVICE_DIR" ] || { echo "No such service directory: $SERVICE_DIR" >&2; exit 1; }
[ -f "$MANIFEST" ] || { echo "No k8s manifest found at $MANIFEST" >&2; exit 1; }

IMAGE="docker.io/narayana345/matrix-$SERVICE:latest"

echo "==> [$SERVICE] building image and pushing to Docker Hub ($IMAGE)"
(cd "$SERVICE_DIR" && ./mvnw -q clean package -DskipTests)
echo "==> [$SERVICE] pushed $IMAGE"

echo "==> [$SERVICE] applying k8s manifest"
kubectl apply -f "$MANIFEST"

echo "==> [$SERVICE] restarting deployment in namespace $NAMESPACE"
kubectl rollout restart "deployment/$SERVICE" -n "$NAMESPACE"

echo "==> [$SERVICE] waiting for rollout to complete"
kubectl rollout status "deployment/$SERVICE" -n "$NAMESPACE"

echo "==> [$SERVICE] deployed"
