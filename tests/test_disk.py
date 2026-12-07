"""Disk 字段的解析测试：多分区、去重、虚拟文件系统过滤。

1.0.7 之前这个字段写死只 statvfs("/")，分区装在 /home 或别处的机器
完全看不出另外几块盘的空间。
"""

import importlib.machinery
import importlib.util
import os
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
        fake_os = types.SimpleNamespace(stat=fake_stat, statvfs=fake_statvfs,
                                        path=os.path, readlink=os.readlink)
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
        fake_os = types.SimpleNamespace(stat=fake_stat, statvfs=fake_statvfs,
                                        path=os.path, readlink=os.readlink)
        with mock.patch.object(nagisafetch, "os", fake_os), \
             mock.patch.object(nagisafetch, "read_file",
                               side_effect=lambda p: "overlay / overlay rw 0 0\n"), \
             mock.patch.object(nagisafetch, "is_termux", return_value=False):
            rows, _ = nagisafetch.f_disk()
        self.assertEqual([r[0] for r in rows], ["Disk (/)"])


# Android/chroot 的挂载表：apex 和动态分区各是独立 dm 设备，
# / 是 bind mount（dev 不是 /dev/ 开头），只剩 /opt 和 /data 是真盘
ANDROID_MOUNTS = """\
/dev/block/dm-10 /apex/com.android.runtime ext4 ro 0 0
/dev/block/dm-11 /apex/com.android.media ext4 ro 0 0
/dev/block/dm-12 /system ext4 ro 0 0
/dev/block/dm-13 /vendor ext4 ro 0 0
/dev/block/dm-14 /product ext4 ro 0 0
/dev/block/dm-55 /opt f2fs rw 0 0
/dev/block/dm-56 /data f2fs rw 0 0
/dev/block/dm-60 /data/local/linux/ubuntu ext4 rw 0 0
/dev/block/dm-61 /data/local/linux/ubuntu/home ext4 rw 0 0
"""

ANDROID_DEV = {"/apex/com.android.runtime": 10, "/apex/com.android.media": 11,
               "/system": 12, "/vendor": 13, "/product": 14,
               "/opt": 55, "/data": 56, "/": 55,
               "/data/local/linux/ubuntu": 60,
               "/data/local/linux/ubuntu/home": 61}
ANDROID_SIZE = {"/opt": 200, "/data": 100, "/": 200}


