"""Executes the embedded queue helper against a fake kernel, including rollback."""
import contextlib
import io
import json
from pathlib import Path
import unittest
from unittest.mock import patch

SOURCE = Path(__file__).resolve().parents[2] / 'app/src/main/java/com/moonvpn/freedom/data/network/ActiveQdiscCommands.kt'
SCRIPT = SOURCE.read_text(encoding='utf-8').split('private val python = """', 1)[1].split('""".trimIndent()', 1)[0]

class QueueTest(unittest.TestCase):
    def setUp(self):
        self.root = {'kind':'fq_codel', 'root':True, 'options':{
            'limit':10240, 'flows':1024, 'quantum':1514, 'target':4999, 'interval':99999,
            'memory_limit':33554432, 'ecn':True, 'drop_batch':64}}
        self.calls = []

    def execute(self, mode, snapshot=''):
        def output(args, **kwargs):
            return json.dumps([{'dev':'eth0'}] if args[0] == 'ip' else [self.root])
        stdout = io.StringIO()
        with patch('sys.argv', ['helper', mode, snapshot]), patch('subprocess.check_output', output), \
             patch('subprocess.run', lambda args, **kwargs: self.calls.append(args)), contextlib.redirect_stdout(stdout):
            exec(SCRIPT, {})
        return stdout.getvalue().strip()

    def test_live_queue_change_and_exact_parameter_rollback(self):
        snapshot = self.execute('snapshot')
        self.assertEqual([], self.calls)
        self.execute('apply')
        self.assertEqual(['tc', 'qdisc', 'replace', 'dev', 'eth0', 'root', 'fq'], self.calls[-1])
        self.execute('restore', snapshot)
        restored = self.calls[-1]
        self.assertIn('fq_codel', restored)
        self.assertEqual('4999us', restored[restored.index('target') + 1])
        self.assertEqual('33554432', restored[restored.index('memory_limit') + 1])

    def test_custom_queues_are_preserved(self):
        self.root['kind'] = 'htb'
        with self.assertRaisesRegex(RuntimeError, 'preserved'):
            self.execute('snapshot')
        self.assertEqual([], self.calls)

    def test_existing_fq_is_not_replaced_on_apply_or_rollback(self):
        self.root['kind'] = 'fq'
        snapshot = self.execute('snapshot')
        self.execute('apply')
        self.execute('restore', snapshot)
        self.assertEqual([], self.calls)

if __name__ == '__main__':
    unittest.main()
