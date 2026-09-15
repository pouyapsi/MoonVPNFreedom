import importlib
import json
import sys
import unittest
from pathlib import Path
from unittest.mock import MagicMock, patch

sys.dont_write_bytecode = True
sys.path.insert(0, str(Path(__file__).resolve().parents[2] / 'app/src/main/assets/mirza'))
import common
if sys.platform == 'win32':
    # fcntl is Linux-only. No real install or filesystem mutation runs in these tests.
    with patch.dict(sys.modules, {'fcntl': MagicMock()}):
        entry = importlib.import_module('entry')
else:
    import entry

DATA = {'token': '123456789:' + 'x' * 35, 'admin': '1234567', 'domain': 'bot.example.com'}


class MirzaLifecycleTests(unittest.TestCase):
    def test_preflight_never_creates_files_or_starts_installation(self):
        with patch.object(entry.os, 'geteuid', return_value=0, create=True), patch.object(entry, 'owned', return_value=False), \
                patch.object(entry, 'preflight', return_value={'state': 'ready'}) as checked, \
                patch.object(entry, 'prepare') as downloaded, patch.object(entry, 'save_json') as saved:
            self.assertEqual({'state': 'ready'}, entry.dispatch({'action': 'preflight', 'data': DATA}))
            checked.assert_called_once_with(DATA)
            downloaded.assert_not_called()
            saved.assert_not_called()

    def test_second_start_reattaches_to_running_job(self):
        with patch.object(entry.os, 'geteuid', return_value=0, create=True), patch.object(entry, 'owned', return_value=True), \
                patch.object(entry, 'active', return_value=True), \
                patch.object(entry, 'status', return_value={'state': 'running'}), \
                patch.object(entry, 'preflight') as checked, patch.object(entry, 'prepare') as downloaded:
            self.assertEqual('running', entry.dispatch({'action': 'start', 'data': DATA})['state'])
            downloaded.assert_not_called()
            checked.assert_not_called()

    def test_status_cannot_read_another_bot_job(self):
        with patch.object(entry.os, 'geteuid', return_value=0, create=True), \
                patch.object(entry, 'owned', side_effect=common.Failure('INPUT_CHANGED')), \
                patch.object(entry, 'status') as status:
            with self.assertRaisesRegex(common.Failure, 'INPUT_CHANGED'):
                entry.dispatch({'action': 'status', 'data': DATA})
            status.assert_not_called()

    def test_stopped_job_is_interrupted_not_running_forever(self):
        with patch.object(common.Path, 'exists', return_value=True), \
                patch.object(entry, 'read_json', return_value={'state': 'running'}), \
                patch.object(entry, 'active', return_value=False):
            self.assertEqual({'state': 'failed', 'code': 'JOB_INTERRUPTED'}, entry.status())

    def test_invalid_action_never_reaches_installer(self):
        with patch.object(entry.os, 'geteuid', return_value=0, create=True), patch.object(entry, 'preflight') as checked:
            with self.assertRaisesRegex(common.Failure, 'ACTION'):
                entry.dispatch({'action': 'remove', 'data': DATA})
            checked.assert_not_called()

    def test_unexpected_remote_exception_is_sanitized(self):
        with patch.object(entry, 'dispatch', side_effect=OSError(DATA['token'])), patch('builtins.print') as printed:
            entry.main({})
            line = printed.call_args.args[0]
            self.assertNotIn(DATA['token'], line)
            self.assertEqual('REMOTE_CHECK_FAILED', json.loads(line.split('=', 1)[1])['code'])


if __name__ == '__main__':
    unittest.main()
