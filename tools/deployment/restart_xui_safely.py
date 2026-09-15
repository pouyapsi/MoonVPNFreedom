"""Back up 3x-ui, restart it, and automatically restore if health checks fail."""
import getpass
import sys

import paramiko


REMOTE = r'''
set -euo pipefail
backup_dir=/var/backups/moonvpn
mkdir -p "$backup_dir"
stamp=$(date -u +%Y%m%dT%H%M%SZ)
archive="$backup_dir/3x-ui-$stamp.tar.gz"
paths='etc/x-ui usr/local/x-ui'
if [ -f /etc/default/x-ui ]; then paths="$paths etc/default/x-ui"; fi
if [ -f /etc/systemd/system/x-ui.service ]; then paths="$paths etc/systemd/system/x-ui.service"; fi
tar -C / -czf "$archive" $paths
chmod 600 "$archive"
sha256sum "$archive" > "$archive.sha256"
restore() {
  systemctl stop x-ui >/dev/null 2>&1 || true
  tar -C / -xzf "$archive"
  systemctl daemon-reload
  systemctl restart x-ui
}
if ! systemctl restart x-ui; then
  restore
  echo 'MOON_RESULT=rollback-after-restart-failure'
  exit 1
fi
healthy=0
for _ in $(seq 1 30); do
  if systemctl is-active --quiet x-ui && ss -H -lnt | grep -Eq ':2096([[:space:]]|$)'; then
    healthy=1
    break
  fi
  sleep 1
done
if [ "$healthy" -ne 1 ]; then
  restore
  echo 'MOON_RESULT=rollback-after-health-failure'
  exit 1
fi
echo "MOON_BACKUP=$archive"
echo 'MOON_RESULT=restarted-and-healthy'
'''


if __name__ == '__main__':
    ssh = paramiko.SSHClient()
    ssh.load_system_host_keys()
    ssh.set_missing_host_key_policy(paramiko.AutoAddPolicy())
    try:
        ssh.connect(sys.argv[1], port=int(sys.argv[2]) if len(sys.argv) > 2 else 22,
                    username='root', password=getpass.getpass('SSH password: '),
                    timeout=20, banner_timeout=20, auth_timeout=20)
        stdin, stdout, stderr = ssh.exec_command('bash -s', timeout=180)
        stdin.write(REMOTE)
        stdin.channel.shutdown_write()
        output = stdout.read().decode()
        error = stderr.read().decode()
        status = stdout.channel.recv_exit_status()
        for line in output.splitlines():
            if line.startswith(('MOON_BACKUP=', 'MOON_RESULT=')):
                print(line)
        if status != 0:
            print(error.strip()[-1000:], file=sys.stderr)
        raise SystemExit(status)
    finally:
        ssh.close()
