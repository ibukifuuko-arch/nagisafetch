import importlib.machinery
import importlib.util
import os
import pathlib
import re
import subprocess
import sys
import unicodedata
import unittest
from unittest import mock

ROOT = pathlib.Path(__file__).resolve().parents[1]
LOADER = importlib.machinery.SourceFileLoader("nagisafetch_module", str(ROOT / "nagisafetch"))
SPEC = importlib.util.spec_from_loader(LOADER.name, LOADER)
nagisafetch = importlib.util.module_from_spec(SPEC)
LOADER.exec_module(nagisafetch)

ANSI_RE = re.compile(r"\x1b\[[0-9;]*m")


def width(s):
    """测试侧独立算一遍列宽，不复用被测代码。"""
    return sum(2 if unicodedata.east_asian_width(c) in ("W", "F") else 1
               for c in ANSI_RE.sub("", s))


class SplitArgsTests(unittest.TestCase):
    """默认参数文件的切分：Windows 路径不能被吃掉反斜杠。"""

    def test_keeps_windows_backslash_path(self):
        args = nagisafetch.split_args(r"--logo-image C:\Users\me\pic.png --bars on")
        self.assertEqual(args, ["--logo-image", r"C:\Users\me\pic.png", "--bars", "on"])

    def test_keeps_quoted_title_with_spaces(self):
        args = nagisafetch.split_args('--title "古河渚 的电脑" --bars on')
        self.assertEqual(args, ["--title", "古河渚 的电脑", "--bars", "on"])

    def test_ignores_comment_lines(self):
        args = nagisafetch.split_args("# 主题\n-c sora\n--theme rose\n")
        self.assertEqual(args, ["-c", "sora", "--theme", "rose"])

    def test_empty_input(self):
        self.assertEqual(nagisafetch.split_args(""), [])

    def test_keeps_empty_quoted_value(self):
        """--title "" 要留一个空 token，否则 argparse 报 missing argument。"""
        self.assertEqual(nagisafetch.split_args('--title ""'), ["--title", ""])
        self.assertEqual(nagisafetch.split_args("--title ''"), ["--title", ""])

    def test_escaped_quote_inside_double_quotes(self):
        self.assertEqual(nagisafetch.split_args(r'--title "a \" b"'),
                         ["--title", 'a " b'])

    def test_crlf_line_endings(self):
        self.assertEqual(nagisafetch.split_args("-c sora\r\n--theme rose\r\n"),
                         ["-c", "sora", "--theme", "rose"])


class WidthTests(unittest.TestCase):
    def test_visible_len_counts_cjk_as_two_columns(self):
        self.assertEqual(nagisafetch.visible_len("古河渚"), 6)
        self.assertEqual(nagisafetch.visible_len("abc"), 3)

    def test_visible_len_ignores_ansi(self):
        self.assertEqual(nagisafetch.visible_len("\033[38;2;1;2;3m中\033[0m"), 2)

    def test_trim_visible_respects_display_width(self):
        out = nagisafetch.trim_visible("让我带你去吧，这座小镇，愿望实现的地方……", 20)
        self.assertLessEqual(width(out), 20)
        self.assertTrue(out.endswith("…"))

    def test_trim_visible_keeps_short_cjk_intact(self):
        s = "\033[1m古河渚\033[0m"
        self.assertEqual(nagisafetch.trim_visible(s, 10), s)


class ImageRenderCursorTests(unittest.TestCase):
    def _args(self, position):
        import argparse
        return argparse.Namespace(
            style="grouped", bars=False, no_trim=False, logo="off",
            logo_position=position, _img_seq="\033_Ga=T,C=1;IMG\033\\",
            _img_cols=8, _img_rows=2, title=None, clear_images=False,
        )

    def test_image_layout_erases_stale_line_content(self):
        with mock.patch.object(nagisafetch, "build_lines", return_value=[
            ("__GROUP__hardware", "hardware", None),
            ("GPU", "new", None),
            ("CPU Usage", "3%", None),
        ]):
            out = nagisafetch.render({}, self._args("left"), nagisafetch.Palette())
        self.assertGreaterEqual(out.count("\033[2K"), 2)
        self.assertNotIn("\033[2J", out)
        self.assertIn(",C=1", out)

    def test_relative_layout_at_bottom(self):
        for width, offset in ((80, 11), (20, 1)):
            with self.subTest(width=width), mock.patch.object(
                    nagisafetch.shutil, 'get_terminal_size', return_value=os.terminal_size((width, 6))), \
                    mock.patch.object(nagisafetch, 'build_lines', return_value=[
                        ('GPU', 'new', None), ('CPU', '3%', None)]):
                args = self._args('auto')
                args._img_rows = 4
                out = nagisafetch.render({}, args, nagisafetch.Palette())
                self.assertNotIn('\033[H', out)
                self.assertNotIn('\033[3J', out)
                before, after = out.split(args._img_seq)
                self.assertEqual(before.count('\n'), 4)
                self.assertIn('\033[4A', before)
                self.assertEqual(after.count(f'\033[{offset}G'), 2)
                self.assertEqual(after.count('\n'), 5 if offset == 1 else 3)

    def test_clear_images_remains_explicit(self):
        args = self._args("top")
        args.clear_images = True
        with mock.patch.object(nagisafetch, "build_lines", return_value=[]):
            out = nagisafetch.render({}, args, nagisafetch.Palette())
        self.assertIn("\033[2J\033[3J\033[H", out)


