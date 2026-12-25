#!/usr/bin/env bash
set -euo pipefail

container_name="${MYSQL_CONTAINER:-ai-customer-service-mysql-1}"
database="${MYSQL_DATABASE:-ai_customer_service}"
user="${MYSQL_USER:-ai_customer}"
output_dir="${BACKUP_DIR:-./backups}"
timestamp="$(date -u +%Y%m%dT%H%M%SZ)"

if [[ -z "${MYSQL_PASSWORD:-}" ]]; then
  echo "MYSQL_PASSWORD must be set" >&2
  exit 2
fi
mkdir -p "$output_dir"
output_file="$output_dir/${database}-${timestamp}.sql.gz"
docker exec "$container_name" sh -c 'exec mysqldump --single-transaction --quick --routines --triggers -u"$MYSQL_USER" -p"$MYSQL_PASSWORD" "$MYSQL_DATABASE"' \
  | gzip -9 > "$output_file"
test -s "$output_file"
gzip -t "$output_file"
echo "Backup verified: $output_file"
