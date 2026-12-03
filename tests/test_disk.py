"""Disk 字段的解析测试：多分区、去重、虚拟文件系统过滤。

1.0.7 之前这个字段写死只 statvfs("/")，分区装在 /home 或别处的机器
完全看不出另外几块盘的空间。
"""

import importlib.machinery
import importlib.util
import pathlib
import types
import unittest
from unittest import mock

ROOT = pathlib.Path(__file__).resolve().parents[1]
LOADER = importlib.machinery.SourceFileLoader("nagisafetch_disk", str(ROOT / "nagisafetch"))
SPEC = importlib.util.spec_from_loader(LOADER.name, LOADER)
nagisafetch = importlib.util.module_from_spec(SPEC)
LOADER.exec_module(nagisafetch)

# 覆盖几类真实情况：overlay 根、tmpfs、同一设备 bind mount、非白名单的 iso9660
MOUNTS_TEXT = """\
overlay / overlay rw,relatime 0 0
proc /proc proc rw 0 0
tmpfs /run tmpfs rw,nosuid 0 0
/dev/sda2 / ext4 rw 0 0
/dev/sda3 /home ext4 rw 0 0
/dev/sda1 /boot vfat rw 0 0
/dev/sda4 /mnt/data ext4 rw 0 0
/dev/sda3 /var/lib/bind ext4 rw 0 0
tank/data /mnt/zfs zfs rw 0 0
devtmpfs /dev devtmpfs rw 0 0
/dev/sr0 /media/cdrom iso9660 ro 0 0
"""

DEV = {"/": 1, "/home": 2, "/boot": 3, "/mnt/data": 4,
       "/var/lib/bind": 2, "/media/cdrom": 5, "/mnt/zfs": 6}
SIZE = {"/": 100, "/home": 50, "/boot": 1, "/mnt/data": 40,
        "/var/lib/bind": 50, "/media/cdrom": 1, "/mnt/zfs": 30}


def fake_stat(path):
    if path not in DEV:
        raise OSError(2, "No such file or directory")
    return types.SimpleNamespace(st_dev=DEV[path])


def fake_statvfs(path):
    blocks = SIZE.get(path, 1) * 1000
    return types.SimpleNamespace(f_blocks=blocks, f_frsize=1024,
                                 f_bfree=blocks // 2, f_bavail=blocks // 2)


class DiskTest(unittest.TestCase):
    def setUp(self):
        nagisafetch._DISK_SHOW_ALL = False
        fake_os = types.SimpleNamespace(stat=fake_stat, statvfs=fake_statvfs)
        self._patches = [
            mock.patch.object(nagisafetch, "os", fake_os),
            mock.patch.object(nagisafetch, "read_file",
                              side_effect=lambda p: MOUNTS_TEXT if "mounts" in p else ""),
            mock.patch.object(nagisafetch, "is_termux", return_value=False),
        ]
        for p in self._patches:
            p.start()

    def tearDown(self):
        for p in self._patches:
            p.stop()
        nagisafetch._DISK_SHOW_ALL = False

    def test_only_real_block_devices(self):
        self.assertEqual(nagisafetch.real_mounts(),
                         ["/", "/boot", "/home", "/mnt/data", "/mnt/zfs"])

    def test_bind_mount_deduped_by_device(self):
        # /var/lib/bind 和 /home 是同一个 /dev/sda3，只该留一处
        self.assertNotIn("/var/lib/bind", nagisafetch.real_mounts())

    def test_virtual_fs_skipped(self):
        mounts = nagisafetch.real_mounts()
        for junk in ("/proc", "/run", "/dev", "/media/cdrom"):
            self.assertNotIn(junk, mounts)

    def test_default_shows_only_root_and_home(self):
        rows, pct = nagisafetch.f_disk()
        self.assertIsNone(pct)
        self.assertEqual([r[0] for r in rows], ["Disk (/)", "Disk (/home)"])
        # 每行都带自己的占用率
        for _label, _val, p in rows:
            self.assertAlmostEqual(p, 50.0, places=1)

    def test_all_shows_every_partition(self):
        nagisafetch._DISK_SHOW_ALL = True
        rows, _ = nagisafetch.f_disk()
        self.assertEqual([r[0] for r in rows],
                         ["Disk (/)", "Disk (/boot)", "Disk (/home)",
                          "Disk (/mnt/data)", "Disk (/mnt/zfs)"])

    def test_root_sorts_first(self):
        rows, _ = nagisafetch.f_disk()
        self.assertEqual(rows[0][0], "Disk (/)")

    def test_zfs_dataset_not_dropped(self):
        # ZFS 的设备名是 pool/dataset，不以 /dev/ 开头，不能因此被过滤
        self.assertIn("/mnt/zfs", nagisafetch.real_mounts())

    def test_one_broken_mount_does_not_kill_the_field(self):
        # 单个分区 statvfs 失败（掉线、权限、刚被卸载）不能连累其他分区
        def flaky(path):
            if path == "/home":
                raise OSError(5, "Input/output error")
            return fake_statvfs(path)

        with mock.patch.object(nagisafetch.os, "statvfs", side_effect=flaky):
            rows, _ = nagisafetch.f_disk()
        self.assertEqual([r[0] for r in rows], ["Disk (/)"])


class MountEscapeTest(unittest.TestCase):
    """mounts(5) 用八进制转义表示特殊字符，不还原会把路径 stat 错。"""

    def test_octal_escapes(self):
        unescape = nagisafetch._unescape_mount
        self.assertEqual(unescape(r"/mnt/a\040b"), "/mnt/a b")
        self.assertEqual(unescape(r"/mnt/t\011x"), "/mnt/t\tx")
        self.assertEqual(unescape(r"/mnt/b\134x"), "/mnt/b\\x")

    def test_plain_path_untouched(self):
        self.assertEqual(nagisafetch._unescape_mount("/home"), "/home")


class DiskFallbackTest(unittest.TestCase):
    """没有真实块设备时（容器里 overlay 当根）不能把字段整个丢掉。"""

    def test_falls_back_to_slash(self):
        fake_os = types.SimpleNamespace(stat=fake_stat, statvfs=fake_statvfs)
        with mock.patch.object(nagisafetch, "os", fake_os), \
             mock.patch.object(nagisafetch, "read_file",
                               side_effect=lambda p: "overlay / overlay rw 0 0\n"), \
             mock.patch.object(nagisafetch, "is_termux", return_value=False):
            rows, _ = nagisafetch.f_disk()
        self.assertEqual([r[0] for r in rows], ["Disk (/)"])


if __name__ == "__main__":
    unittest.main()
