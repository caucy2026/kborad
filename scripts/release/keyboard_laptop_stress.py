"""47 laptop Scheme-A engineering stress. Real five-finger gesture and lower HID taps.

Does not change global IME settings, clear app data, open audio, or count injected
gesture acceptance as a mode pass. Each observation is retained before assertion.
"""
import argparse
import hashlib
import json
from pathlib import Path
import re
import subprocess
import time
import xml.etree.ElementTree as ET
import io
from PIL import Image

ADB = ['C:/Users/86186/adb3/adb.exe', '-P', '5041', '-s', '172.21.16.47:5555']
EDITOR = 'com.newlink.kboardtest.laptopeditor/com.newlink.kboardtest.touchprobe.LaptopEditorActivity'
KEYS = {'a': (275,475), 'b': (890,590), 'c': (610,590), 'n': (1030,590),
        'i': (1180,360), 'h': (940,475), 'o': (1310,360),
        'shift': (140,590), 'space': (940,700), 'backspace': (1800,250)}

class Runner:
    def __init__(self, output):
        self.out=Path(output); self.out.mkdir(parents=True, exist_ok=False)
        self.seq=0
        self.counts=dict(shown_enter=0, hidden_enter=0, laptop_input=0, exit_restore=0)
    def adb(self, *args, binary=False, timeout=25):
        p=subprocess.run(ADB+list(map(str,args)),capture_output=True,timeout=timeout)
        if p.returncode: raise RuntimeError(p.stderr.decode(errors='replace'))
        return p.stdout if binary else p.stdout.decode('utf-8',errors='replace').strip()
    def event(self, name, **data):
        row=dict(time=time.time(),name=name,**data)
        with (self.out/'events.jsonl').open('a',encoding='utf-8') as f:
            f.write(json.dumps(row,ensure_ascii=False)+'\n')
        print(name, data, flush=True)
    def tap(self, display, x,y):
        self.adb('shell','input','-d',display,'tap',x,y)
    def mode(self): return self.adb('shell','getprop','persist.sys.nl.laptop_mode')
    def wait_mode(self,value):
        until=time.monotonic()+10
        while time.monotonic()<until:
            if self.mode()==str(value): return
            time.sleep(.3)
        raise AssertionError('Laptop mode did not reach '+str(value))
    def snapshot(self,label):
        self.seq+=1; stem=self.out/f'{self.seq:04}-{label}'
        raw=self.adb('shell','am','instrument','-w','com.newlink.kboardtest.touchprobe/.LaptopSnapshotProbe')
        assert 'INSTRUMENTATION_CODE: 0' in raw, 'Window snapshot probe failed'
        xml=next(line.removeprefix('INSTRUMENTATION_RESULT: xml=') for line in raw.splitlines()
                 if line.startswith('INSTRUMENTATION_RESULT: xml='))
        stem.with_suffix('.xml').write_text(xml,encoding='utf-8')
        im=self.adb('shell','dumpsys','input_method')
        stem.with_suffix('.ime.txt').write_text(im,encoding='utf-8')
        windows=self.adb('shell','dumpsys','window','windows')
        stem.with_suffix('.window.txt').write_text(windows,encoding='utf-8')
        png=self.adb('exec-out','screencap','-p','-d','0',binary=True)
        stem.with_suffix('.png').write_bytes(png)
        self.last_popup=None
        for block in re.split(r'  Window #\d+ ',windows)[1:]:
            if 'PopupWindow:' not in block.split('\n')[0] or 'package=com.newlink.kemi.kboard ' not in block: continue
            frame=re.search(r'mFrame=\[(\d+),(\d+)\]\[(\d+),(\d+)\]',block)
            if frame and 'isVisible=true' in block and 'mDisplayId=0 ' in block:
                rect=tuple(map(int,frame.groups()))
                crop=Image.open(io.BytesIO(png)).convert('RGB').crop(rect)
                blue=sum(1 for rr,gg,bb in crop.getdata() if bb>245 and 210<rr<240 and 225<gg<248)
                self.last_popup=dict(rect=rect,blue=blue)
        icon=re.search(r'mStatusIcon=(\d+)',im)
        self.last_language={2131231003:'中 ⇄',2131230993:'英 ⇄'}.get(int(icon[1])) if icon else None
        pid=self.adb('shell','pidof','com.newlink.kemi.kboard')
        assert pid, 'KBoard process missing'
        self.event('observed',label=label,pid=pid)
        nodes=list(ET.fromstring(xml).iter('node'))
        return nodes,im
    def badge(self,nodes):
        # Nonfocusable IME root is excluded from this firmware's accessibility tree.
        # Verify actual popup pixels plus independently engine-driven status icon, not OCR.
        if not self.last_popup or not self.last_language: return None
        l,t,r,b=self.last_popup['rect']
        assert 0<=l<r<=1920 and 80<=t<b<=1248, 'Popup exceeds safe display'
        assert b-t>=96 and r-l>=120, 'Badge touch target clipped'
        if self.last_language=='中 ⇄': assert self.last_popup['blue']>500, 'Chinese badge pixels missing'
        return {'text':self.last_language}
    def text(self,nodes):
        node=next(n for n in nodes if n.get('content-desc')=='Laptop test input')
        value=node.get('text','')
        return '' if value=='Laptop test input' else value
    def focus(self):
        self.adb('shell','input','keyevent','KEYCODE_WAKEUP')
        self.adb('shell','am','start','-W','--display','0','-n',EDITOR)
        # HID detach recreates this ordinary Activity. Do not sample the old
        # window's shown state then skip the click needed by the new window.
        # Wait for the receiving window/IME state to settle, never retry a
        # failed product assertion or silently issue multiple show requests.
        deadline=time.monotonic()+8
        previous=None;stable_since=time.monotonic()
        while True:
            im=self.adb('shell','dumpsys','input_method')
            state=tuple(line.strip() for line in im.splitlines() if
                        'mCurFocusedWindow=' in line or 'mCurClient=' in line or 'mInputShown=' in line or
                        'mWindowVisible=' in line)
            if state!=previous: stable_since=time.monotonic()
            previous=state
            # Two rapid reads previously accepted a hidden state just before
            # Android's pending auto-show. The following outside-panel tap
            # then correctly HID the keyboard. Require an attached IME client
            # and a real quiet interval, including delayed show transitions.
            client_ready='mCurClient=ClientState{' in im and 'client=ClientState{' in im
            if client_ready and time.monotonic()-stable_since>=1.5: break
            assert time.monotonic()<deadline, 'Receiving editor did not settle after mode transition'
            time.sleep(.2)
        self.event('focus_ready',state=state)
        # Re-read immediately before dispatch, never act on the sampled state
        # from before mode/property checks or other slow diagnostic commands.
        laptop=self.mode()=='1'
        im=self.adb('shell','dumpsys','input_method')
        if 'mInputShown=true' not in im or 'mWindowVisible=true' not in im:
            self.tap(0,250,350)
        if not laptop:
            deadline=time.monotonic()+5
            while True:
                im=self.adb('shell','dumpsys','input_method')
                if 'mInputShown=true' in im and 'mWindowVisible=true' in im: break
                assert time.monotonic()<deadline, 'Soft keyboard did not appear after editor focus'
                time.sleep(.2)
    def assert_laptop(self,label):
        nodes,im=self.snapshot(label)
        assert self.mode()=='1'
        b=self.badge(nodes)
        assert b is not None, 'Language badge absent'
        assert 'touchableInsets=3 touchableRegion=SkRegion()' in im, 'Full-panel IME touch region remains'
        return nodes,b
    def enter(self):
        assert self.mode()=='0'
        output=self.adb('shell','am','instrument','-w','-e','display','2',
                        'com.newlink.kboardtest.touchprobe/.LaptopGestureProbe',timeout=20)
        assert 'INSTRUMENTATION_CODE: 0' in output
        self.wait_mode(1)
        devices=self.adb('shell','dumpsys','input')
        assert 'KEMI Laptop Keyboard' in devices
        self.event('laptop_enter',injection=output)
    def leave(self):
        if self.mode()=='1':
            self.tap(2,1800,60)
            time.sleep(.6)
            # H730 asks for a second, explicit "confirm exit" press in the same top-right area.
            if self.mode()=='1': self.tap(2,1830,60)
            self.wait_mode(0)
        time.sleep(.4)
    def normal(self,label):
        self.focus();nodes,im=self.snapshot(label)
        assert self.mode()=='0'
        assert 'mInputShown=true' in im and 'mWindowVisible=true' in im, 'Soft keyboard did not reopen'
        assert self.badge(nodes) is None, 'Laptop badge leaked outside laptop mode'
        # Existing floating panel owns a non-empty rectangular region; a language popup does not.
        region=re.search(r'touchableRegion=SkRegion\(\((\d+),(\d+),(\d+),(\d+)\)',im)
        assert region, 'Floating touch bounds absent'
        l,t,r,b=map(int,region.groups())
        assert r-l>600 and b-t>300, 'Restored panel is not the calibrated floating keyboard'
    def key(self,name): self.tap(2,*KEYS[name])
    def input_case(self,index):
        self.focus();nodes,b=self.assert_laptop(f'{index:02}-input-idle')
        assert self.text(nodes)=='', 'Disposable editor is not empty; preserving unexpected text'
        if b.get('text')=='中 ⇄': self.key('shift')
        nodes,b=self.assert_laptop(f'{index:02}-english')
        assert b.get('text')=='英 ⇄', 'Shift did not select English'
        for key in 'abc': self.key(key)
        nodes,_=self.snapshot(f'{index:02}-abc');assert self.text(nodes)=='abc'
        devices=self.adb('shell','dumpsys','input')
        device=re.search(r'Device (\d+): KEMI Laptop Keyboard',devices)
        assert device, 'Dedicated HID disappeared during typing'
        assert any(f'device={device[1]} source=257' in n.get('text','') for n in nodes), 'Input did not arrive through laptop HID'
        self.key('backspace')
        nodes,_=self.snapshot(f'{index:02}-ab');assert self.text(nodes)=='ab'
        self.key('backspace');self.key('backspace');self.key('shift')
        nodes,b=self.assert_laptop(f'{index:02}-chinese');assert b.get('text')=='中 ⇄'
        for key in 'nihao': self.key(key)
        nodes,_=self.snapshot(f'{index:02}-candidates')
        assert self.last_popup and self.last_popup['rect'][3]-self.last_popup['rect'][1]>112, 'Chinese candidate panel did not expand'
        self.key('space')
        nodes,b=self.assert_laptop(f'{index:02}-committed');assert self.text(nodes)=='你好'
        self.key('backspace');self.key('backspace')
        nodes,_=self.snapshot(f'{index:02}-empty');assert self.text(nodes)==''
        self.counts['laptop_input']+=1
    def run(self, rounds):
        self.leave()
        for i in range(1,rounds+1):
            self.normal(f'{i:02}-before-shown-entry')
            self.enter();self.focus();self.assert_laptop(f'{i:02}-shown-entry')
            self.counts['shown_enter']+=1
            self.leave();self.normal(f'{i:02}-restore-control')
            self.tap(0,1700,850);time.sleep(.3)
            nodes,im=self.snapshot(f'{i:02}-hidden-before-entry')
            assert 'mInputShown=false' in im, 'Keyboard did not hide before hidden-entry test'
            self.enter();self.focus();self.assert_laptop(f'{i:02}-hidden-entry')
            self.counts['hidden_enter']+=1
            self.input_case(i)
            self.leave();self.normal(f'{i:02}-exit-restore')
            self.counts['exit_restore']+=1
            self.event('round_pass',round=i,counts=self.counts.copy())

