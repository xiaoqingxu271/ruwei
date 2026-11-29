#!/usr/bin/env sh
# certbot 续期后调用：把新证书复制到 deploy/certs/ 并重载 Nginx。
#
#   CERT_NAME=your-domain.example APP_DIR=/opt/ai-photo-editing sh deploy/renew-cert.sh
#
# 建议作为 certbot 的 --deploy-hook 使用，只有真正续期时才执行。
set -eu

: "${CERT_NAME:?请设置 CERT_NAME（/etc/letsencrypt/live 下的目录名）}"
APP_DIR=${APP_DIR:-$(cd "$(dirname "$0")/.." && pwd)}
LIVE="/etc/letsencrypt/live/$CERT_NAME"

install -m 644 "$LIVE/fullchain.pem" "$APP_DIR/deploy/certs/fullchain.pem"
install -m 600 "$LIVE/privkey.pem" "$APP_DIR/deploy/certs/privkey.pem"

cd "$APP_DIR"
docker compose -f docker-compose.yml -f docker-compose.tls.yml \
  exec -T nginx nginx -s reload

echo "证书已更新并重载 Nginx："
openssl x509 -in deploy/certs/fullchain.pem -noout -dates
