"""主题配色：分组色必须覆盖预设里出现的每一个组，否则某些组会掉回单色。"""
import importlib.machinery
import importlib.util
import pathlib
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
LOADER = importlib.machinery.SourceFileLoader("nagisafetch_theme", str(ROOT / "nagisafetch"))
SPEC = importlib.util.spec_from_loader(LOADER.name, LOADER)
nagisafetch = importlib.util.module_from_spec(SPEC)
LOADER.exec_module(nagisafetch)


def _groups_of(preset):
    """预设里出现的所有组名（含兼容用的 system/network）。"""
    groups = nagisafetch.PRESETS[preset].get("groups", [])
    if isinstance(groups, dict):          # grouped 风格：{组名: [字段...]}
        return set(groups)
    return {item[0] for item in groups if isinstance(item, (list, tuple))}


class GroupThemeTest(unittest.TestCase):
    def test_every_group_colored(self):
        # sora / all 预设用到了 hardware/software/desktop/time/system/network
        needed = set()
        for preset in ("sora", "all", "default"):
            needed |= _groups_of(preset)
        for theme in ("sora", "nagisa", "dango"):
            missing = needed - set(nagisafetch.GROUP_THEMES[theme])
            with self.subTest(theme=theme):
                self.assertEqual(missing, set(), f"{theme} 缺组色: {missing}")

    def test_dango_has_three_distinct_colors(self):
        colors = set(nagisafetch.GROUP_THEMES["dango"].values())
        self.assertGreaterEqual(len(colors), 3, f"dango 只有 {len(colors)} 种颜色")

    def test_dango_no_longer_aliases_nagisa(self):
        # 1.1.0 之前 dango 就是 nagisa 的深红别名，两套主题长得一模一样
        self.assertNotEqual(nagisafetch.GROUP_THEMES["dango"],
                            nagisafetch.GROUP_THEMES["nagisa"])

    def test_dango_accent_is_pink(self):
        self.assertEqual(nagisafetch.THEMES["dango"], (247, 182, 194))

    def test_colors_are_rgb_tuples(self):
        for theme, mapping in nagisafetch.GROUP_THEMES.items():
            for group, rgb in mapping.items():
                with self.subTest(theme=theme, group=group):
                    self.assertEqual(len(rgb), 3)
                    self.assertTrue(all(0 <= v <= 255 for v in rgb))


if __name__ == "__main__":
    unittest.main()
