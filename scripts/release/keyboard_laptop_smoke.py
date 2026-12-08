"""Focused badge/candidate touch and no-editor smoke, after laptop stress stops."""
import argparse
import json
import time
from keyboard_laptop_stress import Runner


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--output', required=True)
    parser.add_argument('--sha256', required=True)
    args = parser.parse_args()
    runner = Runner(args.output)
    result = {'sha256': args.sha256}
    try:
        path = runner.adb('shell', 'pm', 'path', 'com.newlink.kemi.kboard').removeprefix('package:')
        assert runner.adb('shell', 'sha256sum', path).split()[0] == args.sha256
        runner.leave()
        runner.normal('normal-before-extra')
        runner.enter()
        runner.focus()
        nodes, badge = runner.assert_laptop('badge-before-tap')
        assert runner.text(nodes) == '', 'Unexpected input; do not overwrite user text'
        original = badge['text']
        left, top, right, bottom = runner.last_popup['rect']
        runner.tap(0, (left + right) // 2, (top + bottom) // 2)
        time.sleep(.3)
        _, badge = runner.assert_laptop('badge-after-tap')
        assert badge['text'] != original, 'Badge touch did not switch engine language'
        result['badge_touch_switch'] = 'pass'
        if badge['text'] != '中 ⇄':
            runner.key('shift')
        for key in 'nihao':
            runner.key(key)
        nodes, _ = runner.assert_laptop('touch-candidate-before')
        # Candidate text is not exposed by this firmware's accessibility tree.
        # Keep the calibrated first-candidate hit within the expanded popup;
        # exact committed text, not the tap return code, is the success oracle.
        left, top, right, bottom = runner.last_popup['rect']
        assert bottom - top > 112 and right - left > 300
        runner.tap(0, left + 75, bottom - 50)
        time.sleep(.3)
        nodes, _ = runner.assert_laptop('touch-candidate-after')
        assert runner.text(nodes) == '你好', 'Candidate touch did not commit expected text'
        result['candidate_touch_commit'] = 'pass'
        runner.key('backspace'); runner.key('backspace')
        nodes, _ = runner.assert_laptop('extra-empty')
        assert runner.text(nodes) == ''
        runner.adb('shell', 'input', '-d', '0', 'keyevent', 'KEYCODE_HOME')
        time.sleep(.5)
        nodes, im = runner.snapshot('home-no-editor')
        assert runner.last_popup is None, 'Language/candidate popup remained without editor'
        assert 'mInputShown=false' in im
        result['no_editor_no_badge'] = 'pass'
        runner.leave()
        runner.normal('normal-after-extra')
        result['status'] = 'pass'
    except Exception as error:
        result.update(status='fail', reason=f'{type(error).__name__}: {error}')
        runner.event('failure', **result)
    finally:
        (runner.out / 'result.json').write_text(json.dumps(result, ensure_ascii=False, indent=2), encoding='utf-8')
    print(json.dumps(result, ensure_ascii=False), flush=True)
    return 0 if result['status'] == 'pass' else 2


if __name__ == '__main__':
    raise SystemExit(main())
