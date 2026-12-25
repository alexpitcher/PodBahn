import unittest
from types import SimpleNamespace
from ipod_probe import describe


class Config(list):
    bConfigurationValue = 7


class Interface(list):
    bInterfaceNumber = 4
    bAlternateSetting = 2
    bInterfaceSubClass = 2

    def __init__(self, cls, address, attributes):
        self.bInterfaceClass = cls
        super().__init__([SimpleNamespace(bEndpointAddress=address,
                                         bmAttributes=attributes, wMaxPacketSize=64)])


class ProbeTest(unittest.TestCase):
    def test_capture(self):
        report = describe(Config([Interface(3, 129, 3), Interface(1, 130, 5)]))
        self.assertIn("7 (active unknown)", report)
        self.assertIn("AudioStreaming-IN(if=4,alt=2,ep=0x82)", report)
        self.assertIn("candidate", report)

    def test_output_feedback_and_storage(self):
        report = describe(Config([Interface(8, 129, 2), Interface(3, 130, 3),
                                  Interface(1, 131, 17), Interface(1, 4, 1)]))
        self.assertIn("storage", report)
        self.assertNotIn("AudioStreaming", report)
        self.assertNotIn("candidate", report)
