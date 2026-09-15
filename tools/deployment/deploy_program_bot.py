"""Fresh deployment of the separate program bot. Never changes panel configuration."""
import argparse
import getpass
import io
import shlex
import tarfile
from datetime import datetime, timezone
from pathlib import Path

from program_bot_connection import connect, preflight, run


def deploy(host, admin_id, email):
    if not admin_id.isdigit():
        raise SystemExit("A numeric personal Telegram admin ID is required")
    source = Path(__file__).resolve().parents[2] / "telegram-bot"
    client = connect(host)
    try:
        token = getpass.getpass("Program bot token: ").strip()
        password = getpass.getpass("MoonGate admin password (empty to skip): ") if email else ""
        status = preflight(client, token, email, password)
        if not status["backend_admin_verified"]:
            email = password = ""  # Do not enable a delivery path that failed authentication.
        package = io.BytesIO()
        with tarfile.open(fileobj=package, mode="w:gz") as archive:
            files = [source / n for n in ("install.sh", "moongate-bot.service", "requirements.txt")]
            for folder in ("moonbot", "tests"):
                files.extend((source / folder).rglob("*.py"))
            for file in sorted(files):
                if file.is_symlink():
                    raise RuntimeError("Source symlink is not allowed")
                data = file.read_bytes().replace(b"\r\n", b"\n")
                entry = tarfile.TarInfo(file.relative_to(source).as_posix())
                entry.size, entry.mode = len(data), 0o644
                archive.addfile(entry, io.BytesIO(data))
        remote = "/root/moongate-bot-deploy-" + datetime.now(timezone.utc).strftime("%Y%m%d-%H%M%S")
        sftp = client.open_sftp()
        sftp.mkdir(remote, mode=0o700)
        with sftp.open(remote + "/source.tar.gz", "wb") as destination:
            destination.write(package.getvalue())
        sftp.chmod(remote + "/source.tar.gz", 0o600)
        sftp.close()
        run(client, f"tar --no-same-owner --no-same-permissions -xzf {shlex.quote(remote+'/source.tar.gz')} -C {shlex.quote(remote)}")
        # Installer prompts: token, admin, optional wallet/API key, backend login, support.
        answers = [token, admin_id, "", "", email]
        if email:
            answers.append(password)
        answers.append("")
        run(client, "bash " + shlex.quote(remote + "/install.sh"), "\n".join(answers) + "\n")
        print("Deployment source: " + remote, flush=True)
    finally:
        client.close()


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("host")
    parser.add_argument("admin_id")
    parser.add_argument("--email", default="")
    args = parser.parse_args()
    deploy(args.host, args.admin_id, args.email)
