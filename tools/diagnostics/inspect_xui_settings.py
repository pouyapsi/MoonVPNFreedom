"""Read-only diagnostics for post-install inbound changes; never prints keys."""
import getpass
import sys

import paramiko

REMOTE = r'''
import base64, json, pathlib, sqlite3, subprocess
def summary(settings):
    def key_size(value):
        try:
            return len(base64.b64decode(value or '', validate=True))
        except Exception:
            return 'invalid-base64'
    return {'method': settings.get('method'), 'key_bytes': key_size(settings.get('password')),
            'client_key_bytes': [key_size(c.get('password')) for c in settings.get('clients', [])]}
db = sqlite3.connect('file:/etc/x-ui/x-ui.db?mode=ro', uri=True)
for ident, remark, protocol, settings in db.execute('select id,remark,protocol,settings from inbounds'):
    if protocol == 'shadowsocks':
        print('database', ident, remark, json.dumps(summary(json.loads(settings))))
tables = {row[0] for row in db.execute("select name from sqlite_master where type='table'")}
if 'clients' in tables:
    columns = [row[1] for row in db.execute('pragma table_info(clients)')]
    if 'password' in columns:
        lengths = {}
        for (password,) in db.execute('select password from clients'):
            size = summary({'method':'2022-blake3-aes-256-gcm','password':password})['key_bytes']
            lengths[str(size)] = lengths.get(str(size), 0) + 1
        print('global_client_password_bytes', json.dumps(lengths, sort_keys=True))
path = pathlib.Path('/usr/local/x-ui/bin/config.json')
if path.exists():
    for row in json.loads(path.read_text()).get('inbounds', []):
        if row.get('protocol') == 'shadowsocks':
            print('runtime_config', row.get('tag'), json.dumps(summary(row.get('settings') or {})))
for folder in ['/var/backups/moonvpn', '/var/lib/moonvpn']:
    for p in sorted(pathlib.Path(folder).glob('*3x*')):
        print('file', p.name, int(p.stat().st_mtime), p.stat().st_size)
log = subprocess.run(['journalctl','-u','x-ui','--since','2 hours ago',
                      '--no-pager','-n','250'], capture_output=True, text=True).stdout
for line in log.splitlines():
    if any(word in line for word in ['bad key', 'Failed to start', 'Stopped', 'Started',
                                     'exit status', 'failed', 'error', 'ERROR']):
        print(line)
'''

PROBE = r'''
import base64, json, secrets, socket, subprocess, tempfile, time
with socket.socket() as s:
    s.bind(('127.0.0.1', 0))
    port = s.getsockname()[1]
for clients in [[], [{'email': 'diagnostic', 'password': base64.b64encode(secrets.token_bytes(32)).decode()}]]:
    settings = {'method': '2022-blake3-aes-256-gcm',
                'password': base64.b64encode(secrets.token_bytes(32)).decode(),
                'network': 'tcp,udp', 'clients': clients}
    config = {'inbounds': [{'listen':'127.0.0.1', 'port':port, 'protocol':'shadowsocks',
                            'settings':settings}], 'outbounds': [{'protocol':'blackhole'}]}
    with tempfile.TemporaryDirectory(prefix='moon-key-check-') as folder:
        path = folder + '/config.json'
        with open(path, 'w') as f: json.dump(config, f)
        p = subprocess.Popen(['/usr/local/x-ui/bin/xray-linux-amd64', 'run', '-c', path],
                             stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        time.sleep(2)
        alive = p.poll() is None
        if alive: p.terminate()
        output = p.communicate(timeout=5)[0].decode(errors='replace')
        print('ss2022_startup', {'clients':len(clients), 'key_bytes':32, 'alive':alive})
        if not alive: print(output[-1200:])
'''

if __name__ == '__main__':
    ssh = paramiko.SSHClient()
    ssh.load_system_host_keys()
    ssh.set_missing_host_key_policy(paramiko.AutoAddPolicy())
    try:
        ssh.connect(sys.argv[1], username='root', password=getpass.getpass('SSH password: '),
                    timeout=20, banner_timeout=20, auth_timeout=20)
        stdin, stdout, stderr = ssh.exec_command('python3 -', timeout=45)
        stdin.write(PROBE if '--probe' in sys.argv else REMOTE)
        stdin.channel.shutdown_write()
        print(stdout.read().decode())
        print(stderr.read().decode(), file=sys.stderr)
        sys.exit(stdout.channel.recv_exit_status())
    finally:
        ssh.close()
