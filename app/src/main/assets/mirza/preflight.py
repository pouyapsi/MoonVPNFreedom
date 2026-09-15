"""Read-only checks before the official installer may change a dedicated server."""
import ipaddress
import json
import os
import shutil
import socket
from pathlib import Path
from common import BOT, ROOT, Failure, identity, owned, require, run, telegram, validate

PANEL_PATHS = ('/opt/marzban', '/opt/pasarguard', '/opt/hiddify-manager',
               '/usr/local/x-ui', '/etc/x-ui', '/opt/3x-ui', '/var/lib/marzban',
               '/var/lib/pasarguard', '/opt/moonvpn', '/opt/moongate')


def dns_matches(domain):
    records = {row[4][0] for row in socket.getaddrinfo(domain, 443, type=socket.SOCK_STREAM)}
    interfaces = json.loads(run(['ip', '-j', 'address', 'show']).stdout)
    local = {address['local'] for interface in interfaces for address in interface.get('addr_info', [])}
    # Require DNS-only records directly on this server, not Cloudflare proxy or foreign AAAA.
    require(bool(records) and records.issubset(local), 'DNS_MISMATCH')
    require(all(ipaddress.ip_address(address).is_global for address in records), 'PUBLIC_DOMAIN')


def check_conflicts(resuming):
    require(not any(Path(path).exists() for path in PANEL_PATHS), 'PANEL_CONFLICT')
    for service in ('nginx', 'caddy', 'haproxy', 'x-ui', 'marzban', 'pasarguard', 'hiddify-panel'):
        require(run(['systemctl', 'is-active', '--quiet', service]).returncode != 0, 'PANEL_CONFLICT')
    if shutil.which('docker'):
        containers = run(['docker', 'ps', '-aq'])
        require(containers.returncode == 0 and not containers.stdout.strip(), 'CONTAINERS_PRESENT')
    if resuming:
        return
    paths = ('/etc/nginx', '/etc/apache2', '/etc/caddy', '/etc/haproxy', '/var/lib/mysql',
             '/var/lib/postgresql', '/root/install.sh', '/root/confmirza', str(BOT), str(ROOT))
    require(not any(Path(path).exists() for path in paths), 'CLEAN_SERVER_REQUIRED')
    if Path('/var/www').exists():
        require(not any(path.is_file() for path in Path('/var/www').rglob('*')), 'CLEAN_SERVER_REQUIRED')
    packages = run(['dpkg-query', '-W', '-f=${binary:Package} ${db:Status-Status}\n'])
    require(packages.returncode == 0, 'PREFLIGHT_UNAVAILABLE')
    for line in packages.stdout.splitlines():
        parts = line.split()
        if len(parts) == 2 and parts[1] == 'installed':
            require(not parts[0].startswith(('nginx', 'apache2', 'mysql-server', 'mariadb-server',
                                             'postgresql', 'caddy', 'haproxy')), 'CLEAN_SERVER_REQUIRED')
    for port in (80, 443, 3306, 5432):
        listeners = run(['ss', '-H', '-ltn', 'sport = :' + str(port)])
        require(listeners.returncode == 0 and not listeners.stdout.strip(), 'PORT_CONFLICT')


def preflight(data):
    validate(data)
    require(os.geteuid() == 0, 'ROOT_REQUIRED')
    os_info = dict(line.split('=', 1) for line in Path('/etc/os-release').read_text().splitlines() if '=' in line)
    require(os_info.get('ID', '').strip('"') == 'ubuntu' and
            os_info.get('VERSION_ID', '').strip('"') in ('22.04', '24.04'), 'UBUNTU_REQUIRED')
    require(all(shutil.which(tool) for tool in ('systemctl', 'systemd-run', 'ip', 'ss', 'bash', 'curl')), 'TOOLS_REQUIRED')
    require(Path('/run/systemd/system').is_dir(), 'SYSTEMD_REQUIRED')
    require(shutil.disk_usage('/').free >= 3 * 1024 ** 3, 'DISK_SPACE')
    require(int(Path('/proc/meminfo').read_text().split('MemTotal:')[1].split()[0]) >= 900000, 'MEMORY')
    resuming = owned(data)
    check_conflicts(resuming)
    try:
        dns_matches(data['domain'])
    except (OSError, ValueError, KeyError):
        raise Failure('DNS_MISMATCH') from None
    name = identity(data)
    hook = telegram(data, 'getWebhookInfo').get('url', '')
    expected = 'https://' + data['domain'] + '/index.php'
    require(not hook or (resuming and hook == expected), 'EXISTING_WEBHOOK')
    return {'state': 'ready', 'bot': name, 'resuming': resuming}
