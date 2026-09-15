import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "deployment"))

from program_bot_connection import connect, run


def inspect(host: str) -> None:
    client = connect(host)
    try:
        run(
            client,
            """set -eu
printf 'HOST='
hostname
printf 'OS='
. /etc/os-release
printf '%s\n' "$PRETTY_NAME"
for path in /opt/moongate-backend /etc/moongate-backend/backend.env /var/lib/moongate-backend/moongate.db /etc/systemd/system/moongate-backend.service; do
  if test -e "$path"; then printf 'PRESENT=%s\n' "$path"; else printf 'MISSING=%s\n' "$path"; fi
done
printf 'SERVICE='
systemctl is-active moongate-backend 2>/dev/null || true
printf 'LISTENERS\n'
ss -lntp 2>/dev/null | sed -n '1p;/:80 /p;/:443 /p;/:9080 /p'
printf 'PACKAGES='
command -v python3 >/dev/null && printf 'python3 '
command -v nginx >/dev/null && printf 'nginx '
command -v caddy >/dev/null && printf 'caddy '
printf '\n'
""",
        )
    finally:
        client.close()


if __name__ == "__main__":
    inspect(sys.argv[1])
