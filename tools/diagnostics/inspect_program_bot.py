"""Read-only bot service, Telegram identity, and backend reachability checks."""
import shlex
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "deployment"))
from program_bot_connection import connect, run

REMOTE = r'''
import json, os, pathlib, sqlite3, subprocess, urllib.request, urllib.error
def emit(name, value):
    print(name+'='+json.dumps(value), flush=True)
def command(args):
    return subprocess.run(args,capture_output=True,text=True,timeout=20).stdout.strip()
emit('service', command(['systemctl','show','moongate-bot','--property=ActiveState',
    '--property=SubState','--property=NRestarts','--property=MainPID','--property=UnitFileState']))
emit('panel', command(['systemctl','is-active','x-ui']))
env={}
for line in pathlib.Path('/etc/moongate-bot/bot.env').read_text().splitlines():
    if line and not line.startswith('#') and '=' in line:
        key, value=line.split('=',1); env[key]=value
def request(url):
    with urllib.request.urlopen(url,timeout=20) as response:
        return json.load(response)
try:
    base='https://api.telegram.org/bot'+env['MOONBOT_TOKEN']
    identity=request(base+'/getMe')['result']
    hook=request(base+'/getWebhookInfo')['result']
    commands=request(base+'/getMyCommands')['result']
    emit('telegram', {'username':identity['username'], 'webhook_set':bool(hook.get('url')),
                     'commands':[c['command'] for c in commands]})
except Exception as error:
    emit('telegram_error',type(error).__name__)
try:
    with sqlite3.connect('file:/var/lib/moongate-bot/moonbot.db?mode=ro',uri=True) as db:
        emit('db_integrity',db.execute('PRAGMA quick_check').fetchone()[0])
        emit('tables',[row[0] for row in db.execute("SELECT name FROM sqlite_master WHERE type='table'")])
        emit('counts',{name:db.execute('SELECT COUNT(*) FROM '+name).fetchone()[0]
                       for name in ['users','orders','products','panels']})
        owner=db.execute('SELECT role,blocked_at FROM users WHERE telegram_id=?',(484309835,)).fetchone()
        emit('owner_is_active_admin',bool(owner and owner[0]=='admin' and owner[1] is None))
except Exception as error:
    emit('database_error',type(error).__name__)
emit('configuration', {name:bool(env.get(name)) for name in ['MOONBOT_PANEL_KEY',
    'MOONBOT_TON_WALLET','MOONBOT_ANTHROPIC_KEY','MOONBOT_MOONGATE_EMAIL']})
emit('expected_admin', '484309835' in env.get('MOONBOT_ADMIN_IDS','').replace(';',',').split(','))
try:
    emit('backend_health', bool(request(env['MOONBOT_MOONGATE_API']+'/health')))
except urllib.error.HTTPError as error:
    emit('backend_health_error','HTTP '+str(error.code))
except urllib.error.URLError as error:
    emit('backend_health_error',str(error.reason)[:250])
except Exception as error:
    emit('backend_health_error',type(error).__name__)
logs=command(['journalctl','-u','moongate-bot','--no-pager','-o','cat','-n','100'])
emit('log_checks', {'signed_in':'signed in as @' in logs,
    'polling_errors':logs.lower().count('getupdates failed'), 'conflict':'conflict' in logs.lower(),
    'traceback':'traceback' in logs.lower(), 'warning_count':logs.count('WARNING'),
    'error_count':logs.count('ERROR')})
'''

if __name__ == "__main__":
    client = connect(sys.argv[1])
    try:
        run(client, "python3 -c " + shlex.quote(REMOTE))
    finally:
        client.close()
