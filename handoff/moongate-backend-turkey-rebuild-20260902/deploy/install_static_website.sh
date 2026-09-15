#!/usr/bin/env bash
set -Eeuo pipefail

DOMAIN="moongate.digshop.org"
WEB_SOURCE="/tmp/moongate-website-dist"
WEB_ROOT="/opt/moongate-website"
ACME_ROOT="/var/lib/moongate-backend/acme"
NGINX_SITE="/etc/nginx/sites-available/moongate-backend.conf"

test -f "${WEB_SOURCE}/index.html"
test -f "/etc/letsencrypt/live/${DOMAIN}/fullchain.pem"
test -f "/etc/letsencrypt/live/${DOMAIN}/privkey.pem"

rm -rf "${WEB_ROOT}.new"
install -d -m 0755 "${WEB_ROOT}.new"
cp -a "${WEB_SOURCE}/." "${WEB_ROOT}.new/"
find "${WEB_ROOT}.new" -type d -exec chmod 0755 {} +
find "${WEB_ROOT}.new" -type f -exec chmod 0644 {} +
chown -R root:root "${WEB_ROOT}.new"

rm -rf "${WEB_ROOT}.previous"
if [ -d "${WEB_ROOT}" ]; then
  mv "${WEB_ROOT}" "${WEB_ROOT}.previous"
fi
mv "${WEB_ROOT}.new" "${WEB_ROOT}"

cat > "${NGINX_SITE}" <<NGINX_SITE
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

    root ${WEB_ROOT};
    index index.html;

    ssl_certificate /etc/letsencrypt/live/${DOMAIN}/fullchain.pem;
    ssl_certificate_key /etc/letsencrypt/live/${DOMAIN}/privkey.pem;
    ssl_protocols TLSv1.2 TLSv1.3;

    add_header X-Content-Type-Options nosniff always;
    add_header Referrer-Policy no-referrer always;

    location = /health {
        proxy_pass http://127.0.0.1:9080/health;
        proxy_http_version 1.1;
        proxy_set_header Host \$host;
        proxy_set_header X-Real-IP \$remote_addr;
        proxy_set_header X-Forwarded-For \$proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto https;
    }

    location ^~ /v1/ {
        proxy_pass http://127.0.0.1:9080;
        proxy_http_version 1.1;
        proxy_set_header Host \$host;
        proxy_set_header X-Real-IP \$remote_addr;
        proxy_set_header X-Forwarded-For \$proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto https;
        proxy_read_timeout 120;
    }

    location / {
        try_files \$uri \$uri.html \$uri/ /404.html;
    }
}
NGINX_SITE

nginx -t
systemctl reload nginx

curl -fsS http://127.0.0.1:9080/health >/dev/null
curl -fsS -H "Host: ${DOMAIN}" https://127.0.0.1/ -k >/dev/null
curl -fsS -H "Host: ${DOMAIN}" https://127.0.0.1/health -k >/dev/null
echo "MOONGATE_WEBSITE_DEPLOYED=${WEB_ROOT}"
