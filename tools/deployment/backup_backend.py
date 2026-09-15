"""Download an encrypted, restore-capable MoonGate server backup."""
from __future__ import annotations

import argparse
import getpass
import io
import os
import shlex
from datetime import datetime, timezone
from pathlib import Path

from cryptography.hazmat.primitives.ciphers.aead import AESGCM
from cryptography.hazmat.primitives.kdf.scrypt import Scrypt

try:
    from .program_bot_connection import connect, run
except ImportError:
    from program_bot_connection import connect, run

ROOT = Path(__file__).resolve().parents[2]
MAGIC = b"MGBACKUP1"


def encrypt(data: bytes, passphrase: str) -> bytes:
    salt, nonce = os.urandom(16), os.urandom(12)
    key = Scrypt(salt=salt, length=32, n=2**15, r=8, p=1).derive(passphrase.encode())
    return MAGIC + salt + nonce + AESGCM(key).encrypt(nonce, data, MAGIC)


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("host")
    args = parser.parse_args()
    passphrase = getpass.getpass("New local backup passphrase: ")
    if len(passphrase) < 12 or passphrase != getpass.getpass("Repeat backup passphrase: "):
        raise SystemExit("backup passphrases must match and contain at least 12 characters")

    stamp = datetime.now(timezone.utc).strftime("%Y%m%dT%H%M%S")
    remote_dir = f"/root/.moongate-backup-{stamp}"
    remote_archive = f"/root/moongate-backup-{stamp}.tar.gz"
    client = connect(args.host)
    try:
        command = f"""set -eu
install -d -m 0700 {shlex.quote(remote_dir)}
cp -a /etc/moongate-backend {shlex.quote(remote_dir)}/
cp -a /etc/systemd/system/moongate-backend.service {shlex.quote(remote_dir)}/
cp -a /etc/nginx/sites-available/moongate {shlex.quote(remote_dir)}/nginx-moongate.conf
cp -a \"$(readlink -f /opt/moongate-backend/current)\" {shlex.quote(remote_dir)}/backend-release
cp -a \"$(readlink -f /var/www/moongate/current)\" {shlex.quote(remote_dir)}/website-release
python3 - /var/lib/moongate-backend/moongate.db {shlex.quote(remote_dir)}/moongate.db <<'PY'
import sqlite3, sys
source = sqlite3.connect(sys.argv[1])
target = sqlite3.connect(sys.argv[2])
with target:
    source.backup(target)
source.close()
target.close()
PY
tar -C {shlex.quote(remote_dir)} -czf {shlex.quote(remote_archive)} .
chmod 0600 {shlex.quote(remote_archive)}
rm -rf -- {shlex.quote(remote_dir)}
echo 'encrypted download package prepared'
"""
        run(client, command)
        buffer = io.BytesIO()
        sftp = client.open_sftp()
        try:
            sftp.getfo(remote_archive, buffer)
            sftp.remove(remote_archive)
        finally:
            sftp.close()
    finally:
        client.close()

    destination = ROOT / "backup" / "backend" / f"moongate-{args.host}-{stamp}.mgbackup"
    destination.parent.mkdir(parents=True, exist_ok=True)
    destination.write_bytes(encrypt(buffer.getvalue(), passphrase))
    print(f"encrypted backup saved: {destination}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