def main():
    p=argparse.ArgumentParser();p.add_argument('--output',required=True);p.add_argument('--sha256',required=True)
    p.add_argument('--rounds',type=int,default=20);a=p.parse_args()
    r=Runner(a.output);result={}
    try:
        started_device=int(r.adb('shell','date','+%s'))
        path=r.adb('shell','pm','path','com.newlink.kemi.kboard').removeprefix('package:')
        observed=r.adb('shell','sha256sum',path).split()[0]
        assert observed==a.sha256, 'Installed APK identity mismatch'
        r.event('identity',sha256=observed,fingerprint=r.adb('shell','getprop','ro.build.fingerprint'))
        r.run(a.rounds)
        failures=r.adb('shell','logcat','-d','-b','events','-v','epoch','-s','am_crash:I','am_anr:I')
        (r.out/'crash-anr-events.txt').write_text(failures,encoding='utf-8')
        recent=[line for line in failures.splitlines() if 'com.newlink.kemi.kboard' in line and
                re.match(r'^\s*\d+\.\d+',line) and float(line.split()[0])>=started_device]
        assert not recent, 'KBoard crash/ANR occurred during this run: '+str(recent)
        result['status']='pass'
    except Exception as e:
        result.update(status='fail',reason=f'{type(e).__name__}: {e}')
        r.event('failure',**result)
    finally:
        result.update(counts=r.counts,sha256=a.sha256,
                      script_sha256=hashlib.sha256(Path(__file__).read_bytes()).hexdigest())
        (r.out/'result.json').write_text(json.dumps(result,ensure_ascii=False,indent=2),encoding='utf-8')
        try: (r.out/'logcat.txt').write_text(r.adb('shell','logcat','-d','-b','all'),encoding='utf-8')
        except Exception: pass
    return 0 if result['status']=='pass' else 2
if __name__=='__main__':raise SystemExit(main())
