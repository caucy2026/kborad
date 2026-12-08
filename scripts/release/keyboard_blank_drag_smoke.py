"""47 three-mode blank-drag regression. Disposable editor only; never opens the mic."""
import argparse
import json
import re
import time
from pathlib import Path
from PIL import Image
from keyboard_laptop_stress import Runner


class BlankRunner(Runner):
    def rect(self):
        im = self.adb('shell', 'dumpsys', 'input_method')
        assert 'mInputShown=true' in im and 'mWindowVisible=true' in im, 'IME not visible'
        line = next(x for x in im.splitlines() if 'touchableRegion=SkRegion(' in x)
        boxes = [tuple(map(int, x)) for x in re.findall(r'\((-?\d+),(-?\d+),(-?\d+),(-?\d+)\)', line)]
        windows = self.adb('shell','dumpsys','window','windows')
        ime = next(b for b in re.split(r'  Window #\d+ ',windows)[1:]
                   if 'InputMethod}' in b.splitlines()[0])
        frame = re.search(r'mFrame=\[(-?\d+),(-?\d+)\]',ime)
        assert frame, 'No IME window origin'
        x,y = map(int,frame.groups())
        if 'touchableInsets=2' in line:
            top=int(re.search(r'visibleTopInsets=(\d+)',line)[1])
            return (x,top+y,1920,1184)
        assert boxes, 'No measured touch region'
        box = max(boxes, key=lambda b:(b[2]-b[0])*(b[3]-b[1]))
        return (box[0]+x,box[1]+y,box[2]+x,box[3]+y)

    def kind(self):
        b=self.rect();w=b[2]-b[0]
        return 'minimal' if w<900 else 'floating' if w<1800 else 'normal'

    def await_kind(self, mode):
        deadline=time.monotonic()+4
        while self.kind()!=mode:
            assert time.monotonic()<deadline, 'Presentation did not settle to '+mode
            time.sleep(.15)

    def select(self, mode):
        current=self.kind()
        if current==mode:return
        if current=='minimal':
            l,t,rr,b=self.rect();self.tap(0,l+64,t+160)
        elif current=='floating':
            l,t,rr,b=self.rect();self.tap(0,l+330,t+48)
        self.await_kind('normal')
        if mode!='normal':
            self.tap(0,1128 if mode=='floating' else 1358,587)
        self.await_kind(mode)

    @staticmethod
    def delta(before, after, dx, dy):
        expected=tuple(v+(dx if i%2==0 else dy) for i,v in enumerate(before))
        assert all(abs(a-e)<=1 for a,e in zip(after,expected)), (before,after,expected)

    def drag(self,x,y,dx,dy):
        self.adb('shell','input','-d',0,'swipe',int(x),int(y),int(x+dx),int(y+dy),180)

    def blue_probe(self, name, x,y,dx,dy, expect_blue=True):
        before=self.rect()
        output=self.adb('shell','am','instrument','-w','-e','x',x,'-e','y',y,
                        '-e','dx',dx,'-e','dy',dy,
                        'com.newlink.kboardtest.touchprobe/.BlankDragProbe')
        assert 'INSTRUMENTATION_CODE: 0' in output, output
        folder=self.out/name;folder.mkdir()
        (folder/'probe.txt').write_text(output,encoding='utf-8')
        counts={};blue_bounds={}
        for phase in ('before','down','held','released'):
            path=next(line.split('=',1)[1] for line in output.splitlines()
                      if line.startswith('INSTRUMENTATION_RESULT: '+phase+'='))
            dest=folder/(phase+'.png');self.adb('pull',path,str(dest))
            img=Image.open(dest).convert('RGB')
            mask=Image.new('1',img.size)
            mask.putdata([abs(r-40)<=3 and abs(g-120)<=3 and abs(b-240)<=3 for r,g,b in img.getdata()])
            counts[phase]=sum(mask.getdata());blue_bounds[phase]=mask.getbbox()
        after=self.rect()
        self.event('blue_probe',case=name,before=before,after=after,pixels=counts,blue_bounds=blue_bounds)
        if expect_blue:
            assert counts['down']>1000 and counts['held']>1000, 'Held blue border missing'
            assert counts['released']<100, 'Blue border remains after release'
            self.delta(before,after,dx,dy)
            for phase,panel in [('down',before),('held',after)]:
                bb=blue_bounds[phase]
                assert bb and bb[0]>=panel[0]-1 and bb[1]>=panel[1]-1 and bb[2]<=panel[2]+1 and bb[3]<=panel[3]+1, 'Border expanded outside panel'
        else:
            assert max(counts.values())<100, 'Key gesture incorrectly highlighted'
            self.delta(before,after,0,0)
        return before,after

    def run_blanks(self, rounds, switches):
        pid=self.adb('shell','pidof','com.newlink.kemi.kboard')
        for mode in ('minimal','floating'):
            self.select(mode)
            l,t,rr,b=self.rect()
            # Move upward using the original handle, leaving room away from docking limits.
            x,y=(rr-56,t+48) if mode=='minimal' else ((l+rr)/2,b-48)
            self.drag(x,y,0,-120)
            self.snapshot(mode+'-positioned')
            l,t,rr,b=self.rect()
            self.blue_probe(mode+'-blank',rr-40,b-38,40,-20)
            l,t,rr,b=self.rect()
            self.blue_probe(mode+'-bottom-handle',(l+rr)/2,b-48,-40,20)
            l,t,rr,b=self.rect()
            if mode=='minimal':
                self.blue_probe('minimal-original-handle',rr-56,t+48,40,-20)
                l,t,rr,b=self.rect();self.drag(rr-56,t+48,-40,20)
            baseline=self.rect()
            for i in range(rounds):
                l,t,rr,b=self.rect()
                x,y=(rr-40,b-38) if i%2==0 else ((l+rr)/2,b-48)
                self.drag(x,y,40,-20)
                moved=self.rect();self.delta(baseline,moved,40,-20)
                self.drag(x+40,y-20,-40,20)
                restored=self.rect();self.delta(baseline,restored,0,0)
                self.event('round',mode=mode,round=i+1,rect=restored)
                if (i+1)%10==0:assert self.adb('shell','pidof','com.newlink.kemi.kboard')==pid
            self.snapshot(mode+'-after-stress')
        for i in range(switches):
            self.select('minimal');self.select('floating')
            self.event('switch_round',round=i+1)
        self.select('normal')
        self.snapshot('final-normal')
        assert self.adb('shell','pidof','com.newlink.kemi.kboard')==pid


def main():
    parser=argparse.ArgumentParser();parser.add_argument('--output',required=True)
    parser.add_argument('--sha256',required=True);parser.add_argument('--rounds',type=int,default=100)
    parser.add_argument('--switches',type=int,default=50);a=parser.parse_args()
    r=BlankRunner(a.output);result={}
    try:
        apk=r.adb('shell','pm','path','com.newlink.kemi.kboard').removeprefix('package:')
        assert r.adb('shell','sha256sum',apk).split()[0]==a.sha256
        r.focus();r.run_blanks(a.rounds,a.switches);result['status']='pass'
    except Exception as e:
        result.update(status='fail',error=f'{type(e).__name__}: {e}')
        r.event('failed',**result)
    finally:
        result.update(sha256=a.sha256,requested_rounds_per_mode=a.rounds,requested_switches=a.switches)
        (r.out/'result.json').write_text(json.dumps(result,indent=2),encoding='utf-8')
    return 0 if result['status']=='pass' else 2

if __name__=='__main__':raise SystemExit(main())
