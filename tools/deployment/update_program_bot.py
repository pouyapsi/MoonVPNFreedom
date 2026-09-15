"""Back up and update an existing program bot, preserving its env and SQLite data."""
import io
import shlex
import sys
import tarfile
from datetime import datetime, timezone
from pathlib import Path

from program_bot_connection import connect, run


def package(source: Path) -> bytes:
    output = io.BytesIO()
    with tarfile.open(fileobj=output, mode="w:gz") as archive:
        names = ("install.sh", "moongate-bot.service", "requirements.txt")
        files = [source / name for name in names]
        for folder in ("moonbot", "tests"):
            files.extend((source / folder).rglob("*.py"))
        for file in sorted(files):
            if file.is_symlink():
                raise RuntimeError("Source symlink is not allowed")
            data = file.read_bytes().replace(b"\r\n", b"\n")
            entry = tarfile.TarInfo(file.relative_to(source).as_posix())
            entry.size, entry.mode = len(data), 0o644
            archive.addfile(entry, io.BytesIO(data))
    return output.getvalue()


def update(host: str) -> None:
    source = Path(__file__).resolve().parents[2] / "telegram-bot"
    stamp = datetime.now(timezone.utc).strftime("%Y%m%d-%H%M%S")
    staging = f"/root/moongate-bot-update-{stamp}"
    backup = f"/var/backups/moongate-bot/{stamp}"
    client = connect(host)
    try:
        backup_script = f'''set -euo pipefail
test -s /etc/moongate-bot/bot.env
test -s /var/lib/moongate-bot/moonbot.db
install -d -m 0700 {shlex.quote(backup)}
cp -a /etc/moongate-bot/bot.env /etc/systemd/system/moongate-bot.service {shlex.quote(backup)}/
python3 -c "import sqlite3; a=sqlite3.connect('/var/lib/moongate-bot/moonbot.db'); b=sqlite3.connect('{backup}/moonbot.db'); a.backup(b); b.close(); a.close()"
chmod 0600 {shlex.quote(backup)}/*
install -d -m 0700 {shlex.quote(staging)}
'''
        run(client, "bash -c " + shlex.quote(backup_script))
        sftp = client.open_sftp()
        with sftp.open(staging + "/source.tar.gz", "wb") as destination:
            destination.write(package(source))
        sftp.chmod(staging + "/source.tar.gz", 0o600)
        sftp.close()
        run(client, f"tar --no-same-owner --no-same-permissions -xzf {shlex.quote(staging+'/source.tar.gz')} -C {shlex.quote(staging)}")
        run(client, "bash " + shlex.quote(staging + "/install.sh"), "Y\n")
        print(f"Backup: {backup}", flush=True)
        print(f"Update source: {staging}", flush=True)
    finally:
        client.close()


if __name__ == "__main__":
    update(sys.argv[1])
