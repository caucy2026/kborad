import json
import tempfile
import unittest
from pathlib import Path
import audit_keyboard_stress as audit

class WholeRunAuditTest(unittest.TestCase):
    def fixture(self, root, drift=0):
        events=[]
        for n in (1,2):
            for mode in ('minimal','floating'):
                for action in ('icon','blank','tap','jitter'):
                    events.append({'kind':'drag','mode':mode,'kind_detail':action,'before':{'center':[100+(n-1)*drift,200]}})
            events.extend([{'kind':'round','round':n,'pass_':True},{'kind':'visibility','pass_':True}])
        for name, value in {'identity':{'sha256':'test'},'result':{'product_status':'pass'},'metrics':{'idle_cpu_percent':0,'memory_growth_mib':0,'memory_growth_percent':0}}.items():
            (root/f'{name}.json').write_text(json.dumps(value),encoding='utf-8')
        (root/'events.jsonl').write_text('\n'.join(json.dumps(e) for e in events),encoding='utf-8')
        (root/'exceptions.txt').write_text('',encoding='utf-8')
        (root/'resources.json').write_text('[]',encoding='utf-8')

    def test_complete_stable_run_passes(self):
        with tempfile.TemporaryDirectory() as tmp:
            root=Path(tmp);self.fixture(root)
            self.assertEqual(audit.audit(root,2,'test')['status'],'pass')

    def test_accumulated_drift_is_rejected(self):
        with tempfile.TemporaryDirectory() as tmp:
            root=Path(tmp);self.fixture(root,drift=5)
            with self.assertRaises(AssertionError): audit.audit(root,2,'test')

    def test_missing_round_is_rejected(self):
        with tempfile.TemporaryDirectory() as tmp:
            root=Path(tmp);self.fixture(root)
            with self.assertRaises(AssertionError): audit.audit(root,3,'test')

    def test_candidate_mismatch_is_rejected(self):
        with tempfile.TemporaryDirectory() as tmp:
            root=Path(tmp);self.fixture(root)
            with self.assertRaises(AssertionError): audit.audit(root,2,'other')

    def test_monotonic_growth_in_final_half_is_rejected(self):
        with self.assertRaises(AssertionError):
            audit.assert_no_monotonic_growth([{'label':str(n),'pss_kib':100+n} for n in range(10,101,10)])

    def test_resource_recovery_does_not_look_like_monotonic_growth(self):
        audit.assert_no_monotonic_growth([{'label':str(n*10),'pss_kib':v} for n,v in enumerate([100,120,110,130,110,120,125,115,120,105],1)])
