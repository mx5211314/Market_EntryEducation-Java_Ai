#!/bin/sh
# 在 deploy 目录执行，生成数据库与上传图片的配套快照。
set -eu
cd "$(dirname "$0")"
umask 077
task_stamp="$(date -u +%Y%m%dT%H%M%SZ)"
task_backup="${BACKUP_DIR:-./backups}/$task_stamp"
mkdir -p "$task_backup"
task_complete=false
trap 'if [ "$task_complete" != true ]; then printf "%s\n" "备份未完成：$task_backup" >&2; fi' EXIT
docker compose exec -T db sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysqldump -uroot --single-transaction --routines --triggers --no-tablespaces invest_edu' > "$task_backup/database.sql.tmp"
test -s "$task_backup/database.sql.tmp"
mv "$task_backup/database.sql.tmp" "$task_backup/database.sql"
docker compose exec -T backend tar -C /app -czf - uploads > "$task_backup/uploads.tar.gz.tmp"
test -s "$task_backup/uploads.tar.gz.tmp"
mv "$task_backup/uploads.tar.gz.tmp" "$task_backup/uploads.tar.gz"
task_complete=true
printf '%s\n' "备份完成：$task_backup。请复制到另一台机器，并定期演练恢复。"
