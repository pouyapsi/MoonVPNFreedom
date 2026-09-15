"""Probe every live 3x-ui subscription link with the app's matching Xray engine.

The SSH password is prompted and subscription links remain in memory. Output contains
only protocol/transport labels and pass/fail summaries, never credentials or links.
"""
import argparse
import ctypes
import getpass
import json
from pathlib import Path
import socket
import tempfile
import time
import urllib.parse

import paramiko


REMOTE = r'''
import base64, json, pathlib, secrets, shlex, sqlite3, ssl, time, urllib.parse, urllib.request, uuid
TEMPORARY = __TEMPORARY__
db = sqlite3.connect('file:/etc/x-ui/x-ui.db?mode=ro', uri=True)
db.row_factory = sqlite3.Row
env = {}
for line in pathlib.Path('/etc/x-ui/install-result.env').read_text().splitlines():
    if '=' in line and not line.lstrip().startswith('#'):
        name, value = line.split('=', 1)
        parsed = shlex.split(value)
        env[name.strip()] = parsed[0] if parsed else ''
base = 'https://127.0.0.1:' + env['XUI_PANEL_PORT'] + '/' + env['XUI_WEB_BASE_PATH'].strip('/')
def api(path, data=None, method=None):
    body = None if data is None else json.dumps(data).encode()
    request = urllib.request.Request(base + '/' + path.lstrip('/'), data=body,
        headers={'Authorization': 'Bearer ' + env['XUI_API_TOKEN'], 'Content-Type': 'application/json'},
        method=method or ('POST' if body is not None else 'GET'))
    with urllib.request.urlopen(request, context=ssl._create_unverified_context(), timeout=15) as response:
        result = json.load(response)
    if result.get('success') is False:
        raise RuntimeError(result.get('msg') or path + ' failed')
    return result
cleanup_email = ''
if TEMPORARY:
    cleanup_email = 'moon_probe_' + secrets.token_hex(5)
    inbound_ids = [row[0] for row in db.execute('select id from inbounds where enable=1 order by id')]
    api('panel/api/clients/add', {'client': {'email': cleanup_email, 'totalGB': 0,
        'expiryTime': int((time.time() + 600) * 1000), 'tgId': 0, 'limitIp': 0, 'enable': True,
        'id': str(uuid.uuid4()),
        'password': base64.b64encode(secrets.token_bytes(32)).decode('ascii'),
        'auth': secrets.token_hex(16), 'security': 'auto'},
        'inboundIds': inbound_ids})
    client = api('panel/api/clients/get/' + urllib.parse.quote(cleanup_email, safe='')).get('obj') or {}
    sub_id = (client.get('client') or {}).get('subId')
else:
    row = db.execute('select sub_id from clients where enable=1 order by id limit 1').fetchone()
    sub_id = row['sub_id'] if row else None
if not sub_id:
    raise RuntimeError('No enabled 3x-ui subscription exists.')
payload = api('panel/api/clients/subLinks/' + urllib.parse.quote(sub_id, safe=''))
inbounds = []
for inbound in db.execute('select id,remark,port,protocol,settings,stream_settings from inbounds where enable=1 order by id'):
    inbounds.append(dict(inbound))
print(json.dumps({'links': payload.get('obj') or [], 'inbounds': inbounds,
                  'cleanup_email': cleanup_email}))
'''


CLEANUP_REMOTE = r'''
import json, pathlib, shlex, ssl, urllib.parse, urllib.request
email = __EMAIL__
env = {}
for line in pathlib.Path('/etc/x-ui/install-result.env').read_text().splitlines():
    if '=' in line and not line.lstrip().startswith('#'):
        name, value = line.split('=', 1)
        parsed = shlex.split(value)
        env[name.strip()] = parsed[0] if parsed else ''
base = 'https://127.0.0.1:' + env['XUI_PANEL_PORT'] + '/' + env['XUI_WEB_BASE_PATH'].strip('/')
request = urllib.request.Request(base + '/panel/api/clients/del/' + urllib.parse.quote(email, safe=''),
    data=b'', headers={'Authorization': 'Bearer ' + env['XUI_API_TOKEN']}, method='POST')
with urllib.request.urlopen(request, context=ssl._create_unverified_context(), timeout=15) as response:
    payload = json.load(response)
if payload.get('success') is False:
    raise RuntimeError(payload.get('msg') or 'Temporary client cleanup failed.')
'''


