"""Read-only 3x-ui diagnostics. Password is prompted, never stored or printed."""
import getpass
import sys
import paramiko

REMOTE = r'''
import hashlib, json, pathlib, re, shlex, sqlite3, ssl, subprocess, urllib.parse, urllib.request
def emit(name, value):
    print(name + '=' + json.dumps(value, ensure_ascii=False))
def fingerprint(value):
    return hashlib.sha256(str(value).encode()).hexdigest()[:10] if value else None
db = sqlite3.connect('file:/etc/x-ui/x-ui.db?mode=ro', uri=True)
db.row_factory = sqlite3.Row
tables = [r[0] for r in db.execute("select name from sqlite_master where type='table'")]
emit('tables', tables)
for name in ['inbounds', 'clients', 'host_settings', 'hosts', 'client_inbounds']:
    if name not in tables: continue
    emit('schema_' + name, [r[1] for r in db.execute('pragma table_info(' + name + ')')])
for row in db.execute('select * from inbounds'):
    r = dict(row)
    settings = json.loads(r.get('settings') or '{}')
    stream = json.loads(r.get('stream_settings') or '{}')
    emit('inbound', {**{k:r.get(k) for k in ['id','remark','port','protocol','enable']},
        'network':stream.get('network'), 'security':stream.get('security'),
        'clients':[{'account':fingerprint(c.get('email')), 'sub':fingerprint(c.get('subId')),
                    'enabled':c.get('enable')} for c in settings.get('clients',[])]})
if 'clients' in tables:
    for row in db.execute('select * from clients'):
        r=dict(row)
        emit('client', {'account':fingerprint(r.get('email')), 'sub':fingerprint(r.get('sub_id')),
                        'enabled':r.get('enable'), 'columns':list(r)})
p=pathlib.Path('/var/lib/moonvpn/3x-ui-provisioning.json')
if p.exists():
    state=json.loads(p.read_text())
    emit('saved_plan', [{k:r.get(k) for k in ['id','token','port']} for r in state.get('inbounds',[])])
env = {}
for line in pathlib.Path('/etc/x-ui/install-result.env').read_text().splitlines():
    if '=' in line and not line.lstrip().startswith('#'):
        name, value = line.split('=', 1)
        parsed = shlex.split(value)
        env[name.strip()] = parsed[0] if parsed else ''
base = 'https://127.0.0.1:' + env['XUI_PANEL_PORT'] + '/' + env['XUI_WEB_BASE_PATH'].strip('/')
def api(path):
    req = urllib.request.Request(base + '/panel/api/clients/' + path,
        headers={'Authorization': 'Bearer ' + env['XUI_API_TOKEN']})
    with urllib.request.urlopen(req, context=ssl._create_unverified_context(), timeout=15) as res:
        return json.load(res)
for row in db.execute('select email,sub_id from clients'):
    data = api('get/' + urllib.parse.quote(row['email'], safe=''))
    obj = data.get('obj') or {}
    emit('api_client_shape', {'ok': data.get('success'), 'keys':list(obj),
        'client_keys': list(obj.get('client') or {}), 'inbounds':obj.get('inboundIds')})
    links = api('subLinks/' + urllib.parse.quote(row['sub_id'], safe=''))
    emit('api_subscription', {'ok':links.get('success'), 'link_count':len(links.get('obj') or [])})
udp_output=subprocess.run(['ss','-H','-lun'],capture_output=True,text=True).stdout
emit('udp_ports', sorted({int(value) for value in re.findall(r':([0-9]+)(?:\s|$)', udp_output)}))
for cmd in [['/usr/local/x-ui/x-ui','-v'], ['systemctl','is-active','x-ui'], ['sysctl','net.ipv4.tcp_congestion_control','net.core.default_qdisc'],
            ['tc','-j','qdisc','show'], ['ss','-lnt'], ['ss','-lun'], ['ufw','status']]:
    result=subprocess.run(cmd,capture_output=True,text=True)
    emit(' '.join(cmd), result.stdout.strip())
'''

if __name__ == '__main__':
    ssh = paramiko.SSHClient()
    ssh.load_system_host_keys()
    ssh.set_missing_host_key_policy(paramiko.AutoAddPolicy())
    try:
        ssh.connect(sys.argv[1], username='root', password=getpass.getpass('SSH password: '),
                    timeout=20, banner_timeout=20, auth_timeout=20)
        stdin, stdout, stderr = ssh.exec_command('python3 -', timeout=45)
        stdin.write(REMOTE)
        stdin.channel.shutdown_write()
        print(stdout.read().decode())
        print(stderr.read().decode(), file=sys.stderr)
        sys.exit(stdout.channel.recv_exit_status())
    finally:
        ssh.close()
