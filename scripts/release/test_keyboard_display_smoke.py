import unittest
from keyboard_display_smoke import display_state, window_origin
from keyboard_stress import ObservationError


class DisplayObservationTest(unittest.TestCase):
    def test_status_bar_origin_is_not_screen_origin(self):
        dump = ('  Window #18 Window{750d7b5 u0 InputMethod}:\n'
                '    mDisplayId=0 rootTaskId=1\n'
                '    package=com.newlink.kemi.kboard\n'
                '    mFrame=[0,56][1920,1280]\n'
                '    isOnScreen=true\n')
        self.assertEqual(window_origin(dump, 0), (0, 56))
        with self.assertRaises(ObservationError):
            window_origin(dump, 2)
        with self.assertRaises(ObservationError):
            window_origin(dump.replace('isOnScreen=true', 'isOnScreen=false'), 0)
        with self.assertRaises(ObservationError):
            window_origin(dump+dump, 0)

    def test_requires_actual_client_token_visibility_and_receiver(self):
        dump = ('mCurClient=ClientState{x uid=10061 pid=10012 displayId=2}\n'
                'mCurTokenDisplayId=0\n'
                'mServedView=com.newlink.notes.SafeEditText{x app:id/search_input}\n'
                'mInputShown=true mWindowVisible=true mDecorViewVisible=true\n'
                'touchableInsets=3')
        self.assertEqual(display_state(dump, 'minimal'), (0, 'minimal'))
        for changed in (dump.replace('displayId=2', 'displayId=0'),
                        dump.replace('mCurTokenDisplayId=0', 'mCurTokenDisplayId=3'),
                        dump.replace('mWindowVisible=true', 'mWindowVisible=false'),
                        dump.replace('app:id/search_input', 'app:id/other'),
                        dump.replace('touchableInsets=3', 'touchableInsets=2')):
            with self.assertRaises(ObservationError):
                display_state(changed, 'minimal')


if __name__ == '__main__':
    unittest.main()
