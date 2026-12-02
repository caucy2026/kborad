"""Independent whole-run audit: counts, cumulative drift, frozen identity and resources."""
import argparse
import json
from collections import Counter
from pathlib import Path
import keyboard_stress as ks

def assert_no_monotonic_growth(samples):
    loops=[s['pss_kib'] for s in samples if str(s['label']).isdigit()]
    tail=loops[len(loops)//2:]
    assert len(tail)<3 or not all(b>a for a,b in zip(tail,tail[1:])), 'Monotonic memory growth in final half'

def audit(root, rounds, sha):
    identity=json.loads((root/'identity.json').read_text(encoding='utf-8'))
    result=json.loads((root/'result.json').read_text(encoding='utf-8'))
    assert identity['sha256']==sha, 'Candidate drift'
    assert result['product_status']=='pass', 'Main run did not pass'
    events=[json.loads(line) for line in (root/'events.jsonl').read_text(encoding='utf-8').splitlines()]
    completed=[e['round'] for e in events if e['kind']=='round' and e['pass_']]
    assert completed==list(range(1,rounds+1)), 'Incomplete or duplicate rounds'
    counts=Counter((e['mode'],e['kind_detail']) for e in events if e['kind']=='drag')
    for mode in ('minimal','floating'):
        for action in ('icon','blank','tap','jitter'):
            assert counts[(mode,action)]==rounds, 'Missing drag action'
        # Even a 1px error per cycle must not accumulate unnoticed across the run.
        starts=[e['before']['center'] for e in events if e['kind']=='drag' and e['mode']==mode and e['kind_detail']=='icon']
        for position in starts: ks.assert_delta(starts[0],position,(0,0))
    visibility=[e for e in events if e['kind']=='visibility' and e['pass_']]
    assert len(visibility)==rounds, 'Incomplete hide verification'
    metrics=json.loads((root/'metrics.json').read_text(encoding='utf-8'))
    samples=json.loads((root/'resources.json').read_text(encoding='utf-8'))
    assert_no_monotonic_growth(samples)
    assert metrics['idle_cpu_percent']<=5 and metrics['memory_growth_mib']<=50 and metrics['memory_growth_percent']<=20
    assert not (root/'exceptions.txt').read_text(encoding='utf-8').strip(), 'New exceptions'
    return {'status':'pass','rounds':rounds,'per_mode_action_counts':{f'{a}/{b}':v for (a,b),v in counts.items()},'cumulative_drift_limit_px':4,'metrics':metrics,'candidate_sha256':sha}

if __name__=='__main__':
    p=argparse.ArgumentParser();p.add_argument('root',type=Path);p.add_argument('--rounds',type=int,default=100);p.add_argument('--sha256',required=True)
    a=p.parse_args(); report=audit(a.root,a.rounds,a.sha256)
    ks.write_json(a.root/'audit.json',report);print(json.dumps(report,ensure_ascii=False))
