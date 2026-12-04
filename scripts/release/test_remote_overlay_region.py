import unittest

from remote_overlay_region import check_points


class RemoteOverlayRegionTests(unittest.TestCase):
    # Sanitised excerpt of the failing D0 build: root bounds 1920x1280,
    # translated panel y=216.5..830.5. The entire upper band is declared clear.
    layer = "* Layer 0x1234 (KBoardPhysicalKeyboard#0)\n"
    header = "    Region transparentRegionHint (this=0x1, count={})\n"

    def test_stale_hint_covers_translated_upper_key(self):
        dump = self.layer + self.header.format(2) + "[0, 0, 1920, 570]\n[1458, 666, 1920, 1088]\n"
        with self.assertRaisesRegex(ValueError, '700, 400'):
            check_points(dump, [(700, 400), (700, 780)])

    def test_empty_hint_and_gutter_outside_key_points(self):
        for row in ("[0, 0, 0, 0]", "[0, 0, 16, 1280]"):
            check_points(self.layer + self.header.format(1) + row, [(700, 400)])
        check_points(self.layer + self.header.format(0), [(700, 400)])

    def test_missing_ambiguous_or_partial_data_cannot_pass(self):
        for dump in ("", self.layer, self.layer * 2 + self.header.format(0),
                     self.layer + self.header.format(2) + "[0,0,1,1]\n",
                     self.layer + "* Layer 0x2 (Other#1)\n" + self.header.format(0)):
            with self.assertRaises(ValueError):
                check_points(dump, [(700, 400)])
        with self.assertRaises(ValueError):
            check_points(self.layer + self.header.format(0), [])
