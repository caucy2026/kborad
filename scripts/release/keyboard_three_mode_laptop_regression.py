"""One Scheme-A regression on a three-mode build, in our disposable editor only."""
import argparse
import json
from keyboard_blank_drag_smoke import BlankRunner


def main():
    p=argparse.ArgumentParser();p.add_argument('--output',required=True);p.add_argument('--sha256',required=True)
    a=p.parse_args();r=BlankRunner(a.output);result={};entered=False
    try:
        apk=r.adb('shell','pm','path','com.newlink.kemi.kboard').removeprefix('package:')
        assert r.adb('shell','sha256sum',apk).split()[0]==a.sha256
        assert r.mode()=='0','Do not disturb an existing laptop session'
        pid=r.adb('shell','pidof','com.newlink.kemi.kboard')
        r.adb('shell','am','force-stop','com.newlink.kboardtest.laptopeditor')
        r.focus();r.select('normal');r.snapshot('before-laptop')
        entered=True;r.enter();r.input_case(1);r.leave();r.focus();r.await_kind('normal')
        nodes,im=r.snapshot('after-laptop')
        assert r.badge(nodes) is None,'Language popup leaked outside laptop mode'
        assert r.adb('shell','pidof','com.newlink.kemi.kboard')==pid
        result.update(status='pass',pid=pid,counts=r.counts)
    except Exception as e:
        result.update(status='fail',error=f'{type(e).__name__}: {e}');r.event('failed',**result)
    finally:
        # Leave only the temporary mode this script itself entered; preserve all user data.
        if entered and r.mode()=='1':r.leave()
        result['sha256']=a.sha256
        (r.out/'result.json').write_text(json.dumps(result,indent=2),encoding='utf-8')
    return 0 if result['status']=='pass' else 2


if __name__=='__main__':raise SystemExit(main())
