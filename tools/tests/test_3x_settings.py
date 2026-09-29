"""Exercise the settings-only script against a stateful panel API fixture."""
import base64
import copy
import io
import json
import os
from pathlib import Path
import tempfile
import unittest
from contextlib import redirect_stderr, redirect_stdout
from unittest.mock import patch

ROOT = Path(__file__).resolve().parents[2]
SOURCE = ROOT / 'app/src/main/java/com/moonvpn/freedom'


def kotlin_script(path):
    return path.read_text(encoding='utf-8').split('"""', 2)[1].strip()


class SettingsTest(unittest.TestCase):
    def setUp(self):
        self.directory = tempfile.TemporaryDirectory()
        self.addCleanup(self.directory.cleanup)
        core = SOURCE / 'installer/panels/threexui'
        script = kotlin_script(core / 'ThreeXUiProvisioningPython.kt').replace(
            '${ThreeXUiReconcilePython.script}', kotlin_script(core / 'ThreeXUiReconcilePython.kt'))
        script = script.split('\nspecs = requested_specs()\n')[0]
        script += '\n' + kotlin_script(SOURCE / 'feature/server/ThreeXUiSettingsTransactionPython.kt')
        env = dict(MOON_XUI_BASE='https://localhost', MOON_XUI_TOKEN='fixture',
                   MOON_XUI_DOMAIN='vpn.example.com', MOON_XUI_MAIN_ADDRESS='vpn.example.com',
                   MOON_XUI_CERT='/fixture/cert', MOON_XUI_KEY='/fixture/key')
        self.ns = {'__name__': 'settings_test'}
        with patch.dict(os.environ, env):
            exec(compile(script, '<settings>', 'exec'), self.ns)
        self.rows, self.hosts, self.clients = [], {}, {}
        self.next_id = 1
        self.corrupt_new_key = False
        self.fail_add = False
        self.fail_listeners = False
        self.omit_subscription_port = None
        self.api_paths = []
        self.rolled_back = False
        self.ns['original_api'] = self.api
        self.ns['STATE_PATH'] = str(Path(self.directory.name) / 'state.json')
        self.ns['TEST_LINKS_PATH'] = str(Path(self.directory.name) / 'links.json')
        self.ns['snapshot'] = self.snapshot
        self.ns['restore'] = self.restore
        self.ns['write_subscriber_passwords'] = self.write_subscriber_passwords
        self.ns['listener_present'] = self.listener_present
        self.ns['wireguard_private_key'] = lambda: base64.b64encode(bytes(range(32))).decode()
        self.selected = [dict(token=name, port=24000 + index)
                         for index, name in enumerate(self.ns['ALLOWED'], start=1)]
        self.ns['requested_specs'] = lambda: self.selected
        for spec in self.selected[:3]:
            self.add(self.ns['original_payload_for'](spec))
        Path(self.ns['STATE_PATH']).write_text('{"previous":true}')
        self.original = copy.deepcopy(self.rows)

    def add(self, payload):
        row = copy.deepcopy(payload)
        row['id'] = self.next_id
        self.next_id += 1
        if self.corrupt_new_key and row['protocol'] == 'shadowsocks':
            settings = json.loads(row['settings'])
            settings['password'] = base64.b64encode(bytes(16)).decode()
            row['settings'] = json.dumps(settings)
        self.rows.append(row)
        return row

    def api(self, path, data=None, method=None):
        self.api_paths.append(path)
        if path.endswith('/getNewX25519Cert'):
            obj = dict(privateKey='fixture-private', publicKey='fixture-public')
        elif path.endswith('/inbounds/list'):
            obj = copy.deepcopy(self.rows)
        elif path.endswith('/inbounds/add'):
            if self.fail_add: raise RuntimeError('rejected')
            obj = self.add(data)
        elif '/inbounds/update/' in path:
            ident = int(path.rsplit('/', 1)[1])
            self.rows = [copy.deepcopy(data) if r['id'] == ident else r for r in self.rows]
            obj = data
        elif '/hosts/byInbound/' in path:
            obj = self.hosts.get(int(path.rsplit('/', 1)[1]), [])
        elif path.endswith('/hosts/add'):
            ident = data['inboundIds'][0]
            self.hosts.setdefault(ident, []).append(dict(data, groupId=str(ident)))
            obj = data
        elif path.endswith('/clients/add'):
            self.clients[data['client']['email']] = data
            obj = data
        elif '/clients/get/' in path:
            obj = copy.deepcopy(self.clients[path.rsplit('/', 1)[1]])
        elif '/clients/update/' in path:
            email = path.rsplit('/', 1)[1]
            record = self.clients.pop(email)
            record['client'] = copy.deepcopy(data)
            self.clients[data['email']] = record
            for row in self.rows:
                if row['id'] not in record['inboundIds']:
                    continue
                settings = json.loads(row['settings'])
                settings['clients'] = [copy.deepcopy(data) if c.get('email') == email else c
                                       for c in settings.get('clients', [])]
                row['settings'] = json.dumps(settings)
            obj = data
        elif '/clients/' in path and path.endswith('/attach'):
            email = path.split('/')[-2]
            self.clients[email]['inboundIds'].extend(data['inboundIds'])
            obj = None
        elif '/clients/subLinks/' in path:
            sub_id = path.rsplit('/', 1)[1]
            obj = [f'vless://{c["client"]["id"]}@vpn.example.com:{r["port"]}#fixture'
                   for c in self.clients.values() if c['client'].get('subId') == sub_id
                   for r in self.rows if r['id'] in c['inboundIds'] and r['enable']
                   and r['port'] != self.omit_subscription_port]
        elif '/clients/del/' in path:
            self.clients.pop(path.rsplit('/', 1)[1], None)
            obj = None
        elif path.endswith('/inbounds/allLinks'):
            obj = [f'vless://{c["client"]["id"]}@vpn.example.com:{r["port"]}#fixture'
                   for c in self.clients.values() for r in self.rows if r['id'] in c['inboundIds']]
        elif path.endswith('/restartXrayService'):
            obj = None
        else:
            raise AssertionError('Unexpected API call: ' + path)
        return dict(success=True, obj=obj)

    def listener_present(self, port, kind):
        if self.fail_listeners:
            return False
        row = next((row for row in self.rows if row['port'] == port and row['enable']), None)
        if row is None:
            return False
        if row['protocol'] != 'shadowsocks':
            return True
        for record in self.clients.values():
            if row['id'] not in record['inboundIds']:
                continue
            try:
                if len(base64.b64decode(record['client'].get('password', ''), validate=True)) != 32:
                    return False
            except (ValueError, TypeError):
                return False
        return True

    def snapshot(self):
        return copy.deepcopy((self.rows, self.hosts, self.clients)), Path(self.ns['STATE_PATH']).read_bytes()

    def restore(self, saved):
        self.rows, self.hosts, self.clients = saved[0]
        Path(self.ns['STATE_PATH']).write_bytes(saved[1])
        self.rolled_back = True

    def write_subscriber_passwords(self, changes):
        for email, old_password, new_password in changes:
            record = self.clients[email]
            self.assertEqual(old_password, record['client'].get('password', ''))
            record['client']['password'] = new_password
            for row in self.rows:
                if row['id'] not in record['inboundIds']:
                    continue
                settings = json.loads(row['settings'])
                for client in settings.get('clients', []):
                    if client.get('email') == email:
                        client['password'] = new_password
                row['settings'] = json.dumps(settings)

    def run_settings(self):
        output, errors = io.StringIO(), io.StringIO()
        with patch('time.sleep'), patch('subprocess.run') as run, redirect_stdout(output), redirect_stderr(errors):
            run.return_value.returncode = 1  # No active UFW in this fixture.
            result = self.ns['apply_settings']()
        return result, output.getvalue(), errors.getvalue()

    def test_adds_new_inbounds_without_replacing_existing_credentials(self):
        result, output, errors = self.run_settings()
        self.assertEqual(0, result, errors)
        self.assertEqual(8, len(self.rows))
        self.assertEqual(self.original, self.rows[:3])
        self.assertEqual(8, output.count('MOON_INBOUND='))
        self.assertFalse(self.clients, 'temporary user must be removed')
        self.assertEqual(8, len(json.loads(Path(self.ns['STATE_PATH']).read_text())['inbounds']))
        self.assertFalse(any(path.endswith('/inbounds/allLinks') for path in self.api_paths))

    def test_retry_is_idempotent(self):
        self.assertEqual(0, self.run_settings()[0])
        before = copy.deepcopy(self.rows)
        self.assertEqual(0, self.run_settings()[0])
        self.assertEqual(before, self.rows)
        self.assertEqual(8, len(self.rows))

    def test_existing_subscriber_gets_new_methods_without_identity_changes(self):
        client = dict(email='existing-user', id='existing-uuid', subId='existing-subscription',
                      password=base64.b64encode(bytes(32)).decode(), enable=True,
                      expiryTime=0, totalGB=12345)
        self.clients[client['email']] = dict(client=copy.deepcopy(client), inboundIds=[1], usedTraffic=0)
        settings = json.loads(self.rows[0]['settings'])
        settings['clients'] = [copy.deepcopy(client)]
        self.rows[0]['settings'] = json.dumps(settings)
        original_inbound = copy.deepcopy(self.rows[0])
        result, _, errors = self.run_settings()
        self.assertEqual(0, result, errors)
        self.assertEqual({client['email']}, set(self.clients))
        self.assertEqual(client, self.clients[client['email']]['client'])
        self.assertEqual(set(range(1, 9)), set(self.clients[client['email']]['inboundIds']))
        self.assertEqual(original_inbound, self.rows[0])

    def test_existing_subscriber_key_is_upgraded_before_shadowsocks_is_enabled(self):
        client = dict(email='legacy-user', id='legacy-uuid', subId='legacy-subscription',
                      password=base64.b64encode(bytes(12)).decode(), auth='same-auth', enable=True,
                      expiryTime=123456789, totalGB=54321)
        self.clients[client['email']] = dict(client=copy.deepcopy(client), inboundIds=[1], usedTraffic=0)
        settings = json.loads(self.rows[0]['settings'])
        settings['clients'] = [copy.deepcopy(client)]
        self.rows[0]['settings'] = json.dumps(settings)
        result, output, errors = self.run_settings()
        self.assertEqual(0, result, errors)
        saved = self.clients[client['email']]['client']
        self.assertEqual(32, len(base64.b64decode(saved['password'], validate=True)))
        for field in ('email', 'id', 'subId', 'auth', 'enable', 'expiryTime', 'totalGB'):
            self.assertEqual(client[field], saved[field])
        self.assertEqual(set(range(1, 9)), set(self.clients[client['email']]['inboundIds']))
        self.assertIn('MOON_SS2022_KEYS_REFRESHED=1', output)
        self.assertFalse(any('/clients/update/' in path for path in self.api_paths))

    def test_unselected_managed_inbound_is_disabled_not_deleted(self):
        self.assertEqual(0, self.run_settings()[0])
        before = copy.deepcopy(self.rows[-1])
        self.selected = self.selected[:-1]
        result, output, errors = self.run_settings()
        self.assertEqual(0, result, errors)
        self.assertEqual(8, len(self.rows))
        before['enable'] = False
        self.assertEqual(before, self.rows[-1])
        self.assertEqual(7, output.count('MOON_INBOUND='))

    def test_invalid_new_shadowsocks_key_never_reaches_enable(self):
        self.corrupt_new_key = True
        result, output, errors = self.run_settings()
        self.assertEqual(1, result)
        self.assertIn('key validation failed', errors)
        self.assertTrue(self.rolled_back)
        self.assertEqual(self.original, self.rows)
        self.assertNotIn('MOON_DELIVERY_EVIDENCE=', output)
        self.assertEqual('{"previous":true}', Path(self.ns['STATE_PATH']).read_text())

    def test_api_rejection_restores_panel_and_state(self):
        self.fail_add = True
        self.assertEqual(1, self.run_settings()[0])
        self.assertEqual(self.original, self.rows)
        self.assertTrue(self.rolled_back)

    def test_dead_listener_cannot_report_success(self):
        self.fail_listeners = True
        result, output, _ = self.run_settings()
        self.assertEqual(1, result)
        self.assertNotIn('MOON_DELIVERY_EVIDENCE=', output)
        self.assertTrue(self.rolled_back)

    def test_missing_direct_subscription_link_names_the_inbound_and_rolls_back(self):
        self.omit_subscription_port = self.selected[4]['port']
        result, output, errors = self.run_settings()
        self.assertEqual(1, result)
        self.assertIn('Subscription link was not generated for TROJAN_TLS', errors)
        self.assertNotIn('MOON_DELIVERY_EVIDENCE=', output)
        self.assertTrue(self.rolled_back)


if __name__ == '__main__':
    unittest.main()
