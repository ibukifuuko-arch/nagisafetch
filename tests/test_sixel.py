"""Sixel 自动检测：终端标识 → 协议选择。

1.0.9 之前 sixel_ok() 是死函数，auto 只认 kitty/ansi，Windows Terminal 1.22
自带的 Sixel 永远走不到。这里锁住检测矩阵和 auto 的优先级顺序。
"""
import importlib.machinery
import importlib.util
import os
import pathlib
import struct
import subprocess
import sys
import tempfile
import unittest
import zlib
from unittest import mock

ROOT = pathlib.Path(__file__).resolve().parents[1]
SCRIPT = ROOT / "nagisafetch"

_LOADER = importlib.machinery.SourceFileLoader("nagisafetch_sixel", str(SCRIPT))
_SPEC = importlib.util.spec_from_loader(_LOADER.name, _LOADER)
nagisafetch = importlib.util.module_from_spec(_SPEC)
_LOADER.exec_module(nagisafetch)

# 子进程用它当基底：把宿主的终端标识和用户配置全部摘掉，
# 否则装了 Windows Terminal 的机器上，默认分支会被宿主环境带偏。
_KEYS = ("WT_SESSION", "KONSOLE_VERSION", "TERM_PROGRAM", "TERM", "KITTY_WINDOW_ID",
         "KITTY_LISTEN_ON", "NAGISAFETCH_NO_SIXEL")
CLEAN = {k: v for k, v in os.environ.items() if k not in _KEYS}


def _chunk(kind, payload):
    crc = zlib.crc32(kind + payload) & 0xffffffff
    return struct.pack(">I", len(payload)) + kind + payload + struct.pack(">I", crc)


def _png(w=8, h=8):
    raw = b"".join(b"\x00" + bytes([255, 64, 32, 255]) * w for _ in range(h))
    ihdr = struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0)
    return (b"\x89PNG\r\n\x1a\n" + _chunk(b"IHDR", ihdr)
            + _chunk(b"IDAT", zlib.compress(raw)) + _chunk(b"IEND", b""))


class SixelDetectTest(unittest.TestCase):
    """sixel_ok 只看环境变量，不做 DA1 查询。"""

    def _ok(self, **env):
        with mock.patch.dict(os.environ, dict(CLEAN, **env), clear=True):
            return nagisafetch.sixel_ok()

    def test_windows_terminal_supports_sixel(self):
        self.assertTrue(self._ok(WT_SESSION="8f3c"))

    def test_konsole_22_04_and_later(self):
        self.assertTrue(self._ok(KONSOLE_VERSION="220400"))
        self.assertTrue(self._ok(KONSOLE_VERSION="250800"))

    def test_konsole_before_22_04_not_supported(self):
        self.assertFalse(self._ok(KONSOLE_VERSION="210800"))

    def test_foot_and_mlterm(self):
        self.assertTrue(self._ok(TERM="foot"))
        self.assertTrue(self._ok(TERM="foot-extra"))
        self.assertTrue(self._ok(TERM="mlterm"))

    def test_iterm2(self):
        self.assertTrue(self._ok(TERM_PROGRAM="iTerm.app"))

    def test_plain_xterm_falls_back(self):
        # xterm 是否编译了 sixel 无从判断，不做假设
        self.assertFalse(self._ok(TERM="xterm-256color"))

    def test_env_var_can_disable(self):
        self.assertFalse(self._ok(WT_SESSION="8f3c", NAGISAFETCH_NO_SIXEL="1"))


class AutoProtocolTest(unittest.TestCase):
    """auto 的优先级：kitty > sixel > ansi。"""

    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.home = tmp.name
        self.png = pathlib.Path(tmp.name) / "logo.png"
        self.png.write_bytes(_png())

    def _run(self, **env):
        # 隔离用户配置：Windows 上 %APPDATA%\nagisafetch\default-args 优先级很高，
        # 真机里写一句 --logo-protocol ansi 就能让所有 auto 用例走错分支。
        # TERM 默认给个真终端值：Linux 上 TERM 为空会被当成管道而跳过图片。
        env_full = dict(CLEAN, TERM="xterm-256color", HOME=self.home,
                        USERPROFILE=self.home,
                        XDG_CONFIG_HOME=str(pathlib.Path(self.home, ".config")),
                        COLUMNS="120")
        env_full.pop("APPDATA", None)
        env_full.pop("LOCALAPPDATA", None)
        env_full.update(env)
        out = subprocess.run(
            [sys.executable, str(SCRIPT), "--logo-image", str(self.png),
             "--logo-image-width", "20"],
            capture_output=True, text=True, env=env_full, timeout=60)
        self.assertEqual(out.returncode, 0, out.stderr[-400:])
        return out.stdout

    def test_windows_terminal_picks_sixel(self):
        self.assertIn("\033P", self._run(WT_SESSION="8f3c"))

    def test_konsole_picks_sixel(self):
        self.assertIn("\033P", self._run(KONSOLE_VERSION="220400", TERM="xterm-256color"))

    def test_unknown_terminal_picks_ansi(self):
        out = self._run(TERM="xterm-256color")
        self.assertNotIn("\033P", out)
        self.assertIn("\u2580", out)

    def test_kitty_wins_over_sixel(self):
        out = self._run(KITTY_WINDOW_ID="1", TERM="xterm-kitty", WT_SESSION="8f3c")
        self.assertIn("\033_G", out)
        self.assertNotIn("\033P", out)

    def test_no_sixel_env_falls_back_to_ansi(self):
        out = self._run(WT_SESSION="8f3c", NAGISAFETCH_NO_SIXEL="1")
        self.assertNotIn("\033P", out)
        self.assertIn("\u2580", out)


class CellSizeTest(unittest.TestCase):
    """Sixel 是像素级，格子尺寸猜错会让图和文字错位。"""

    def _px(self, **env):
        with mock.patch.dict(os.environ, dict(CLEAN, **env), clear=True):
            return nagisafetch.sixel_cell_px()

    def test_windows_terminal(self):
        self.assertEqual(self._px(WT_SESSION="8f3c"), (10, 20))

    def test_konsole(self):
        self.assertEqual(self._px(KONSOLE_VERSION="220400"), (8, 17))

    def test_other_terminals(self):
        self.assertEqual(self._px(TERM="xterm-256color"), (8, 16))


class SixelEncodeTest(unittest.TestCase):
    def test_dcs_header_and_terminator(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        path = pathlib.Path(tmp.name) / "logo.png"
        path.write_bytes(_png(16, 16))
        seq, rows, cols = nagisafetch.sixel_image_escape(str(path), width=20)
        self.assertTrue(seq.startswith("\033P9;1;"), seq[:20])
        self.assertTrue(seq.endswith("\033\\"))
        self.assertGreater(rows, 0)
        self.assertEqual(cols, 20)

    def test_raster_attributes_match_pixel_size(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        path = pathlib.Path(tmp.name) / "logo.png"
        path.write_bytes(_png(16, 16))
        seq, _, _ = nagisafetch.sixel_image_escape(str(path), width=20, px_per_col=10)
        head = seq.split("q", 1)[0]
        # \033P9;1;<w>;<h>q —— 宽 20 列 × 10 像素
        w = int(head.rsplit(";", 2)[1])
        h = int(head.rsplit(";", 1)[1])
        self.assertEqual(w, 200)
        self.assertEqual(h, 200)   # 正方形图，按比例


if __name__ == "__main__":
    unittest.main()
