"""Sixel 自动检测：终端标识 → 协议选择。

1.0.9 之前 sixel_ok() 是死函数，auto 只认 kitty/ansi，Windows Terminal 1.22
自带的 Sixel 永远走不到。这里锁住检测矩阵和 auto 的优先级顺序。
"""
import importlib.machinery
import importlib.util
import os
import pathlib
import re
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


def _png(w=8, h=8, color=(255, 64, 32, 255)):
    raw = b"".join(b"\x00" + bytes(color) * w for _ in range(h))
    ihdr = struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0)
    return (b"\x89PNG\r\n\x1a\n" + _chunk(b"IHDR", ihdr)
            + _chunk(b"IDAT", zlib.compress(raw)) + _chunk(b"IEND", b""))


def _png_gradient(w=16, h=32):
    """竖向渐变：每个 band 的颜色都不同，band 没推进时解码必然对不上。"""
    rows = []
    for y in range(h):
        c = (30 + y * 7 % 200, 40, 200 - y * 5 % 180, 255)
        rows.append(b"\x00" + bytes(c) * w)
    ihdr = struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0)
    return (b"\x89PNG\r\n\x1a\n" + _chunk(b"IHDR", ihdr)
            + _chunk(b"IDAT", zlib.compress(b"".join(rows))) + _chunk(b"IEND", b""))


