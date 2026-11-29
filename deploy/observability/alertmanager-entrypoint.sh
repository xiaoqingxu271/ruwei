#!/bin/sh
# 用 ALERT_WEBHOOK_URL 渲染 Alertmanager 配置；未配置时退化为无通知渠道，
# 告警仍在 Prometheus / Grafana 中可见，不会因为缺少变量导致容器起不来。
set -eu

CONFIG=/tmp/alertmanager.yml
TEMPLATE=/etc/alertmanager/alertmanager.tmpl.yml

if [ -n "${ALERT_WEBHOOK_URL:-}" ]; then
  sed "s|http://127.0.0.1:9099/alertmanager-placeholder|${ALERT_WEBHOOK_URL}|g" \
    "$TEMPLATE" > "$CONFIG"
  echo "Alertmanager: 告警将推送到 ALERT_WEBHOOK_URL" >&2
else
  cat > "$CONFIG" <<'EOF'
route:
  receiver: default
  group_by: [alertname, severity]
  group_wait: 30s
  group_interval: 5m
  repeat_interval: 4h
receivers:
  - name: default
EOF
  echo "Alertmanager: 未设置 ALERT_WEBHOOK_URL，告警不会外发" >&2
fi

exec /bin/alertmanager --config.file="$CONFIG" --storage.path=/alertmanager "$@"