def xray_engine(dll: Path):
    library = ctypes.CDLL(str(dll.resolve()))
    library.CGoInvoke.argtypes = [ctypes.c_char_p]
    library.CGoInvoke.restype = ctypes.c_void_p
    library.CGoFree.argtypes = [ctypes.c_void_p]

    def invoke(method, payload=None):
        request = json.dumps(dict(apiVersion=1, method=method, payload=payload or {}))
        pointer = library.CGoInvoke(request.encode())
        try:
            return json.loads(ctypes.string_at(pointer))
        finally:
            library.CGoFree(pointer)

    return invoke


def fetch_state(host: str, port: int, temporary: bool) -> tuple[dict, paramiko.SSHClient]:
    ssh = paramiko.SSHClient()
    ssh.load_system_host_keys()
    ssh.set_missing_host_key_policy(paramiko.AutoAddPolicy())
    try:
        ssh.connect(host, port=port, username='root', password=getpass.getpass('SSH password: '),
                    timeout=20, banner_timeout=20, auth_timeout=20)
        stdin, stdout, stderr = ssh.exec_command('python3 -', timeout=45)
        stdin.write(REMOTE.replace('__TEMPORARY__', 'True' if temporary else 'False'))
        stdin.channel.shutdown_write()
        raw = stdout.read().decode()
        error = stderr.read().decode().strip()
        status = stdout.channel.recv_exit_status()
        if status != 0:
            raise RuntimeError(error or 'Remote subscription lookup failed.')
        state = json.loads(raw)
        links = state.get('links') if isinstance(state, dict) else None
        if not isinstance(links, list) or not all(isinstance(value, str) for value in links):
            raise RuntimeError('Remote subscription lookup returned an invalid payload.')
        return state, ssh
    except Exception:
        ssh.close()
        raise


def cleanup_temporary(ssh: paramiko.SSHClient, email: str) -> None:
    if not email:
        return
    stdin, stdout, stderr = ssh.exec_command('python3 -', timeout=30)
    stdin.write(CLEANUP_REMOTE.replace('__EMAIL__', repr(email)))
    stdin.channel.shutdown_write()
    error = stderr.read().decode().strip()
    if stdout.channel.recv_exit_status() != 0:
        raise RuntimeError(error or 'Temporary client cleanup failed.')


def free_port() -> int:
    with socket.socket() as listener:
        listener.bind(('127.0.0.1', 0))
        return listener.getsockname()[1]


def read_exact(connection: socket.socket, size: int) -> bytes:
    result = b''
    while len(result) < size:
        chunk = connection.recv(size - len(result))
        if not chunk:
            raise ConnectionError('SOCKS proxy closed the connection.')
        result += chunk
    return result


def socks_http_probe(proxy_port: int) -> None:
    with socket.create_connection(('127.0.0.1', proxy_port), timeout=12) as connection:
        connection.settimeout(18)
        connection.sendall(b'\x05\x01\x00')
        if read_exact(connection, 2) != b'\x05\x00':
            raise ConnectionError('SOCKS authentication negotiation failed.')
        connection.sendall(b'\x05\x01\x00\x01\x01\x01\x01\x01' + (80).to_bytes(2, 'big'))
        header = read_exact(connection, 4)
        if header[1] != 0:
            raise ConnectionError(f'SOCKS connect failed with status {header[1]}.')
        if header[3] == 1:
            read_exact(connection, 6)
        elif header[3] == 3:
            length = read_exact(connection, 1)[0]
            read_exact(connection, length + 2)
        elif header[3] == 4:
            read_exact(connection, 18)
        else:
            raise ConnectionError('SOCKS proxy returned an unknown address type.')
        connection.sendall(b'GET /cdn-cgi/trace HTTP/1.1\r\nHost: one.one.one.one\r\n'
                           b'Connection: close\r\nUser-Agent: MoonGate-diagnostic\r\n\r\n')
        response = connection.recv(64)
        if not response.startswith(b'HTTP/'):
            raise ConnectionError('No valid HTTP response arrived through the tunnel.')


def normalized_userinfo(link: str) -> str:
    parsed = urllib.parse.urlsplit(link)
    raw_userinfo = parsed.netloc.rsplit('@', 1)[0] if '@' in parsed.netloc else (parsed.username or '')
    value = urllib.parse.unquote(raw_userinfo)
    if parsed.scheme == 'ss' and ':' not in value:
        import base64
        try:
            value = base64.urlsafe_b64decode(value + '=' * (-len(value) % 4)).decode()
        except Exception:
            pass
    return value


