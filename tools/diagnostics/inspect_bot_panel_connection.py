"""Read-only comparison of the bot's saved 3x-ui endpoint with the local panel."""
import getpass
import json
import shlex
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "deployment"))
from program_bot_connection import connect

REMOTE = r'''
import http.cookiejar, json, pathlib, shlex, sqlite3, ssl, sys, urllib.parse, urllib.request
args=json.load(sys.stdin)
def emit(name,value): print(name+'='+json.dumps(value),flush=True)
env={}
for line in pathlib.Path('/etc/x-ui/install-result.env').read_text().splitlines():
    if '=' in line and not line.lstrip().startswith('#'):
        key,value=line.split('=',1); parsed=shlex.split(value); env[key.strip()]=parsed[0] if parsed else ''
path=env.get('XUI_WEB_BASE_PATH','').strip('/')
local='https://127.0.0.1:'+env.get('XUI_PANEL_PORT','')+('/'+path if path else '')
with sqlite3.connect('file:/var/lib/moongate-bot/moonbot.db?mode=ro',uri=True) as db:
    db.row_factory=sqlite3.Row
    rows=[dict(row) for row in db.execute("SELECT id,kind,label,base_url,verify_tls,last_error,last_ok_at FROM panels")]
emit('saved_panels',rows)
emit('local_panel',{'base_url':local,'service':pathlib.Path('/etc/x-ui/x-ui.db').exists()})
def check(base,verify):
    context=ssl.create_default_context() if verify else ssl._create_unverified_context()
    jar=http.cookiejar.CookieJar()
    opener=urllib.request.build_opener(urllib.request.HTTPCookieProcessor(jar),urllib.request.HTTPSHandler(context=context))
    data=urllib.parse.urlencode({'username':args['username'],'password':args['password']}).encode()
    try:
        with opener.open(urllib.request.Request(base+'/login',data=data),timeout=20) as response:
            body=json.load(response)
        result={'login_success':bool(body.get('success')),'login_message':str(body.get('msg') or '')[:150],
                'cookie_count':len(jar)}
        if result['login_success']:
            with opener.open(base+'/panel/api/inbounds/list',timeout=20) as response:
                listing=json.load(response)
            result['api_success']=listing.get('success'); result['inbound_count']=len(listing.get('obj') or [])
        return result
    except Exception as error: return {'error':type(error).__name__+': '+str(error)[:180]}
emit('local_login',check(local,False))
for row in rows:
    if row['kind']=='3x-ui': emit('saved_login_'+row['id'],check(row['base_url'],bool(row['verify_tls'])))
'''

if __name__ == '__main__':
    client=connect(sys.argv[1])
    try:
        command="/opt/moongate-bot/.venv/bin/python -c "+shlex.quote(REMOTE)
        stdin,stdout,stderr=client.exec_command(command,timeout=90)
        stdin.write(json.dumps({'username':input('Panel username: ').strip(),
                                'password':getpass.getpass('Panel password: ')}))
        stdin.channel.shutdown_write()
        print(stdout.read().decode())
        failure=stderr.read().decode().strip()
        if failure: print(failure,file=sys.stderr)
        raise SystemExit(stdout.channel.recv_exit_status())
    finally: client.close()
