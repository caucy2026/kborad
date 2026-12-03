import unittest
from capture_asr_acceptance import sanitized


class SanitizerTest(unittest.TestCase):
    def test_stage_and_final_only_export_measurements(self):
        event = sanitized('12-03 08:48:00.100 19438 I x: iFlytek ASR session=3 stage=microphone_started elapsedMs=189')
        self.assertEqual(event['elapsed_ms'], 189)
        self.assertEqual(event['session'], 3)
        event = sanitized('12-03 08:48:00.200 19438 I x: iFlytek ASR final text length=10')
        self.assertEqual(event['length'], 10)
        self.assertNotIn('text', event)

    def test_arbitrary_sensitive_payload_is_not_exported(self):
        self.assertIsNone(sanitized('12-03 08:48:00.100 19438 I x: token=SYNTHETIC_SECRET'))
        self.assertIsNone(sanitized('12-03 08:48:00.100 19438 I x: final transcript=SYNTHETIC_TEXT'))
        event = sanitized('12-03 08:48:00.100 19438 W x: iFlytek ASR: unknown error token=SYNTHETIC_SECRET')
        self.assertEqual(event['category'], 'other_asr_error_message_redacted')
        self.assertNotIn('SYNTHETIC_SECRET', str(event))

    def test_known_error_does_not_include_server_body(self):
        event = sanitized('12-03 08:48:00.100 19438 W x: iFlytek ASR: authentication rejected body=SYNTHETIC_SECRET')
        self.assertEqual(event['category'], 'authentication rejected')
        self.assertNotIn('SYNTHETIC_SECRET', str(event))


if __name__ == '__main__':
    unittest.main()
