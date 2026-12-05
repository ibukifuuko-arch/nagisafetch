"""CPU 占用率：第一次读数在 build_lines 开头取，轮到这个字段时只补第二次。

间隔就是中间跑其他字段的时间，默认路径上不再干等 0.3s。两次隔得太近时要凑够
最短间隔，不然差值只有一两个 jiffy，百分比不是 0 就是 100。
"""

import importlib.machinery
import importlib.util
import pathlib
import unittest
from unittest import mock

ROOT = pathlib.Path(__file__).resolve().parents[1]
LOADER = importlib.machinery.SourceFileLoader("nagisafetch_cpu", str(ROOT / "nagisafetch"))
SPEC = importlib.util.spec_from_loader(LOADER.name, LOADER)
nagisafetch = importlib.util.module_from_spec(SPEC)
LOADER.exec_module(nagisafetch)


class CpuUsageTest(unittest.TestCase):
    def _usage(self, sample, second):
        """给定两次读数，返回 f_cpu_usage() 的结果。sleep 只记录不真等。"""
        with mock.patch.object(nagisafetch, "_cpu_stat", return_value=second), \
                mock.patch.object(nagisafetch.time, "sleep") as sleep:
            nagisafetch._cpu_sample = sample
            return nagisafetch.f_cpu_usage(), sleep.call_args_list

    def test_uses_the_early_sample(self):
        # total 涨了 100，idle 只涨了 30：忙了 70%
        ago = nagisafetch.time.monotonic() - 1
        self.assertEqual(self._usage((1000, 500, ago), (1100, 530)),
                         (("70%", 70.0), []))

    def test_waits_when_samples_are_too_close(self):
        # --field cpu_usage：第一次读数刚过几毫秒就轮到这里，得凑够 0.1s
        now = nagisafetch.time.monotonic()
        (value, _), sleeps = self._usage((1000, 500, now), (1100, 530))
        self.assertEqual(value, "70%")
        self.assertEqual(len(sleeps), 1)
        self.assertGreater(sleeps[0][0][0], 0)
        self.assertLessEqual(sleeps[0][0][0], 0.1)

    def test_skipped_without_a_sample(self):
        # Termux 上 /proc/stat 读不到，字段直接跳过
        self.assertEqual(self._usage(None, None), ((None, None), []))

    def test_no_change_between_samples_is_skipped(self):
        ago = nagisafetch.time.monotonic() - 1
        self.assertEqual(self._usage((1000, 500, ago), (1000, 500))[0], (None, None))

    def test_capped_at_100(self):
        ago = nagisafetch.time.monotonic() - 1
        self.assertEqual(self._usage((1000, 500, ago), (1100, 400))[0], ("100%", 100.0))


if __name__ == "__main__":
    unittest.main()