def normalize_config(config: dict, proxy_port: int, link: str) -> tuple[dict, str]:
    outbounds = config.get('outbounds') or []
    if not outbounds:
        raise ValueError('Converted link has no outbound.')
    selected = outbounds[0]
    protocol = str(selected.get('protocol') or 'unknown')
    stream = selected.get('streamSettings') or {}
    network = str(stream.get('network') or protocol)
    # WebSocket uses HTTP/1.1. Advertising h2 first can negotiate an HTTP/2
    # connection that the WebSocket transport immediately rejects.
    if network == 'ws' and isinstance(stream.get('tlsSettings'), dict):
        stream['tlsSettings']['alpn'] = ['http/1.1']
    scheme = urllib.parse.urlsplit(link).scheme.lower()
    userinfo = normalized_userinfo(link)
    if scheme == 'trojan' and userinfo:
        selected.setdefault('settings', {})['password'] = userinfo
    elif scheme == 'ss' and userinfo.startswith('2022-'):
        parts = userinfo.split(':')
        if len(parts) >= 3:
            selected.setdefault('settings', {})['method'] = parts[0]
            selected['settings']['password'] = ':'.join(parts[1:])
    for outbound in outbounds:
        outbound.pop('sendThrough', None)
        reality = (outbound.get('streamSettings') or {}).get('realitySettings')
        if isinstance(reality, dict):
            for name in ('show', 'target', 'dest', 'type', 'xver', 'serverNames', 'privateKey',
                         'minClientVer', 'maxClientVer', 'maxTimeDiff', 'shortIds', 'mldsa65Seed',
                         'limitFallbackUpload', 'limitFallbackDownload'):
                reality.pop(name, None)
    config.pop('env', None)
    config['log'] = {'loglevel': 'warning'}
    config['inbounds'] = [{
        'tag': 'probe-in', 'listen': '127.0.0.1', 'port': proxy_port,
        'protocol': 'socks', 'settings': {'udp': True},
    }]
    config.pop('routing', None)
    return config, f'{protocol}/{network}'


def keyed_values(value, names: set[str]) -> set[str]:
    result = set()
    if isinstance(value, dict):
        for key, child in value.items():
            if key.lower() in names and isinstance(child, (str, int)) and str(child):
                result.add(str(child))
            elif key.lower() in names and isinstance(child, list):
                result.update(str(item) for item in child if isinstance(item, (str, int)) and str(item))
            result.update(keyed_values(child, names))
    elif isinstance(value, list):
        for child in value:
            result.update(keyed_values(child, names))
    return result


def keyed_paths(value, names: set[str], prefix: str = '') -> set[str]:
    result = set()
    if isinstance(value, dict):
        for key, child in value.items():
            path = prefix + ('.' if prefix else '') + key
            if key.lower() in names:
                result.add(path)
            result.update(keyed_paths(child, names, path))
    elif isinstance(value, list):
        for child in value:
            result.update(keyed_paths(child, names, prefix + '[]'))
    return result


def first_target(outbound: dict) -> dict:
    settings = outbound.get('settings') or {}
    for name in ('vnext', 'servers'):
        values = settings.get(name) or []
        if values and isinstance(values[0], dict):
            return values[0]
    return {}


def raw_link_credentials(link: str) -> set[str]:
    try:
        if link.startswith('vmess://'):
            import base64
            encoded = link[len('vmess://'):].split('#', 1)[0]
            payload = json.loads(base64.urlsafe_b64decode(encoded + '=' * (-len(encoded) % 4)))
            return {str(payload.get('id') or '')} - {''}
        parsed = urllib.parse.urlsplit(link)
        raw_userinfo = parsed.netloc.rsplit('@', 1)[0] if '@' in parsed.netloc else (parsed.username or '')
        user = urllib.parse.unquote(raw_userinfo)
        if parsed.scheme == 'ss' and ':' in user:
            return {user, user.rsplit(':', 1)[-1]}
        return {user} - {''}
    except Exception:
        return set()


def ss_link_shape(link: str) -> str:
    if not link.startswith('ss://'):
        return ''
    parsed = urllib.parse.urlsplit(link)
    raw = parsed.netloc.rsplit('@', 1)[0] if '@' in parsed.netloc else (parsed.username or '')
    once = urllib.parse.unquote(raw)
    twice = urllib.parse.unquote(once)
    head = twice.split(':', 1)[0]
    if not head.startswith('2022-'):
        head = 'encoded-or-legacy'
    return f',ss={head}:colons{twice.count(":")}:pct{raw.lower().count("%3a")}'


