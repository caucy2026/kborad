"""Real touchscreen stress observer; no microphone or app-data reset."""
import argparse
import datetime as dt
import hashlib
import io
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import time
import statistics
import numpy as np
from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
REFERENCE = Path(__file__).parent/'fixtures/keyboard-stress/minimal.png'
PKG = 'com.newlink.kemi.kboard'
EXPECTED_SHA = 'a9b26b67d3c748d8dc10e87bfa1f4d0d4ab7821759532febee09aecf7179ebde'
FINGERPRINT = 'KEMI/hi3781v730_tablet/hi3781v730:12/SP1A.210812.016/eng.yance.20261119.121127:userdebug/dev-keys'

class ObservationError(RuntimeError):
    pass

def locate_handle(path):
    """Locate the four-arrow pixels, independently of stale Android touch regions."""
    im = Image.open(path).convert('L')
    if im.size != (1920,1280):
        raise ObservationError('Resolution changed; recalibration required')
    templates = [
        np.asarray(Image.open(REFERENCE).convert('L'))[990:1030,846:886] < 190,
        np.asarray(Image.open(REFERENCE.with_name('minimal-fractional.png')).convert('L'))[988:1028,853:893] < 190,
    ]
    frame = np.asarray(im) < 190
    h,w=frame.shape
    candidates=[]
    for template in templates:
        # Two observed rasterizations cover fractional alpha-blended translations. Both
        # retain the same whole-shape rejection threshold and missing/ambiguous controls.
        fg = np.argwhere(template)[::max(1, int(template.sum())//24)]
        bg = np.argwhere(~template)[::max(1, int((~template).sum())//24)]
        points = [(int(y),int(x),True) for y,x in fg] + [(int(y),int(x),False) for y,x in bg]
        scores=np.zeros((h-39,w-39),dtype=np.uint8)
        for y,x,want in points:
            scores += (frame[y:y+h-39,x:x+w-39] == want)
        ys,xs=np.where(scores >= len(points)-8)
        for y,x in zip(ys,xs):
            error=float(np.mean(frame[y:y+40,x:x+40] != template))
            if error < 0.045:
                candidates.append((error,int(x)+20,int(y)+20))
    if not candidates:
        raise ObservationError('Bottom move icon not visible')
    candidates.sort()
    _,x,y=candidates[0]
    if any(abs(cx-x)>8 or abs(cy-y)>8 for _,cx,cy in candidates):
        raise ObservationError('Ambiguous move icon; stop before touching')
    return x,y

def read_mode(text, expected):
    if 'mInputShown=true' not in text or 'mCurTokenDisplayId=0' not in text:
        raise ObservationError('Keyboard hidden or wrong display')
    if not re.search(r'mServedView=com\.newlink\.notes\.SafeEditText.*app:id/search_input', text):
        raise ObservationError('Test search input is not served')
    mode='minimal' if 'touchableInsets=3' in text else 'floating' if 'touchableInsets=2' in text else 'unknown'
    if expected and mode != expected:
        raise ObservationError(f'Expected {expected}, observed {mode}')
    return mode

def visibility_matches(text, shown):
    value=str(shown).lower()
    return all(f'{field}={value}' in text for field in ('mInputShown','mWindowVisible','mDecorViewVisible'))

def assert_delta(before, after, expected, tolerance=4):
    actual=(after[0]-before[0],after[1]-before[1])
    if any(abs(a-e)>tolerance for a,e in zip(actual,expected)):
        raise AssertionError(f'Position mismatch: expected {expected}, actual {actual}')

def assert_stress_room(rect):
    """Require space for all four fixed stress directions before any injection."""
    left, top, right, bottom = rect
    # Use a conservative interior inside the independently calibrated D0 viewport.
    # Boundary clamping has its own probe; it is not a failed 100px/80px free drag.
    if left-100 < 8 or right+100 > 1912 or top-80 < 96 or bottom+80 > 1184:
        raise ObservationError(f'Insufficient room for fixed stress directions: {rect}; reposition before testing')


def write_json(path,value):
    path=Path(path); path.parent.mkdir(parents=True,exist_ok=True)
    path.write_text(json.dumps(value,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')


class Runner:
    def __init__(self,args):
        override = os.environ.get('KBOARD_ADB_SERIAL', '')
        if override:
            original = re.fullmatch(r'([0-9.]+):(\d+)', args.serial)
            target = re.fullmatch(r'([0-9.]+):(\d+)', override)
            if not original or not target or original[1] != target[1] or not 1 <= int(target[2]) <= 65535:
                raise ObservationError('ADB override must select a valid port on the same authorized device')
            args.serial = override
        self.args=args; self.out=Path(args.output).resolve()
        self.out.mkdir(parents=True,exist_ok=False)
        self.adb=[args.adb,'-s',args.serial]
        self.events=[]; self.resources=[]; self.counter=0; self.pid=None; self.mode_origins={}
        self.started=dt.datetime.now(dt.timezone.utc).isoformat()

    def run(self,*args,binary=False,timeout=25):
        p=subprocess.run(self.adb+list(map(str,args)),stdout=subprocess.PIPE,stderr=subprocess.PIPE,timeout=timeout)
        if p.returncode:
            raise ObservationError(f'ADB {args[:2]} failed: {p.stderr.decode(errors="replace")[:200]}')
        return p.stdout if binary else p.stdout.decode('utf-8',errors='replace').strip()

    def event(self,kind,**values):
        e={'time':dt.datetime.now(dt.timezone.utc).isoformat(),'kind':kind,**values}
        self.events.append(e)
        with (self.out/'events.jsonl').open('a',encoding='utf-8') as f:
            f.write(json.dumps(e,ensure_ascii=False)+'\n')
        write_json(self.out/'progress.json',{'started':self.started,'last':e,'events':len(self.events)})

    def observe(self,expected=None,save=False):
        text=self.run('shell','dumpsys','input_method')
        png=self.run('exec-out','screencap','-p',binary=True)
        self.counter+=1
        if save:
            (self.out/f'state-{self.counter:05}.png').write_bytes(png)
            (self.out/f'state-{self.counter:05}.txt').write_text(text,encoding='utf-8')
        mode=read_mode(text,expected)
        if not visibility_matches(text,True): raise ObservationError('Service window is not fully shown')
        center=locate_handle(io.BytesIO(png))
        if mode=='minimal':
            m=re.search(r'touchableInsets=3 touchableRegion=SkRegion\(\((\d+),(\d+),(\d+),(\d+)\)\)',text)
            if not m: raise ObservationError('Missing minimal bounds')
            rect=tuple(map(int,m.groups()))
            if (rect[2]-rect[0],rect[3]-rect[1])!=(640,320):
                raise AssertionError('Minimal panel dimensions changed')
            assert_delta((rect[0]+320,rect[3]-48),center,(0,0))
        else:
            top=int(re.search(r'contentTopInsets=(\d+)',text).group(1))
            rect=(center[0]-509,top,center[0]+509,center[1]+48)
            if abs(rect[3]-top-614)>4: raise AssertionError(f'Floating height drift: {rect}')
        return {'mode':mode,'center':center,'rect':rect}

    def stable(self,expected=None):
        prev=None; errors=[]
        deadline=time.monotonic()+8
        while time.monotonic()<deadline:
            try: cur=self.observe(expected)
            except ObservationError as exc:
                errors.append(str(exc)); prev=None
                time.sleep(.2); continue
            if prev==cur: return cur
            prev=cur
        self.event('observation_block',expected=expected,errors=errors)
        raise ObservationError('No consecutive stable layout observations: '+str(errors[-3:]))

    def tap(self,x,y):
        # Finite 90ms DOWN/UP at the same coordinate; below long-press threshold.
        self.run('shell','input','swipe',int(x),int(y),int(x),int(y),90)

    def wait_shown(self,shown):
        deadline=time.monotonic()+8
        observations=[]
        consecutive=0
        while time.monotonic()<deadline:
            text=self.run('shell','dumpsys','input_method')
            matches=visibility_matches(text,shown)
            observations.append({'time':time.monotonic(),'matched':matches,'signals':re.findall(r'm(?:InputShown|WindowVisible|DecorViewVisible)=\w+',text)})
            consecutive=consecutive+1 if matches else 0
            if consecutive>=2:
                self.event('visibility',expected=shown,observations=observations,pass_=True)
                return
            time.sleep(.2)
        self.event('visibility',expected=shown,observations=observations,pass_=False)
        raise AssertionError(f'Visibility did not reach {shown} within 8 seconds')

    def drag(self,mode,kind,dx,dy,skip=False,before=None):
        # The immediately preceding verified post-state can serve as the next pre-state.
        # Every action still gets an independent fresh screenshot + dumpsys assertion.
        before=before or self.observe(mode)
        if before['mode']!=mode: raise ObservationError('Drag pre-state mode mismatch')
        x,y=before['center']; l,t,r,b=before['rect']
        if kind=='blank': x=l+48; y=b-36
        elif kind=='jitter': dx,dy=2,2
        elif kind=='tap': dx,dy=0,0
        if not skip:
            self.run('shell','input','swipe',int(x),int(y),int(x+dx),int(y+dy),350 if kind not in ('tap','jitter') else 90)
        after=self.observe(mode)
        expected=(0,0) if kind in ('tap','jitter') else (dx,dy)
        self.event('drag_observed',mode=mode,kind_detail=kind,before=before,after=after,expected=expected,skipped=skip)
        assert_delta(before['center'],after['center'],expected,tolerance=0 if kind in ('tap','jitter') else 4)
        self.event('drag',mode=mode,kind_detail=kind,before=before,after=after,expected=expected,pass_=True)
        return after

    def switch(self,mode):
        before=self.stable()
        if before['mode']==mode: return before
        l,t,r,b=before['rect']
        self.tap(l+64,t+160) if before['mode']=='minimal' else self.tap(l+272,t+48)
        after=self.stable(mode)
        self.event('switch',before=before,after=after,pass_=True)
        return after

    def sample(self,label):
        pid=self.run('shell','pidof',PKG)
        if pid!=self.pid: raise AssertionError(f'Unexpected process change {self.pid}->{pid}')
        mem=self.run('shell','dumpsys','meminfo',PKG)
        status=self.run('shell','cat',f'/proc/{pid}/status')
        stat=self.run('shell','cat',f'/proc/{pid}/stat')
        (self.out/f'resource-{label}.txt').write_text(mem+'\n'+status+'\n'+stat,encoding='utf-8')
        m=re.search(r'TOTAL PSS:\s*(\d+)',mem) or re.search(r'^\s*TOTAL\s+(\d+)',mem,re.M)
        fields=stat[stat.rindex(')')+2:].split()
        item={'label':label,'time':time.monotonic(),'pid':pid,'pss_kib':int(m.group(1)) if m else None,'threads':int(re.search(r'Threads:\s*(\d+)',status).group(1)),'cpu_ticks':int(fields[11])+int(fields[12])}
        self.resources.append(item); write_json(self.out/'resources.json',self.resources)
        return item

    def identity(self):
        fp=self.run('shell','getprop','ro.build.fingerprint')
        if fp!=FINGERPRINT: raise ObservationError('Unexpected device fingerprint')
        package=self.run('shell','pm','path',PKG)
        installed=self.run('shell','sha256sum',package.removeprefix('package:')).split()[0]
        if installed!=self.args.sha256: raise ObservationError('Installed APK hash mismatch')
        if self.run('shell','settings','get','secure','default_input_method') != PKG+'/org.fcitx.fcitx5.android.input.FcitxInputMethodService':
            raise ObservationError('Default IME mismatch')
        self.pid=self.run('shell','pidof',PKG)
        self.log_start=self.run('shell','date','+%m-%d_%H:%M:%S.000').replace('_',' ')
        source={'source_revision':None,'source_identity':'not_supplied'}
        record=os.environ.get('KBOARD_CANDIDATE_JSON')
        if record:
            candidate=json.loads(Path(record).read_text(encoding='utf-8'))
            if candidate.get('sha256')!=installed or candidate.get('package')!=PKG or not re.fullmatch(r'[0-9a-f]{40}',candidate.get('commit','')):
                raise ObservationError('Candidate record does not match installed artifact/source identity')
            source={'source_revision':candidate['commit'],'source_identity':'candidate_record'}
        write_json(self.out/'identity.json',{'serial':self.args.serial,'fingerprint':fp,'package':package,'sha256':installed,'pid':self.pid,**source,'log_start':self.log_start,'automation_sha256':hashlib.sha256(Path(__file__).read_bytes()).hexdigest()})
        self.event('identity_verified',sha256=installed,pid=self.pid)

    def round(self,n):
        initial=self.switch('minimal')
        dx,dy=[(100,0),(-100,0),(0,-80),(0,80)][(n-1)%4]
        for mode in ('minimal','floating'):
            before=initial if mode=='minimal' else self.switch(mode)
            assert_stress_room(before['rect'])
            origin=self.mode_origins.setdefault(mode,before['center'])
            assert_delta(origin,before['center'],(0,0))
            after=self.drag(mode,'icon',dx,dy,before=before)
            after=self.drag(mode,'blank',-dx,-dy,before=after)
            after=self.drag(mode,'tap',0,0,before=after)
            after=self.drag(mode,'jitter',2,2,before=after)
            assert_delta(before['center'],after['center'],(0,0))
            assert_delta(origin,after['center'],(0,0))
        back=self.switch('minimal')
        assert_delta(initial['center'],back['center'],(0,0))
        l,t,r,b=back['rect']
        self.tap(r-56,t+48)
        self.wait_shown(False)
        self.tap(300,180)
        shown=self.stable('minimal')
        assert_delta(back['center'],shown['center'],(0,0))
        self.event('round',round=n,pass_=True,position=shown)
        if n%10==0:
            self.observe('minimal',save=True); self.sample(str(n)); self.logs()
        print(f'ROUND {n} PASS',flush=True)

    def logs(self):
        raw=self.run('shell','logcat','-d','-v','threadtime','-T',f"'{self.log_start}'",f'--pid={self.pid}')
        lines=[x for x in raw.splitlines() if re.search(r'FATAL EXCEPTION|AndroidRuntime|SecurityException|IllegalStateException|ActivityNotFoundException|OutOfMemoryError',x)]
        ev=self.run('shell','logcat','-b','events','-d','-v','threadtime','-T',f"'{self.log_start}'")
        lines += [x for x in ev.splitlines() if ('am_anr' in x or 'am_crash' in x) and PKG in x]
        (self.out/'exceptions.txt').write_text('\n'.join(lines),encoding='utf-8')
        if lines: raise AssertionError('New exception/crash/ANR evidence')

    def execute(self):
        self.identity(); self.stable('minimal'); self.observe('minimal',save=True)
        if self.args.action=='negative-control':
            self.drag('minimal','icon',100,0,skip=True)
            raise AssertionError('Negative control incorrectly passed')
        self.sample('initial')
        if self.args.rounds>=10:
            for n in range(5):
                time.sleep(5); self.sample(f'baseline-{n}')
        for n in range(1,self.args.rounds+1): self.round(n)
        self.sample('end'); self.logs(); self.observe('minimal',save=True)
        if self.args.rounds>=10:
            for n in range(5):
                time.sleep(5); self.sample(f'recovery-{n}')
            base=[s for s in self.resources if s['label'].startswith('baseline-')]
            end=[s for s in self.resources if s['label'].startswith('recovery-')]
            initial=statistics.median(s['pss_kib'] for s in base)
            final=statistics.median(s['pss_kib'] for s in end)
            # Android Linux USER_HZ is 100; record the raw ticks and monotonic intervals.
            cpu=statistics.median((b['cpu_ticks']-a['cpu_ticks'])/(b['time']-a['time']) for a,b in zip(end,end[1:]))
            metrics={'idle_cpu_percent':cpu,'memory_growth_mib':(final-initial)/1024,'memory_growth_percent':100*(final-initial)/initial,'new_crashes':0,'new_hangs':0,'process_restarts':0,'baseline_pss_kib':initial,'recovery_pss_kib':final}
            write_json(self.out/'metrics.json',metrics)
            if cpu>5 or metrics['memory_growth_mib']>50 or metrics['memory_growth_percent']>20:
                raise AssertionError(f'Resource guard exceeded: {metrics}')


def main():
    p=argparse.ArgumentParser()
    p.add_argument('--adb',default='C:/Users/86186/adb3/adb.exe'); p.add_argument('--serial',default='172.21.16.156:5555')
    p.add_argument('--output',required=True); p.add_argument('--rounds',type=int,default=100)
    p.add_argument('--sha256',default=EXPECTED_SHA); p.add_argument('--action',choices=['stress','negative-control'],default='stress')
    args=p.parse_args(); runner=Runner(args); code=0
    try:
        runner.execute()
        result={'protocol':'app-release-case-result-v1','product_status':'pass','evidence_status':'pass','environment_status':'ready','failure_class':'none','reason':f'{args.rounds} rounds completed'}
    except Exception as exc:
        code=3 if isinstance(exc,ObservationError) else 2
        result={'protocol':'app-release-case-result-v1','product_status':'blocked' if code==3 else 'fail','evidence_status':'fail' if code==3 else 'pass','environment_status':'blocked' if code==3 else 'ready','failure_class':'observation' if code==3 else 'assertion','reason':str(exc)}
        try: runner.observe(save=True)
        except Exception: pass
    result['evidence']=[str(p) for p in sorted(runner.out.iterdir()) if p.is_file() and p.name!='result.json']
    write_json(runner.out/'result.json',result)
    if os.environ.get('APP_RELEASE_CASE_RESULT'): write_json(os.environ['APP_RELEASE_CASE_RESULT'],result)
    print(json.dumps(result,ensure_ascii=False),flush=True)
    return code


if __name__=='__main__': sys.exit(main())
