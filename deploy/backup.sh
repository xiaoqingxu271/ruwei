#!/usr/bin/env sh
# 备份 MySQL 与 MinIO 命名卷，并在保留期外自动清理旧备份。
#
#   sh deploy/backup.sh [备份目录]
#
# 在仓库根目录、docker compose 项目已启动的情况下执行；保留天数用
# BACKUP_RETENTION_DAYS 覆盖（默认 14 天）。Redis 只承载队列与临时进度，不备份。
set -eu

cd "$(dirname "$0")/.."

if [ ! -f .env ]; then
  echo "缺少 .env：请先在仓库根目录配置 MYSQL_ROOT_PASSWORD" >&2
  exit 1
fi

BACKUP_DIR=${1:-./backups}
RETENTION_DAYS=${BACKUP_RETENTION_DAYS:-14}
STAMP=$(date -u +%Y%m%dT%H%M%SZ)
mkdir -p "$BACKUP_DIR"
BACKUP_DIR=$(cd "$BACKUP_DIR" && pwd)

DB_FILE="$BACKUP_DIR/mysql-$STAMP.sql.gz"
# 密码取自 mysql 容器自身的环境变量，不出现在宿主机进程列表里
docker compose exec -T mysql sh -c \
  'exec mysqldump --single-transaction --quick --routines --triggers \
    --default-character-set=utf8mb4 -uroot -p"$MYSQL_ROOT_PASSWORD" retouch' \
  | gzip > "$DB_FILE"
echo "数据库已备份：$DB_FILE"

MINIO_FILE="$BACKUP_DIR/minio-$STAMP.tar.gz"
# compose 顶层 name 固定为 ai-photo-editing，所以命名卷名可直接推导
docker run --rm \
  -v ai-photo-editing_minio-data:/data:ro \
  -v "$BACKUP_DIR":/backup \
  alpine:3.20 \
  tar czf "/backup/minio-$STAMP.tar.gz" -C /data .
echo "对象存储已备份：$MINIO_FILE"

find "$BACKUP_DIR" -maxdepth 1 -type f \
  \( -name 'mysql-*.sql.gz' -o -name 'minio-*.tar.gz' \) \
  -mtime +"$RETENTION_DAYS" -delete

echo "完成；超过 $RETENTION_DAYS 天的旧备份已清理。"
