"""20 on-screen Chinese-input/minimal-backspace checks after drag stress; no physical text injection."""
import argparse
import hashlib
from pathlib import Path
import re
import uuid
import xml.etree.ElementTree as ET
import numpy as np
from PIL import Image
import keyboard_stress as ks

def bar_state(path, rect=None):
    """Recognize only two calibrated states; unknown is not permission to press backspace."""
    def origin(image_path):
        x,y=ks.locate_handle(image_path)
        return x-509,y-566

    frame=Image.open(path).convert('L')
    left,top=rect[:2] if rect is not None else origin(path)
    matches=[]
    for state,name,region in (
        ('toolbar','floating-moved.png',(248,24,296,72)),
        ('association','association-after-nihao.png',(24,16,600,80)),
    ):
        reference=ks.REFERENCE.with_name(name)
        rx,ry=origin(reference)
        x1,y1,x2,y2=region
        template=np.asarray(Image.open(reference).convert('L').crop((rx+x1,ry+y1,rx+x2,ry+y2)))<160
        errors=[]
        for dx in (-1,0,1):
            for dy in (-1,0,1):
                actual=np.asarray(frame.crop((left+x1+dx,top+y1+dy,left+x2+dx,top+y2+dy)))<160
                union=int(np.logical_or(actual,template).sum())
                overlap=int(np.logical_and(actual,template).sum())
                # Background pixels dominate a sparse candidate row. Require foreground
                # overlap as well, so an empty crop cannot look like a valid candidate.
                errors.append((float(np.mean(actual!=template)),overlap/union if union else 0))
        if any(error<0.035 and overlap>=0.8 for error,overlap in errors): matches.append(state)
    if len(matches)!=1: raise ks.ObservationError(f'Unknown or ambiguous candidate/toolbar state: {matches}')
    return matches[0]

def search_text(r):
    token=uuid.uuid4().hex
    path=f'/data/local/tmp/kboard-keyboard-test-ui-{token}.xml'
    # A failed dump may leave an older file untouched. Never read a reused pathname.
    try:
        output=r.run('shell','uiautomator','dump',path)
        (r.out/f'ui-{token}-dump.txt').write_text(output,encoding='utf-8')
        if path not in output:
            raise ks.ObservationError('Fresh UI hierarchy dump did not complete')
        xml=r.run('shell','cat',path)
        (r.out/f'ui-{token}.xml').write_text(xml,encoding='utf-8')
    finally:
        # Only the exact temporary file allocated by this invocation is removed.
        r.run('shell','rm','-f',path)
    match=re.search(r'<hierarchy.*</hierarchy>',xml,re.S)
    if not match: raise ks.ObservationError('Missing UI hierarchy')
    nodes=[n for n in ET.fromstring(match.group()).iter('node') if n.get('resource-id')=='com.newlink.notes:id/search_input']
    if len(nodes)!=1: raise ks.ObservationError('Search receiver unavailable')
    value=nodes[0].get('text','')
    return '' if value=='搜索便签' else value

def main():
    p=argparse.ArgumentParser(); p.add_argument('--output',required=True)
    p.add_argument('--sha256',required=True); p.add_argument('--rounds',type=int,default=20)
    p.add_argument('--negative-control',action='store_true',help='Intentionally skip typing; must fail the content assertion')
    p.add_argument('--commit-only',action='store_true',help='Capture the first commit for visual calibration; not a completed key test')
    p.add_argument('--calibrate-keys',action='store_true',help='Capture each actual key touch during the one-round calibration')
    a=p.parse_args(); a.adb='C:/Users/86186/adb3/adb.exe'; a.serial='172.21.16.156:5555'
    r=ks.Runner(a); r.identity()
    r.event('key_script_identity',sha256=hashlib.sha256(Path(__file__).read_bytes()).hexdigest(),rounds=a.rounds,negative_control=a.negative_control)
    # Caller must visually verify the Pinyin layout and empty receiver before this test.
    for n in range(1,a.rounds+1):
        r.switch('floating'); r.drag('floating','icon',60,0); r.drag('floating','blank',-60,0)
        view=r.observe('floating',save=True); l,t,rr,b=view['rect']
        if bar_state(r.out/f'state-{r.counter:05}.png',view['rect'])!='toolbar':
            raise ks.ObservationError('Typing precondition requires the visible toolbar')
        if search_text(r)!='': raise ks.ObservationError('Receiver is not empty; do not delete unknown text')
        if not a.negative_control:
            for label,x,y in [('n',693,360),('i',763,152),('h',610,257),('a',102,257),('o',864,152),('space',437,466)]:
                r.tap(l+x,t+y)
                if a.calibrate_keys:
                    shot=r.out/f'key-{n}-{label}.png'
                    shot.write_bytes(r.run('exec-out','screencap','-p',binary=True))
                    r.event('key_calibration',key=label,point=[l+x,t+y],screenshot=str(shot))
        actual=search_text(r)
        r.event('typing_observed',expected='你好',actual=actual,negative_control=a.negative_control)
        post=r.observe('floating',save=True)
        if actual!='你好': raise AssertionError(f'Chinese touch typing did not produce expected controlled text: {actual!r}')
        if a.commit_only:
            ks.write_json(r.out/'result.json',{'status':'calibration_only','committed':actual,'remaining':'Visually verify candidate/toolbar state before continuing'})
            print('CALIBRATION ONLY: committed expected text; awaiting candidate-bar observation',flush=True)
            return
        state=bar_state(r.out/f'state-{r.counter:05}.png',post['rect'])
        r.event('bar_observed',state=state)
        # Only a positively recognized association state permits this calibrated backspace.
        # An already-visible toolbar needs no dismissal; an unknown state stops above.
        if state=='association':
            r.tap(l+933,t+360)
            if search_text(r)!='你好': raise ks.ObservationError('Candidate dismiss did not preserve controlled text; recalibrate before counting a product failure')
            restored=r.observe('floating',save=True)
            if bar_state(r.out/f'state-{r.counter:05}.png',restored['rect'])!='toolbar':
                raise ks.ObservationError('Toolbar did not return after association dismissal')
        minimal=r.switch('minimal'); ml,mt,mr,mb=minimal['rect']
        r.tap(ml+320,mt+160)
        if search_text(r)!='你': raise AssertionError('Minimal backspace did not remove one character')
        r.tap(ml+320,mt+160)
        if search_text(r)!='': raise AssertionError('Minimal backspace did not restore empty receiver')
        r.event('key_round',round=n,expected=['你好','你',''],pass_=True)
        print('KEY ROUND',n,'PASS',flush=True)
    r.logs(); r.observe('minimal',save=True)
    ks.write_json(r.out/'result.json',{'status':'pass','rounds':a.rounds,'scope':'touch Pinyin commit and minimal backspace after drag'})

if __name__=='__main__': main()
