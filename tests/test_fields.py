"""字段层的零散回归：rice 的兜底、NAGISAFETCH_DEBUG。

rice 以前拿 WM 名兜底，没有 rice 的机器上 WM 和 rice 两行一模一样。
字段函数的异常平时一律吞掉，和「检测不到」长得一样，所以留了个调试开关。
"""

import argparse
import contextlib
import importlib.machinery
import importlib.util
import io
import os
import pathlib
import tempfile
import unittest
from unittest import mock

ROOT = pathlib.Path(__file__).resolve().parents[1]
LOADER = importlib.machinery.SourceFileLoader("nagisafetch_fields", str(ROOT / "nagisafetch"))
SPEC = importlib.util.spec_from_loader(LOADER.name, LOADER)
nagisafetch = importlib.util.module_from_spec(SPEC)
LOADER.exec_module(nagisafetch)


class RiceFallbackTest(unittest.TestCase):
    def test_no_rice_no_line(self):
        # 指到空 HOME：NyxNiri / nyxmellow / noctalia 的标记文件都不在
        with tempfile.TemporaryDirectory() as home, \
                mock.patch.dict(os.environ, {"HOME": home, "USERPROFILE": home}):
            self.assertEqual(nagisafetch.f_rice(), (None, None))

    def test_explicit_rice_in_wm_config_wins(self):
        with tempfile.TemporaryDirectory() as home:
            cfg = pathlib.Path(home, ".config", "niri")
            cfg.mkdir(parents=True)
            (cfg / "config.kdl").write_text('rice = "NyxMellow"\n', encoding="utf-8")
            with mock.patch.dict(os.environ, {"HOME": home, "USERPROFILE": home}):
                self.assertEqual(nagisafetch.f_rice(), ("NyxMellow", None))


class DebugSwitchTest(unittest.TestCase):
    """NAGISAFETCH_DEBUG=1 时，字段函数的异常要冒到 stderr。"""

    def _build(self):
        def boom():
            raise RuntimeError("boom")

        err = io.StringIO()
        # build_lines 开头会取一次 CPU 读数，这里让它读不到，免得碰真实的 /proc
        # Windows 上字段函数从 WIN_FIELDS 取（只在 IS_WIN 分支定义），有就一起换
        with mock.patch.dict(nagisafetch.FIELDS, {"boom": ("Boom", boom)}), \
                mock.patch.dict(getattr(nagisafetch, "WIN_FIELDS", {}), {"boom": boom}), \
                mock.patch.object(nagisafetch, "_cpu_stat", return_value=None), \
                contextlib.redirect_stderr(err):
            rows = nagisafetch.build_lines({"fields": ["boom"]},
                                           argparse.Namespace(style="classic"), None)
        self.assertEqual(rows, [], "出错的字段要跳过，不能拖垮整个输出")
        return err.getvalue()

    def test_traceback_only_in_debug_mode(self):
        with mock.patch.object(nagisafetch, "DEBUG", False):
            self.assertNotIn("RuntimeError: boom", self._build())
        with mock.patch.object(nagisafetch, "DEBUG", True):
            self.assertIn("RuntimeError: boom", self._build())


if __name__ == "__main__":
    unittest.main()
