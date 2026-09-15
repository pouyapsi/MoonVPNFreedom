"""Store supplied credentials for the existing 3x-ui row and verify bot access."""
import getpass
import json
import shlex
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from program_bot_connection import connect

REMOTE = r'''
import json, sys
from moonbot import db, panels, vault
values=json.load(sys.stdin)
with db.db() as connection:
    rows=connection.execute("SELECT * FROM panels WHERE kind='3x-ui'").fetchall()
    if len(rows)!=1: raise SystemExit('Expected exactly one stored 3x-ui panel.')
    panel_id=rows[0]['id']
    connection.execute("UPDATE panels SET username=?,password_sealed=?,enabled=1,last_error='',updated_at=? WHERE id=?",
        (values['username'],vault.seal(values['password']),db.iso(db.utc_now()),panel_id))
    row=panels.panel_row(connection,panel_id)
try:
    summary=panels.test_connection(row)
except panels.PanelError as error:
    with db.db() as connection: panels.record_result(connection,panel_id,str(error))
    raise SystemExit(str(error))
with db.db() as connection:
    panels.record_result(connection,panel_id)
    connection.execute("UPDATE products SET panel_id=? WHERE kind='vpn'",(panel_id,))
print(json.dumps({'panel_id':panel_id,'result':summary,'vpn_products_linked':True}))
'''

if __name__ == "__main__":
    client=connect(sys.argv[1])
    try:
        payload={'username':input('Panel username: ').strip(),
                 'password':getpass.getpass('Panel password: ')}
        shell="set -a; . /etc/moongate-bot/bot.env; set +a; cd /opt/moongate-bot; exec .venv/bin/python -c "+shlex.quote(REMOTE)
        stdin,stdout,stderr=client.exec_command("bash -c "+shlex.quote(shell),timeout=90)
        stdin.write(json.dumps(payload)); stdin.channel.shutdown_write()
        result=stdout.read().decode().strip(); failure=stderr.read().decode().strip()
        code=stdout.channel.recv_exit_status()
        if code: raise RuntimeError(failure or 'Panel verification failed')
        print(result)
    finally: client.close()
