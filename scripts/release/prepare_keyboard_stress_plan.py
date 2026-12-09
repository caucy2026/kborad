"""Bind the generated change-impact case to proven real-device automation.

Keep the full generated release plan unchanged: this executable phase is only the
requested drag/mode stress subset and cannot itself authorize publication.
"""
import argparse
import copy
import hashlib
import json
from pathlib import Path
import sys


def main():
    p=argparse.ArgumentParser()
    p.add_argument('--run-root',required=True,type=Path)
    p.add_argument('--rounds',type=int,default=100)
    p.add_argument('--run-name',default='stress-100-01')
    p.add_argument('--plan-name',default='stress-phase-plan.json')
    p.add_argument('--positive-dir',default='calibration-positive-03')
    p.add_argument('--negative-dir',default='negative-control-01')
    p.add_argument('--restored-dir',default='restored-control-01')
    a=p.parse_args(); root=a.run_root.resolve()
    full=json.loads((root/'generated/test-plan.json').read_text(encoding='utf-8'))
    script=Path(__file__).with_name('keyboard_stress.py').resolve()
    automation_sha=hashlib.sha256(script.read_bytes()).hexdigest()
    candidate_sha=full['platforms'][0]['sha256']
    proofs={}
    for label,directory,want in [('positive',a.positive_dir,'pass'),('negative_control',a.negative_dir,'fail'),('restored',a.restored_dir,'pass')]:
        path=root/directory/'result.json'
        proof=json.loads(path.read_text(encoding='utf-8'))
        identity=json.loads((path.parent/'identity.json').read_text(encoding='utf-8'))
        if identity['automation_sha256']!=automation_sha or identity['sha256']!=candidate_sha:
            raise RuntimeError(f'{label} control belongs to a different automation or candidate')
        if proof['product_status']!=want: raise RuntimeError(f'Unexpected {label} outcome')
        if label=='negative_control' and 'Position mismatch' not in proof['reason']:
            raise RuntimeError('Wrong negative control failure')
        proofs[label]=want; proofs[label+'_evidence']=str(path)
    plan=copy.deepcopy(full)
    case=next(c for c in plan['cases'] if c['id']=='F-DUAL-MODE-DRAG-ANDROID')
    case.update(timeout_seconds=14400,precondition_stabilization={'required':True,'stable_reads':2,'timeout_seconds':8})
    case['automation']={'status':'implemented','argv':[sys.executable,str(script),'--sha256',candidate_sha,'--rounds',str(a.rounds),'--output',str(root/a.run_name)],'cwd':str(script.parents[2]),'result_protocol':'app-release-case-result-v1','test_proof':proofs}
    plan['cases']=[case]
    plan['coverage_contract']=[c for c in plan['coverage_contract'] if c['id']=='DUAL-MODE-DRAG']
    plan['scope']='Diagnostic drag/mode phase only. Full release plan remains blocked until all applicable gates are evidenced.'
    plan['deferred_release_cases']=[c['id'] for c in full['cases'] if c['id']!=case['id']]
    plan['automation_revision']='sha256:'+hashlib.sha256(script.read_bytes()).hexdigest()
    output=root/a.plan_name
    if output.exists(): raise RuntimeError('Preserve existing phase plan; choose a new name')
    output.write_text(json.dumps(plan,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    print(output)


if __name__=='__main__': main()
