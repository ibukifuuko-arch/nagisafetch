"""文档里写死的数量要和代码对得上。

1.0.7 把 --help 里手写的名单改成从 LOGOS / PRESETS / THEMES 现算，
README 却还挂着「7 套主题、6 个 ASCII logo」——实际早就是 9 套、8 个。
数量写死在文档里迟早漂移，这条测试负责在漂移时变红。
"""

import importlib.machinery
import importlib.util
import pathlib
import re
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
LOADER = importlib.machinery.SourceFileLoader("nagisafetch_docs", str(ROOT / "nagisafetch"))
SPEC = importlib.util.spec_from_loader(LOADER.name, LOADER)
nagisafetch = importlib.util.module_from_spec(SPEC)
LOADER.exec_module(nagisafetch)

README = (ROOT / "README.md").read_text(encoding="utf-8")


def _count(pattern):
    m = re.search(pattern, README)
    if not m:
        raise AssertionError(f"README 里找不到「{pattern}」")
    return int(m.group(1))


class DocCountTest(unittest.TestCase):
    def test_field_count(self):
        self.assertEqual(_count(r"(\d+) 个字段"), len(nagisafetch.FIELDS))

    def test_theme_count(self):
        self.assertEqual(_count(r"(\d+) 套主题"), len(nagisafetch.THEMES))

    def test_logo_count(self):
        # arch-full 是 arch 的历史别名，不算独立 logo
        real = [k for k in nagisafetch.LOGOS if k != "arch-full"]
        self.assertEqual(_count(r"(\d+) 个 ASCII logo"), len(real))

    def test_preset_names_all_documented(self):
        for name in nagisafetch.PRESETS:
            with self.subTest(preset=name):
                self.assertIn(name, README)


if __name__ == "__main__":
    unittest.main()
