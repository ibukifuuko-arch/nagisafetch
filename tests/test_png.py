import importlib.machinery
import importlib.util
import os
import pathlib
import random
import struct
import subprocess
import sys
import tempfile
import unittest
import zlib

ROOT = pathlib.Path(__file__).resolve().parents[1]
LOADER = importlib.machinery.SourceFileLoader("nagisafetch_module", str(ROOT / "nagisafetch"))
SPEC = importlib.util.spec_from_loader(LOADER.name, LOADER)
nagisafetch = importlib.util.module_from_spec(SPEC)
LOADER.exec_module(nagisafetch)
SCRIPT = ROOT / "nagisafetch"


def chunk(kind, payload):
    crc = zlib.crc32(kind + payload) & 0xffffffff
    return struct.pack(">I", len(payload)) + kind + payload + struct.pack(">I", crc)


def png(width, height, bit_depth, color_type, raw, corrupt_crc=False):
    ihdr = struct.pack(">IIBBBBB", width, height, bit_depth, color_type, 0, 0, 0)
    data = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", ihdr)
    data += chunk(b"IDAT", zlib.compress(raw))
    data += chunk(b"IEND", b"")
    if corrupt_crc:
        data = data[:29] + bytes([data[29] ^ 1]) + data[30:]
    return data


def paeth(a, b, c):
    p = a + b - c
    pa, pb, pc = abs(p - a), abs(p - b), abs(p - c)
    return a if pa <= pb and pa <= pc else (b if pb <= pc else c)


def filtered_png(width, height, bit_depth, color_type, lines, filters,
                 trns=None, plte=None):
    """按规范正向滤波再打包。lines 是每行原始扫描线，filters 是每行用的滤波类型。

    和被测的解码器各写一套，解码那边写错了这里才看得出来。
    """
    ch = {0: 1, 2: 3, 3: 1, 4: 2, 6: 4}[color_type]
    bpp = max(1, (ch * bit_depth + 7) // 8)
    raw, prev = bytearray(), bytes(len(lines[0]))
    for line, f in zip(lines, filters):
        raw.append(f)
        for i in range(len(line)):
            a = line[i - bpp] if i >= bpp else 0
            b = prev[i]
            c = prev[i - bpp] if i >= bpp else 0
            pred = (0, a, b, (a + b) >> 1, paeth(a, b, c))[f]
            raw.append((line[i] - pred) & 255)
        prev = line
    data = (b"\x89PNG\r\n\x1a\n"
            + chunk(b"IHDR", struct.pack(">IIBBBBB", width, height, bit_depth,
                                          color_type, 0, 0, 0)))
    if plte is not None:
        data += chunk(b"PLTE", plte)
    if trns is not None:
        data += chunk(b"tRNS", trns)
    return data + chunk(b"IDAT", zlib.compress(bytes(raw))) + chunk(b"IEND", b"")


class PngDecoderTests(unittest.TestCase):
    def test_decodes_rgba_png(self):
        decoded = nagisafetch._png_decode(png(1, 1, 8, 6, b"\x00\xff\x20\x10\xff"))
        self.assertEqual(decoded, (1, 1, [[(255, 32, 16, 255)]]))

    def test_grayscale_transparency_is_fully_transparent(self):
        ihdr = struct.pack(">IIBBBBB", 1, 1, 8, 0, 0, 0, 0)
        data = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", ihdr)
        data += chunk(b"tRNS", struct.pack(">H", 127))
        data += chunk(b"IDAT", zlib.compress(b"\x00\x7f"))
        data += chunk(b"IEND", b"")
        decoded = nagisafetch._png_decode(data)
        self.assertEqual(decoded[2][0][0], (127, 127, 127, 0))

    def test_rejects_bad_signature(self):
        self.assertIsNone(nagisafetch._png_decode(b"not a png"))

    def test_rejects_truncated_chunk(self):
        self.assertIsNone(nagisafetch._png_decode(b"\x89PNG\r\n\x1a\n\x00"))

    def test_rejects_bad_crc(self):
        data = png(1, 1, 8, 6, b"\x00\xff\x20\x10\xff", corrupt_crc=True)
        self.assertIsNone(nagisafetch._png_decode(data))

    def test_rejects_excessive_dimensions(self):
        ihdr = struct.pack(">IIBBBBB", 20001, 1, 8, 6, 0, 0, 0)
        data = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", ihdr)
        self.assertIsNone(nagisafetch._png_decode(data))

    def test_rejects_oversized_resize_target(self):
        with self.assertRaises(ValueError):
            nagisafetch._img_resize(1, 1, [[(0, 0, 0, 255)]], 2000, 2000)


class ImageRenderTests(unittest.TestCase):
    """图片渲染的集成路径：极端宽高比不能把解码层的异常冒到调用方。"""

    def _tall_png(self):
        # 1x1000 细长图：缩放目标曾算到 150 万像素而抛 ValueError，不能让异常冒出来。
        raw = b"".join(b"\x00\xff\x00\x00\xff" for _ in range(1000))
        data = png(1, 1000, 8, 6, raw)
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)  # 3.8 兼容：不用 3.11 才有的 enterContext
        path = pathlib.Path(tmp.name) / "tall.png"
        path.write_bytes(data)
        return str(path)

    def test_sixel_handles_tall_image_without_crash(self):
        path = self._tall_png()
        seq, rows, cols = nagisafetch.sixel_image_escape(path, width=40)
        self.assertIsNotNone(seq)
        self.assertGreater(rows, 0)
        self.assertGreater(cols, 0)


