#!/bin/sh
# Deploys one version of the images published on ghcr.io on this server (see docs/deployment.md):
#
#   ./deploy.sh sha-1a2b3c4     # the image of one commit of main (what the deploy workflow passes)
#   ./deploy.sh 1.2.0           # a release
#
# Run from anywhere: it works in its own folder, next to the Compose files and infra/.env.
# Pulls every image first (nothing is stopped if one is missing), brings the databases and the PostgreSQL role of
# each service up to date, then recreates the containers whose image changed and waits until each one is healthy.
# If one never gets healthy, the version that was running before is started again and the script fails: the server
# is left with a working stack.
set -eu

cd "$(dirname "$0")"

tag=${1:?usage: ./deploy.sh <image tag>, e.g. sha-1a2b3c4 or 1.2.0}

if [ ! -f .env ]; then
  echo "infra/.env is missing: copy .env.example to .env and set at least JWT_PRIVATE_KEY, JWT_PUBLIC_KEY, SERVICE_TOKEN_SECRET, POSTGRES_PASSWORD, AUTH_DB_PASSWORD, PRODUCT_DB_PASSWORD, ORDER_DB_PASSWORD, PAYMENT_DB_PASSWORD, NOTIFICATION_DB_PASSWORD, HR_DB_PASSWORD, HR_SYNC_DB_PASSWORD, RABBITMQ_PASSWORD, METRICS_PASSWORD and GRAFANA_ADMIN_PASSWORD" >&2
  exit 1
fi

# The tag running now, written by the last successful deploy
previous=$(cat .deployed-tag 2>/dev/null || true)

compose() {
  docker compose -f docker-compose.yml -f docker-compose.ghcr.yml -f docker-compose.prod.yml --profile app "$@"
}

# PostgreSQL only runs init-databases.sql on an empty volume: run here again, it creates the roles on a volume from
# before them, and applies a password changed in .env. Read from the standard input and not from the file mounted
# in the container, which stays the old one until the container is recreated
roles() {
  compose up --detach --wait --wait-timeout 120 postgres &&
    compose exec -T postgres psql -X -q -v ON_ERROR_STOP=1 -U ecommerce -d ecommerce < postgres/init-databases.sql
}

start() {
  # Wins over an IMAGE_TAG written in .env
  export IMAGE_TAG="$1"
  compose pull --quiet &&
    roles &&
    compose up --detach --wait --wait-timeout 300 --remove-orphans
}

echo "Deploying $tag (running now: ${previous:-nothing})"

if ! start "$tag"; then
  echo "$tag did not start" >&2
  compose ps >&2
  if [ -n "$previous" ] && [ "$previous" != "$tag" ]; then
    echo "Starting $previous again" >&2
    start "$previous" || echo "$previous did not start either" >&2
  fi
  exit 1
fi

echo "$tag" > .deployed-tag

# A file mounted in a container that only changed in infra/ does not recreate it: restarted, these two read the
# alert rules and the start script of this version. The metrics and the silences are in volumes
compose restart prometheus alertmanager || echo "The alert rules may be those of the previous version" >&2

# Images no container uses and older than a week: the disk does not fill up with every version of main,
# and the last ones stay here for a quick roll back
docker image prune --all --force --filter "until=168h" > /dev/null

compose ps
echo "Deployed $tag"
