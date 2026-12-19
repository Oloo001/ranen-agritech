#!/bin/sh
set -e
cd "$(dirname "$0")/.."
mkdir -p backups
FILE="backups/ranen-$(date +%Y%m%d-%H%M).dump"
docker compose exec -T db pg_dump -U "${DB_OWNER_USER:-ranen_owner}" -d ranen -Fc -f /tmp/backup.dump
docker compose cp db:/tmp/backup.dump "$FILE"
# keep the newest 14 backups
ls -1t backups/ranen-*.dump | tail -n +15 | xargs -r rm --