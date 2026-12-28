"""17.0.0. Synthetic AudioFlinger rows. No device, microphone or playback required."""
from pathlib import Path
import runpy
import unittest

audio = runpy.run_path(str(Path(__file__).with_name("run-audio.py")))
parse = audio["mixer_sample"]
ROW = "32 yes 812 57 103 A 0x100 00000001 00000003 48000 3 1 2 -20 -12 -12 0 00020D00 960 480 A"


class AudioEvidence(unittest.TestCase):
    def test_supports_pid_and_uid_columns_and_legacy_rates(self):
        current = ROW.replace("812", "812/ 10550").replace(" 00020D00", " 0 false 00020D00")
        legacy = "32 yes 812 3 00000001 00000003 57 960 A 1 48000 -12 -12 00020D00 123 0"
        for row in (ROW, current, legacy):
            self.assertEqual(((812, 10550, "32", 57, 48000), 0x20D00), parse(row, 812, 10550))
        self.assertIsNone(parse(current, 812, 10551))

    def test_wrong_owner_muted_inactive_or_ambiguous_output_has_no_evidence(self):
        for row in (ROW.replace("812", "8120"), ROW.replace("yes", "no"),
                    ROW.replace("-12", "-inf"), ROW + "\n" + ROW, "Permission denied"):
            self.assertIsNone(parse(row, 812, 10550))

    def test_server_frames_must_advance_on_the_same_track_at_playback_rate(self):
        key, _ = parse(ROW, 812, 10550)
        for sequence in ([0, 0, 0, 0], [48_000, 0, 0, 0], [0, 1, 480_000, 480_001]):
            window = audio["MixerWindow"]()
            for second, head in enumerate(sequence):
                window.observe((key, head), second)
            self.assertLess(window.measured_ms, 2100)
        window = audio["MixerWindow"]()
        for second in range(4):
            window.observe((key, second * 48_000), second)
        self.assertEqual(3000, window.measured_ms)

    def test_media3_still_requires_two_nonzero_pulse_signals(self):
        result = ("PASS gain=250 peak=901 pulses=3 interval=1000 head=2160 mute=0 "
                  "gain=500 peak=805 pulses=5 interval=500 head=2190")
        audio["verify"](result)
        for bad in ("COMPLETE MEDIA3", result.replace("805", "0"), result.replace("500 head", "700 head")):
            with self.assertRaises(RuntimeError):
                audio["verify"](bad)


if __name__ == "__main__":
    unittest.main()
