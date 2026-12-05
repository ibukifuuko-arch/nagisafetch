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
import tempfile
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
        with tempfile.TemporaryDirectory(prefix="nf-align-") as home:
            env = dict(os.environ, COLUMNS=str(cols), HOME=home, USERPROFILE=home)
            env.pop("APPDATA", None)
            out = subprocess.run(
                [sys.executable, str(SCRIPT), "--no-color", "--logo", logo,
                 "--logo-position", "left"],
                capture_output=True, encoding="utf-8", env=env, timeout=60,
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

    def setUp(self):
        # 这一组测的是 os-release 解析，与宿主平台无关。Windows 上 IS_WIN
        # 会让 detect_logo 直接返回 windows，把用例带偏。
        self._is_win = nagisafetch.IS_WIN
        nagisafetch.IS_WIN = False

    def tearDown(self):
        nagisafetch.IS_WIN = self._is_win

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


class ExplicitLogoTest(unittest.TestCase):
    """命令行显式 --logo 必须压过 default-args 里的 --logo-image。

    这两条是互相独立的参数。配置里写了图片 logo 后，用户再敲 --logo ubuntu，
    图片依然会盖住字符 logo，看起来就像参数没生效。
    """

    def _run(self, argv, no_color=True):
        with tempfile.TemporaryDirectory() as home:
            cfg = pathlib.Path(home, ".config", "nagisafetch")
            cfg.mkdir(parents=True)
            (cfg / "default-args").write_text(
                "--logo-image ~/.config/nagisafetch/nagisa.png --logo-image-width 22\n",
                encoding="utf-8")
            # APPDATA 也要清掉：Windows 上 %APPDATA%\nagisafetch\default-args
            # 优先级高于 HOME，不清就会读到真机配置而不是这里造的假配置。
            env = dict(os.environ, HOME=home, USERPROFILE=home, COLUMNS="100")
            env.pop("APPDATA", None)
            extra = ["--no-color"] if no_color else []
            return subprocess.run(
                [sys.executable, str(SCRIPT)] + extra + argv,
                capture_output=True, encoding="utf-8", env=env, timeout=60)

    def test_explicit_logo_beats_default_image(self):
        out = self._run(["--logo", "linux"])
        self.assertEqual(out.returncode, 0, out.stderr[-300:])
        self.assertNotIn("logo-image", out.stderr,
                         "显式 --logo 时不该再走图片分支")
        self.assertIn("✦", out.stdout, "应该画出字符 logo")

    def test_logo_off_means_no_logo_at_all(self):
        out = self._run(["--logo", "off"])
        self.assertEqual(out.returncode, 0, out.stderr[-300:])
        self.assertNotIn("logo-image", out.stderr)
        # off 时文字应贴着左侧，不能被 logo 占位顶开
        starts = [m.start() for l in out.stdout.splitlines()
                  for m in [FIELD_RE.search(l)] if m]
        self.assertTrue(starts, "没有解析到字段")
        self.assertLess(max(starts), 6, f"off 后字段仍被顶开: {starts}")

    def test_default_image_kept_when_logo_not_given(self):
        # 没显式给 --logo 时，配置里的图片 logo 仍要生效（这里文件不存在，
        # 所以观察点是它会尝试读取并回退）。彩色模式才会走图片分支。
        out = self._run([], no_color=False)
        self.assertEqual(out.returncode, 0, out.stderr[-300:])
        self.assertIn("logo-image", out.stderr)

    def test_no_color_skips_image(self):
        # --no-color 是给管道和日志用的。图片 logo 吐的是转义序列，重定向到
        # 文件就是乱码——这时候必须退回字符 logo。
        out = self._run([])
        self.assertEqual(out.returncode, 0, out.stderr[-300:])
        self.assertNotIn("\x1b[38;2;", out.stdout, "无色输出里不该出现真彩色序列")
        self.assertIn("no-color", out.stderr, "应该提示为什么没画图片")
        self.assertIn("✦", out.stdout, "应该退回字符 logo")


class SmallLogoTests(unittest.TestCase):
    """窄终端：36 列的 ubuntu 放不下，得自动换 18 列的小号。"""

    def _run(self, argv, cols, logo="ubuntu"):
        with tempfile.TemporaryDirectory() as home:
            env = dict(os.environ, HOME=home, USERPROFILE=home, COLUMNS=str(cols))
            env.pop("APPDATA", None)
            return subprocess.run(
                [sys.executable, str(SCRIPT), "--no-color", "--logo", logo] + argv,
                capture_output=True, encoding="utf-8", env=env, timeout=60)

    def test_ubuntu_small_is_narrower(self):
        big = nagisafetch.LOGOS["ubuntu"]
        small = nagisafetch.LOGOS["ubuntu-small"]
        self.assertLessEqual(max(len(l) for l in small), 20)
        self.assertLess(max(len(l) for l in small), max(len(l) for l in big))

    def test_narrow_terminal_picks_small(self):
        out = self._run([], cols=32)
        self.assertEqual(out.returncode, 0, out.stderr[-300:])
        self.assertIn("sNss..ssNs", out.stdout, "32 列下没换成小号 logo")
        self.assertNotIn(".-/+oossssoo+/-.", out.stdout, "32 列下不该硬画 36 列的原图")

    def test_wide_terminal_keeps_full_logo(self):
        out = self._run([], cols=110)
        self.assertEqual(out.returncode, 0, out.stderr[-300:])
        self.assertIn(".-/+oossssoo+/-.", out.stdout)

    def test_explicit_small_name(self):
        out = self._run([], cols=110, logo="ubuntu-small")
        self.assertEqual(out.returncode, 0, out.stderr[-300:])
        self.assertIn("sNss..ssNs", out.stdout)
        self.assertNotIn(".-/+oossssoo+/-.", out.stdout)

    def test_windows_falls_back_to_small(self):
        # 四色版 36 列，30 列的终端放不下，得换 20 列的方块版
        out = self._run([], cols=30, logo="windows")
        self.assertEqual(out.returncode, 0, out.stderr[-300:])
        self.assertIn("██████    ██████", out.stdout)
        self.assertNotIn(",.=:!!t3Z3z.,", out.stdout)


class DefaultArgsBomTest(unittest.TestCase):
    """default-args 带 BOM 也要能读。

    Windows 安装器用 [Text.Encoding]::UTF8 写这个文件，记事本存成「UTF-8 with BOM」
    也一样，开头会多一个 BOM。按 utf-8 读，BOM 会粘在第一个参数前面，argparse
    报 unrecognized arguments，每次启动都失败。
    """

    def _run(self, content):
        with tempfile.TemporaryDirectory() as home:
            cfg = pathlib.Path(home, ".config", "nagisafetch")
            cfg.mkdir(parents=True)
            (cfg / "default-args").write_bytes(content)
            env = dict(os.environ, HOME=home, USERPROFILE=home, COLUMNS="100")
            env.pop("APPDATA", None)
            return subprocess.run(
                [sys.executable, str(SCRIPT), "--no-color"],
                capture_output=True, encoding="utf-8", errors="replace",
                env=env, timeout=60)

    def test_bom_does_not_break_startup(self):
        # 只拿 --version 自检查不出来：version 动作在检查多余参数之前就退出了
        out = self._run(b"\xef\xbb\xbf-c minimal --theme rose\r\n")
        self.assertEqual(out.returncode, 0, out.stderr[-300:])
        self.assertIn("OS:", out.stdout)
        self.assertNotIn("unrecognized arguments", out.stderr)

    def test_plain_file_still_works(self):
        out = self._run(b"-c minimal --theme rose\r\n")
        self.assertEqual(out.returncode, 0, out.stderr[-300:])
        self.assertIn("OS:", out.stdout)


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
