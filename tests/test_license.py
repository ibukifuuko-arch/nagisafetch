"""合规回归：第三方归属不能掉。

1.0.8 之前，ASCII 字符画来自 fastfetch（MIT），但 LICENSE 里只有项目自己的
版权行。MIT 要求分发时附带原版权声明与许可全文，缺了这条不是风格问题。
这里的用例保证 NOTICE 不会被误删、不会被改到失去关键内容。
"""

import pathlib
import re
import unittest

ROOT = pathlib.Path(__file__).resolve().parent.parent


class ThirdPartyNoticeTest(unittest.TestCase):
    def test_notice_exists_and_holds_fastfetch_copyright(self):
        notice = ROOT / "NOTICE"
        self.assertTrue(notice.is_file(), "NOTICE 缺失")
        text = notice.read_text(encoding="utf-8")
        self.assertIn("fastfetch", text)
        # MIT 的两行版权，少一行就不算完整归属
        self.assertIn("Copyright (c) 2021-2023 Linus Dierheimer", text)
        self.assertIn("Copyright (c) 2022-2026 Carter Li", text)

    def test_notice_contains_full_mit_text(self):
        text = (ROOT / "NOTICE").read_text(encoding="utf-8")
        for needle in ("MIT License",
                       "Permission is hereby granted, free of charge",
                       'THE SOFTWARE IS PROVIDED "AS IS"'):
            with self.subTest(needle=needle):
                self.assertIn(needle, text)

    def test_notice_holds_neofetch_copyright(self):
        # Windows 四色、arch、android 三幅和 neofetch 逐行相同，它的版权行同样少不得
        text = (ROOT / "NOTICE").read_text(encoding="utf-8")
        section = text[text.index("2. neofetch"):text.index("3. 配色方案")]
        for needle in ("Copyright (c) 2015-2021 Dylan Araps",
                       "Permission is hereby granted, free of charge",
                       'THE SOFTWARE IS PROVIDED "AS IS"'):
            with self.subTest(needle=needle):
                self.assertIn(needle, section)

    def test_license_is_plain_mit(self):
        # LICENSE 只留许可全文，指向 NOTICE 的话放 README，NOTICE 随包一起装。
        # GitHub 的许可证识别对多出来的段落很挑，带附加说明的时候仓库页显示的是 Other。
        text = (ROOT / "LICENSE").read_text(encoding="utf-8")
        self.assertTrue(text.rstrip().endswith("SOFTWARE."))
        self.assertNotIn("NOTICE", text)

    def test_pkgbuild_installs_notice(self):
        # fastfetch、neofetch 的声明都在 NOTICE 里，不装进包等于分发时没带
        text = (ROOT / "PKGBUILD").read_text(encoding="utf-8")
        self.assertIn("install -Dm644 NOTICE ", text)

    def test_readme_license_section_credits_fastfetch(self):
        text = (ROOT / "README.md").read_text(encoding="utf-8")
        tail = text[text.rindex("## License"):]
        self.assertIn("fastfetch", tail)
        self.assertIn("neofetch", tail)
        self.assertIn("NOTICE", tail)
        # 非官方声明：不能被清理掉
        self.assertIn("无关联", tail)

    def test_no_self_incriminating_wording(self):
        """"照抄"这种自述会被人当成承认复制表达，统一用"参照"。"""
        for name in ("nagisafetch", "README.md"):
            text = (ROOT / name).read_text(encoding="utf-8")
            for word in ("照抄", "照搬"):
                with self.subTest(file=name, word=word):
                    self.assertNotIn(word, text)


if __name__ == "__main__":
    unittest.main()
