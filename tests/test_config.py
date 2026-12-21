"""-c 接 JSON 配置文件时的几个坑：

- 只写 fields 不写 style：以前 grouped 只认 groups，fields 被静默忽略，
  输出看着正常，配置却一点没生效
- 字段名写错（kernel 而不是 kern）：以前直接跳过，命令行的 --field 却会警告
- 路径写错、JSON 写坏：以前只警告一声就按 default 渲染，退出码还是 0
"""

import os
import pathlib
import subprocess
import sys
import tempfile
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
SCRIPT = ROOT / "nagisafetch"


class ConfigFileTest(unittest.TestCase):
    def _run(self, config):
        # 隔离用户配置，理由同 test_bars.BarsCliTest
        with tempfile.TemporaryDirectory(prefix="nf-config-") as home:
            env = dict(os.environ, HOME=home, USERPROFILE=home, COLUMNS="110")
            env.pop("APPDATA", None)
            cfg = pathlib.Path(home, "cfg.json")
            if config is not None:
                cfg.write_text(config, encoding="utf-8")
            return subprocess.run(
                [sys.executable, str(SCRIPT), "--no-color", "-c", str(cfg)],
                capture_output=True, encoding="utf-8", errors="replace",
                env=env, timeout=60)

    def test_fields_without_style_renders_classic(self):
        out = self._run('{"fields": ["kern", "cpu"]}')
        self.assertEqual(out.returncode, 0, out.stderr[-300:])
        self.assertIn("Kernel:", out.stdout)
        self.assertIn("CPU:", out.stdout)
        self.assertNotIn("Memory:", out.stdout, "配置里没要 Memory")
        self.assertNotIn("✦", out.stdout, "classic 风格没有分组标题")

    def test_unknown_field_name_warns(self):
        # 字段的键是 kern，不是 kernel。写错的名字以前直接跳过，和 --field 的处理对不上
        out = self._run('{"fields": ["kernel", "cpu"]}')
        self.assertEqual(out.returncode, 0, out.stderr[-300:])
        self.assertIn("unknown field(s) in config: kernel", out.stderr)
        self.assertIn("CPU:", out.stdout)

    def test_explicit_grouped_style_still_wins(self):
        out = self._run('{"style": "grouped", "fields": ["kernel", "cpu"]}')
        self.assertEqual(out.returncode, 0, out.stderr[-300:])
        self.assertIn("✦", out.stdout)


    def test_invalid_config_types_exit_cleanly(self):
        for config, message in (('{"fields": null}', "fields must be an array"),
                                ('{"groups": ["cpu"]}', "groups must be an object"),
                                ('{"style": "rainbow"}', "style must be grouped or classic"),
                                ('{"groups": {"hardware": [1]} }', "groups.hardware must be an array")):
            with self.subTest(config=config):
                out = self._run(config)
                self.assertNotEqual(out.returncode, 0)
                self.assertIn(message, out.stderr)
                self.assertNotIn("Traceback", out.stderr)

    def test_broken_json_exits(self):
        out = self._run('{"fields": [')
        self.assertNotEqual(out.returncode, 0)
        self.assertIn("config error", out.stderr)

    def test_missing_file_exits(self):
        out = self._run(None)
        self.assertNotEqual(out.returncode, 0)
        self.assertIn("config not found", out.stderr)
        self.assertNotIn("✦", out.stderr)


if __name__ == "__main__":
    unittest.main()
