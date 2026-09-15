"""Behavior tests for the Android-embedded Python; no live server is changed."""
import copy
import json
import os
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[2]
PANEL = ROOT / 'app/src/main/java/com/moonvpn/freedom/installer/panels/threexui'

def kotlin_script(name):
    return (PANEL / name).read_text(encoding='utf-8').split('val script = """', 1)[1].rsplit('""".trimIndent()', 1)[0].strip()

class ReconcileTest(unittest.TestCase):
    def setUp(self):
        os.environ.update({
            'MOON_XUI_BASE': 'https://127.0.0.1', 'MOON_XUI_TOKEN': 'test-only',
            'MOON_XUI_DOMAIN': 'panel.example.com', 'MOON_XUI_MAIN_ADDRESS': 'panel.example.com',
            'MOON_XUI_CERT': '/test/cert', 'MOON_XUI_KEY': '/test/key'
        })
        source = kotlin_script('ThreeXUiProvisioningPython.kt').replace(
            '${ThreeXUiReconcilePython.script}', kotlin_script('ThreeXUiReconcilePython.kt'))
        self.ns = {}
        exec(source.split('\nspecs = requested_specs()')[0], self.ns)
        self.rows = [
            {'id': 1, 'remark': 'MoonGate VLESS_REALITY', 'port': 21001, 'enable': True,
             'settings': json.dumps({'clients': [{'email': 'subscriber'}]}), 'protocol': 'vless'},
            {'id': 2, 'remark': 'MoonGate TROJAN_TLS', 'port': 21002, 'enable': True,
             'settings': json.dumps({'clients': [{'email': 'subscriber'}]}), 'protocol': 'trojan'},
            {'id': 90, 'remark': 'User private inbound', 'port': 21090, 'enable': True,
             'settings': '{}', 'protocol': 'vless'}
        ]
        self.client = {'client': {'subId': 'same-sub', 'uuid': 'same-uuid', 'password': 'same-password',
                                 'expiryTime': 0, 'totalGB': 100, 'enable': True},
                       'inboundIds': [1, 2]}
        self.calls = []
        def api(path, data=None, method=None):
            self.calls.append((path, copy.deepcopy(data)))
            if path == '/panel/api/inbounds/list': return {'obj': copy.deepcopy(self.rows)}
            if path.startswith('/panel/api/inbounds/update/'):
                self.rows[:] = [copy.deepcopy(data) if r['id'] == data['id'] else r for r in self.rows]
            elif path == '/panel/api/inbounds/add':
                self.rows.append({**data, 'id': 3})
            elif path == '/panel/api/clients/get/subscriber': return {'obj': copy.deepcopy(self.client)}
            elif path == '/panel/api/clients/subscriber/attach':
                self.client['inboundIds'] += data['inboundIds']
            elif path == '/panel/api/clients/subLinks/same-sub':
                return {'obj': ['vless://test@panel.example.com:' + str(r['port'])
                    for r in self.rows if r['enable'] and r['id'] in self.client['inboundIds']]}
            elif path != '/panel/api/server/restartXrayService': raise AssertionError(path)
            return {'success': True}
        self.ns.update(api=api, save_state=lambda state: None,
                       upsert_host=lambda *args: {}, assert_matching_inbound=lambda *args: None)
        self.ns['time'] = type('Clock', (), {'sleep': staticmethod(lambda *args: None), 'time': staticmethod(lambda: 100)})
        self.ns['payload_for'] = lambda spec: {
            'remark': 'MoonGate ' + spec['token'], 'port': spec['port'], 'enable': True,
            'settings': '{}', 'protocol': 'vless'}

    def test_remove_add_and_port_change_keep_existing_subscription(self):
        identity = copy.deepcopy(self.client['client'])
        state = self.ns['reconcile']([
            {'token': 'VLESS_REALITY', 'port': 22001}, {'token': 'VLESS_GRPC', 'port': 22003}])
        self.assertEqual([1, 3], [r['id'] for r in state['inbounds']])
        self.assertEqual(identity, self.client['client'])
        self.assertIn(3, self.client['inboundIds'])
        self.assertFalse(next(r for r in self.rows if r['id'] == 2)['enable'])
        self.assertTrue(next(r for r in self.rows if r['id'] == 90)['enable'])
        self.assertEqual(22001, next(r for r in self.rows if r['id'] == 1)['port'])
        self.assertFalse(any('/del' in path for path, _ in self.calls))

    def test_reselect_retained_inbound_reuses_identity(self):
        self.rows[1]['enable'] = False
        self.ns['reconcile']([{'token': 'TROJAN_TLS', 'port': 21002}])
        self.assertTrue(self.rows[1]['enable'])
        self.assertEqual('same-sub', self.client['client']['subId'])
        self.assertFalse(any(path.endswith('/add') for path, _ in self.calls))

    def test_missing_attach_is_not_reported_as_success(self):
        real = self.ns['api']
        self.ns['api'] = lambda path, data=None, method=None: (
            {'success': True} if path.endswith('/attach') else real(path, data, method))
        with self.assertRaisesRegex(RuntimeError, 'not attached'):
            self.ns['reconcile']([{'token': 'VLESS_GRPC', 'port': 22003}])

    def test_stale_subscription_is_not_reported_as_success(self):
        real = self.ns['api']
        self.ns['api'] = lambda path, data=None, method=None: (
            {'obj': ['vless://test@panel.example.com:21001']} if '/subLinks/' in path else real(path, data, method))
        with self.assertRaisesRegex(RuntimeError, 'subscription does not'):
            self.ns['reconcile']([{'token': 'VLESS_GRPC', 'port': 22003}])

if __name__ == '__main__':
    unittest.main()
