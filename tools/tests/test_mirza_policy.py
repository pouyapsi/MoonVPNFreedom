"""Offline tests only: no SSH, Telegram mutation, package installation or server writes."""
import json
import sys
import unittest
from pathlib import Path
from types import SimpleNamespace
from unittest.mock import patch

sys.dont_write_bytecode = True
ASSETS = Path(__file__).resolve().parents[2] / 'app/src/main/assets/mirza'
sys.path.insert(0, str(ASSETS))
import common
import preflight
import vendor

DATA = {'token': '123456789:' + 'x' * 35, 'admin': '1234567', 'domain': 'bot.example.com'}


class MirzaPolicyTests(unittest.TestCase):
    def test_validation_blocks_shell_injection_and_group_admin(self):
        common.validate(DATA)
        for field, value in [('token', DATA['token'] + '\ntrue'), ('admin', '-100123'),
                             ('domain', 'bot.example.com;id'), ('domain', '192.0.2.1')]:
            with self.subTest(field=field), self.assertRaises(common.Failure):
                common.validate({**DATA, field: value})

    def test_identity_requires_personal_admin_chat(self):
        with patch.object(common, 'telegram', side_effect=[
                {'is_bot': True, 'username': 'ExampleTestBot'}, {'id': 1234567, 'type': 'private'}]):
            self.assertEqual('ExampleTestBot', common.identity(DATA))
        with patch.object(common, 'telegram', side_effect=[
                {'is_bot': True, 'username': 'ExampleTestBot'}, {'id': 1234567, 'type': 'group'}]):
            with self.assertRaisesRegex(common.Failure, 'ADMIN_START'):
                common.identity(DATA)

    def test_telegram_failure_never_contains_token(self):
        with patch('urllib.request.urlopen', side_effect=OSError('secret URL: ' + DATA['token'])):
            with self.assertRaises(common.Failure) as caught:
                common.telegram(DATA, 'getMe')
            self.assertEqual('TELEGRAM_GETME', str(caught.exception))

    def test_dns_rejects_foreign_ipv6_and_proxies(self):
        interfaces = [{'addr_info': [{'local': '8.8.8.8'}]}]
        with patch.object(preflight, 'run', return_value=SimpleNamespace(stdout=json.dumps(interfaces))), \
                patch('socket.getaddrinfo', return_value=[(0, 0, 0, '', ('8.8.8.8', 443))]):
            preflight.dns_matches(DATA['domain'])
        with patch.object(preflight, 'run', return_value=SimpleNamespace(stdout=json.dumps(interfaces))), \
                patch('socket.getaddrinfo', return_value=[(0, 0, 0, '', ('2001:4860:4860::8888', 443))]):
            with self.assertRaisesRegex(common.Failure, 'DNS_MISMATCH'):
                preflight.dns_matches(DATA['domain'])

    def test_existing_panel_is_blocked_even_on_resume(self):
        with patch.object(preflight.Path, 'exists', return_value=True), patch.object(preflight, 'run') as remote:
            for resume in (True, False):
                with self.assertRaisesRegex(common.Failure, 'PANEL_CONFLICT'):
                    preflight.check_conflicts(resume)
            remote.assert_not_called()

    def test_completed_unrelated_containers_block_installation(self):
        with patch.object(preflight.Path, 'exists', return_value=False), \
                patch('shutil.which', return_value='/usr/bin/docker'), \
                patch.object(preflight, 'run', side_effect=lambda args: SimpleNamespace(
                    returncode=0 if args[0] == 'docker' else 3,
                    stdout='stopped-container' if args[0] == 'docker' else '')):
            with self.assertRaisesRegex(common.Failure, 'CONTAINERS_PRESENT'):
                preflight.check_conflicts(False)

    def test_adapter_only_removes_two_entrypoints(self):
        body = 'install_bot() { echo untouched; }'
        source = '#!/bin/bash\nself_update_script "$@"\n' + body + '\nprocess_arguments "$@"'
        adapted = vendor.adapt(source)
        self.assertIn(body, adapted)
        self.assertNotIn('self_update_script "$@"', adapted)
        self.assertNotIn('process_arguments "$@"', adapted)
        self.assertEqual(2, adapted.count('# Entry dispatched'))
        with self.assertRaisesRegex(common.Failure, 'INSTALLER_CONTRACT'):
            vendor.adapt(source + '\nprocess_arguments "$@"')

    def test_identity_fingerprint_binds_every_input(self):
        for field in DATA:
            self.assertNotEqual(common.fingerprint(DATA), common.fingerprint({**DATA, field: DATA[field] + 'x'}))

    def test_detached_installer_has_root_composer_home(self):
        with patch.object(vendor.os, 'environ', {}):
            environment = vendor.runtime_env(DATA)
        self.assertEqual('/root', environment['HOME'])
        self.assertEqual('/root/.composer', environment['COMPOSER_HOME'])
        self.assertEqual('1', environment['COMPOSER_ALLOW_SUPERUSER'])
        self.assertEqual('dumb', environment['TERM'])

    def test_installer_failure_is_reduced_to_safe_codes(self):
        self.assertEqual('COMPOSER_ENV', vendor.classify_failure(
            'The HOME or COMPOSER_HOME environment variable must be set'))
        self.assertEqual('COMPOSER_DEPENDENCIES', vendor.classify_failure(
            'Your requirements could not be resolved to an installable set'))
        self.assertEqual('INSTALLER_FAILED', vendor.classify_failure('secret arbitrary output'))


if __name__ == '__main__':
    unittest.main()
