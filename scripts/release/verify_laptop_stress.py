"""Audit retained laptop stress evidence; never drives a device or grants release PASS."""
import argparse
import hashlib
import json
from pathlib import Path
import xml.etree.ElementTree as ET

PHASES = ('before-shown-entry', 'shown-entry', 'restore-control', 'hidden-before-entry',
          'hidden-entry', 'input-idle', 'english', 'abc', 'ab', 'chinese', 'candidates',
          'committed', 'empty', 'exit-restore')
COUNTS = ('shown_enter', 'hidden_enter', 'laptop_input', 'exit_restore')


def verify_structure(result, events, sha256, rounds):
    assert result['status'] == 'pass', 'Runner did not pass'
    assert result['sha256'] == sha256, 'Candidate mismatch'
    assert result['counts'] == {key: rounds for key in COUNTS}, 'Not all scenarios completed'
    assert events[0]['name'] == 'identity' and events[0]['sha256'] == sha256
    assert not any(event['name'] == 'failure' for event in events), 'Failure cannot be erased'
    complete = [event for event in events if event['name'] == 'round_pass']
    assert [event['round'] for event in complete] == list(range(1, rounds + 1)), 'Round sequence incomplete'
    for event in complete:
        assert event['counts'] == {key: event['round'] for key in COUNTS}
    observations = [event for event in events if event['name'] == 'observed']
    assert [event['label'] for event in observations] == [f'{i:02}-{phase}' for i in range(1, rounds + 1) for phase in PHASES]
    assert len({event['pid'] for event in observations}) == 1, 'Process restarted'
    return observations


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('directory', type=Path)
    parser.add_argument('--sha256', required=True)
    parser.add_argument('--rounds', type=int, default=20)
    args = parser.parse_args()
    result = json.loads((args.directory / 'result.json').read_text(encoding='utf-8'))
    events = [json.loads(line) for line in (args.directory / 'events.jsonl').read_text(encoding='utf-8').splitlines()]
    observed = verify_structure(result, events, args.sha256, args.rounds)
    # Safe negative controls use in-memory copies; original run/evidence stay untouched.
    invalid = [
        ({**result, 'sha256': '0' * 64}, events),
        ({**result, 'counts': {**result['counts'], 'exit_restore': args.rounds - 1}}, events),
        (result, [event for event in events if event.get('label') != '01-abc']),
        (result, events + [dict(name='failure', reason='controlled negative')]),
    ]
    for bad_result, bad_events in invalid:
        try:
            verify_structure(bad_result, bad_events, args.sha256, args.rounds)
        except AssertionError:
            continue
        raise AssertionError('Audit accepted a controlled invalid record')
    hashes = {}
    for sequence, event in enumerate(observed, 1):
        stem = args.directory / f"{sequence:04}-{event['label']}"
        for suffix in ('.xml', '.ime.txt', '.window.txt', '.png'):
            path = stem.with_suffix(suffix)
            data = path.read_bytes()
            assert data, f'Empty evidence: {path}'
            hashes[path.name] = hashlib.sha256(data).hexdigest()
            if suffix == '.png':
                assert data.startswith(b'\x89PNG\r\n\x1a\n'), 'Invalid screenshot'
        phase = event['label'][3:]
        if phase in ('abc', 'ab', 'committed', 'empty'):
            nodes = ET.fromstring(stem.with_suffix('.xml').read_text(encoding='utf-8')).iter('node')
            target = next(node for node in nodes if node.get('content-desc') == 'Laptop test input')
            expected = {'abc': 'abc', 'ab': 'ab', 'committed': '你好', 'empty': 'Laptop test input'}[phase]
            assert target.get('text', '') == expected, f'Received text mismatch: {event["label"]}'
    assert (args.directory / 'crash-anr-events.txt').exists(), 'Crash/ANR capture missing'
    assert (args.directory / 'resources.jsonl').stat().st_size > 0, 'Resource samples missing'
    audit = dict(status='pass', scope='four laptop scenarios, not full release gate',
                 sha256=args.sha256, rounds=args.rounds, scenarios=args.rounds * 4,
                 snapshots=len(observed), negative_controls_rejected=len(invalid),
                 evidence_sha256=hashes)
    (args.directory / 'evidence-audit.json').write_text(json.dumps(audit, ensure_ascii=False, indent=2), encoding='utf-8')
    print(json.dumps({key: value for key, value in audit.items() if key != 'evidence_sha256'}, ensure_ascii=False))


if __name__ == '__main__':
    main()
