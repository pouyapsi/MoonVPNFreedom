"""Read only non-secret deployment diagnostics from a MoonGate backend host."""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "deployment"))

from program_bot_connection import connect, run


def main(host: str) -> None:
    client = connect(host)
    try:
        run(
            client,
            """set +e
systemctl status moongate-backend --no-pager -l
journalctl -u moongate-backend -n 80 --no-pager
namei -l /opt/moongate-backend/current/moonvpn_backend/main.py
namei -l /etc/moongate-backend/backend.env
namei -l /var/lib/moongate-backend
""",
        )
    finally:
        client.close()


if __name__ == "__main__":
    main(sys.argv[1])
