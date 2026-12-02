import tempfile
import unittest
from pathlib import Path
import keyboard_key_regression as key
import keyboard_stress as ks


class FreshSearchHierarchyTest(unittest.TestCase):
    class FakeRunner:
        def __init__(self, output, generate=True, value='搜索便签'):
            self.out=Path(output); self.paths=[]; self.generate=generate; self.value=value

        def run(self, *args):
            if args[1:3]==('uiautomator','dump'):
                self.paths.append(args[3])
                return f'UI hierchary dumped to: {args[3]}' if self.generate else 'ERROR: null root node returned by UiTestAutomationBridge.'
            if args[1]=='cat':
                return f'<hierarchy><node resource-id="com.newlink.notes:id/search_input" text="{self.value}" /></hierarchy>'
            if args[1]=='rm': return ''
            raise AssertionError(args)

    def test_each_dump_uses_a_new_path(self):
        with tempfile.TemporaryDirectory() as output:
            runner=self.FakeRunner(output)
            self.assertEqual(key.search_text(runner),'')
            self.assertEqual(key.search_text(runner),'')
            self.assertEqual(len(set(runner.paths)),2)
            self.assertEqual(len(list(Path(output).glob('ui-*.xml'))),2)

    def test_failed_dump_cannot_reuse_prior_xml(self):
        with tempfile.TemporaryDirectory() as output:
            with self.assertRaises(ks.ObservationError):
                key.search_text(self.FakeRunner(output,generate=False))

    def test_nonempty_text_is_preserved(self):
        with tempfile.TemporaryDirectory() as output:
            self.assertEqual(key.search_text(self.FakeRunner(output,value='你好')),'你好')


class CandidateBarObservationTest(unittest.TestCase):
    def test_toolbar_is_identified(self):
        self.assertEqual(key.bar_state(ks.REFERENCE.with_name('floating-moved.png')),'toolbar')

    def test_association_is_identified(self):
        self.assertEqual(key.bar_state(ks.REFERENCE.with_name('association-after-nihao.png')),'association')

    def test_hidden_keyboard_is_rejected(self):
        with self.assertRaises(ks.ObservationError): key.bar_state(ks.REFERENCE.with_name('hidden.png'))

    def test_minimal_is_not_a_floating_toolbar(self):
        with self.assertRaises(ks.ObservationError): key.bar_state(ks.REFERENCE)


if __name__=='__main__': unittest.main()
