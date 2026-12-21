"""布局矩阵回归：预设 × 主题 × logo 位置 × 终端宽度的所有组合，都不能崩、不能超宽。

超宽判定用 unicodedata 独立算，不复用被测代码的 char_width ——
否则算错了会一起错，测不出来。
"""

import os
import re
import subprocess
import sys
import tempfile
import unicodedata
import unittest
from pathlib import Path

SCRIPT = Path(__file__).resolve().parent.parent / "nagisafetch"
ANSI_RE = re.compile(r"\x1b\[[0-9;]*m")


def display_width(line):
    """终端列宽：宽/全角记 2，其余记 1。"""
    plain = ANSI_RE.sub("", line)
    return sum(2 if unicodedata.east_asian_width(c) in "WF" else 1 for c in plain)


class LayoutMatrixTest(unittest.TestCase):
    """2 预设 × 3 主题 × 3 位置 × 3 种宽度 = 54 组。"""

    def _run(self, preset, theme, position, cols):
        # 用户配置会改变布局（图片 logo 占 22 列、--bars 加宽行），必须隔离，
        # 否则同一份代码在不同机器上矩阵结果不同。
        # 用 TemporaryDirectory：mkdtemp 不删，54 个子目录跑一次就全留在 /tmp 里
        with tempfile.TemporaryDirectory(prefix="nf-matrix-") as home:
            env = dict(os.environ, COLUMNS=str(cols), HOME=home, USERPROFILE=home)
            env.pop("APPDATA", None)
            return subprocess.run(
                [sys.executable, str(SCRIPT), "--no-color", "-c", preset,
                 "--theme", theme, "--logo-position", position],
                capture_output=True, encoding="utf-8", env=env, timeout=60,
            )

    def test_no_overflow(self):
        for preset in ("minimal", "quick", "default"):
            for theme in ("arch", "nagisa", "sora"):
                for position in ("auto", "left", "top"):
                    for cols in (40, 60, 80):
                        with self.subTest(preset=preset, theme=theme,
                                          position=position, cols=cols):
                            result = self._run(preset, theme, position, cols)
                            self.assertEqual(result.returncode, 0, result.stderr[-300:])
                            self.assertNotIn("Traceback", result.stderr)
                            for line in result.stdout.splitlines():
                                self.assertLessEqual(
                                    display_width(line), cols,
                                    f"超出 {cols} 列: {line!r}")


if __name__ == "__main__":
    unittest.main()
