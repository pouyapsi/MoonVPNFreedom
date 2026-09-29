#!/usr/bin/env bash
set -euo pipefail

if [[ $EUID -ne 0 || $# -ne 3 ]]; then
    echo "Usage (as root): $0 RELEASE_ID BACKEND_TAR SITE_TAR" >&2
    exit 2
fi

release_id=$1
backend_tar=$(readlink -f "$2")
site_tar=$(readlink -f "$3")
backend_root=/opt/moongate-backend
site_root=/var/www/moongate
backend_release="$backend_root/releases/$release_id"
site_release="$site_root/releases/$release_id"
backend_previous=$(readlink -f "$backend_root/current" 2>/dev/null || true)
site_previous=$(readlink -f "$site_root/current" 2>/dev/null || true)
db_path=/var/lib/moongate-backend/moongate.db
backup_path="/var/lib/moongate-backend/moongate.db.before-$release_id"
activated=0

rollback() {
    status=$?
    if [[ $status -ne 0 && $activated -eq 1 ]]; then
        echo "Release failed; restoring previous links." >&2
        [[ -n $backend_previous ]] && ln -sfnT "$backend_previous" "$backend_root/current"
        [[ -n $site_previous ]] && ln -sfnT "$site_previous" "$site_root/current"
        systemctl restart moongate-backend || true
        systemctl reload nginx || true
    fi
    exit "$status"
}
trap rollback EXIT

[[ $release_id =~ ^[0-9]{8}T[0-9]{6}Z$ ]] || {
    echo "Release ID must be UTC YYYYMMDDTHHMMSSZ." >&2
    exit 2
}
[[ -f $backend_tar && -f $site_tar ]] || {
    echo "Both release archives must exist." >&2
    exit 2
}
[[ ! -e $backend_release && ! -e $site_release ]] || {
    echo "Release ID already exists." >&2
    exit 2
}

install -d -m 0755 "$backend_root/releases" "$site_root/releases"
install -d -m 0750 -o root -g moongate "$backend_release"
install -d -m 0755 -o root -g root "$site_release"
tar -xzf "$backend_tar" -C "$backend_release"
tar -xzf "$site_tar" -C "$site_release"

chown -R root:moongate "$backend_release"
find "$backend_release" -type d -exec chmod 0750 {} +
find "$backend_release" -type f -exec chmod 0640 {} +
chown -R root:root "$site_release"
find "$site_release" -type d -exec chmod 0755 {} +
find "$site_release" -type f -exec chmod 0644 {} +

test -f "$backend_release/moonvpn_backend/main.py"
test -f "$backend_release/requirements.txt"
test -f "$site_release/index.html"
test -f "$site_release/privacy.html"
test -f "$site_release/delete-account.html"

"$backend_root/venv/bin/pip" install --disable-pip-version-check \
    --requirement "$backend_release/requirements.txt"
"$backend_root/venv/bin/python" -m compileall -q "$backend_release/moonvpn_backend"

if [[ -f $db_path ]]; then
    DB_PATH="$db_path" BACKUP_PATH="$backup_path" \
        "$backend_root/venv/bin/python" - <<'PY'
import os
import sqlite3

source = sqlite3.connect(os.environ["DB_PATH"])
target = sqlite3.connect(os.environ["BACKUP_PATH"])
with target:
    source.backup(target)
assert target.execute("PRAGMA integrity_check").fetchone()[0] == "ok"
target.close()
source.close()
PY
    chown moongate:moongate "$backup_path"
    chmod 0600 "$backup_path"
fi

ln -sfnT "$backend_release" "$backend_root/current"
ln -sfnT "$site_release" "$site_root/current"
activated=1

nginx -t
systemctl restart moongate-backend
systemctl reload nginx

for _ in {1..20}; do
    if curl --fail --silent --show-error --max-time 3 \
        http://127.0.0.1:9080/health >/dev/null; then
        break
    fi
    sleep 1
done
curl --fail --silent --show-error --max-time 5 \
    http://127.0.0.1:9080/health >/dev/null
curl --fail --silent --show-error --max-time 5 \
    --resolve moongate.digshop.org:443:127.0.0.1 \
    https://moongate.digshop.org/ >/dev/null

activated=0
trap - EXIT
echo "Release $release_id activated successfully."
