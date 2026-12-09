"""Focused actual-window regression, retaining pre-fix failures as immutable evidence."""
import argparse
import hashlib
from pathlib import Path
import keyboard_stress as ks
from keyboard_key_regression import search_text

def free_padding_dx(rect):
    # Runner.observe rejects any resolution other than the calibrated 1920x1280 D0.
    left, _, right, _ = rect
    if 0 <= left-60 and right <= 1920: return -60
    if 0 <= left and right+60 <= 1920: return 60
    raise ks.ObservationError('No verified horizontal room for a 60px free drag')

def main():
    p=argparse.ArgumentParser()
    p.add_argument('--output',required=True); p.add_argument('--sha256',default=ks.EXPECTED_SHA)
    p.add_argument('--case',choices=['multi','bottom','endpoint','cancel','padding'],required=True)
    p.add_argument('--mode',choices=['minimal','floating'],default='floating')
    p.add_argument('--negative-control',action='store_true',help='Skip endpoint/cancel injection; the real-position assertion must fail')
    args=p.parse_args(); args.adb='C:/Users/86186/adb3/adb.exe'; args.serial='172.21.16.156:5555'
    if args.negative_control and args.case not in ('endpoint','cancel'):
        p.error('Controlled missing injection is limited to endpoint/cancel cases')
    mode=args.mode
    r=ks.Runner(args); r.identity()
    r.event('probe_script_identity',sha256=hashlib.sha256(Path(__file__).read_bytes()).hexdigest(),case=args.case,mode=mode)
    r.switch(mode); before=r.observe(mode,save=True)
    x,y=before['center']; l,t,rr,b=before['rect']
    if args.case=='padding':
        points=[('bottom-right',rr-48,b-36)]
        if mode=='minimal': points += [('header',l+48,t+48),('between-keys',l+128,t+160)]
        for label,px,py in points:
            current=r.stable(mode)
            dx=free_padding_dx(current['rect'])
            r.run('shell','input','swipe',int(px),int(py),int(px+dx),int(py),350)
            after=r.stable(mode);r.observe(mode,save=True)
            r.event('padding',area=label,before=current,after=after,command_dx=dx)
            ks.assert_delta(current['center'],after['center'],(dx,0))
            restored=r.drag(mode,'icon',-dx,0,before=after)
            ks.assert_delta(before['center'],restored['center'],(0,0))
    elif args.case in ('endpoint','cancel'):
        if args.negative_control:
            r.event('negative_control',action='skip-endpoint-injection',case=args.case)
        else:
            output=r.run('shell','am','instrument','-w','-e','x',x,'-e','y',y,
                '-e','dx',100,'-e','dy',0,'-e','cancel',str(args.case=='cancel').lower(),
                'com.newlink.kboardtest.touchprobe/com.newlink.kboardtest.touchprobe.EndPointProbe')
            (r.out/'injection.txt').write_text(output,encoding='utf-8')
            if 'result=balanced-stream-complete' not in output or 'INSTRUMENTATION_CODE: 0' not in output:
                raise ks.ObservationError('Balanced end-point injection not proved')
        after=r.stable(mode); r.observe(mode,save=True)
        r.event(args.case,before=before,after=after)
        distance=50 if args.case=='cancel' else 100
        ks.assert_delta(before['center'],after['center'],(distance,0))
        restored=r.drag(mode,'icon',-distance,0,before=after)
        ks.assert_delta(before['center'],restored['center'],(0,0))
    elif args.case=='multi':
        if search_text(r)!='': raise ks.ObservationError('Receiver is not empty; preserve unknown text')
        # First finger owns Q; second finger moves the bottom arrow while Q stays still.
        key_x,key_y=(l+320,t+160) if mode=='minimal' else (l+50,t+152)
        output=r.run('shell','am','instrument','-w','-e','x0',key_x,'-e','y0',key_y,
            '-e','x1',x,'-e','y1',y,'-e','dx',100,
            'com.newlink.kboardtest.touchprobe/com.newlink.kboardtest.touchprobe.TouchProbe')
        (r.out/'injection.txt').write_text(output,encoding='utf-8')
        if 'result=balanced-stream-complete' not in output or 'INSTRUMENTATION_CODE: 0' not in output:
            raise ks.ObservationError('Balanced injection not proved')
        after=r.stable(mode); r.observe(mode,save=True)
        r.event('multi',before=before,after=after)
        ks.assert_delta(before['center'],after['center'],(0,0),tolerance=0)
        # The first pointer may commit Q or its long-press digit. Remove only text introduced
        # by this controlled injection; never clear application data or pre-existing text.
        for _ in range(2):
            if search_text(r)=='': break
            al,at,ar,ab=after['rect']
            r.tap(al+320,at+160) if mode=='minimal' else r.tap(al+933,at+360)
        if search_text(r)!='': raise AssertionError('Controlled touch text cleanup incomplete')
    else:
        r.run('shell','input','swipe',x,y,x,1270,450)
        after=r.stable(mode); r.observe(mode,save=True)
        # Capture the defect before restoring; full footer must remain above navigation.
        r.event('bottom',before=before,after=after,navigation_top=1184)
        x1,y1=after['center']
        r.run('shell','input','swipe',x1,y1,x1,y1-200,400)
        restored=r.stable(mode); r.observe(mode,save=True)
        ks.assert_delta(after['center'],restored['center'],(0,-200))
        if after['rect'][3]>1184: raise AssertionError('Floating footer enters system navigation region')
    r.logs(); ks.write_json(r.out/'result.json',{'status':'pass','case':args.case})
    print('PASS',args.case)

if __name__=='__main__': main()
