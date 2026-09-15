import json
import sys
import unittest
from contextlib import ExitStack
from pathlib import Path
from types import SimpleNamespace
from unittest.mock import MagicMock, patch

sys.dont_write_bytecode = True
sys.path.insert(0, str(Path(__file__).resolve().parents[2] / 'app/src/main/assets/mirza'))
import common
import job
import verify

DATA = {'token': '123456789:' + 'x' * 35, 'admin': '1234567', 'domain': 'bot.example.com', 'started': 100}


class MirzaVerificationTests(unittest.TestCase):
    def harness(self, hook=None, php='{"ok":true}'):
        stack = ExitStack()
        self.addCleanup(stack.close)
        stack.enter_context(patch.object(verify, 'identity', return_value='ExampleTestBot'))
        stack.enter_context(patch.object(common.Path, 'is_file', return_value=True))
        stack.enter_context(patch.object(common.Path, 'exists', return_value=False))
        stack.enter_context(patch.object(verify, 'run', return_value=SimpleNamespace(returncode=0, stdout=php)))
        response = MagicMock()
        response.__enter__.return_value = SimpleNamespace(status=200, url='https://bot.example.com/')
        stack.enter_context(patch('urllib.request.urlopen', return_value=response))
        stack.enter_context(patch.object(verify, 'telegram', return_value=hook or {
            'url': 'https://bot.example.com/index.php', 'has_custom_certificate': False}))

    def test_success_requires_correct_admin_database_https_and_webhook(self):
        self.harness()
        result = verify.verify(DATA)
        self.assertEqual('complete', result['state'])
        self.assertEqual(DATA['admin'], result['admin'])
        self.assertNotIn(DATA['token'], json.dumps(result))

    def test_false_admin_check_cannot_report_success(self):
        self.harness(php='{"ok":false}')
        with self.assertRaisesRegex(common.Failure, 'ADMIN_CONFIG'):
            verify.verify(DATA)

    def test_wrong_webhook_cannot_report_success(self):
        self.harness(hook={'url': 'https://somewhere-else.example/index.php'})
        with self.assertRaisesRegex(common.Failure, 'WEBHOOK_MISMATCH'):
            verify.verify(DATA)

    def test_current_telegram_delivery_error_cannot_report_success(self):
        self.harness(hook={'url': 'https://bot.example.com/index.php', 'last_error_date': 101})
        with self.assertRaisesRegex(common.Failure, 'WEBHOOK_DELIVERY'):
            verify.verify(DATA)

    def test_tls_errors_are_not_bypassed(self):
        self.harness()
        with patch('urllib.request.urlopen', side_effect=OSError('certificate verification failed')):
            with self.assertRaisesRegex(common.Failure, 'HTTPS_FAILED'):
                verify.verify(DATA)

    def test_installer_success_followed_by_verification_failure_stays_failed(self):
        with patch.object(job.os, 'umask'), patch.object(job, 'read_json', return_value=DATA), \
                patch.object(job.Path, 'exists', return_value=False), patch.object(job, 'install'), \
                patch.object(job, 'verify', side_effect=common.Failure('ADMIN_CONFIG')), \
                patch.object(job.time, 'sleep'), patch.object(job, 'save_json') as saved:
            job.execute()
            self.assertEqual({'state': 'failed', 'code': 'ADMIN_CONFIG'}, saved.call_args.args[1])


if __name__ == '__main__':
    unittest.main()
