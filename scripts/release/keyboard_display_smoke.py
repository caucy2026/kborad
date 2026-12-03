"""H730 D2 editor -> D0/D2 IME smoke; observe actual pixels, never just broadcasts.

Precondition: controlled Notes search editor already focused on logical display 2.
No app launch, microphone, text deletion, permission changes or data reset.
"""
import argparse
import io
import re
import sys
import time
import keyboard_stress as ks

# Frozen 156 viewport calibration, measured from actual screenshots. The secondary
# display's navigation area produces a shorter keyboard; never reuse D0 bounds.
FLOATING_HEIGHT = {0: 614, 2: 600}
FLOATING_SWITCH_Y = {0: 466, 2: 453}


def display_state(text, expected_mode):
    client = re.search(r'mCurClient=ClientState\{[^\n]*displayId=(\d+)\}', text)
    token = re.search(r'mCurTokenDisplayId=(\d+)', text)
    if not client or client[1] != '2':
        raise ks.ObservationError('Requires the controlled editor on display 2')
    if not token or int(token[1]) not in (0, 2):
        raise ks.ObservationError('Unexpected IME display')
    if not re.search(r'mServedView=com\.newlink\.notes\.SafeEditText.*app:id/search_input', text):
        raise ks.ObservationError('Controlled Notes search is not served')
    if not ks.visibility_matches(text, True):
        raise ks.ObservationError('IME is not fully visible')
    mode = 'minimal' if 'touchableInsets=3' in text else 'floating' if 'touchableInsets=2' in text else 'unknown'
    if mode != expected_mode:
        raise ks.ObservationError(f'Expected {expected_mode}, got {mode}')
    return int(token[1]), mode


def window_origin(text, display):
    sections = re.split(r'(?=^  Window #\d+ Window\{)', text, flags=re.M)
    matches = [s for s in sections if re.match(r'  Window #\d+ Window\{[^\n]* u0 InputMethod\}:', s)
               and 'package=com.newlink.kemi.kboard' in s
               and f'mDisplayId={display} ' in s and 'isOnScreen=true' in s]
    if len(matches) != 1:
        raise ks.ObservationError('Missing or transitioning actual IME window')
    frame = re.search(r'mFrame=\[(\d+),(\d+)\]', matches[0])
    if not frame:
        raise ks.ObservationError('Missing actual IME frame')
    return int(frame[1]), int(frame[2])


