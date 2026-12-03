"""Windows 解析层的回归测试：ipconfig / netsh / tasklist 的文本解析。

这些函数只在 IS_WIN 分支定义，所以 Linux CI 会自动跳过。本地 Windows、
或在 wine 里跑 Windows 版 Python 时能真正执行（见 REVIEW 里的复现命令）。
用伪造的命令输出，不依赖真实网卡和进程。
"""

import importlib.machinery
import importlib.util
import os
import pathlib
import subprocess
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
LOADER = importlib.machinery.SourceFileLoader("nagisafetch_win", str(ROOT / "nagisafetch"))
SPEC = importlib.util.spec_from_loader(LOADER.name, LOADER)
nagisafetch = importlib.util.module_from_spec(SPEC)
LOADER.exec_module(nagisafetch)

IS_WIN = getattr(nagisafetch, "IS_WIN", False)


def fake_stdout(data):
    """返回一个假的 subprocess.run，stdout 是给定字节。"""
    def _run(*args, **kwargs):
        return subprocess.CompletedProcess(args, 0, data, b"")
    return _run


ZH_IPCONFIG = """\
Windows IP 配置

无线局域网适配器 WLAN:

   连接特定的 DNS 后缀 . . . . . . . :
   本地链接 IPv6 地址. . . . . . . . : fe80::1234:5678:9abc:def0%12
   IPv4 地址 . . . . . . . . . . . . : 192.168.1.100
   子网掩码  . . . . . . . . . . . . : 255.255.255.0
   默认网关. . . . . . . . . . . . . : 192.168.1.1

以太网适配器 以太网:

   IPv4 地址 . . . . . . . . . . . . : 10.0.0.5
   子网掩码  . . . . . . . . . . . . : 255.255.0.0

未知适配器 EasyTier:

   IPv4 地址 . . . . . . . . . . . . : 10.144.3.7
   子网掩码  . . . . . . . . . . . . : 255.255.0.0
"""

EN_IPCONFIG = """\
Windows IP Configuration

Wireless LAN adapter Wi-Fi:

   Connection-specific DNS Suffix  . :
   IPv6 Address. . . . . . . . . . . : 2408:8207:1234::1
   IPv4 Address. . . . . . . . . . . : 192.168.31.22
   Subnet Mask . . . . . . . . . . . : 255.255.255.0
   Default Gateway . . . . . . . . . : 192.168.31.1

Ethernet adapter Ethernet 2:

   IPv4 Address. . . . . . . . . . . : 169.254.10.20
   Subnet Mask . . . . . . . . . . . : 255.255.0.0

Unknown adapter TAP-Windows:

   IPv4 Address. . . . . . . . . . . : 10.8.0.6
   Subnet Mask . . . . . . . . . . . : 255.255.255.0
"""


@unittest.skipUnless(IS_WIN, "Windows 专属解析层")
class AdapterParseTests(unittest.TestCase):
    def setUp(self):
        self._orig_run = nagisafetch.subprocess.run
        nagisafetch._ifaces_cache = None

    def tearDown(self):
        nagisafetch.subprocess.run = self._orig_run
        nagisafetch._ifaces_cache = None

    def test_chinese_adapter_names_have_no_suffix_word(self):
        nagisafetch.subprocess.run = fake_stdout(ZH_IPCONFIG.encode("gbk"))
        got = dict(nagisafetch.win_adapters())
        self.assertEqual(got.get("WLAN"), "192.168.1.100/24")
        self.assertEqual(got.get("以太网"), "10.0.0.5/16")

    def test_english_adapter_names_have_no_adapter_prefix(self):
        nagisafetch.subprocess.run = fake_stdout(EN_IPCONFIG.encode("ascii"))
        got = dict(nagisafetch.win_adapters())
        self.assertEqual(got.get("Wi-Fi"), "192.168.31.22/24")
        self.assertEqual(got.get("TAP-Windows"), "10.8.0.6/24")

    def test_link_local_address_is_dropped(self):
        nagisafetch.subprocess.run = fake_stdout(EN_IPCONFIG.encode("ascii"))
        names = [n for n, _ in nagisafetch.win_adapters()]
        self.assertNotIn("Ethernet 2", names)

    def test_ipv6_line_does_not_pollute_ipv4(self):
        nagisafetch.subprocess.run = fake_stdout(ZH_IPCONFIG.encode("gbk"))
        got = dict(nagisafetch.win_adapters())
        self.assertEqual(got.get("WLAN"), "192.168.1.100/24")

    def test_unknown_adapter_prefix_stripped_but_vpn_kept(self):
        # 「未知适配器 EasyTier」是中文 ipconfig 对无描述虚拟网卡的叫法。
        # 前缀要剥掉（显示干净），剥完仍要能被 wf_vpn 认出来。
        nagisafetch.subprocess.run = fake_stdout(ZH_IPCONFIG.encode("gbk"))
        names = [n for n, _ in nagisafetch.win_adapters()]
        self.assertIn("EasyTier", names)
        self.assertNotIn("未知适配器 EasyTier", names)
        nagisafetch._ifaces_cache = None
        nagisafetch.subprocess.run = fake_stdout(ZH_IPCONFIG.encode("gbk"))
        val, _ = nagisafetch.wf_vpn()
        self.assertIn("10.144.3.7", val or "")
        nagisafetch._ifaces_cache = None

    def test_vpn_picks_tap_and_easytier(self):
        nagisafetch.subprocess.run = fake_stdout(ZH_IPCONFIG.encode("gbk"))
        val, _ = nagisafetch.wf_vpn()
        self.assertIn("10.144.3.7", val or "")
        nagisafetch._ifaces_cache = None
        nagisafetch.subprocess.run = fake_stdout(EN_IPCONFIG.encode("ascii"))
        val, _ = nagisafetch.wf_vpn()
        self.assertIn("10.8.0.6", val or "")

    def test_missing_ipconfig_degrades_to_empty(self):
        def boom(*a, **kw):
            raise FileNotFoundError("ipconfig")
        nagisafetch.subprocess.run = boom
        self.assertEqual(nagisafetch.win_adapters(), [])