class TitleRenderTests(unittest.TestCase):
    """1.0.5 的彩蛋标题在窄终端上曾经按码点算宽度，直接回绕压到 logo 上。"""

    def _render(self, cols):
        import argparse
        old = os.environ.get("COLUMNS")
        os.environ["COLUMNS"] = str(cols)
        try:
            args = argparse.Namespace(
                style="grouped", bars=False, no_trim=False, logo="off",
                logo_position="left", _img_seq=None, title=None,
            )
            cfg = {"groups": {"system": ["kernel"]},
                   "title": nagisafetch.NAGISA_TITLE,
                   "subtitle": "测试用副标题，长度够触发窄终端截断"}  # 台词本体已外置
            return nagisafetch.render(cfg, args, nagisafetch.Palette())
        finally:
            if old is None:
                os.environ.pop("COLUMNS", None)
            else:
                os.environ["COLUMNS"] = old

    def test_subtitle_fits_narrow_terminal(self):
        for cols in (40, 60, 80):
            out = self._render(cols)
            for line in out.splitlines():
                if "古河渚" in line or "愿望实现" in line:
                    self.assertLessEqual(width(line), cols, f"cols={cols} 行宽超限: {line!r}")

    def test_every_line_fits(self):
        out = self._render(40)
        for line in out.splitlines():
            self.assertLessEqual(width(line), 40, f"超宽: {line!r}")

    def test_forced_left_falls_back_on_narrow_terminal(self):
        """显式 --logo-position left 但终端放不下时，不能任由每行都换行。"""
        import argparse
        old = os.environ.get("COLUMNS")
        os.environ["COLUMNS"] = "40"
        try:
            args = argparse.Namespace(
                style="grouped", bars=False, no_trim=False, logo="debian",
                logo_position="left", _img_seq=None, title=None,
            )
            out = nagisafetch.render({"groups": {"system": ["kernel"]}}, args,
                                     nagisafetch.Palette())
        finally:
            if old is None:
                os.environ.pop("COLUMNS", None)
            else:
                os.environ["COLUMNS"] = old
        for line in out.splitlines():
            self.assertLessEqual(width(line), 40, f"超宽: {line!r}")


if __name__ == "__main__":
    unittest.main()


class HelpTextTest(unittest.TestCase):
    """--help 要跟着代码走：加了 logo/预设/主题就得出现在帮助里。

    1.0.7 之前 --logo 只写「logo 名或 off」，新加的 ubuntu 用户根本看不见，
    只能猜着试。这条就是防止再漏。
    """

    def _help(self):
        out = subprocess.run([sys.executable, str(ROOT / "nagisafetch"), "--help"],
                             capture_output=True, encoding="utf-8", timeout=60)
        self.assertEqual(out.returncode, 0, out.stderr[-300:])
        return out.stdout

    def test_lists_every_logo(self):
        text = self._help()
        for name in nagisafetch.LOGOS:
            if name == "arch-full":  # arch 的历史别名，不必单列
                continue
            with self.subTest(logo=name):
                self.assertIn(name, text, f"--help 里没有 logo {name}")

    def test_lists_every_preset(self):
        text = self._help()
        for name in nagisafetch.PRESETS:
            with self.subTest(preset=name):
                self.assertIn(name, text)

    def test_lists_every_theme(self):
        text = self._help()
        for name in nagisafetch.THEMES:
            with self.subTest(theme=name):
                self.assertIn(name, text)

    def test_documents_logo_image_priority(self):
        # --logo 会压过 --logo-image，这条规则得写出来，不然用户会以为参数没生效
        self.assertIn("--logo 为准", self._help())


class ListLogosTest(unittest.TestCase):
    """--list-logos 要能直接看出每个 logo 多宽，窄终端不用一个个试。"""

    def _run(self):
        out = subprocess.run([sys.executable, str(ROOT / "nagisafetch"), "--list-logos"],
                             capture_output=True, encoding="utf-8", timeout=60)
        self.assertEqual(out.returncode, 0, out.stderr[-300:])
        return out.stdout

    def test_lists_every_logo_with_width(self):
        text = self._run()
        for name, art in nagisafetch.LOGOS.items():
            with self.subTest(logo=name):
                w = max(len(line) for line in art)
                self.assertIn(f"{name}", text)
                self.assertRegex(text, rf"(?m)^{re.escape(name)}\s+{w} cols$")

    def test_help_mentions_the_flag(self):
        out = subprocess.run([sys.executable, str(ROOT / "nagisafetch"), "--help"],
                             capture_output=True, encoding="utf-8", timeout=60)
        self.assertIn("--list-logos", out.stdout)