class DisplayRunner(ks.Runner):
    def observe_display(self, mode, save=False):
        text = self.run('shell', 'dumpsys', 'input_method')
        display, mode = display_state(text, mode)
        windows = self.run('shell', 'dumpsys', 'window', 'windows')
        ox, oy = window_origin(windows, display)
        physical = {0: 0, 2: 1}[display]
        png = self.run('exec-out', 'screencap', '-p', '-d', physical, binary=True)
        self.counter += 1
        (self.out/f'observation-{self.counter:03}-ime.txt').write_text(text, encoding='utf-8')
        (self.out/f'observation-{self.counter:03}-window.txt').write_text(windows, encoding='utf-8')
        (self.out/f'observation-{self.counter:03}-d{display}.png').write_bytes(png)
        center = ks.locate_handle(io.BytesIO(png))
        if mode == 'minimal':
            bounds = re.search(r'touchableInsets=3 touchableRegion=SkRegion\(\((\d+),(\d+),(\d+),(\d+)\)\)', text)
            if not bounds:
                raise ks.ObservationError('Missing minimal bounds')
            local = tuple(map(int, bounds.groups()))
            rect = (local[0]+ox, local[1]+oy, local[2]+ox, local[3]+oy)
            if (rect[2]-rect[0], rect[3]-rect[1]) != (640, 320):
                raise ks.ObservationError('Minimal layout requires recalibration')
            if abs(rect[0]+320-center[0]) > 4 or abs(rect[3]-48-center[1]) > 4:
                raise ks.ObservationError('Pixel and window bounds not yet coherent')
        else:
            top = int(re.search(r'contentTopInsets=(\d+)', text)[1])+oy
            rect = (center[0]-509, top, center[0]+509, center[1]+48)
            if abs(rect[3]-top-FLOATING_HEIGHT[display]) > 4:
                raise ks.ObservationError('Floating layout requires recalibration')
        other = self.run('exec-out', 'screencap', '-p', '-d', 1-physical, binary=True)
        try:
            ks.locate_handle(io.BytesIO(other))
        except ks.ObservationError as exc:
            if str(exc) != 'Bottom move icon not visible':
                raise
        else:
            raise AssertionError('Keyboard handle remains on both physical displays')
        state = dict(display=display, mode=mode, center=center, rect=rect)
        if save:
            (self.out/f'display-{self.counter:03}-d{display}.png').write_bytes(png)
            (self.out/f'display-{self.counter:03}-other.png').write_bytes(other)
            (self.out/f'ime-{self.counter:03}.txt').write_text(text, encoding='utf-8')
            self.event('actual_display', **state)
        return state

    def wait_display(self, mode, expected):
        deadline = time.monotonic()+15
        previous = None
        observations = []
        while time.monotonic() < deadline:
            try:
                current = self.observe_display(mode)
                observations.append(current)
                if current['display'] == expected and current == previous:
                    return current
                previous = current
            except ks.ObservationError as exc:
                observations.append(dict(observation_error=str(exc)))
                previous = None
            time.sleep(.2)
        self.event('display_timeout', expected=expected, observations=observations)
        if any(isinstance(x, dict) and 'display' in x for x in observations):
            raise AssertionError(f'Observed keyboard did not stabilize on display {expected}')
        raise ks.ObservationError('No complete display observation')

    def screen_switch(self, mode, skip=False):
        initial = self.observe_display(mode)
        before = self.wait_display(mode, initial['display'])
        self.observe_display(mode, save=True)
        l, t, _, _ = before['rect']
        x, y = (l+576, t+160) if mode == 'minimal' else (l+804, t+FLOATING_SWITCH_Y[before['display']])
        self.event('screen_switch_touch', display=before['display'], x=x, y=y, skipped=skip)
        if not skip:
            self.run('shell', 'input', '-d', before['display'], 'swipe', x, y, x, y, 90)
        target = 2 if before['display'] == 0 else 0
        after = self.wait_display(mode, target)
        self.observe_display(mode, save=True)
        self.event('screen_switch_verified', before=before, after=after, pass_=True)
        print(f"SWITCH {before['display']} -> {target} PASS", flush=True)


def main():
    p = argparse.ArgumentParser()
    p.add_argument('--output', required=True)
    p.add_argument('--sha256', required=True)
    p.add_argument('--mode', choices=['minimal', 'floating'], required=True)
    p.add_argument('--rounds', type=int, default=3)
    p.add_argument('--negative-control', action='store_true')
    a = p.parse_args()
    a.adb = 'C:/Users/86186/adb3/adb.exe'
    a.serial = '172.21.16.156:5555'
    r = DisplayRunner(a)
    try:
        r.identity()
        if a.negative_control:
            r.screen_switch(a.mode, skip=True)
            raise AssertionError('Negative control incorrectly passed')
        for n in range(a.rounds):
            r.screen_switch(a.mode)
            r.screen_switch(a.mode)
            r.event('round', round=n+1, pass_=True)
        r.logs()
        if r.run('shell', 'pidof', ks.PKG) != r.pid:
            raise AssertionError('Unexpected process restart')
        ks.write_json(r.out/'result.json', dict(status='pass', mode=a.mode, round_trips=a.rounds))
    except Exception as exc:
        ks.write_json(r.out/'result.json', dict(status='blocked' if isinstance(exc, ks.ObservationError) else 'fail', reason=str(exc), negative_control=a.negative_control))
        raise


if __name__ == '__main__':
    main()
