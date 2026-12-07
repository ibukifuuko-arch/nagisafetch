"""Android / chroot 环境的字段回归。

数据来自 lapis（MT6878）在 chroot 里的实测：cpuinfo 没有 model name、
只有 CPU part 编号；GPU 只有 Mali 的 sysfs；getprop 连不上属性服务时
机型要从 build.prop 文件里找。
"""

import importlib.machinery
import importlib.util
import pathlib
import unittest
from unittest import mock

ROOT = pathlib.Path(__file__).resolve().parents[1]
LOADER = importlib.machinery.SourceFileLoader("nagisafetch_android", str(ROOT / "nagisafetch"))
SPEC = importlib.util.spec_from_loader(LOADER.name, LOADER)
nagisafetch = importlib.util.module_from_spec(SPEC)
LOADER.exec_module(nagisafetch)


def _cpuinfo(parts):
    """parts 是每个 processor 的 CPU part 值（十六进制字符串）。"""
    blocks = []
    for i, pa in enumerate(parts):
        blocks.append(
            f"processor\t: {i}\n"
            "CPU implementer\t: 0x41\n"
            "CPU architecture: 8\n"
            f"CPU part\t: {pa}\n"
        )
    return "\n".join(blocks)


# MT6878：cpu0-3 是 A55（0xd05），cpu4-7 是 A78（0xd41）
LAPIS_CPUINFO = _cpuinfo(["0xd05"] * 4 + ["0xd41"] * 4)


def _fake_read_file(mapping):
    def _read(path):
        for key, val in mapping.items():
            if path == key or (key.endswith("*") and path.startswith(key[:-1])):
                return val(path) if callable(val) else val
        return ""
    return _read


class ArmCpuModelTest(unittest.TestCase):
    def test_lapis_clusters_with_freq(self):
        freq = lambda i: 2.0 if i < 4 else 2.6
        self.assertEqual(
            nagisafetch._arm_cpu_model(LAPIS_CPUINFO, "MT6878", freq),
            "MT6878 (4×Cortex-A78@2.6GHz + 4×Cortex-A55@2.0GHz)")

    def test_no_freq(self):
        self.assertEqual(
            nagisafetch._arm_cpu_model(LAPIS_CPUINFO, "MT6878", lambda i: None),
            "MT6878 (4×Cortex-A78 + 4×Cortex-A55)")

    def test_no_soc(self):
        freq = lambda i: 2.0 if i < 4 else 2.6
        self.assertEqual(
            nagisafetch._arm_cpu_model(LAPIS_CPUINFO, "", freq),
            "4×Cortex-A78@2.6GHz + 4×Cortex-A55@2.0GHz")

    def test_unknown_part(self):
        info = _cpuinfo(["0xd99"] * 8)
        self.assertEqual(nagisafetch._arm_cpu_model(info, "X", lambda i: 2.0), "")

    def test_non_arm_implementer(self):
        info = LAPIS_CPUINFO.replace("0x41", "0x51")
        self.assertEqual(nagisafetch._arm_cpu_model(info, "X", lambda i: 2.0), "")


class FCpuAndroidTest(unittest.TestCase):
    def test_chroot_cpu(self):
        def freq_file(path):
            import re
            n = int(re.search(r"cpu(\d+)/cpufreq", path).group(1))
            return "2000000" if n < 4 else "2600000"

        fake = _fake_read_file({
            "/proc/cpuinfo": LAPIS_CPUINFO,
            "/proc/device-tree/model": "MT6878\x00",
            "/sys/devices/system/cpu/*": freq_file,
        })
        with mock.patch.object(nagisafetch, "read_file", fake):
            self.assertEqual(
                nagisafetch.f_cpu(),
                ("MT6878 (4×Cortex-A78@2.6GHz + 4×Cortex-A55@2.0GHz)", None))


class GpuMobileTest(unittest.TestCase):
    def test_mali(self):
        fake = _fake_read_file({
            "/sys/class/misc/mali0/device/gpuinfo": "Mali-G615 2 cores r1p3 0xB8A3",
        })
        with mock.patch.object(nagisafetch, "read_file", fake):
            self.assertEqual(nagisafetch._gpu_mobile(), "Mali-G615")

    def test_adreno(self):
        fake = _fake_read_file({
            "/sys/class/kgsl/kgsl-3d0/gpu_model": "Adreno (TM) 650",
        })
        with mock.patch.object(nagisafetch, "read_file", fake):
            self.assertEqual(nagisafetch._gpu_mobile(), "Adreno (TM) 650")

    def test_nothing(self):
        with mock.patch.object(nagisafetch, "read_file", lambda p: ""):
            self.assertIsNone(nagisafetch._gpu_mobile())


class FHostAndroidTest(unittest.TestCase):
    def _host(self, mapping, chroot=False):
        with mock.patch.object(nagisafetch, "is_termux", lambda: False), \
                mock.patch.object(nagisafetch, "is_android", lambda: True), \
                mock.patch.object(nagisafetch, "is_chroot", lambda: chroot), \
                mock.patch.object(nagisafetch, "getprop", lambda k: ""), \
                mock.patch.object(nagisafetch, "read_file", _fake_read_file(mapping)):
            return nagisafetch.f_host()

    def test_build_prop_in_product(self):
        # /system、/vendor 的 build.prop 没有 ro.product.model，真值在 product
        result = self._host({
            "/system/build.prop": "# nothing here\n",
            "/product/etc/build.prop":
                "ro.product.model=2604FRK1EC\nro.product.brand=Redmi\n",
        })
        self.assertEqual(result, ("Redmi 2604FRK1EC", None))

    def test_build_prop_via_proc1_root_in_chroot(self):
        result = self._host({
            "/proc/1/root/product/etc/build.prop": "ro.product.model=2604FRK1EC\n",
        }, chroot=True)
        self.assertEqual(result, ("2604FRK1EC", None))

    def test_device_tree_fallback(self):
        result = self._host({"/proc/device-tree/model": "MT6878\x00"})
        self.assertEqual(result, ("MT6878", None))


class FormatTempsTest(unittest.TestCase):
    ZONES = [("soc_max", 66.0), ("battery", 38.6), ("cpu", 61.2)]

    def test_default_only_max(self):
        with mock.patch.object(nagisafetch, "_TEMP_SHOW_ALL", False):
            self.assertEqual(nagisafetch._format_temps(self.ZONES), "soc_max: 66°C")

    def test_all_lists_zones_sorted(self):
        with mock.patch.object(nagisafetch, "_TEMP_SHOW_ALL", True):
            self.assertEqual(nagisafetch._format_temps(self.ZONES),
                             "soc_max: 66°C, cpu: 61°C, battery: 39°C")

    def test_all_dedupes_labels(self):
        with mock.patch.object(nagisafetch, "_TEMP_SHOW_ALL", True):
            self.assertEqual(
                nagisafetch._format_temps([("cpu", 50.0), ("cpu", 55.0)]),
                "cpu: 55°C")

    def test_empty(self):
        self.assertIsNone(nagisafetch._format_temps([]))


if __name__ == "__main__":
    unittest.main()
