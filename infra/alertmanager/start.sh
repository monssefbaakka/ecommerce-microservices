#!/bin/sh
# Entry point of the Alertmanager container: writes its configuration from the environment, which Alertmanager cannot
# read by itself, then starts it. "start.sh check" only checks the result (CI).
#
# The alerts go by email to ALERT_EMAIL_TO through the SMTP server of notification-service (SMTP_*). Without an
# address or a server, they are only shown on http://localhost:9093 and in Prometheus.
set -eu

config=/tmp/alertmanager.yml
umask 077   # the SMTP password is written below

# A YAML string in single quotes, whatever the value holds
quoted() {
  printf "'%s'" "$(printf '%s' "$1" | sed "s/'/''/g")"
}

{
  if [ -n "${ALERT_EMAIL_TO:-}" ] && [ -n "${SMTP_HOST:-}" ]; then
    receiver=email
    echo "global:"
    echo "  smtp_smarthost: $(quoted "$SMTP_HOST:${SMTP_PORT:-587}")"
    echo "  smtp_from: $(quoted "${EMAIL_FROM:-alerts@example.com}")"
    echo "  smtp_require_tls: ${SMTP_STARTTLS:-false}"
    if [ -n "${SMTP_USERNAME:-}" ]; then
      echo "  smtp_auth_username: $(quoted "$SMTP_USERNAME")"
      echo "  smtp_auth_password: $(quoted "${SMTP_PASSWORD:-}")"
    fi
  else
    receiver=none
    echo "No alert is sent by email: ALERT_EMAIL_TO or SMTP_HOST is not set" >&2
  fi

  cat <<EOF
route:
  receiver: $receiver
  # One email for the same alert on several services or queues, 30 s after the first one
  group_by: [alertname]
  group_wait: 30s
  group_interval: 5m
  # Said again as long as it lasts
  repeat_interval: 12h

# RabbitMQ down already explains the events that do not leave: one email, not three
inhibit_rules:
  - source_matchers: ['alertname="RabbitMQDown"']
    target_matchers: ['alertname=~"OutboxStuck|QueueNotConsumed"']

receivers:
  - name: none
  - name: email
EOF
  if [ "$receiver" = email ]; then
    echo "    email_configs:"
    echo "      - to: $(quoted "$ALERT_EMAIL_TO")"
    echo "        send_resolved: true"
  fi
} > "$config"

if [ "${1:-}" = check ]; then
  exec amtool check-config "$config"
fi

exec alertmanager --config.file="$config" --storage.path=/alertmanager \
  --web.external-url=http://localhost:9093 --cluster.listen-address=
