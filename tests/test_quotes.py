"""台词池：程序本体不能带原作文本，必须从外部文件读。

1.0.x 里 subtitle 是写死的原作台词，跟着代码一起分发不干净。这里锁住三件事：
本体不含台词、外部文件能读、没有文件时安静地不显示。
"""
import importlib.machinery
import importlib.util
import os
import pathlib
import subprocess
import sys
import tempfile
import time
import unittest
from unittest import mock

ROOT = pathlib.Path(__file__).resolve().parents[1]
SCRIPT = ROOT / "nagisafetch"

LOADER = importlib.machinery.SourceFileLoader("nagisafetch_quotes", str(SCRIPT))
SPEC = importlib.util.spec_from_loader(LOADER.name, LOADER)
nagisafetch = importlib.util.module_from_spec(SPEC)
LOADER.exec_module(nagisafetch)

# 写死过的那句，必须只出现在外部文件里
OLD_SUBTITLE = "让我带你去吧"


class SourceCleanTest(unittest.TestCase):
    def test_no_original_dialogue_in_program(self):
        text = SCRIPT.read_text(encoding="utf-8")
        self.assertNotIn(OLD_SUBTITLE, text, "程序本体里还有原作台词")

    def test_example_file_exists(self):
        self.assertTrue((ROOT / "examples" / "quotes.txt").is_file())


class LoadQuotesTest(unittest.TestCase):
    def _write(self, body):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        p = pathlib.Path(tmp.name, "quotes.txt")
        p.write_text(body, encoding="utf-8")
        return str(p)

    def _load(self, path):
        with mock.patch.dict(os.environ, {"NAGISAFETCH_QUOTES": path}):
            return nagisafetch.load_quotes()

    def test_skips_comments_and_blanks(self):
        path = self._write("# 注释\n\n第一句\n　\n第二句\n# 尾注释\n")
        self.assertEqual(self._load(path), ["第一句", "第二句"])

    def test_missing_file_gives_empty(self):
        self.assertEqual(self._load("/nonexistent/quotes.txt"), [])

    def test_only_comments_gives_empty(self):
        self.assertEqual(self._load(self._write("# 只有注释\n\n")), [])

    def test_pick_is_stable_within_day(self):
        lines = [f"第{i}句" for i in range(5)]
        self.assertEqual(nagisafetch.pick_quote(lines), nagisafetch.pick_quote(lines))
        self.assertIn(nagisafetch.pick_quote(lines), lines)

    def test_pick_rotates_across_days(self):
        lines = [f"第{i}句" for i in range(7)]
        seen = set()
        for day in range(1, 8):
            fake = time.struct_time((2026, 1, day, 12, 0, 0, 0, day, 0))
            with mock.patch("time.localtime", return_value=fake):
                seen.add(nagisafetch.pick_quote(lines))
        self.assertGreater(len(seen), 1, "换了七天还是同一句")

    def test_empty_list(self):
        self.assertEqual(nagisafetch.pick_quote([]), "")


class RenderTest(unittest.TestCase):
    def _run(self, theme, quote_path=None):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        env = dict(os.environ, HOME=tmp.name, USERPROFILE=tmp.name, COLUMNS="100")
        env.pop("APPDATA", None)
        if quote_path:
            env["NAGISAFETCH_QUOTES"] = quote_path
        else:
            env["NAGISAFETCH_QUOTES"] = str(pathlib.Path(tmp.name, "nope.txt"))
        return subprocess.run(
            [sys.executable, str(SCRIPT), "--no-color", "--theme", theme,
             "--logo", "linux", "-c", "minimal"],
            capture_output=True, encoding="utf-8", env=env, timeout=60)

    def test_subtitle_from_file(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        p = pathlib.Path(tmp.name, "q.txt")
        p.write_text("测试台词一二三\n", encoding="utf-8")
        out = self._run("nagisa", str(p))
        self.assertEqual(out.returncode, 0, out.stderr[-300:])
        self.assertIn("测试台词一二三", out.stdout)

    def test_no_file_no_subtitle(self):
        out = self._run("nagisa")
        self.assertEqual(out.returncode, 0, out.stderr[-300:])
        self.assertIn(nagisafetch.NAGISA_TITLE, out.stdout)
        self.assertNotIn(OLD_SUBTITLE, out.stdout)

    def test_other_theme_ignores_quotes(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        p = pathlib.Path(tmp.name, "q.txt")
        p.write_text("不该出现\n", encoding="utf-8")
        out = self._run("arch", str(p))
        self.assertEqual(out.returncode, 0, out.stderr[-300:])
        self.assertNotIn("不该出现", out.stdout)


if __name__ == "__main__":
    unittest.main()
