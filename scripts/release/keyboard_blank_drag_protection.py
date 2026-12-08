"""47 blank-drag protection checks; disposable editor, never touches microphone."""
import argparse
import json
import time
from io import BytesIO
from PIL import Image
from keyboard_blank_drag_smoke import BlankRunner


def main():
    p=argparse.ArgumentParser();p.add_argument('--output',required=True);p.add_argument('--sha256',required=True)
    a=p.parse_args();r=BlankRunner(a.output);result={}
    try:
        apk=r.adb('shell','pm','path','com.newlink.kemi.kboard').removeprefix('package:')
        assert r.adb('shell','sha256sum',apk).split()[0]==a.sha256
        pid=r.adb('shell','pidof','com.newlink.kemi.kboard')
        r.adb('shell','am','force-stop','com.newlink.kboardtest.laptopeditor')
        r.focus();r.select('minimal')
        l,t,rr,b=r.rect()
        # Backspace owns its full view, including surrounding painted whitespace.
        r.blue_probe('minimal-key-to-blank',(l+rr)/2,t+160,0,120,expect_blue=False)
        r.select('floating');l,t,rr,b=r.rect()
        # Q's leftmost view edge is outside its smaller painted key cap.
        r.blue_probe('floating-expanded-q-edge',l+5,t+144,20,390,expect_blue=False)
        before=r.rect()
        output=r.adb('shell','am','instrument','-w',
                     '-e','x0',l+64,'-e','y0',t+144,
                     '-e','x1',rr-40,'-e','y1',b-38,'-e','dx',-80,
                     'com.newlink.kboardtest.touchprobe/.TouchProbe')
        assert 'INSTRUMENTATION_CODE: 0' in output,output
        after=r.rect()
        # Typing Q adds the separate preedit above the panel to touchableRegion.
        # Verify panel position independently, not that union's changing top.
        assert (after[0],after[2],after[3])==(before[0],before[2],before[3])
        raw=r.adb('exec-out','screencap','-p','-d','0',binary=True)
        (r.out/'key-first-panel.png').write_bytes(raw)
        picture=Image.open(BytesIO(raw)).convert('RGB');cx=(l+rr)//2
        background=picture.getpixel((cx,b-20))
        panel_top=next(y for y in range(80,b) if
                       all(picture.getpixel((x,y))==background for x in range(cx-100,cx+100)))
        assert abs(panel_top-before[1])<=1,(panel_top,before)
        r.event('key_first_second_pointer',before=before,region_after=after,pixel_panel_top=panel_top,output=output)
        # Clear only our disposable receiving Activity's in-memory text/composition.
        r.adb('shell','am','force-stop','com.newlink.kboardtest.laptopeditor')
        r.focus();r.select('floating');l,t,rr,b=r.rect()
        nodes,_=r.snapshot('before-expanded-key-tap')
        assert r.text(nodes)=='','Disposable receiver is not empty'
        r.tap(0,l+5,t+144);r.tap(0,l+530,t+432)
        nodes,_=r.snapshot('expanded-key-tap-committed')
        assert r.text(nodes).strip(),'Expanded key edge stopped delivering input'
        r.event('expanded_key_tap_delivered',text=r.text(nodes))
        r.adb('shell','am','force-stop','com.newlink.kboardtest.laptopeditor')
        r.focus();r.select('floating');l,t,rr,b=r.rect()
        # A second finger cancels new blank dragging, without triggering legacy docking.
        dy=1184-b
        output=r.adb('shell','am','instrument','-w','-e','x',rr-40,
                     '-e','y',b-38,'-e','dy',dy,
                     'com.newlink.kboardtest.touchprobe/.BlankCancelProbe')
        assert 'INSTRUMENTATION_CODE: 0' in output,output
        after=r.rect();assert r.kind()=='floating','Pointer cancel docked keyboard'
        r.delta((l,t,rr,b),after,0,dy)
        r.event('second_pointer_cancel_at_dock',before=(l,t,rr,b),after=after,output=output)
        r.snapshot('cancelled-still-floating')
        # A fresh stream must recover normally after cancellation.
        l,t,rr,b=r.rect();r.blue_probe('fresh-drag-after-cancel',rr-40,b-38,0,-120)
        # Existing floating hide control is a sibling overlapping the panel's bottom-left.
        l,t,rr,b=r.rect();r.tap(0,l+48,b-24);time.sleep(.3)
        im=r.adb('shell','dumpsys','input_method')
        assert 'mInputShown=false' in im,'Original floating hide control was intercepted'
        r.event('floating_hide_control',hidden=True)
        r.focus();r.await_kind('floating');r.delta((l,t,rr,b),r.rect(),0,0)
        r.snapshot('reopened-floating')
        # Normal half keyboard must not enter this small-panel drag path.
        r.select('normal');l,t,rr,b=r.rect()
        r.blue_probe('normal-key-does-not-drag',270,705,0,100,expect_blue=False)
        assert r.kind()=='normal'
        assert r.adb('shell','pidof','com.newlink.kemi.kboard')==pid
        result.update(status='pass',pid=pid)
    except Exception as e:
        result.update(status='fail',error=f'{type(e).__name__}: {e}');r.event('failed',**result)
    finally:
        result['sha256']=a.sha256
        (r.out/'result.json').write_text(json.dumps(result,indent=2),encoding='utf-8')
    return 0 if result['status']=='pass' else 2


if __name__=='__main__':raise SystemExit(main())
