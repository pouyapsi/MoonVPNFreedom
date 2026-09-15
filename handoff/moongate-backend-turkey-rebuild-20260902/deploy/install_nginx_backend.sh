#!/usr/bin/env bash
set -Eeuo pipefail

DOMAIN="moongate.digshop.org"
ADMIN_EMAIL="pashaie.pouya@gmail.com"
SOURCE_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
APP_DIR="/opt/moongate-backend"
ENV_DIR="/etc/moongate-backend"
DATA_DIR="/var/lib/moongate-backend"
ACME_ROOT="${DATA_DIR}/acme"
SERVICE_FILE="/etc/systemd/system/moonvpn-backend.service"
NGINX_SITE="/etc/nginx/sites-available/moongate-backend.conf"

export DEBIAN_FRONTEND=noninteractive

apt-get update
apt-get install -y ca-certificates curl nginx certbot python3 python3-venv python3-pip

id -u moongate >/dev/null 2>&1 || useradd --system --home "${APP_DIR}" --shell /usr/sbin/nologin moongate

install -d -m 0755 "${APP_DIR}"
install -d -m 0700 "${ENV_DIR}"
install -d -m 0755 -o moongate -g moongate "${DATA_DIR}"
install -d -m 0755 -o moongate -g moongate "${ACME_ROOT}/.well-known/acme-challenge"

rm -rf "${APP_DIR}/moonvpn_backend"
cp -a "${SOURCE_DIR}/moonvpn_backend" "${APP_DIR}/moonvpn_backend"
install -m 0644 "${SOURCE_DIR}/requirements.txt" "${APP_DIR}/requirements.txt"
python3 -m venv "${APP_DIR}/.venv"
"${APP_DIR}/.venv/bin/python" -m pip install --upgrade pip
"${APP_DIR}/.venv/bin/pip" install -r "${APP_DIR}/requirements.txt"
chown -R moongate:moongate "${APP_DIR}"

if [ ! -f "${ENV_DIR}/backend.env" ]; then
  umask 077
  python3 - <<'PY_ENV' > "${ENV_DIR}/backend.env"
import base64
import secrets

def key(length=32):
    return base64.urlsafe_b64encode(secrets.token_bytes(length)).decode()

print(f"MOONVPN_MASTER_KEY={key(32)}")
print(f"MOONVPN_TOKEN_KEY={key(32)}")
print(f"MOONVPN_DEVICE_HASH_KEY={key(32)}")
print("MOONVPN_TON_WALLET=UQDkEMtTVrL9RjaWEdANbp3cSVqLhKFcGRrUPOOuDa2YYk9u")
print("MOONVPN_PERMANENT_PLUS_EMAILS=pashaie.pouya@gmail.com")
print("MOONVPN_DB_PATH=/var/lib/moongate-backend/moongate.db")
print("MOONVPN_ACME_WEBROOT=/var/lib/moongate-backend/acme")
print("MOONVPN_ALLOW_TEST_INTEGRITY=false")
PY_ENV
  chmod 0600 "${ENV_DIR}/backend.env"
fi

install -m 0644 "${SOURCE_DIR}/moonvpn-backend.service" "${SERVICE_FILE}"
systemctl daemon-reload
systemctl enable --now moonvpn-backend

for attempt in $(seq 1 30); do
  curl -fsS http://127.0.0.1:9080/health >/dev/null 2>&1 && break
  sleep 1
done
curl -fsS http://127.0.0.1:9080/health >/dev/null

cat > "${NGINX_SITE}" <<NGINX_HTTP
server {
    listen 80;
    listen [::]:80;
    server_name ${DOMAIN};

    location /.well-known/acme-challenge/ {
        root ${ACME_ROOT};
        try_files \$uri =404;
    }

    location / {
        proxy_pass http://127.0.0.1:9080;
        proxy_http_version 1.1;
        proxy_set_header Host \$host;
        proxy_set_header X-Real-IP \$remote_addr;
        proxy_set_header X-Forwarded-For \$proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto http;
    }
}
NGINX_HTTP

ln -sf "${NGINX_SITE}" /etc/nginx/sites-enabled/moongate-backend.conf
nginx -t
systemctl reload nginx

certbot certonly --webroot -w "${ACME_ROOT}" -d "${DOMAIN}" \
  --email "${ADMIN_EMAIL}" --agree-tos --no-eff-email --non-interactive \
  --keep-until-expiring

cat > "${NGINX_SITE}" <<NGINX_HTTPS
server {
    listen 80;
    listen [::]:80;
    server_name ${DOMAIN};

    location /.well-known/acme-challenge/ {
        root ${ACME_ROOT};
        try_files \$uri =404;
    }

    location / {
        return 301 https://\$host\$request_uri;
    }
}

server {
    listen 443 ssl http2;
    listen [::]:443 ssl http2;
    server_name ${DOMAIN};

    ssl_certificate /etc/letsencrypt/live/${DOMAIN}/fullchain.pem;
    ssl_certificate_key /etc/letsencrypt/live/${DOMAIN}/privkey.pem;
    ssl_protocols TLSv1.2 TLSv1.3;

    add_header X-Content-Type-Options nosniff always;
    add_header Referrer-Policy no-referrer always;

    location / {
        proxy_pass http://127.0.0.1:9080;
        proxy_http_version 1.1;
        proxy_set_header Host \$host;
        proxy_set_header X-Real-IP \$remote_addr;
        proxy_set_header X-Forwarded-For \$proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto https;
        proxy_read_timeout 120;
    }
}
NGINX_HTTPS

nginx -t
systemctl reload nginx

if command -v ufw >/dev/null 2>&1 && ufw status | grep -q "Status: active"; then
  ufw allow 80/tcp comment "MoonGate backend HTTP" || true
  ufw allow 443/tcp comment "MoonGate backend HTTPS" || true
fi

curl -fsS http://127.0.0.1:9080/health
systemctl --no-pager --full status moonvpn-backend | sed -n '1,16p'
echo "MOONGATE_BACKEND_DEPLOYED=${DOMAIN}"
