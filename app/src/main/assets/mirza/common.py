"""Isolated MoonGate adapter; no existing panel installer is imported or changed."""
import hashlib
import json
import os
import re
import subprocess
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path

ROOT = Path('/var/lib/moongate-mirza')
UNIT = 'moongate-mirza-install.service'
BOT = Path('/var/www/html/mirzaprobotconfig')
COMMIT = 'bca2754913d6797f8cdcad8ae60c8d31b924b8d3'
INSTALLER_URL = f'https://raw.githubusercontent.com/mahdiMGF2/mirzabot/{COMMIT}/install.sh'
INSTALLER_SHA = '48b6b1b6c39546ddc915c377035a9013096cba60e8caf2782a8ccf6371447717'
VERSION = '0.5.3'


class Failure(Exception):
    pass


def require(condition, code):
    if not condition:
        raise Failure(code)


def run(args, **kwargs):
    return subprocess.run(args, capture_output=True, text=True, timeout=30, **kwargs)


def validate(data):
    require(re.fullmatch(r'[0-9]{8,10}:[A-Za-z0-9_-]{35}', data.get('token', '')), 'TOKEN_FORMAT')
    require(re.fullmatch(r'[1-9][0-9]{0,15}', data.get('admin', '')), 'ADMIN_ID')
    domain = data.get('domain', '')
    require(len(domain) <= 253 and re.fullmatch(
        r'(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z]{2,63}', domain), 'DOMAIN')


def fingerprint(data):
    values = [data[key] for key in ('token', 'admin', 'domain')]
    return hashlib.sha256(json.dumps(values).encode()).hexdigest()


def read_json(path):
    return json.loads(path.read_text())


def save_json(path, value):
    temp = path.with_suffix('.pending')
    temp.write_text(json.dumps(value))
    temp.chmod(0o600)
    temp.replace(path)


def telegram(data, method, values=None):
    url = 'https://api.telegram.org/bot' + data['token'] + '/' + method
    request = urllib.request.Request(url, data=urllib.parse.urlencode(values or {}).encode())
    try:
        with urllib.request.urlopen(request, timeout=20) as response:
            result = json.load(response)
        require(result.get('ok') is True, 'TELEGRAM_' + method.upper())
        return result['result']
    except (OSError, ValueError):
        # Never expose urllib's URL-containing exception (it contains the token).
        raise Failure('TELEGRAM_' + method.upper()) from None


def identity(data):
    bot = telegram(data, 'getMe')
    name = bot.get('username', '')
    require(bot.get('is_bot') is True and re.fullmatch(r'[A-Za-z0-9_]{5,32}', name), 'BOT_IDENTITY')
    admin = telegram(data, 'getChat', {'chat_id': data['admin']})
    require(str(admin.get('id')) == data['admin'] and admin.get('type') == 'private', 'ADMIN_START')
    return name


def owned(data):
    marker = ROOT / 'owner.json'
    if not marker.exists():
        return False
    require(not ROOT.is_symlink() and ROOT.stat().st_uid == 0, 'UNMANAGED_INSTALL')
    require(read_json(marker).get('fingerprint') == fingerprint(data), 'INPUT_CHANGED')
    return True


def active():
    result = run(['systemctl', 'show', UNIT, '--property=ActiveState', '--value'])
    return result.stdout.strip() in ('activating', 'active', 'deactivating', 'reloading')
