"""Real-device docking/recreation regression in a disposable text receiver only."""
import argparse
import json
from keyboard_blank_drag_smoke import BlankRunner


def main():
    p = argparse.ArgumentParser()
    p.add_argument('--output', required=True)
    p.add_argument('--sha256', required=True)
    a = p.parse_args()
    r = BlankRunner(a.output)
    result = {'sha256': a.sha256}
    try:
        path = r.adb('shell', 'pm', 'path', 'com.newlink.kemi.kboard').removeprefix('package:')
        assert r.adb('shell', 'sha256sum', path).split()[0] == a.sha256
        assert r.mode() == '0', 'Laptop mode must be inactive'
        r.focus()
        r.select('floating')
        l, t, right, bottom = r.rect()
        r.drag((l + right) / 2, bottom - 48, 0, 1184 - bottom)
        r.await_kind('normal')
        r.snapshot('docked-half-screen')
        # Recreate only the app process; preserve preferences and all user data.
        r.adb('shell', 'am', 'force-stop', 'com.newlink.kemi.kboard')
        r.adb('shell', 'am', 'start', '-n',
              'com.newlink.kemi.kboard/org.fcitx.fcitx5.android.ui.main.MainActivity')
        r.focus()
        observed = r.kind()
        r.snapshot('after-process-recreation')
        assert observed == 'normal', 'Docked mode lost after recreation: ' + observed
        result['status'] = 'pass'
    except Exception as exc:
        result.update(status='fail', error=f'{type(exc).__name__}: {exc}')
    finally:
        (r.out / 'result.json').write_text(json.dumps(result, indent=2), encoding='utf-8')
        print(json.dumps(result), flush=True)
    return 0 if result['status'] == 'pass' else 2


if __name__ == '__main__':
    raise SystemExit(main())
