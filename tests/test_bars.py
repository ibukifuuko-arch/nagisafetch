"""占用条（--bars on）的回归测试。

1.0.9 之前的两个问题：
- 开了 bars 就把字段值整个换成条，`1.1 GiB / 3.7 GiB (31%)` 只剩 `31%`
- 无色模式下 bar 被替换成只返回百分比的 lambda，条根本没画

两组用例分别盯住"值要保留"和"无色也要有条"。
"""

import importlib.machinery
import importlib.util
import os
import pathlib
import re
import subprocess
import sys
import tempfile
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
SCRIPT = ROOT / "nagisafetch"

LOADER = importlib.machinery.SourceFileLoader("nagisafetch_bars", str(SCRIPT))
SPEC = importlib.util.spec_from_loader(LOADER.name, LOADER)
nagisafetch = importlib.util.module_from_spec(SPEC)
LOADER.exec_module(nagisafetch)


class BarRenderTest(unittest.TestCase):
    """直接测 Palette.bar 的边界。"""

    def setUp(self):
        self.pal = nagisafetch.Palette()

    def _plain(self, pct, **kw):
        # Palette.bar 带 ANSI 转义，只数块字符来判断填充比例
        return self.pal.bar(pct, **kw)

    def test_zero_is_all_empty(self):
        body = self._plain(0, with_pct=False)
        self.assertEqual(body.count("█") + body.count("░"), 10)
        self.assertEqual(body.count("█"), 0)

    def test_hundred_is_all_filled(self):
        body = self._plain(100, with_pct=False)
        self.assertEqual(body.count("█"), 10)
        self.assertEqual(body.count("░"), 0)

    def test_half_is_half(self):
        body = self._plain(50, with_pct=False)
        self.assertEqual(body.count("█"), 5)
        self.assertEqual(body.count("░"), 5)

    def test_with_pct_appends_percent(self):
        body = self.pal.bar(31)
        self.assertIn("31%", body)
        self.assertEqual(body.count("█") + body.count("░"), 10)

    def test_without_pct_has_no_percent(self):
        body = self.pal.bar(31, with_pct=False)
        self.assertNotIn("%", body)


class BarsCliTest(unittest.TestCase):
    """走真实命令行，确认值没被条替换掉。"""

    def _run(self, *args):
        # 必须先隔离用户配置：Windows 上 %APPDATA%\nagisafetch\default-args
        # 里若写着 --bars on，test_default_has_no_bar 会在有配置的机器上假红。
        with tempfile.TemporaryDirectory(prefix="nf-bars-") as home:
            env = dict(os.environ, COLUMNS="110", HOME=home, USERPROFILE=home)
            env.pop("APPDATA", None)
            out = subprocess.run([sys.executable, str(SCRIPT), "--no-color", "-c", "default", *args],
                                 capture_output=True, encoding="utf-8", timeout=60, env=env)
        self.assertEqual(out.returncode, 0, out.stderr[-300:])
        return out.stdout.splitlines()

    def _memory_line(self, lines):
        for line in lines:
            if "Memory" in line:
                return line
        self.fail("输出里找不到 Memory 行")

    def test_bars_keep_the_value(self):
        line = self._memory_line(self._run("--bars", "on"))
        # 值里的 GiB 和括号百分比都还在
        self.assertIn("GiB", line)
        self.assertIn("(", line)

    def test_bars_draw_the_bar_without_color(self):
        # 这条是 1.0.9 之前最直接的 bug：无色下只剩一个百分比
        line = self._memory_line(self._run("--bars", "on"))
        self.assertTrue("█" in line or "░" in line,
                        f"--no-color 下条应该照样画出来，实际: {line!r}")

    def test_bars_do_not_print_percent_twice(self):
        line = self._memory_line(self._run("--bars", "on"))
        # 值里带 (31%)，条本身不该再跟一个 "31%"
        self.assertEqual(len(re.findall(r"\d+%", line)), 1,
                         f"百分比重复了: {line!r}")

    def test_default_has_no_bar(self):
        line = self._memory_line(self._run())
        self.assertNotIn("█", line)
        self.assertNotIn("░", line)


if __name__ == "__main__":
    unittest.main()