@unittest.skipUnless(IS_WIN, "Windows 专属解析层")
class WifiAndProcessTests(unittest.TestCase):
    def setUp(self):
        self._orig_run = nagisafetch.subprocess.run

    def tearDown(self):
        nagisafetch.subprocess.run = self._orig_run

    def test_chinese_ssid(self):
        out = "接口名称 : WLAN\r\n状态 : 已连接\r\n    SSID                   : 我的WiFi-5G\r\n"
        nagisafetch.subprocess.run = fake_stdout(out.encode("gbk"))
        self.assertEqual(nagisafetch.wf_wifi(), ("我的WiFi-5G", None))

    def test_ssid_placeholder_is_none(self):
        nagisafetch.subprocess.run = fake_stdout(b"    SSID                   : <unknown>\r\n")
        self.assertEqual(nagisafetch.wf_wifi(), (None, None))

    def test_tasklist_counts_rows(self):
        out = ('"System Idle Process","0","Services","0","8 K"\r\n'
               '"System","4","Services","0","1,234 K"\r\n'
               '"cmd.exe","1234","Console","1","5,678 K"\r\n\r\n')
        nagisafetch.subprocess.run = fake_stdout(out.encode("ascii"))
        self.assertEqual(nagisafetch.win_proc_count(), 3)

    def test_tasklist_empty_output_is_none(self):
        nagisafetch.subprocess.run = fake_stdout(b"\r\n")
        self.assertIsNone(nagisafetch.win_proc_count())


def _records(sizes):
    """构造 PROCESSOR_RELATIONSHIP 序列：4B Relationship + 2B Size + 填充字节。"""
    buf = b""
    for size in sizes:
        buf += b"\x00\x00\x00\x00" + size.to_bytes(2, "little") + b"\x00" * (size - 6)
    return buf


class CoreRecordTests(unittest.TestCase):
    """count_core_records 是纯字节解析，任何平台都能测。

    这组用例正对着「无超线程 CPU 核数腰斩」那个 bug：6 条记录必须数成 6，
    而不是旧公式的 6 // 2 = 3。有了它，验核数不再需要 6C6T 真机。
    """

    def test_six_records_is_six_cores(self):
        buf = _records([48] * 6)
        self.assertEqual(nagisafetch.count_core_records(buf, len(buf)), 6)

    def test_five_records_is_five_cores(self):
        buf = _records([48] * 5)
        self.assertEqual(nagisafetch.count_core_records(buf, len(buf)), 5)

    def test_single_record(self):
        buf = _records([48])
        self.assertEqual(nagisafetch.count_core_records(buf, len(buf)), 1)

    def test_zero_size_stops_instead_of_looping(self):
        # size=0 时若继续步进会死循环
        self.assertEqual(nagisafetch.count_core_records(b"\x00" * 8, 8), 0)

    def test_size_beyond_buffer_stops(self):
        self.assertEqual(nagisafetch.count_core_records(b"\x00\x00\x00\x00\xff\x00", 6), 0)

    def test_truncated_header_stops(self):
        self.assertEqual(nagisafetch.count_core_records(b"\x00\x00\x00", 3), 0)


@unittest.skipUnless(IS_WIN, "Windows 专属解析层")
class CpuCoreTests(unittest.TestCase):
    def test_core_count_not_greater_than_threads(self):
        cores = nagisafetch.win_core_count()
        threads = nagisafetch.os.cpu_count() or 1
        self.assertGreaterEqual(cores, 0)
        self.assertLessEqual(cores, threads)

    def test_cpu_field_never_reports_more_cores_than_threads(self):
        val, _ = nagisafetch.wf_cpu()
        self.assertTrue(val)
        self.assertNotIn("(0c/", val)


