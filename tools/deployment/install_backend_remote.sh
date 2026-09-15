#!/usr/bin/env bash
set -Eeuo pipefail

stage=${1:?staging directory required}
domain=${2:?domain required}
cert_email=${3:?certificate email required}
stamp=${4:?deployment stamp required}

case "$stage" in /root/.moongate-deploy-*) ;; *) echo "invalid staging path" >&2; exit 2;; esac
case "$stamp" in *[!0-9T-]*) echo "invalid deployment stamp" >&2; exit 2;; esac

export DEBIAN_FRONTEND=noninteractive
apt-get update -qq
apt-get install -y -qq python3-venv ca-certificates nginx certbot >/dev/null

backup="/var/backups/moongate-backend/$stamp"
install -d -m 0700 "$backup"
if test -L /opt/moongate-backend/current; then
  cp -a "$(readlink -f /opt/moongate-backend/current)" "$backup/backend-release"
fi
if test -f /etc/moongate-backend/backend.env; then
  cp -a /etc/moongate-backend/backend.env "$backup/backend.env"
fi
if test -f /var/lib/moongate-backend/moongate.db; then
  python3 - /var/lib/moongate-backend/moongate.db "$backup/moongate.db" <<'PY'
import sqlite3, sys
source = sqlite3.connect(sys.argv[1])
target = sqlite3.connect(sys.argv[2])
with target:
    source.backup(target)
source.close()
target.close()
PY
fi

getent group moongate >/dev/null || groupadd --system moongate
id moongate >/dev/null 2>&1 || useradd --system --gid moongate --home-dir /nonexistent --shell /usr/sbin/nologin moongate
install -d -m 0755 /opt/moongate-backend /opt/moongate-backend/releases
install -d -m 0750 -o root -g moongate /etc/moongate-backend
install -d -m 0700 -o moongate -g moongate /var/lib/moongate-backend
install -d -m 0700 -o moongate -g moongate /var/lib/moongate-backend/releases

release="/opt/moongate-backend/releases/$stamp"
install -d -m 0750 -o root -g moongate "$release"
cp -a "$stage/backend/moonvpn_backend" "$release/moonvpn_backend"
install -m 0644 -o root -g moongate "$stage/backend/requirements.txt" "$release/requirements.txt"

if ! test -x /opt/moongate-backend/venv/bin/python; then
  python3 -m venv /opt/moongate-backend/venv
fi
/opt/moongate-backend/venv/bin/pip install --disable-pip-version-check --no-cache-dir -q -r "$release/requirements.txt"
chown -R root:moongate "$release" /opt/moongate-backend/venv
find "$release" -type d -exec chmod 0750 {} +
find "$release" -type f -exec chmod 0640 {} +
chmod -R go-w /opt/moongate-backend/venv
ln -s "$release" /opt/moongate-backend/current.next
mv -Tf /opt/moongate-backend/current.next /opt/moongate-backend/current

site_release="/var/www/moongate/releases/$stamp"
install -d -m 0755 /var/www/moongate/releases "$site_release"
cp -a "$stage/website-dist/." "$site_release/"
ln -s "$site_release" /var/www/moongate/current.next
mv -Tf /var/www/moongate/current.next /var/www/moongate/current
install -d -m 0755 /var/www/acme/.well-known/acme-challenge

install -m 0644 "$stage/deploy/moongate-backend-release.service" /etc/systemd/system/moongate-backend.service
systemctl daemon-reload

if ! test -f "/etc/letsencrypt/live/$domain/fullchain.pem"; then
  cat > /etc/nginx/sites-available/moongate-bootstrap <<NGINX
server {
    listen 80;
    listen [::]:80;
    server_name $domain;
    root /var/www/moongate/current;
    location /.well-known/acme-challenge/ { root /var/www/acme; try_files \$uri =404; }
    location / { try_files \$uri \$uri.html \$uri/index.html /404.html; }
}
NGINX
  ln -sfn /etc/nginx/sites-available/moongate-bootstrap /etc/nginx/sites-enabled/moongate-bootstrap
  nginx -t
  systemctl enable --now nginx
  systemctl reload nginx
  certbot certonly --webroot -w /var/www/acme -d "$domain" --non-interactive --agree-tos --email "$cert_email"
fi

install -m 0644 "$stage/deploy/nginx-moongate.conf" /etc/nginx/sites-available/moongate
ln -sfn /etc/nginx/sites-available/moongate /etc/nginx/sites-enabled/moongate
rm -f /etc/nginx/sites-enabled/moongate-bootstrap
nginx -t
systemctl enable nginx >/dev/null
systemctl reload nginx
printf 'DEPLOYMENT=%s\nBACKUP=%s\n' "$stamp" "$backup"