def _decode_sixel(seq, w, h):
    """最小 sixel 解码器。只认 # ! $ - 和 0x3F..0x7E，够验证编码正确性。

    终端实际就是这么读的：$ 回到本 band 左边界，- 推进到下一条 6 像素带。
    """
    grid = [[-1] * w for _ in range(h)]
    body = seq[seq.index("q") + 1:-2]
    x = y = cur = i = 0
    while i < len(body):
        c = body[i]
        if c == "#":
            j = i + 1
            digits = ""
            while j < len(body) and body[j].isdigit():
                digits += body[j]
                j += 1
            cur = int(digits or 0)
            while j < len(body) and body[j] == ";":   # 跳过颜色定义
                j += 1
                while j < len(body) and (body[j].isdigit() or body[j] == ";"):
                    j += 1
            i = j
            continue
        if c == "!":
            j = i + 1
            digits = ""
            while j < len(body) and body[j].isdigit():
                digits += body[j]
                j += 1
            bits = ord(body[j]) - 0x3F
            for _ in range(int(digits or 1)):
                for dy in range(6):
                    if bits >> dy & 1 and y + dy < h and x < w:
                        grid[y + dy][x] = cur
                x += 1
            i = j + 1
            continue
        if c == "$":
            x = 0
            i += 1
            continue
        if c == "-":
            y += 6
            x = 0
            i += 1
            continue
        bits = ord(c) - 0x3F
        if 0 <= bits < 64:
            for dy in range(6):
                if bits >> dy & 1 and y + dy < h and x < w:
                    grid[y + dy][x] = cur
            x += 1
        i += 1
    return grid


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
    """auto 的优先级：kitty > sixel > 不画图（ansi 半块已移除）。"""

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
            capture_output=True, encoding="utf-8", env=env_full, timeout=60)
        self.assertEqual(out.returncode, 0, out.stderr[-400:])
        return out.stdout

    def test_windows_terminal_picks_sixel(self):
        self.assertIn("\033P", self._run(WT_SESSION="8f3c"))

    def test_konsole_picks_sixel(self):
        self.assertIn("\033P", self._run(KONSOLE_VERSION="220400", TERM="xterm-256color"))

    def test_unknown_terminal_skips_image(self):
        # 没有 kitty/sixel 就不画图：ANSI 半块已移除，退回字符 logo。
        out = self._run(TERM="xterm-256color")
        self.assertNotIn("\033P", out)
        self.assertNotIn("\u2580", out)

    def test_kitty_wins_over_sixel(self):
        out = self._run(KITTY_WINDOW_ID="1", TERM="xterm-kitty", WT_SESSION="8f3c")
        self.assertIn("\033_G", out)
        self.assertNotIn("\033P", out)

    def test_wezterm_and_ghostty_pick_kitty(self):
        # 两个都实现了 kitty 协议、不做 sixel，按 TERM_PROGRAM 认。
        # 故意混着 WT_SESSION：走 kitty 的话不能吐 Sixel 序列
        for name in ("WezTerm", "ghostty"):
            with self.subTest(terminal=name):
                out = self._run(TERM_PROGRAM=name, TERM="xterm-256color", WT_SESSION="8f3c")
                self.assertIn("\033_G", out)
                self.assertNotIn("\033P", out)

    def test_no_sixel_env_skips_image(self):
        out = self._run(WT_SESSION="8f3c", NAGISAFETCH_NO_SIXEL="1")
        self.assertNotIn("\033P", out)
        self.assertNotIn("\u2580", out)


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
    def _seq(self, data, **kw):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        path = pathlib.Path(tmp.name) / "logo.png"
        path.write_bytes(data)
        return nagisafetch.sixel_image_escape(str(path), **kw)

    def test_dcs_header_and_terminator(self):
        seq, rows, cols = self._seq(_png(16, 16), width=20)
        self.assertTrue(seq.startswith("\033P9;1q"), seq[:20])
        self.assertTrue(seq.endswith("\033\\"))
        self.assertGreater(rows, 0)
        self.assertEqual(cols, 20)

    def test_payload_has_no_bare_control_chars(self):
        # DCS 里出现 CR/BS 这类裸控制符，终端会当正文执行，轻则错位重则整段吐成乱码
        seq, _, _ = self._seq(_png_gradient(16, 32), width=20)
        body = seq[seq.index("q") + 1:-2]
        bad = {ord(c) for c in body if ord(c) < 0x20 or ord(c) == 0x7f}
        self.assertEqual(bad, set(), f"payload 含控制字符: {sorted(bad)}")

    def test_every_band_advances(self):
        # 少了 "-" 所有 band 会叠在第一条 6 像素带子上，整张图只剩一条彩线
        seq, _, _ = self._seq(_png_gradient(16, 32), width=20)
        body = seq[seq.index("q") + 1:-2]
        h = 200 * 32 // 16          # 20 列 × 10 像素 → 宽 200，等比高 400
        self.assertEqual(body.count("-"), (h + 5) // 6)

    def test_roundtrip_matches_quantized_pixels(self):
        """解码回来必须和量化后的像素逐点一致——这是"图能不能看"的硬指标。"""
        data = _png_gradient(16, 32)
        seq, _, _ = self._seq(data, width=20, px_per_col=10)
        w0, h0, raw = nagisafetch._png_decode(data)
        pw, ph = 200, 400
        px = nagisafetch._img_resize(w0, h0, raw, pw, ph)
        palette, idx = nagisafetch._img_quantize(pw, ph, px)
        got = _decode_sixel(seq, pw, ph)
        diff = sum(1 for y in range(ph) for x in range(pw) if got[y][x] != idx[y][x])
        self.assertEqual(diff, 0, f"{diff}/{pw * ph} 像素对不上")
        # 每条 band 都该有内容，否则说明推进丢了
        empty = [y for y in range(0, ph, 6) if all(v < 0 for v in got[y])]
        self.assertEqual(empty, [])

    def test_long_runs_are_split_at_255(self):
        # 行程上限 255，更长的要分段。700 列的平色图应该切成 255 + 255 + 190。
        # sixel_image_escape 会把宽度钳到 200 列，所以直接调编码器
        seq = nagisafetch._sixel_encode(700, 8, [[0] * 700 for _ in range(8)], [(0, 0, 0)])
        self.assertEqual([int(n) for n in re.findall(r"!(\d+)", seq)], [255, 255, 190] * 2)
        got = _decode_sixel("\033P9;1q" + seq + "\033\\", 700, 8)
        self.assertEqual({v for row in got for v in row}, {0})


if __name__ == "__main__":
    unittest.main()
