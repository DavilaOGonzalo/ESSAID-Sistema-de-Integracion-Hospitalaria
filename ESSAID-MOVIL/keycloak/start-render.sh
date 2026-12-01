#!/bin/sh
set -eu

: "${RENDER_EXTERNAL_HOSTNAME:?Render must provide RENDER_EXTERNAL_HOSTNAME}"
: "${KC_DB_URL:?Set KC_DB_URL to the Supabase PostgreSQL JDBC URL}"
: "${KC_DB_USERNAME:?Set KC_DB_USERNAME to the Supabase pooler username}"
: "${KC_DB_PASSWORD:?Set KC_DB_PASSWORD in Render environment variables}"
: "${KC_BOOTSTRAP_ADMIN_USERNAME:?Set a one-time Keycloak bootstrap admin username}"
: "${KC_BOOTSTRAP_ADMIN_PASSWORD:?Set a strong Keycloak bootstrap admin password}"

exec /opt/keycloak/bin/kc.sh start --optimized \
  --hostname="https://${RENDER_EXTERNAL_HOSTNAME}" \
  --proxy-headers=xforwarded \
  --http-enabled=true \
  --http-host=0.0.0.0 \
  --http-port="${PORT:-10000}"
