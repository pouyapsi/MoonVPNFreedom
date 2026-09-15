"""Commands: preflight (read-only), start/resume, status (read-only)."""
import fcntl
import json
import os
import time
from common import ROOT, UNIT, Failure, active, fingerprint, owned, read_json, require, run, save_json, validate
from preflight import preflight
from vendor import prepare

MODULES = ('common', 'preflight', 'verify', 'vendor', 'job')


def status():
    result = ROOT / 'result.json'
    value = read_json(result) if result.exists() else {'state': 'failed', 'code': 'JOB_NOT_FOUND'}
    if active():
        return {'state': 'running', 'stage': value.get('stage', 'install')}
    if value.get('state') == 'running':
        return {'state': 'failed', 'code': 'JOB_INTERRUPTED'}
    return value


def dispatch(envelope):
    data, action = envelope['data'], envelope['action']
    require(os.geteuid() == 0, 'ROOT_REQUIRED')
    validate(data)
    require(action in ('preflight', 'start', 'status'), 'ACTION')
    if action == 'status':
        require(owned(data), 'JOB_NOT_FOUND')
        return status()
    if owned(data) and active():
        return status()
    checked = preflight(data)
    if action == 'preflight':
        return checked
    # Lock a private namespace, not an app-wide or panel lock. Recheck ownership under lock.
    os.umask(0o077)
    ROOT.mkdir(mode=0o700, exist_ok=True)
    require(not ROOT.is_symlink() and ROOT.stat().st_uid == 0, 'UNMANAGED_INSTALL')
    with (ROOT / 'lock').open('a') as lock:
        fcntl.flock(lock, fcntl.LOCK_EX)
        if (ROOT / 'owner.json').exists():
            owned(data)
        else:
            save_json(ROOT / 'owner.json', {'fingerprint': fingerprint(data), 'bot': checked['bot']})
        if active():
            return status()
        if (ROOT / 'result.json').exists() and read_json(ROOT / 'result.json').get('state') == 'complete':
            return status()
        for module in MODULES:
            target = ROOT / (module + '.py')
            target.write_text(envelope['modules'][module])
            target.chmod(0o600)
        try:
            prepare()
            request = ROOT / 'request.json'
            previous = read_json(request) if request.exists() else {}
            save_json(request, {**data, 'started': previous.get('started', int(time.time()))})
            save_json(ROOT / 'result.json', {'state': 'running', 'stage': 'install'})
            result = run(['systemd-run', '--unit=' + UNIT, '--collect', '--property=UMask=0077',
                          '--property=RuntimeMaxSec=2700', '--property=StandardOutput=null',
                          '--property=StandardError=null', '/usr/bin/python3', str(ROOT / 'job.py')])
            require(result.returncode == 0, 'JOB_START')
            return {'state': 'running', 'stage': 'install'}
        except Exception:
            save_json(ROOT / 'result.json', {'state': 'failed', 'code': 'JOB_START'})
            raise


def main(envelope):
    try:
        result = dispatch(envelope)
    except Failure as error:
        result = {'state': 'failed', 'code': str(error)}
    except Exception:
        result = {'state': 'failed', 'code': 'REMOTE_CHECK_FAILED'}
    print('MOON_MIRZA_RESULT=' + json.dumps(result))
