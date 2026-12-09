"""Behavioral controls for the real-device keyboard stress observer."""
import unittest
from pathlib import Path
import keyboard_stress as ks

FIXTURES = Path(__file__).parent / 'fixtures/keyboard-stress'


class ObserverTests(unittest.TestCase):
    def test_stress_rejects_manually_moved_panel_before_bottom_clamp(self):
        with self.assertRaises(ks.ObservationError):
            ks.assert_stress_room((1156,807,1796,1127))

    def test_stress_accepts_room_for_all_four_directions(self):
        ks.assert_stress_room((403,383,1421,997))
        ks.assert_stress_room((605,711,1245,1031))

    def test_round_blocks_unsafe_origin_before_sending_touch(self):
        class UnsafeOrigin(ks.Runner):
            def __init__(self):
                self.mode_origins = {}
            def switch(self, mode):
                return {'mode': mode, 'center': (1476,1078), 'rect': (1156,807,1796,1127)}
            def drag(self, *args, **kwargs):
                raise AssertionError('Unsafe touch would have been injected')
        with self.assertRaises(ks.ObservationError):
            UnsafeOrigin().round(4)

    def test_stress_rejects_each_other_edge_before_injection(self):
        for rect in [(50,300,690,620),(1200,300,1840,620),(500,100,1140,420)]:
            with self.subTest(rect=rect), self.assertRaises(ks.ObservationError):
                ks.assert_stress_room(rect)

    def test_finds_bottom_icon_on_minimal_fixture(self):
        self.assertEqual(ks.locate_handle(FIXTURES/'minimal.png'), (866, 1010))

    def test_finds_translated_floating_icon(self):
        x, y = ks.locate_handle(FIXTURES/'floating-moved.png')
        self.assertLessEqual(abs(x-963), 2)
        self.assertLessEqual(abs(y-947), 2)

    def test_missing_keyboard_is_not_pass(self):
        with self.assertRaises(ks.ObservationError):
            ks.locate_handle(FIXTURES/'hidden.png')

    def test_fractional_floating_position_keeps_icon_observable(self):
        screenshot=FIXTURES/'floating-fractional.png'
        x,y=ks.locate_handle(screenshot)
        self.assertLessEqual(abs(x-1024),2)
        self.assertLessEqual(abs(y-1008),2)

    def test_fractional_minimal_after_mode_switch_remains_observable(self):
        x,y=ks.locate_handle(FIXTURES/'minimal-fractional.png')
        self.assertEqual((x,y),(873,1008))

    def test_wrong_mode_rejected_even_when_stale_region_exists(self):
        text='mInputShown=true mCurTokenDisplayId=0\nmServedView=com.newlink.notes.SafeEditText{app:id/search_input}\ntouchableInsets=2 touchableRegion=SkRegion((547,738,1187,1058))'
        with self.assertRaises(ks.ObservationError):
            ks.read_mode(text, 'minimal')

    def test_missing_motion_fails(self):
        with self.assertRaises(AssertionError):
            ks.assert_delta((547,738), (547,738), (120,0))

    def test_drag_tolerates_one_pixel_rounding(self):
        ks.assert_delta((547,738), (428,619), (-120,-120))

    def test_jitter_that_moves_panel_is_detected(self):
        with self.assertRaises(AssertionError):
            ks.assert_delta((100,200), (102,202), (0,0), tolerance=0)

    def test_framework_hidden_before_service_window_is_not_stable_hidden(self):
        self.assertFalse(ks.visibility_matches('mInputShown=false mWindowVisible=true mDecorViewVisible=true', False))

    def test_all_visibility_signals_must_agree(self):
        self.assertTrue(ks.visibility_matches('mInputShown=false mWindowVisible=false mDecorViewVisible=false', False))
        self.assertFalse(ks.visibility_matches('mInputShown=false', False))
        self.assertTrue(ks.visibility_matches('mInputShown=true mWindowVisible=true mDecorViewVisible=true', True))


if __name__ == '__main__':
    unittest.main()
