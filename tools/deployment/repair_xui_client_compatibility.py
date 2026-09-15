"""Repair 3x-ui multi-protocol credentials and WebSocket ALPN transactionally."""
import getpass
import sys

import paramiko


REMOTE = r'''
import base64, json, pathlib, secrets, shlex, ssl, subprocess, time, urllib.parse, urllib.request

backup_dir = '/var/backups/moonvpn'
pathlib.Path(backup_dir).mkdir(parents=True, exist_ok=True)
stamp = time.strftime('%Y%m%dT%H%M%SZ', time.gmtime())
archive = backup_dir + '/3x-ui-' + stamp + '.tar.gz'
paths = ['etc/x-ui', 'usr/local/x-ui']
if pathlib.Path('/etc/default/x-ui').is_file(): paths.append('etc/default/x-ui')
if pathlib.Path('/etc/systemd/system/x-ui.service').is_file(): paths.append('etc/systemd/system/x-ui.service')
subprocess.run(['tar', '-C', '/', '-czf', archive, *paths], check=True)
pathlib.Path(archive).chmod(0o600)
with open(archive + '.sha256', 'w') as output:
    subprocess.run(['sha256sum', archive], stdout=output, check=True, text=True)

def restore():
    subprocess.run(['systemctl', 'stop', 'x-ui'], check=False)
    subprocess.run(['tar', '-C', '/', '-xzf', archive], check=True)
    subprocess.run(['systemctl', 'daemon-reload'], check=True)
    subprocess.run(['systemctl', 'restart', 'x-ui'], check=True)

try:
    env = {}
    for line in pathlib.Path('/etc/x-ui/install-result.env').read_text().splitlines():
        if '=' in line and not line.lstrip().startswith('#'):
            name, value = line.split('=', 1)
            parsed = shlex.split(value)
            env[name.strip()] = parsed[0] if parsed else ''
    base = 'https://127.0.0.1:' + env['XUI_PANEL_PORT'] + '/' + env['XUI_WEB_BASE_PATH'].strip('/')
    context = ssl._create_unverified_context()
    def api(path, data=None):
        body = None if data is None else json.dumps(data).encode()
        request = urllib.request.Request(base + path, data=body,
            headers={'Authorization': 'Bearer ' + env['XUI_API_TOKEN'],
                     'Content-Type': 'application/json'},
            method='POST' if body is not None else 'GET')
        with urllib.request.urlopen(request, context=context, timeout=30) as response:
            payload = json.load(response)
        if payload.get('success') is False:
            raise RuntimeError(payload.get('msg') or path + ' failed')
        return payload.get('obj')

    rows = api('/panel/api/inbounds/list') or []
    websocket_updates = 0
    for row in rows:
        raw_stream = row.get('streamSettings') or {}
        stream = raw_stream if isinstance(raw_stream, dict) else json.loads(raw_stream)
        if row.get('protocol') != 'vmess' or stream.get('network') != 'ws' or stream.get('security') != 'tls':
            continue
        tls = stream.setdefault('tlsSettings', {})
        tls['alpn'] = ['http/1.1']
        updated = dict(row)
        updated['streamSettings'] = json.dumps(stream, separators=(',', ':'))
        api('/panel/api/inbounds/update/' + str(row['id']), updated)
        hosts = api('/panel/api/hosts/byInbound/' + str(row['id'])) or []
        for host in hosts:
            if not str(host.get('remark') or '').startswith(('MoonGate ', 'MoonVPN ')):
                continue
            addresses = host.get('hosts')
            if not isinstance(addresses, list):
                addresses = [host.get('address')] if host.get('address') else []
            payload = {
                'inboundIds': [int(row['id'])],
                'remark': host.get('remark') or 'MoonGate Main VMESS_WEBSOCKET',
                'serverDescription': host.get('serverDescription') or '',
                'isDisabled': bool(host.get('isDisabled')),
                'isHidden': bool(host.get('isHidden')),
                'hosts': addresses,
                'port': int(host.get('port') or row.get('port') or 0),
                'security': host.get('security') or 'tls',
                'sni': host.get('sni') or '',
                'hostHeader': host.get('hostHeader') or '',
                'path': host.get('path') or '',
                'alpn': ['http/1.1'],
                'fingerprint': host.get('fingerprint') or 'chrome',
                'overrideSniFromAddress': bool(host.get('overrideSniFromAddress')),
                'keepSniBlank': bool(host.get('keepSniBlank')),
                'allowInsecure': bool(host.get('allowInsecure')),
                'tags': host.get('tags') or [],
            }
            group_id = host.get('groupId') or host.get('group_id')
            if not group_id:
                raise RuntimeError('3x-ui returned a Host without groupId')
            api('/panel/api/hosts/update/' + urllib.parse.quote(str(group_id), safe=''), payload)
        websocket_updates += 1

    import sqlite3
    db = sqlite3.connect('file:/etc/x-ui/x-ui.db?mode=ro', uri=True)
    emails = [row[0] for row in db.execute('select email from clients where enable=1 order by id')]
    db.close()
    credential_updates = 0
    normalized_clients = {}
    for email in emails:
        wrapper = api('/panel/api/clients/get/' + urllib.parse.quote(email, safe='')) or {}
        current = wrapper.get('client') or {}
        password = str(current.get('password') or '')
        try:
            valid_ss_password = len(base64.b64decode(password, validate=True)) == 32
        except Exception:
            valid_ss_password = False
        if not valid_ss_password:
            password = base64.b64encode(secrets.token_bytes(32)).decode('ascii')
        auth = str(current.get('auth') or '') or secrets.token_hex(16)
        payload = {
            'id': current.get('uuid') or current.get('id') or '',
            'email': email,
            'subId': current.get('subId') or '',
            'password': password,
            'auth': auth,
            'flow': current.get('flow') or '',
            'security': current.get('security') or 'auto',
            'reverse': current.get('reverse'),
            'privateKey': current.get('privateKey') or '',
            'publicKey': current.get('publicKey') or '',
            'allowedIPs': current.get('allowedIPs') or [],
            'preSharedKey': current.get('preSharedKey') or '',
            'keepAlive': current.get('keepAlive') or 0,
            'forwardedPorts': current.get('forwardedPorts') or '',
            'secret': current.get('secret') or '',
            'adTag': current.get('adTag') or '',
            'limitIp': int(current.get('limitIp') or 0),
            'limitHwid': int(current.get('limitHwid') or 0),
            'totalGB': int(current.get('totalGB') or 0),
            'expiryTime': int(current.get('expiryTime') or 0),
            'enable': bool(current.get('enable')),
            'tgId': int(current.get('tgId') or 0),
            'group': current.get('group') or '',
            'comment': current.get('comment') or '',
            'reset': int(current.get('reset') or 0),
            'resetDay': int(current.get('resetDay') or 0),
            'resetMax': int(current.get('resetMax') or 0),
            'trafficReset': current.get('trafficReset') or 'never',
            'trafficResetDay': int(current.get('trafficResetDay') or 1),
        }
        api('/panel/api/clients/update/' + urllib.parse.quote(email, safe=''), payload)
        normalized_clients[email] = {'password': password, 'auth': auth}
        credential_updates += 1

    inbound_credential_updates = 0
    rows = api('/panel/api/inbounds/list') or []
    for row in rows:
        protocol = row.get('protocol')
        if protocol not in ('trojan', 'shadowsocks', 'hysteria'):
            continue
        raw_settings = row.get('settings') or {}
        settings = raw_settings if isinstance(raw_settings, dict) else json.loads(raw_settings)
        changed = False
        for client in settings.get('clients') or []:
            credentials = normalized_clients.get(str(client.get('email') or ''))
            if credentials is None:
                continue
            field = 'auth' if protocol == 'hysteria' else 'password'
            expected = credentials[field]
            if client.get(field) != expected:
                client[field] = expected
                changed = True
        if changed:
            updated = dict(row)
            updated['settings'] = json.dumps(settings, separators=(',', ':'))
            api('/panel/api/inbounds/update/' + str(row['id']), updated)
            inbound_credential_updates += 1

    api('/panel/api/server/restartXrayService', {})
    healthy = False
    for _ in range(30):
        active = subprocess.run(['systemctl', 'is-active', '--quiet', 'x-ui']).returncode == 0
        listeners = subprocess.run(['ss', '-H', '-lntu'], capture_output=True, text=True, check=True).stdout
        if active and ':2096 ' in listeners and ':40424 ' in listeners:
            healthy = True
            break
        time.sleep(1)
    if not healthy:
        raise RuntimeError('3x-ui did not become healthy after compatibility repair')
    print('MOON_BACKUP=' + archive)
    print('MOON_WEBSOCKET_UPDATES=' + str(websocket_updates))
    print('MOON_CREDENTIAL_UPDATES=' + str(credential_updates))
    print('MOON_INBOUND_CREDENTIAL_UPDATES=' + str(inbound_credential_updates))
    print('MOON_RESULT=compatibility-repaired')
except Exception:
    restore()
    print('MOON_RESULT=rolled-back')
    raise
'''


if __name__ == '__main__':
    ssh = paramiko.SSHClient()
    ssh.load_system_host_keys()
    ssh.set_missing_host_key_policy(paramiko.AutoAddPolicy())
    try:
        ssh.connect(sys.argv[1], port=int(sys.argv[2]) if len(sys.argv) > 2 else 22,
                    username='root', password=getpass.getpass('SSH password: '),
                    timeout=20, banner_timeout=20, auth_timeout=20)
        stdin, stdout, stderr = ssh.exec_command('python3 -', timeout=300)
        stdin.write(REMOTE)
        stdin.channel.shutdown_write()
        output = stdout.read().decode()
        error = stderr.read().decode()
        status = stdout.channel.recv_exit_status()
        for line in output.splitlines():
            if line.startswith('MOON_'):
                print(line)
        if status != 0:
            print(error.strip()[-1200:], file=sys.stderr)
        raise SystemExit(status)
    finally:
        ssh.close()