class FilterTests(unittest.TestCase):
    """五种滤波都要走到。之前的测试图全是滤波 0，去滤波写错了也测不出来。"""

    def _rgba(self, w, h, seed):
        rng = random.Random(seed)
        pixels = [[(rng.randrange(256), rng.randrange(256),
                    rng.randrange(256), rng.randrange(256)) for _ in range(w)]
                  for _ in range(h)]
        lines = [bytes(b for px in row for b in px) for row in pixels]
        return pixels, lines

    def test_all_five_filters_in_one_image(self):
        pixels, lines = self._rgba(7, 10, 1)
        filters = [0, 1, 2, 3, 4, 4, 3, 2, 1, 0]
        decoded = nagisafetch._png_decode(filtered_png(7, 10, 8, 6, lines, filters))
        self.assertEqual(decoded, (7, 10, pixels))

    def test_each_filter_alone(self):
        for f in range(5):
            with self.subTest(filter=f):
                pixels, lines = self._rgba(9, 6, 10 + f)
                decoded = nagisafetch._png_decode(filtered_png(9, 6, 8, 6, lines, [f] * 6))
                self.assertEqual(decoded[2], pixels)


class ColorTypeTests(unittest.TestCase):
    """8 位深的几种颜色类型。取像素是按通道切片的，tRNS 的透明判断一起盯着。"""

    def test_rgb_with_and_without_trns(self):
        line = bytes([10, 20, 30, 10, 20, 30, 200, 0, 0])
        plain = nagisafetch._png_decode(filtered_png(3, 1, 8, 2, [line], [0]))
        self.assertEqual(plain[2], [[(10, 20, 30, 255), (10, 20, 30, 255), (200, 0, 0, 255)]])
        keyed = nagisafetch._png_decode(
            filtered_png(3, 1, 8, 2, [line], [0], trns=struct.pack(">HHH", 10, 20, 30)))
        self.assertEqual(keyed[2], [[(10, 20, 30, 0), (10, 20, 30, 0), (200, 0, 0, 255)]])

    def test_gray_alpha(self):
        line = bytes([7, 0, 250, 255, 128, 64])
        decoded = nagisafetch._png_decode(filtered_png(3, 1, 8, 4, [line], [0]))
        self.assertEqual(decoded[2], [[(7, 7, 7, 0), (250, 250, 250, 255),
                                       (128, 128, 128, 64)]])

    def test_palette_trns_shorter_than_palette(self):
        # tRNS 比调色板短是合法的，后几号默认不透明
        plte = bytes([1, 2, 3, 4, 5, 6, 7, 8, 9])
        decoded = nagisafetch._png_decode(
            filtered_png(3, 1, 8, 3, [bytes([0, 1, 2])], [0], trns=b"\x00\x80", plte=plte))
        self.assertEqual(decoded[2], [[(1, 2, 3, 0), (4, 5, 6, 128), (7, 8, 9, 255)]])

    def test_palette_index_out_of_range_is_rejected(self):
        data = filtered_png(2, 1, 8, 3, [bytes([0, 2])], [0], plte=bytes([1, 2, 3, 4, 5, 6]))
        self.assertIsNone(nagisafetch._png_decode(data))


