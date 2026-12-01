"""logo 相关的回归测试：并排布局的列对齐、发行版识别、内置 logo 的完整性。

列对齐这条是补 1.0.7 的漏。1.0.6 之前的布局矩阵只验了「不超宽」，
但没有验「所有字段从同一列开始」，所以 ASCII logo 每行宽度不等时，
文字会随着 logo 行长度左右乱跳，测试依然全绿。
"""

import importlib.machinery
import importlib.util
import os
import pathlib
import re
import subprocess
import sys
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
SCRIPT = ROOT / "nagisafetch"

LOADER = importlib.machinery.SourceFileLoader("nagisafetch_logo", str(SCRIPT))
SPEC = importlib.util.spec_from_loader(LOADER.name, LOADER)
nagisafetch = importlib.util.module_from_spec(SPEC)
LOADER.exec_module(nagisafetch)

# 并排布局下应该齐平的字段。挑 ASCII 开头的，避免和标题行的缩进混淆。
FIELD_RE = re.compile(r"(?:OS|Host|Kernel|Shell|Terminal|Packages|CPU|Memory|Disk): ")

UBUNTU_OS_RELEASE = """\
NAME="Ubuntu"
VERSION="24.04.3 LTS (Noble Numbat)"
ID=ubuntu
ID_LIKE=debian
PRETTY_NAME="Ubuntu 24.04.3 LTS"
"""

DEBIAN_OS_RELEASE = """\
PRETTY_NAME="Debian GNU/Linux 12 (bookworm)"
NAME="Debian GNU/Linux"
ID=debian
"""

ARCH_OS_RELEASE = """\
NAME="Arch Linux"
PRETTY_NAME="Arch Linux"
ID=arch
BUILD_ID=rolling
"""


class LogoAlignmentTest(unittest.TestCase):
    """宽终端并排布局：所有字段必须从同一列开始。"""

    def _columns(self, logo, cols=120):
        env = dict(os.environ, COLUMNS=str(cols))
        out = subprocess.run(
            [sys.executable, str(SCRIPT), "--no-color", "--logo", logo,
             "--logo-position", "left"],
            capture_output=True, text=True, env=env, timeout=60,
        )
        self.assertEqual(out.returncode, 0, out.stderr[-300:])
        starts = []
        for line in out.stdout.splitlines():
            m = FIELD_RE.search(line)
            if m:
                starts.append(m.start())
        return starts

    def test_ascii_logos_are_aligned(self):
        # 这几个 logo 的每行宽度都不相等，最容易暴露补齐遗漏。
        for logo in ("arch", "debian", "ubuntu", "android", "linux"):
            with self.subTest(logo=logo):
                starts = self._columns(logo)
                self.assertGreaterEqual(len(starts), 5, f"{logo} 字段太少: {starts}")
                self.assertEqual(
                    len(set(starts)), 1,
                    f"{logo} 字段起始列不一致: {sorted(set(starts))}")


class DetectLogoTest(unittest.TestCase):
    """detect_logo 必须按 ID 判断，不能被 ID_LIKE 抢走。"""

    def _detect(self, os_release):
        original = nagisafetch.read_file
        nagisafetch.read_file = lambda p: (
            os_release if "os-release" in p else original(p)
        )
        try:
            return nagisafetch.detect_logo()
        finally:
            nagisafetch.read_file = original

    def test_ubuntu_wins_over_id_like_debian(self):
        # Ubuntu 的 os-release 里有 ID_LIKE=debian。若按整串搜 "debian"，
        # 1.0.6 及更早版本会把 Ubuntu 认成 Debian，Ubuntu 分支成了死代码。
        self.assertEqual(self._detect(UBUNTU_OS_RELEASE), "ubuntu")

    def test_debian(self):
        self.assertEqual(self._detect(DEBIAN_OS_RELEASE), "debian")

    def test_arch(self):
        self.assertEqual(self._detect(ARCH_OS_RELEASE), "arch")

    def test_unknown_falls_back_to_linux(self):
        self.assertEqual(self._detect('ID="void"\n'), "linux")


class LogoTableTest(unittest.TestCase):
    """内置 logo 的尺寸约束：太宽会在窄终端里整块消失。"""

    def test_ubuntu_logo_exists(self):
        self.assertIn("ubuntu", nagisafetch.LOGOS)

    def test_logos_fit_40_columns(self):
        # 40 列是常用最窄宽度；超过它的 logo 在 --logo-position auto 下
        # 会被直接丢掉，等于没 logo。
        for name, lines in nagisafetch.LOGOS.items():
            if name in ("arch", "arch-full"):
                continue  # Arch 原版 37 列，本来就靠 arch-small 兜底
            with self.subTest(logo=name):
                self.assertLessEqual(max(len(l) for l in lines), 40,
                                     f"{name} 超过 40 列")

    def test_no_tabs_in_logos(self):
        for name, lines in nagisafetch.LOGOS.items():
            for line in lines:
                self.assertNotIn("\t", line, f"{name} 里有制表符")


if __name__ == "__main__":
    unittest.main()
