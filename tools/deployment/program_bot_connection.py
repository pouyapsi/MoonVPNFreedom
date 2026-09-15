"""SSH deployment helpers: hidden credentials and redacted output, no stored secrets."""
import getpass
import json
import re
import shlex

import paramiko


def connect(host):
    client = paramiko.SSHClient()
    client.load_system_host_keys()
    # Unknown hosts are displayed; changed known host keys remain fatal.
    class FirstConnection(paramiko.MissingHostKeyPolicy):
        def missing_host_key(self, client, hostname, key):
            import base64, hashlib
            digest = base64.b64encode(hashlib.sha256(key.asbytes()).digest()).decode().rstrip("=")
            print(f"First SSH key for {hostname}: SHA256:{digest}", flush=True)
            client.get_host_keys().add(hostname, key.get_name(), key)
    client.set_missing_host_key_policy(FirstConnection())
    client.connect(host, username="root", password=getpass.getpass("SSH password: "),
                   timeout=20, banner_timeout=20, auth_timeout=20)
    return client


def run(client, command, payload=""):
    stdin, stdout, _ = client.exec_command(command, timeout=900)
    stdout.channel.set_combine_stderr(True)
    stdin.write(payload)
    stdin.flush()
    stdin.channel.shutdown_write()
    for line in stdout:
        line = re.sub(r"https?://\S+", "<url>", line)
        line = re.sub(r"\d{8,}:[A-Za-z0-9_-]{20,}", "<bot-token>", line)
        print(line.rstrip(), flush=True)
    if stdout.channel.recv_exit_status() != 0:
        raise RuntimeError("Remote command failed; no credential details printed.")


def preflight(client, token, email, password):
    code = '''
import json, sys, urllib.request
from pathlib import Path
p=json.load(sys.stdin)
for name in ['/opt/moongate-bot','/etc/moongate-bot','/var/lib/moongate-bot',
             '/etc/systemd/system/moongate-bot.service']:
    if Path(name).exists() or Path(name).is_symlink():
        raise SystemExit('Existing bot data: back up and use the update workflow instead.')
def call(url, data=None):
    req=urllib.request.Request(url, data=json.dumps(data).encode() if data else None,
                              headers={'Content-Type':'application/json'})
    with urllib.request.urlopen(req, timeout=20) as response:
        return json.load(response)
try:
    base='https://api.telegram.org/bot'+p['token']
    me=call(base+'/getMe'); hook=call(base+'/getWebhookInfo')
    if not me.get('ok') or not hook.get('ok'): raise ValueError()
    if hook['result'].get('url'): raise SystemExit('An active webhook exists; deployment stopped.')
except SystemExit: raise
except Exception: raise SystemExit('Telegram token or network validation failed.')
valid=False
if p['email'] and p['password']:
    try:
        login=call('https://moongate.digshop.org/v1/auth/login',
                   {'identifier':p['email'],'password':p['password']})
        valid=bool(login.get('token')) and login.get('role')=='admin'
    except Exception: pass
print(json.dumps({'bot_username':me['result']['username'],'backend_admin_verified':valid}))
'''
    stdin, stdout, stderr = client.exec_command("python3 -c " + shlex.quote(code), timeout=90)
    stdin.write(json.dumps(dict(token=token, email=email, password=password)))
    stdin.channel.shutdown_write()
    result, failure = stdout.read().decode(), stderr.read().decode()
    if stdout.channel.recv_exit_status():
        raise RuntimeError(failure.strip() or "Bot preflight failed")
    status = json.loads(result)
    print(json.dumps(status), flush=True)
    return status