class LowBitDepthTests(unittest.TestCase):
    """低位深和 16 位走逐像素的慢路径，别让 8 位的切片取像素把它们带偏。"""

    def test_palette_4bit(self):
        # 5 个像素挤在 3 个字节里，末尾补零
        plte = bytes(range(15))
        decoded = nagisafetch._png_decode(
            filtered_png(5, 1, 4, 3, [bytes([0x01, 0x23, 0x40])], [0], plte=plte))
        self.assertEqual(decoded[2], [[(0, 1, 2, 255), (3, 4, 5, 255), (6, 7, 8, 255),
                                       (9, 10, 11, 255), (12, 13, 14, 255)]])

    def test_gray_2bit(self):
        # 2 位深放大到 0~255：0、85、170、255
        decoded = nagisafetch._png_decode(filtered_png(4, 1, 2, 0, [bytes([0b00011011])], [0]))
        self.assertEqual(decoded[2], [[(0, 0, 0, 255), (85, 85, 85, 255),
                                       (170, 170, 170, 255), (255, 255, 255, 255)]])

    def test_rgba_16bit(self):
        # 16 位是线性缩到 8 位，不是取高字节：0xff00 → 254，0x8080 → 128
        line = bytes([0xff, 0xff, 0x00, 0x00, 0x80, 0x80, 0xff, 0x00])
        decoded = nagisafetch._png_decode(filtered_png(1, 1, 16, 6, [line], [0]))
        self.assertEqual(decoded[2], [[(255, 0, 128, 254)]])


class ImageLimitTests(unittest.TestCase):
    """Sixel 要纯 Python 解码，超过 MAX_PIXELS 的图不收；kitty 只把路径交给终端，不设限。"""

    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.big = pathlib.Path(tmp.name, "big.png")
        # 1200x1200 = 144 万像素。全黑就行，压缩后没多大
        raw = b"".join(b"\x00" + bytes(4 * 1200) for _ in range(1200))
        self.big.write_bytes(png(1200, 1200, 8, 6, raw))

    def _run(self, proto, **extra):
        # 隔离用户配置，理由同 test_sixel.AutoProtocolTest
        env = dict(os.environ, HOME=str(self.big.parent), USERPROFILE=str(self.big.parent),
                   COLUMNS="120")
        env.pop("APPDATA", None)
        # 终端标识也摘掉：在 kitty 里跑时宿主的 KITTY_WINDOW_ID 会漏进子进程，
        # kitty 那条只是碰巧能过，CI 上没有这个变量就挂
        for key in ("KITTY_WINDOW_ID", "KITTY_LISTEN_ON", "TERM_PROGRAM", "TERM"):
            env.pop(key, None)
        env.update(extra)
        out = subprocess.run(
            [sys.executable, str(SCRIPT), "--logo-protocol", proto,
             "--logo-image", str(self.big)],
            capture_output=True, encoding="utf-8", errors="replace", env=env, timeout=60)
        self.assertEqual(out.returncode, 0, out.stderr[-300:])
        return out

    def test_sixel_rejects_oversize_with_a_clear_message(self):
        # 超限和「文件坏了」以前是同一句提示，1920x1080 的壁纸也被说成不是有效 PNG
        out = self._run("sixel")
        self.assertIn("1200x1200", out.stderr)
        self.assertIn("超过 Sixel 的上限", out.stderr)
        self.assertNotIn("PNG", out.stderr)
        self.assertNotIn("\033P", out.stdout, "超限的图不该硬画")

    def test_kitty_has_no_pixel_limit(self):
        out = self._run("kitty", KITTY_WINDOW_ID="1")
        self.assertNotIn("logo-image", out.stderr)
        self.assertIn("\033_G", out.stdout)


if __name__ == "__main__":
    unittest.main()
