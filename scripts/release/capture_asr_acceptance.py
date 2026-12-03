"""Bounded, read-only ASR acceptance capture; never saves audio, text or credentials."""
import argparse
import datetime as dt
import json
from pathlib import Path
import re
import subprocess
import time

ERRORS = ('authentication rejected', 'authentication network timeout or connection failure',
          'network security policy', 'INTERNET permission denied', 'microphone unavailable',
          'microphone initialization failed', 'microphone start failed', 'audio stream failed',
          'no speech detected', 'WebSocket connection failed', 'startup timeout')

def sanitized(line):
    stamp=re.match(r'^(\d\d-\d\d \d\d:\d\d:\d\d\.\d+)',line)
    if not stamp: return None
    base={'device_time':stamp[1]}
    m=re.search(r'iFlytek ASR session=(\d+) stage=([a-z0-9_]+) elapsedMs=(\d+)',line)
    if m: return dict(base,kind='stage',session=int(m[1]),stage=m[2],elapsed_ms=int(m[3]))
    m=re.search(r'iFlytek ASR final text length=(\d+)',line)
    if m: return dict(base,kind='final_length',length=int(m[1]))
    m=re.search(r'iFlytek ASR held audio buffered bytes=(\d+)',line)
    if m: return dict(base,kind='buffered_bytes',bytes=int(m[1]))
    if 'iFlytek ASR:' in line:
        for error in ERRORS:
            if error.lower() in line.lower(): return dict(base,kind='error',category=error)
        return dict(base,kind='error',category='other_asr_error_message_redacted')
    for marker in ('FATAL EXCEPTION','SecurityException','OutOfMemoryError'):
        if marker in line: return dict(base,kind='exception_marker',category=marker)
    return None

def main():
    p=argparse.ArgumentParser();p.add_argument('--output',required=True)
    p.add_argument('--since',required=True);p.add_argument('--pid',required=True,type=int)
    p.add_argument('--seconds',type=int,default=240);a=p.parse_args()
    out=Path(a.output);out.mkdir(parents=True,exist_ok=False)
    seen=set(); events=[]; deadline=time.monotonic()+a.seconds
    cmd=['C:/Users/86186/adb3/adb.exe','-s','172.21.16.156:5555','shell','logcat','-d','-v','threadtime','-T',"'"+a.since+"'",f'--pid={a.pid}']
    while time.monotonic()<deadline:
        raw=subprocess.run(cmd,capture_output=True,timeout=20)
        if raw.returncode: raise RuntimeError('ADB capture failed; raw response not logged')
        for line in raw.stdout.decode('utf-8',errors='replace').splitlines():
            event=sanitized(line)
            if event is None: continue
            key=json.dumps(event,sort_keys=True)
            if key in seen: continue
            seen.add(key);events.append(event)
            with (out/'events.jsonl').open('a',encoding='utf-8') as f: f.write(json.dumps(event)+'\n')
            print(json.dumps(event),flush=True)
        (out/'capture-status.json').write_text(json.dumps({'capture_time':dt.datetime.now(dt.timezone.utc).isoformat(),'events':len(events),'pid':a.pid,'status':'collecting'}),encoding='utf-8')
        time.sleep(3)
    (out/'capture-status.json').write_text(json.dumps({'events':len(events),'pid':a.pid,'status':'capture_finished_not_a_test_verdict'}),encoding='utf-8')

if __name__=='__main__': main()
