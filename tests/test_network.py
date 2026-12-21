import importlib.machinery
import importlib.util
import pathlib
import unittest
from unittest import mock

ROOT = pathlib.Path(__file__).resolve().parents[1]
LOADER = importlib.machinery.SourceFileLoader("nagisafetch_network", str(ROOT / "nagisafetch"))
SPEC = importlib.util.spec_from_loader(LOADER.name, LOADER)
nagisafetch = importlib.util.module_from_spec(SPEC)
LOADER.exec_module(nagisafetch)


class NetworkFallbackTest(unittest.TestCase):
    def test_udp_fallback_does_not_guess_iface_or_prefix(self):
        with mock.patch.object(nagisafetch, "is_termux", return_value=True), \
                mock.patch.object(nagisafetch, "getprop", return_value=""), \
                mock.patch.object(nagisafetch, "_udp_local_ip", return_value="192.0.2.7"), \
                mock.patch.object(nagisafetch, "_net_ifaces", return_value=[("", "192.0.2.7")]):
            self.assertEqual(nagisafetch.f_ip(), ("192.0.2.7", None))

    def test_public_ip_offline_does_not_call_curl(self):
        old = nagisafetch.OFFLINE
        nagisafetch.OFFLINE = True
        try:
            with mock.patch.object(nagisafetch.shutil, "which") as which:
                self.assertEqual(nagisafetch.f_pubip(), (None, None))
                which.assert_not_called()
        finally:
            nagisafetch.OFFLINE = old

    def test_public_ip_rejects_invalid_octets(self):
        old = nagisafetch.OFFLINE
        nagisafetch.OFFLINE = False
        try:
            with mock.patch.object(nagisafetch.shutil, "which", return_value="curl"), \
                    mock.patch.object(nagisafetch, "run", return_value="999.1.1.1"):
                self.assertEqual(nagisafetch.f_pubip(), (None, None))
        finally:
            nagisafetch.OFFLINE = old


if __name__ == "__main__":
    unittest.main()
