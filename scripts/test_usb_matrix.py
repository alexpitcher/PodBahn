import unittest

import usb_matrix


class Matrix(unittest.TestCase):
    """The Python side only. UsbMatrixTest covers Java; usb_matrix.py compares both."""

    def test_probe_matches_expected(self):
        cases = usb_matrix.parse(usb_matrix.FIXTURES.read_text(encoding="utf-8"))
        self.assertGreaterEqual(len(cases), 10)
        actual = usb_matrix.python_decisions(cases)
        for case in cases:
            for key, expected in case["expected"].items():
                if key != "switch":
                    with self.subTest(case=case["name"], key=key):
                        self.assertEqual(expected, actual[(case["name"], key)])

    def test_a_disagreement_is_reported(self):
        cases = usb_matrix.parse("case made up\nconfig 1\nexpect config 1 -\nexpect switch refuse\n")
        text, failed = usb_matrix.summary(cases, {("made up", "config 1"): "-"},
                                          {("made up", "config 1"): "hid-in", ("made up", "switch"): "refuse"})
        self.assertEqual(1, failed)
        self.assertIn("**differs**", text)


if __name__ == "__main__":
    unittest.main()
