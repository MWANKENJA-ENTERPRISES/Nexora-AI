import unittest
from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from app.hardware_detector import detect_hardware
from app.payments import initiate_mobile_money_payment


class TestNexoraBackend(unittest.TestCase):
    def test_hardware_detector_returns_honest_structure(self):
        hw = detect_hardware()
        self.assertIn("cuda_available", hw)
        self.assertIn("can_run_practical_video", hw)
        self.assertIsInstance(hw["models"], list)
        self.assertGreater(len(hw["models"]), 5)

    def test_tzs_payment_stays_pending_without_live_credentials(self):
        res = initiate_mobile_money_payment(
            provider="MPESA",
            phone_number="+255754000111",
            amount_tzs=10000,
            reference="NEXORA_TEST_01",
        )
        self.assertEqual(res.status, "pending_verification")
        self.assertFalse(res.live_mode)


if __name__ == "__main__":
    unittest.main()