class AndroidMountsTest(unittest.TestCase):
    def _run(self, dev, show_all, mounts_text=ANDROID_MOUNTS,
             android=True, chroot=False):
        def stat(path):
            if path not in dev:
                raise OSError(2, "No such file or directory")
            return types.SimpleNamespace(st_dev=dev[path])

        def statvfs(path):
            blocks = ANDROID_SIZE.get(path, 1) * 1000
            return types.SimpleNamespace(f_blocks=blocks, f_frsize=1024,
                                         f_bfree=blocks // 2,
                                         f_bavail=blocks // 2)

        fake_os = types.SimpleNamespace(stat=stat, statvfs=statvfs,
                                        path=os.path, readlink=os.readlink)
        with mock.patch.object(nagisafetch, "os", fake_os), \
             mock.patch.object(nagisafetch, "read_file",
                               side_effect=lambda p: mounts_text), \
             mock.patch.object(nagisafetch, "is_termux", return_value=False), \
             mock.patch.object(nagisafetch, "is_android", return_value=android), \
             mock.patch.object(nagisafetch, "is_chroot", return_value=chroot), \
             mock.patch.object(nagisafetch, "_DISK_SHOW_ALL", show_all):
            mounts = nagisafetch.real_mounts()
            rows, _ = nagisafetch.f_disk()
        return mounts, rows

    def test_android_pseudo_mounts_filtered(self):
        mounts, _ = self._run(ANDROID_DEV, show_all=True)
        self.assertEqual(mounts, ["/data", "/opt"])

    def test_root_same_device_as_opt_not_duplicated(self):
        # chroot 里 / 和 /opt 同在 dm-55 上，补 / 会出现两行一样的盘
        _, rows = self._run(ANDROID_DEV, show_all=True)
        self.assertEqual([r[0] for r in rows],
                         ["Disk (/data)", "Disk (/opt)"])

    def test_root_filled_when_on_other_device(self):
        # chroot 里 / 的设备和列表里任何挂载点都不同 → 把 / 补回来并排第一
        dev = dict(ANDROID_DEV)
        dev["/"] = 99
        _, rows = self._run(dev, show_all=True, chroot=True)
        self.assertEqual([r[0] for r in rows],
                         ["Disk (/)", "Disk (/data)", "Disk (/opt)"])

    def test_host_root_partition_dropped(self):
        # 宿主 Android 的 / 是只读系统分区（常年 100%），去掉，只看 /data
        mounts_text = ("/dev/block/dm-1 / ext4 ro 0 0\n"
                       "/dev/block/dm-56 /data f2fs rw 0 0\n")
        dev = {"/": 1, "/data": 56}
        _, rows = self._run(dev, show_all=True, mounts_text=mounts_text,
                            android=True, chroot=False)
        self.assertEqual([r[0] for r in rows], ["Disk (/data)"])


class AndroidPseudoTest(unittest.TestCase):
    """apex 的三种藏身之处都要认得出，真目录不能误伤。"""

    def test_apex_variants(self):
        pseudo = nagisafetch._is_android_pseudo
        for mnt in ("/apex/com.android.runtime",
                    "/bootstrap-apex/com.android.i18n",
                    "/data/local/linux/ubuntu/apex/com.android.adbd",
                    "/data/local/linux/ubuntu/apex",
                    "/system", "/vendor/etc", "/product", "/odm_dlkm"):
            self.assertTrue(pseudo(mnt), mnt)

    def test_real_dirs_untouched(self):
        pseudo = nagisafetch._is_android_pseudo
        for mnt in ("/", "/home", "/data", "/opt",
                    "/data/apexdata", "/mnt/apex2"):
            self.assertFalse(pseudo(mnt), mnt)

    def test_chroot_rootfs_filtered(self):
        # 宿主视角下 chroot 的根和它内部的挂载是别的系统的盘
        is_rootfs = nagisafetch._is_chroot_rootfs
        for mnt in ("/data/local/linux", "/data/local/linux/ubuntu",
                    "/data/local/linux/ubuntu/home",
                    "/data/local/chroot/debian"):
            self.assertTrue(is_rootfs(mnt), mnt)
        for mnt in ("/data", "/data/local", "/data/linux",
                    "/data/local/linux2", "/opt"):
            self.assertFalse(is_rootfs(mnt), mnt)


class TermuxDiskTest(unittest.TestCase):
    """Termux 分支看 /data；/data 读不到退回 $HOME。"""

    HOME = "/data/data/com.termux/files/home"

    def _run(self, broken=()):
        def statvfs(path):
            if path in broken:
                raise OSError(13, "Permission denied")
            blocks = 100 * 1000
            return types.SimpleNamespace(f_blocks=blocks, f_frsize=1024,
                                         f_bfree=blocks // 2,
                                         f_bavail=blocks // 2)

        fake_os = types.SimpleNamespace(
            statvfs=statvfs, environ={"HOME": self.HOME})
        with mock.patch.object(nagisafetch, "os", fake_os), \
             mock.patch.object(nagisafetch, "is_termux", return_value=True):
            rows, _ = nagisafetch.f_disk()
        return rows

    def test_shows_data_partition(self):
        rows = self._run()
        self.assertEqual([r[0] for r in rows], ["Disk (/data)"])

    def test_falls_back_to_home(self):
        rows = self._run(broken=("/data",))
        self.assertEqual([r[0] for r in rows], ["Disk (~)"])


if __name__ == "__main__":
    unittest.main()