@unittest.skipUnless(IS_WIN, "Windows 专属解析层")
class ShellTests(unittest.TestCase):
    """wf_shell 只能靠环境变量推断：终端 != shell。

    回归用例见 test_wt_session_does_not_override_shell —— 旧实现里
    WT_SESSION 一出现就返回 Windows Terminal，Shell 和 Terminal 永远同值。
    """

    KEYS = ("PSModulePath", "POWERSHELL_DISTRIBUTION_CHANNEL", "ComSpec", "WT_SESSION")

    def setUp(self):
        self._saved = {k: os.environ.get(k) for k in self.KEYS}
        for k in self.KEYS:
            os.environ.pop(k, None)

    def tearDown(self):
        for k in self.KEYS:
            os.environ.pop(k, None)
        for k, v in self._saved.items():
            if v is not None:
                os.environ[k] = v

    def test_powershell_5_1(self):
        os.environ["PSModulePath"] = (
            r"C:\Windows\system32\WindowsPowerShell\v1.0\Modules;"
            r"C:\Program Files\WindowsPowerShell\Modules"
        )
        self.assertEqual(nagisafetch.wf_shell(), ("Windows PowerShell", None))

    def test_powershell_7_by_module_path(self):
        os.environ["PSModulePath"] = (
            r"C:\Users\me\Documents\PowerShell\Modules;"
            r"C:\Program Files\PowerShell\7\Modules"
        )
        self.assertEqual(nagisafetch.wf_shell(), ("pwsh", None))

    def test_powershell_7_by_distribution_channel(self):
        # PS7 MSI 安装会设这个；PS 5.1 没有
        os.environ["POWERSHELL_DISTRIBUTION_CHANNEL"] = "MSI:Windows_x64"
        self.assertEqual(nagisafetch.wf_shell(), ("pwsh", None))

    def test_cmd_when_no_powershell(self):
        os.environ["ComSpec"] = r"C:\Windows\system32\cmd.exe"
        self.assertEqual(nagisafetch.wf_shell(), ("cmd.exe", None))

    def test_wt_session_does_not_override_shell(self):
        # 在 Windows Terminal 里跑 PS 5.1，Shell 必须是 PowerShell 而不是终端名
        os.environ["WT_SESSION"] = "1f8e2c44-0000-0000-0000-000000000000"
        os.environ["PSModulePath"] = r"C:\Windows\system32\WindowsPowerShell\v1.0\Modules"
        self.assertEqual(nagisafetch.wf_shell()[0], "Windows PowerShell")


@unittest.skipUnless(IS_WIN, "Windows 专属解析层")
class DiskTest(unittest.TestCase):
    """多盘符：写死 SystemDrive 会让 D:/E: 整块消失。"""

    def setUp(self):
        self._orig = (nagisafetch.win_drives, nagisafetch.shutil.disk_usage,
                      nagisafetch._DISK_SHOW_ALL, os.environ.get("SystemDrive"))
        os.environ["SystemDrive"] = "C:"
        nagisafetch.win_drives = lambda: ["C", "D", "E"]

        class Usage:
            def __init__(self, total_gib, used_gib):
                self.total = int(total_gib * 2**30)
                self.used = int(used_gib * 2**30)
                self.free = self.total - self.used

        sizes = {"C": Usage(100, 80), "D": Usage(500, 250)}

        def fake_usage(path):
            letter = path[0]
            if letter not in sizes:      # E: 模拟未就绪的盘
                raise OSError("device not ready")
            return sizes[letter]

        nagisafetch.shutil.disk_usage = fake_usage

    def tearDown(self):
        drives, usage, show_all, sd = self._orig
        nagisafetch.win_drives = drives
        nagisafetch.shutil.disk_usage = usage
        nagisafetch._DISK_SHOW_ALL = show_all
        if sd is None:
            os.environ.pop("SystemDrive", None)
        else:
            os.environ["SystemDrive"] = sd

    def test_default_shows_only_system_drive(self):
        nagisafetch._DISK_SHOW_ALL = False
        rows, _ = nagisafetch.wf_disk()
        self.assertEqual([r[0] for r in rows], ["Disk (C)"])

    def test_all_lists_every_readable_drive(self):
        nagisafetch._DISK_SHOW_ALL = True
        rows, _ = nagisafetch.wf_disk()
        # E: 读不到，跳过但不拖垮整块字段
        self.assertEqual([r[0] for r in rows], ["Disk (C)", "Disk (D)"])
        self.assertIn("80%", rows[0][1])
        self.assertIn("50%", rows[1][1])


if __name__ == "__main__":
    unittest.main()