def contract_summary(outbound: dict, rows: list[dict], link: str) -> str:
    protocol = str(outbound.get('protocol') or '')
    stream = outbound.get('streamSettings') or {}
    network = str(stream.get('network') or protocol)
    client_ports = {int(value) for value in keyed_values(outbound.get('settings') or {}, {'port'})
                    if value.isdigit()}
    matches = []
    for row in rows:
        server_stream = json.loads(row.get('stream_settings') or '{}')
        server_network = str(server_stream.get('network') or row.get('protocol') or '')
        if row.get('protocol') == protocol and server_network == network:
            matches.append((row, server_stream))
    if len(matches) != 1:
        return 'inbound=missing' if not matches else 'inbound=ambiguous'
    row, server_stream = matches[0]
    server_settings = json.loads(row.get('settings') or '{}')
    client_contract = {'settings': outbound.get('settings') or {}, 'stream': stream}
    client_credentials = keyed_values(client_contract, {'id', 'password', 'auth', 'secret'})
    server_credentials = keyed_values(server_settings, {'id', 'password', 'auth', 'secret'})
    credential_match = any(
        left == right or left.endswith(':' + right) or right.endswith(':' + left)
        for left in client_credentials for right in server_credentials
    )
    raw_credentials = raw_link_credentials(link)
    raw_match = any(
        left == right or left.endswith(':' + right) or right.endswith(':' + left)
        for left in raw_credentials for right in server_credentials
    )
    client_paths = keyed_values(stream, {'path', 'servicename'})
    server_paths = keyed_values(server_stream, {'path', 'servicename'})
    path_match = not server_paths or bool(client_paths & server_paths)
    client_sni = keyed_values(stream, {'servername'})
    server_sni = keyed_values(server_stream, {'servername', 'servernames'})
    sni_match = not server_sni or bool(client_sni & server_sni)
    client_fields = '/'.join(sorted(keyed_paths(client_contract,
                                                {'id', 'password', 'auth', 'secret'})))
    server_fields = '/'.join(sorted(keyed_paths(server_settings,
                                                {'id', 'password', 'auth', 'secret'})))
    return ','.join((
        'port=' + ('yes' if int(row.get('port') or 0) in client_ports else 'no'),
        'credential=' + ('yes' if credential_match else 'no'),
        'raw=' + ('yes' if raw_match else 'no'),
        'transport=' + ('yes' if path_match else 'no'),
        'sni=' + ('yes' if sni_match else 'no'),
        'fields=' + (client_fields or '-') + '|' + (server_fields or '-'),
    )) + ss_link_shape(link)


def probe_all(invoke, state: dict, only: str = '') -> bool:
    links = state['links']
    selected_links = [(index, link) for index, link in enumerate(links, start=1)
                      if not only or link.lower().startswith(only.lower() + '://')]
    all_ok = True
    print(f'profiles={len(selected_links)}')
    for index, link in selected_links:
        label = 'unknown'
        contract = 'unavailable'
        try:
            converted = invoke('convertShareLinksToXrayJson', {'text': link})
            if not converted.get('success'):
                raise RuntimeError('link conversion failed: ' + str(converted.get('error') or 'unknown error'))
            proxy_port = free_port()
            config, label = normalize_config(converted['data'], proxy_port, link)
            contract = contract_summary(config['outbounds'][0], state.get('inbounds') or [], link)
            with tempfile.NamedTemporaryFile(mode='w', suffix='.json', encoding='utf-8',
                                             delete=False) as temporary:
                json.dump(config, temporary)
                config_path = Path(temporary.name)
            try:
                tested = invoke('testXray', {'configPath': str(config_path.resolve())})
            finally:
                config_path.unlink(missing_ok=True)
            if not tested.get('success'):
                raise RuntimeError('config validation failed: ' + str(tested.get('error') or 'unknown error'))
            started = invoke('runXrayFromJson', {'configJSON': json.dumps(config)})
            if not started.get('success'):
                raise RuntimeError('engine start failed: ' + str(started.get('error') or 'unknown error'))
            try:
                time.sleep(0.4)
                socks_http_probe(proxy_port)
            finally:
                invoke('stopXray')
            print(f'profile_{index}={label}: PASS [{contract}]')
        except Exception as error:
            all_ok = False
            try:
                invoke('stopXray')
            except Exception:
                pass
            message = ' '.join(str(error).split())[:240]
            print(f'profile_{index}={label}: FAIL [{contract}] ({message})')
    return all_ok


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('host')
    parser.add_argument('dll', type=Path)
    parser.add_argument('--port', type=int, default=22)
    parser.add_argument('--temporary', action='store_true')
    parser.add_argument('--only', default='')
    args = parser.parse_args()
    state, ssh = fetch_state(args.host, args.port, args.temporary)
    try:
        success = probe_all(xray_engine(args.dll), state, args.only)
    finally:
        try:
            cleanup_temporary(ssh, state.get('cleanup_email') or '')
        finally:
            ssh.close()
    raise SystemExit(0 if success else 1)
