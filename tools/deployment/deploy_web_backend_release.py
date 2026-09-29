"""Upload an atomic MoonGate web/backend release to the primary host."""
from __future__ import annotations

import argparse
import base64
import getpass
from pathlib import Path

import paramiko


HOST = "89.251.8.204"
HOST_KEY = "AAAAC3NzaC1lZDI1NTE5AAAAILDT2VixEKGep58YA/SZF58+78Hl3nUGJ3ylldobgNr/"


def run(channel: paramiko.Channel, command: str) -> tuple[int, str, str]:
    encoded = base64.b64encode(command.encode()).decode()
    channel.exec_command(f"printf %s {encoded} | base64 -d | bash")
    stdout = channel.makefile("r").read().decode()
    stderr = channel.makefile_stderr("r").read().decode()
    return channel.recv_exit_status(), stdout, stderr


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("release_id")
    parser.add_argument("backend_archive", type=Path)
    parser.add_argument("site_archive", type=Path)
    args = parser.parse_args()

    password = getpass.getpass("SSH password: ")
    transport = paramiko.Transport((HOST, 22))
    transport.start_client(timeout=15)
    if transport.get_remote_server_key().get_base64() != HOST_KEY:
        raise RuntimeError("Server host key does not match the pinned key")
    transport.auth_password("root", password)

    backend_remote = f"/tmp/moongate-backend-{args.release_id}.tar.gz"
    site_remote = f"/tmp/moongate-site-{args.release_id}.tar.gz"
    sftp = paramiko.SFTPClient.from_transport(transport)
    sftp.put(str(args.backend_archive.resolve()), backend_remote)
    sftp.put(str(args.site_archive.resolve()), site_remote)
    sftp.close()

    script = f"""
set -euo pipefail
release={args.release_id!r}
backend_dir=/opt/moongate-backend/releases/$release
site_dir=/var/www/moongate/releases/$release
old_backend=$(readlink -f /opt/moongate-backend/current)
old_site=$(readlink -f /var/www/moongate/current)

rm -rf "$backend_dir" "$site_dir"
install -d -m 0750 -o root -g moongate "$backend_dir"
install -d -m 0755 -o root -g root "$site_dir"
tar -xzf {backend_remote!r} -C "$backend_dir"
tar -xzf {site_remote!r} -C "$site_dir"
chown -R root:moongate "$backend_dir"
chmod -R o-rwx "$backend_dir"
chown -R root:root "$site_dir"

/opt/moongate-backend/venv/bin/python -m py_compile "$backend_dir/moonvpn_backend/main.py"
nginx -t

cp -a /etc/moongate-backend/backend.env "/etc/moongate-backend/backend.env.before-$release"
if grep -q '^MOONGATE_REQUIRE_EMAIL_VERIFICATION=' /etc/moongate-backend/backend.env; then
  sed -i 's/^MOONGATE_REQUIRE_EMAIL_VERIFICATION=.*/MOONGATE_REQUIRE_EMAIL_VERIFICATION=false/' /etc/moongate-backend/backend.env
else
  printf '\nMOONGATE_REQUIRE_EMAIL_VERIFICATION=false\n' >> /etc/moongate-backend/backend.env
fi

ln -sfn "$backend_dir" /opt/moongate-backend/current
ln -sfn "$site_dir" /var/www/moongate/current
if ! systemctl restart moongate-backend; then
  ln -sfn "$old_backend" /opt/moongate-backend/current
  ln -sfn "$old_site" /var/www/moongate/current
  cp -a "/etc/moongate-backend/backend.env.before-$release" /etc/moongate-backend/backend.env
  systemctl restart moongate-backend
  exit 1
fi

for attempt in 1 2 3 4 5 6; do
  if curl --fail --silent --show-error http://127.0.0.1:9080/health >/tmp/moongate-health.json; then
    break
  fi
  sleep 2
done
if ! grep -q '"status":"ok"' /tmp/moongate-health.json; then
  ln -sfn "$old_backend" /opt/moongate-backend/current
  ln -sfn "$old_site" /var/www/moongate/current
  cp -a "/etc/moongate-backend/backend.env.before-$release" /etc/moongate-backend/backend.env
  systemctl restart moongate-backend
  exit 1
fi

rm -f {backend_remote!r} {site_remote!r} /tmp/moongate-health.json
printf 'release=%s\nbackend=%s\nsite=%s\nservice=%s\n' \
  "$release" "$(readlink -f /opt/moongate-backend/current)" \
  "$(readlink -f /var/www/moongate/current)" "$(systemctl is-active moongate-backend)"
"""
    channel = transport.open_session()
    status, stdout, stderr = run(channel, script)
    transport.close()
    if stdout:
        print(stdout, end="")
    if stderr:
        print(stderr, end="")
    return status


if __name__ == "__main__":
    raise SystemExit(main())
