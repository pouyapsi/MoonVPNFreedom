"""Detached, root-only installation. Results contain no credentials or raw vendor logs."""
import os
import time
from pathlib import Path
from common import ROOT, Failure, read_json, save_json
from verify import verify
from vendor import install


def execute():
    os.umask(0o077)
    data = read_json(ROOT / 'request.json')
    try:
        state_file = Path('/root/confmirza/.mirza_install_state')
        done = state_file.exists() and 'PHASE:COMPLETE' in state_file.read_text().splitlines()
        if not done:
            save_json(ROOT / 'result.json', {'state': 'running', 'stage': 'install'})
            install(data)
        save_json(ROOT / 'result.json', {'state': 'running', 'stage': 'verify'})
        result = None
        for attempt in range(3):
            try:
                result = verify(data)
                break
            except Failure:
                if attempt == 2:
                    raise
                time.sleep(10)
        save_json(ROOT / 'result.json', result)
    except Failure as error:
        save_json(ROOT / 'result.json', {'state': 'failed', 'code': str(error)})
    except Exception:
        save_json(ROOT / 'result.json', {'state': 'failed', 'code': 'INSTALLATION_ERROR'})


if __name__ == '__main__':
    execute()
