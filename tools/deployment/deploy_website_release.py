"""Publish one atomic MoonGate website release to the primary host."""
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
    parser.add_argument("site_archive", type=Path)
    args = parser.parse_args()

    password = getpass.getpass("SSH password: ")
    transport = paramiko.Transport((HOST, 22))
    transport.start_client(timeout=15)
    if transport.get_remote_server_key().get_base64() != HOST_KEY:
        raise RuntimeError("Server host key does not match the pinned key")
    transport.auth_password("root", password)

    archive_remote = f"/tmp/moongate-site-{args.release_id}.tar.gz"
    sftp = paramiko.SFTPClient.from_transport(transport)
    sftp.put(str(args.site_archive.resolve()), archive_remote)
    sftp.close()

    script = f"""
set -euo pipefail
release={args.release_id!r}
site_dir=/var/www/moongate/releases/$release
old_site=$(readlink -f /var/www/moongate/current)

rm -rf "$site_dir"
install -d -m 0755 -o root -g root "$site_dir"
tar -xzf {archive_remote!r} -C "$site_dir"
chown -R root:root "$site_dir"

test -s "$site_dir/index.html"
test -s "$site_dir/guides.html"
test -s "$site_dir/guides/install-3x-ui.html"
test -s "$site_dir/sitemap-index.xml"
nginx -t

ln -sfn "$site_dir" /var/www/moongate/current
if ! curl --fail --silent --show-error --resolve moongate.digshop.org:443:127.0.0.1 \
  https://moongate.digshop.org/guides >/tmp/moongate-site-check.html; then
  ln -sfn "$old_site" /var/www/moongate/current
  rm -rf "$site_dir" {archive_remote!r} /tmp/moongate-site-check.html
  exit 1
fi
if ! grep -q 'راهنمای نصب پنل' /tmp/moongate-site-check.html; then
  ln -sfn "$old_site" /var/www/moongate/current
  rm -rf "$site_dir" {archive_remote!r} /tmp/moongate-site-check.html
  exit 1
fi

rm -f {archive_remote!r} /tmp/moongate-site-check.html
printf 'release=%s\nsite=%s\nprevious=%s\n' \
  "$release" "$(readlink -f /var/www/moongate/current)" "$old_site"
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
