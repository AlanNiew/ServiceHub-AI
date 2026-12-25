#!/usr/bin/env bash
set -euo pipefail

if [[ $# -ne 1 || ! -f "$1" ]]; then
  echo "Usage: MYSQL_PASSWORD=... $0 backup.sql.gz" >&2
  exit 2
fi
if [[ -z "${MYSQL_PASSWORD:-}" ]]; then
  echo "MYSQL_PASSWORD must be set" >&2
  exit 2
fi
container_name="${MYSQL_CONTAINER:-ai-customer-service-mysql-1}"
database="${MYSQL_DATABASE:-ai_customer_service}"
user="${MYSQL_USER:-ai_customer}"
gzip -t "$1"
gzip -dc -- "$1" | docker exec -i "$container_name" sh -c 'exec mysql -u"$MYSQL_USER" -p"$MYSQL_PASSWORD" "$MYSQL_DATABASE"'
echo "Restore finished for database $database. Verify application startup and data before resuming traffic."
