"""Create and remove one short-lived test client through the bot's real 3x-ui path."""
import shlex
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "deployment"))
from program_bot_connection import connect, run

REMOTE = r'''
import json,secrets,urllib.parse
from moonbot import db,panels
username='mg_verify_'+secrets.token_hex(4)
with db.db() as connection:
    rows=connection.execute("SELECT * FROM panels WHERE kind='3x-ui' AND enabled=1").fetchall()
    if len(rows)!=1: raise SystemExit('Expected one enabled 3x-ui panel.')
    panel=rows[0]
created=False
try:
    result=panels.provision(panel,username=username,days=1,traffic_gb=1)
    created=bool(result.links)
finally:
    auth=panels._xui_session(panel)
    try: panels._xui(panel,auth,'/panel/api/clients/del/'+urllib.parse.quote(username,safe=''),{})
    except panels.PanelError:
        if created: raise
    rows=panels._xui(panel,auth,'/panel/api/inbounds/list') or []
    remaining=[]
    for row in rows:
        settings=row.get('settings') or {}
        if isinstance(settings,str): settings=json.loads(settings)
        remaining.extend(c for c in settings.get('clients',[]) if c.get('email')==username)
    if remaining: raise RuntimeError('Temporary client cleanup could not be verified.')
print(json.dumps({'provisioned_links':len(result.links),'temporary_client_removed':True}))
'''

if __name__ == '__main__':
    client=connect(sys.argv[1])
    try:
        shell="set -a; . /etc/moongate-bot/bot.env; set +a; cd /opt/moongate-bot; exec .venv/bin/python -c "+shlex.quote(REMOTE)
        run(client,"bash -c "+shlex.quote(shell))
    finally: client.close()
