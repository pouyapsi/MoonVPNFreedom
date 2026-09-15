"""Use a reviewed official installer, with only noninteractive entry-point shims.

Upstream: mahdiMGF2/mirzabot, GNU AGPL v3; retained in full on the server.
No panel installation implementation is copied or rewritten here.
"""
import hashlib
import os
import secrets
import subprocess
import urllib.request
from pathlib import Path
from common import INSTALLER_SHA, INSTALLER_URL, ROOT, VERSION, Failure, require, run


def adapt(source):
    # Function bodies remain unchanged. Prevent a mid-job self-update changing the reviewed API.
    for entry in ('self_update_script "$@"', 'process_arguments "$@"'):
        require(source.splitlines().count(entry) == 1, 'INSTALLER_CONTRACT')
        source = '\n'.join('# Entry dispatched by MoonGate adapter.' if line == entry else line
                           for line in source.splitlines()) + '\n'
    return source


def prepare():
    with urllib.request.urlopen(INSTALLER_URL, timeout=45) as response:
        source = response.read(300000)
    require(hashlib.sha256(source).hexdigest() == INSTALLER_SHA, 'INSTALLER_HASH')
    official = ROOT / 'official-install.sh'
    official.write_bytes(source)
    official.chmod(0o600)
    runtime = ROOT / 'runtime-install.sh'
    runtime.write_text(adapt(source.decode()))
    runtime.chmod(0o600)
    require(run(['bash', '-n', str(runtime)]).returncode == 0, 'INSTALLER_SYNTAX')
    # Upstream's normal post-install symlink targets this file; fresh-server checks protect it.
    master = Path('/root/install.sh')
    if not master.exists():
        master.write_bytes(source)
        master.chmod(0o700)


def runtime_env(data):
    return {**os.environ, 'HOME': '/root', 'COMPOSER_HOME': '/root/.composer',
            'COMPOSER_ALLOW_SUPERUSER': '1',
            'MOON_TOKEN': data['token'], 'MOON_ADMIN': data['admin'],
            'MOON_DOMAIN': data['domain'], 'MOON_DBUSER': 'moonmirza',
            'MOON_DBPASS': secrets.token_hex(24), 'MOON_VERSION': VERSION, 'TERM': 'dumb'}


def classify_failure(text):
    checks = (
        ('HOME or COMPOSER_HOME', 'COMPOSER_ENV'),
        ('Your requirements could not be resolved', 'COMPOSER_DEPENDENCIES'),
        ('Could not resolve host', 'INSTALL_NETWORK'),
        ('MOONGATE_INTERACTION_REQUIRED', 'INSTALLER_INTERACTION'),
    )
    return next((code for marker, code in checks if marker in text), 'INSTALLER_FAILED')


def install(data):
    wrapper = '''source /var/lib/moongate-mirza/runtime-install.sh
self_update_script() { :; }
show_menu() { echo MOONGATE_INTERACTION_REQUIRED; exit 75; }
process_arguments install --token "$MOON_TOKEN" --admin "$MOON_ADMIN" \\
  --domain "$MOON_DOMAIN" --db-user "$MOON_DBUSER" --db-pass "$MOON_DBPASS" --version "$MOON_VERSION"
'''
    env = runtime_env(data)
    with (ROOT / 'installer.log').open('wb') as log:
        os.chmod(log.name, 0o600)
        # "1" answers only the vendor's resume prompt; no blanket "yes" to destructive actions.
        result = subprocess.run(['bash', '-c', wrapper], input=b'1\n', stdout=log,
                                stderr=log, env=env, timeout=2500)
    if result.returncode != 0:
        raise Failure(classify_failure((ROOT / 'installer.log').read_text(errors='replace')))
