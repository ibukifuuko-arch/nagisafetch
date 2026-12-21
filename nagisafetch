#!/usr/bin/env python3
"""nagisafetch — 零依赖、可换主题的系统信息小工具。

纯 Python 标准库实现，自动检测 WM / rice，不写死任何发行版或桌面名。
设计参照 fastfetch 的预设机制：-c PRESET 加载配置，-c all 列出全部字段。

Usage:
  nagisafetch [-c PRESET] [--theme NAME] [--logo NAME|off] [--no-color]
              [--style grouped|classic] [--bars on|off] [--field KEY ...]
              [--logo-position auto|left|top] [--title TITLE]
              [--logo-image PNG] [--logo-protocol auto|kitty|sixel]
              [--list-presets] [--list-themes] [--list-fields] [--list-logos]

  --logo-position auto 按终端宽度自适应：窄终端把 logo 挪到顶部，宽终端并排（默认）
  --logo-protocol      图片协议：auto 自动选（kitty > sixel）；都不可用则只画字符 logo
                       sixel 需 Windows Terminal 1.22+ / Konsole 22.04+；
                       kitty 需 kitty / WezTerm / Ghostty

Presets:
  default   常用字段（默认）
  all       全部已实现字段（fastfetch -c all 风格，检测不到的自动跳过）
  minimal   只留最核心几行
  sora      四组布局（硬件/软件/桌面/时间），配 --theme sora 出四色主题

Themes:
  单色: arch / nord / dracula / gruvbox / kanagawa / rose
  分组: sora（硬件绿·软件黄·桌面蓝·时间品红，来自 s0raLin/fastfetch-config）
  Clannad: nagisa（浅粉单色） / dango（三色团子：抹茶绿·樱粉·米白，时间组豆沙红）
"""

__version__ = "1.1.3"

import argparse
import base64
import json
import ipaddress
import os
import platform
import re
import shutil
import socket
import subprocess
import struct
import sys
import time
import traceback
import unicodedata
import zlib
from collections import Counter
from pathlib import Path

# --------------------------------------------------------------------------
# 平台标志
# --------------------------------------------------------------------------
IS_WIN = platform.system() == "Windows"

# NAGISAFETCH_DEBUG=1：字段函数抛的异常打到 stderr。平时一律吞掉、跳过该字段，
# 和「检测不到」长得一模一样，排查时无从下手。
DEBUG = bool(os.environ.get("NAGISAFETCH_DEBUG"))

# --------------------------------------------------------------------------
# ANSI 颜色工具
# --------------------------------------------------------------------------

class Palette:
    """把 24 位 RGB 转成 ANSI 真彩转义序列。"""

    def __init__(self, accent=(88, 210, 255), group_colors=None):
        self.accent = accent
        self.group_colors = group_colors or {}
        self.reset = "\033[0m"
        self.bold = "\033[1m"
        self.dim = "\033[2m"

    def rgb(self, r, g, b, text, bold=False):
        return f"\033[{1 if bold else 0};38;2;{r};{g};{b}m{text}{self.reset}"

    def key(self, text):
        r, g, b = self.accent
        return self.rgb(r, g, b, text, bold=True)

    def group_key(self, gname, text):
        """按分组取色；某组没配色时回退到 accent。"""
        r, g, b = self.group_colors.get(gname, self.accent)
        return self.rgb(r, g, b, text, bold=True)

    def val(self, text):
        return text

    def logo(self, text):
        """logo 跟着主题走：整块用 accent 色。"""
        r, g, b = self.accent
        return self.rgb(r, g, b, text)

    def logo_line(self, text, color_row=None):
        """带颜色层的 logo 行：按 color_row 逐格上色；无颜色层时退回 accent 整块。"""
        if not color_row:
            return self.logo(text)
        out = []
        for i, ch in enumerate(text):
            key = color_row[i] if i < len(color_row) else " "
            if ch == " " or key == " " or key not in WINDOWS_LOGO_RGB:
                out.append(ch)
            else:
                r, g, b = WINDOWS_LOGO_RGB[key]
                out.append(self.rgb(r, g, b, ch))
        return "".join(out)

    def sep(self, text=": "):
        return self.dim + text + self.reset

    def bar(self, pct, width=10, with_pct=True):
        """彩色进度条：低绿、中黄、高红。

        with_pct=False 时只给条本身——叠加在字段值后面时用，避免百分比出现两次。
        """
        filled = int(round(pct / 100 * width))
        filled = max(0, min(width, filled))
        if pct < 50:
            r, g, b = 114, 209, 114
        elif pct < 80:
            r, g, b = 249, 196, 86
        else:
            r, g, b = 240, 113, 113
        done = self.rgb(r, g, b, "█" * filled)
        rest = self.dim + "░" * (width - filled) + self.reset
        body = f"{done}{rest}"
        return f"{body} {pct:.0f}%" if with_pct else body

# --------------------------------------------------------------------------
# 通用工具
# --------------------------------------------------------------------------

def run(cmd, timeout=3):
    """执行命令，返回 stdout 全文；失败返回空串。"""
    try:
        out = subprocess.run(
            cmd, shell=isinstance(cmd, str), capture_output=True,
            text=True, encoding="utf-8", errors="replace", timeout=timeout,
        )
        return out.stdout.strip()
    except Exception:
        return ""

def read_file(path):
    try:
        return Path(os.path.expanduser(path)).read_text(encoding="utf-8", errors="replace").strip()
    except Exception:
        return ""

def human_bytes(num):
    for unit in ("B", "KiB", "MiB", "GiB", "TiB"):
        if abs(num) < 1024:
            return f"{num:.1f} {unit}"
        num /= 1024
    return f"{num:.1f} PiB"

ANSI_RE = re.compile(r"\x1b\[[0-9;]*m")

def char_width(ch):
    """单个字符占几列。CJK/全角算 2，组合符算 0，其余 1。"""
    if unicodedata.combining(ch):
        return 0
    return 2 if unicodedata.east_asian_width(ch) in ("W", "F") else 1

def visible_len(s):
    """去掉 ANSI 转义后占用的终端列数（不是码点数）。"""
    return sum(char_width(ch) for ch in ANSI_RE.sub("", s))

def trim_visible(s, maxw):
    """按终端列宽截断字符串（保留 ANSI 颜色），超出用 … 收尾。
    中文按两列算，否则 60 列的终端里一行 51 个汉字会被判成 51 列而直接回绕。"""
    if maxw <= 0:
        return ""
    if visible_len(s) <= maxw:
        return s
    out, i, vis, limit = [], 0, 0, maxw - 1
    while i < len(s):
        m = ANSI_RE.match(s, i)
        if m:
            out.append(m.group(0))
            i = m.end()
            continue
        w = char_width(s[i])
        if vis + w > limit:
            break
        out.append(s[i])
        vis += w
        i += 1
    out.append("…" + pal_reset_cache)
    return "".join(out)

def split_args(text):
    """切分默认参数文件（shell 风格）：认单双引号，反斜杠按字面处理。

    不能用 shlex.split：它默认 POSIX 模式，会把 C:\\Users\\me\\a.png 的
    反斜杠当转义符吃掉，Windows 用户照 README 写路径就静默失效。
    双引号内只有 \\" 和 \\\\ 是转义，其余反斜杠原样保留，所以路径不用改写法。
    """
    args, cur, quote, started = [], [], None, False
    i, n = 0, len(text)
    while i < n:
        ch = text[i]
        if quote == "'":
            if ch == "'":
                quote = None
            else:
                cur.append(ch)
        elif quote == '"':
            if ch == '"':
                quote = None
            elif ch == "\\" and i + 1 < n and text[i + 1] in '"\\':
                cur.append(text[i + 1])
                i += 1
            else:
                cur.append(ch)
        elif ch in "\"'":
            quote, started = ch, True
        elif ch.isspace():
            if started:
                args.append("".join(cur))
                cur, started = [], False
        elif ch == "#" and not started:
            while i < n and text[i] != "\n":
                i += 1
            continue
        else:
            cur.append(ch)
            started = True
        i += 1
    if started:
        args.append("".join(cur))
    return args

# 由 main 注入当前调色板的 reset 序列（no-color 下为空串）
pal_reset_cache = ""

def is_termux():
    """是否运行在 Termux（Android 用户空间）。
    只信环境变量特征（PREFIX/HOME/TMUX 里的 com.termux 路径），
    不靠单一绝对路径——普通 Linux 上该路径可能被误建导致误判。
    """
    signals = (
        os.environ.get("PREFIX", ""),
        os.environ.get("HOME", ""),
        os.environ.get("TERMUX_VERSION", ""),
        os.environ.get("XDG_RUNTIME_DIR", ""),
    )
    return any("com.termux" in s for s in signals) or bool(os.environ.get("TERMUX_VERSION"))

def is_android():
    """Android 环境（含 chroot / proot，不只是 Termux）：/system/build.prop 在即算。
    普通 Linux 开发板也有 device-tree，所以不拿它当 Android 证据。"""
    return os.path.exists("/system/build.prop")


def is_chroot():
    """chroot 里 PID 1 的根和自己的根不是同一个。"""
    try:
        return os.readlink("/proc/1/root") != os.readlink("/proc/self/root")
    except Exception:
        return False


def getprop(key):
    """读 Android 系统属性（getprop），失败返回空串。"""
    for exe in ("/system/bin/getprop", "getprop"):
        if shutil.which(exe) or os.path.isfile(exe):
            v = run([exe, key], timeout=2)
            if v:
                return v
    return ""


def count_core_records(raw, length):
    """数 PROCESSOR_RELATIONSHIP 记录条数，即物理核数。

    每条记录头部：4 字节 Relationship + 2 字节 Size，之后才是处理器位图，
    按 Size 步进即可。纯字节解析，不碰 ctypes，所以任意平台都能测——
    win_core_count() 只负责把这块 buffer 拿回来。
    """
    n, off = 0, 0
    while off + 6 <= length:
        size = int.from_bytes(raw[off + 4:off + 6], "little")
        if size < 6 or off + size > length:
            break
        n += 1
        off += size
    return n


# --------------------------------------------------------------------------
# Windows 适配层：纯标准库（ctypes / winreg / 轻量系统命令），零第三方依赖、不冷启 PowerShell。
# 每个字段一个 wf_* 函数，返回 (value, pct)，检测不到返回 (None, None)。
# Linux / Termux 完全不进入这一层，原逻辑一行未改。
# --------------------------------------------------------------------------
if IS_WIN:
    import ctypes
    from ctypes import wintypes
    try:
        import winreg
    except ImportError:
        winreg = None

    def win_ps(script, timeout=8):
        """调 PowerShell -NoProfile 执行脚本，返回 stdout；失败返回 ''。"""
        try:
            # 不指定 encoding：PowerShell 按系统代码页输出（中文 Windows 是
            # GBK），硬编码 UTF-8 会把中文输出解成乱码；但必须给 errors，
            # 否则个别无法解码的字节会抛 UnicodeDecodeError，字段被吞成空串。
            out = subprocess.run(
                ["powershell", "-NoProfile", "-NonInteractive", "-Command", script],
                capture_output=True, text=True, errors="replace", timeout=timeout,
            )
            return out.stdout.strip()
        except Exception:
            return ""

    def win_cim(klass, prop):
        """取单个 WMI 属性值（第一行）。
        注意：PowerShell 冷启动约 2 秒/次，是 Windows 下最大性能瓶颈。
        常用字段已改用 win_reg / ctypes，本函数仅作兜底，一般不调用。"""
        return win_ps(f"(Get-CimInstance {klass} -ErrorAction SilentlyContinue | "
                      f"Select-Object -First 1 -ExpandProperty {prop})")

    def win_reg(path, name, hive="HKLM"):
        """读注册表值。path 如 r'SOFTWARE\\Microsoft\\Windows NT\\CurrentVersion'。"""
        if winreg is None:
            return ""
        try:
            root = winreg.HKEY_LOCAL_MACHINE if hive == "HKLM" else winreg.HKEY_CURRENT_USER
            k = winreg.OpenKey(root, path)
            try:
                v, _ = winreg.QueryValueEx(k, name)
            finally:
                # 查询失败也要关句柄，否则每次失败都漏一个。OpenKey 本身
                # 抛异常时还没有句柄，不需要关。
                winreg.CloseKey(k)
            return str(v).strip()
        except Exception:
            return ""

    def win_reg_values(path, hive="HKLM"):
        """枚举一个注册表键下的所有 (名称, 值)。winreg 不可用返回 []。"""
        if winreg is None:
            return []
        out = []
        try:
            root = winreg.HKEY_LOCAL_MACHINE if hive == "HKLM" else winreg.HKEY_CURRENT_USER
            k = winreg.OpenKey(root, path)
            n = winreg.QueryInfoKey(k)[1]
            for i in range(n):
                try:
                    nm, v, _ = winreg.EnumValue(k, i)
                    out.append((nm, str(v).strip()))
                except Exception:
                    pass
            winreg.CloseKey(k)
        except Exception:
            pass
        return out

    def win_reg_subkeys(path, hive="HKLM"):
        """枚举一个注册表键下的子键名。"""
        if winreg is None:
            return []
        out = []
        try:
            root = winreg.HKEY_LOCAL_MACHINE if hive == "HKLM" else winreg.HKEY_CURRENT_USER
            k = winreg.OpenKey(root, path)
            n = winreg.QueryInfoKey(k)[0]
            for i in range(n):
                try:
                    out.append(winreg.EnumKey(k, i))
                except Exception:
                    pass
            winreg.CloseKey(k)
        except Exception:
            pass
        return out

    def win_cpu_name():
        """CPU 型号：注册表（零 PS），比 WMI 快且准。"""
        return win_reg(r"HARDWARE\DESCRIPTION\System\CentralProcessor\0",
                       "ProcessorNameString")

    def win_gpu_names():
        """所有显示适配器名（注册表，零 PS）。注册表能列出 WMI 看不到的真实独显。"""
        base = r"SYSTEM\CurrentControlSet\Control\Class\{4d36e968-e325-11ce-bfc1-08002be10318}"
        names = []
        seen = set()
        for sub in win_reg_subkeys(base):
            if not sub.isdigit():
                continue
            d = win_reg(base + "\\" + sub, "DriverDesc")
            if d and d.lower() not in seen:
                seen.add(d.lower())
                names.append(d)
        return names

    def win_sysinfo():
        """(厂商, 型号)：注册表（零 PS）。"""
        base = r"SYSTEM\CurrentControlSet\Control\SystemInformation"
        mfr = win_reg(base, "SystemManufacturer")
        model = win_reg(base, "SystemProductName")
        if not mfr or not model:
            b = r"HARDWARE\DESCRIPTION\System\BIOS"
            mfr = mfr or win_reg(b, "SystemManufacturer")
            model = model or win_reg(b, "SystemProductName")
        return mfr, model

    def win_adapters():
        """网卡列表 [(名称, 'ip/前缀长'), ...]。
        ipconfig 解析（独立 exe ~50ms，零 PS、零 ctypes 结构风险）。
        逐行状态机：遇 'adapter/适配器' 行更新当前网卡名，遇 IPv4 行归属当前网卡。
        兼容中英文及中英混合输出。
        """
        res = []
        try:
            out = subprocess.run(["ipconfig"], capture_output=True, timeout=5)
            raw = out.stdout or b""
            text = raw.decode("utf-8", "replace")
            if "\ufffd" in text:
                text = raw.decode("gbk", "replace")
            cur = ""
            ipv4 = mask = ""
            def flush():
                if cur and ipv4 and ipv4 != "0.0.0.0" and not ipv4.startswith("169.254."):
                    plen = 24
                    if mask:
                        try:
                            plen = sum(bin(int(x)).count("1") for x in mask.split("."))
                        except Exception:
                            pass
                    res.append((cur, f"{ipv4}/{plen}"))
            for raw_line in text.splitlines():
                line = raw_line.strip()
                if not line:
                    continue
                # 网卡名行：以 ':' 结尾且含 adapter/适配器，或 'Unknown adapter'
                if line.endswith(":") and ("adapter" in line.lower() or "适配器" in line):
                    flush()
                    cur = line.rstrip(":").strip()
                    # "Wireless LAN adapter Wi-Fi" / "以太网适配器 以太网"：前缀是
                    # 「厂商词 + adapter/适配器」两段，只删前一段会让名字里留个
                    # "adapter "/「适配器」。中文的「未知适配器 et_xxxx」（EasyTier
                    # 这类虚拟网卡）同理，前缀一并吃掉，只留网卡名本身。
                    cur = re.sub(r"^(?:unknown|ethernet|wireless lan|无线局域网|以太网|未知)\s*"
                                 r"(?:adapter\s+|适配器\s*)?", "", cur, flags=re.I).strip()
                    ipv4 = mask = ""
                    continue
                m = re.search(r"(\d{1,3}\.\d{1,3}\.\d{1,3}\.\d{1,3})", raw_line)
                if not m:
                    continue
                if ("IPv4" in raw_line or "地址" in raw_line) and not ipv4:
                    ipv4 = m.group(1)
                elif ("掩码" in raw_line or "Mask" in raw_line) and not mask:
                    mask = m.group(1)
            flush()
        except Exception:
            pass
        return res

    def win_proc_count():
        """进程数：tasklist 数行（独立 exe ~100ms，零 PS、零 ctypes 风险）。"""
        try:
            out = subprocess.run(["tasklist", "/FO", "CSV", "/NH"],
                                 capture_output=True, timeout=6)
            text = (out.stdout or b"").decode("utf-8", "replace")
            n = len([l for l in text.splitlines() if l.strip().startswith('"')])
            return n if n else None
        except Exception:
            return None

    class _MemStatus(ctypes.Structure):
        _fields_ = [
            ("dwLength", wintypes.DWORD), ("dwMemoryLoad", wintypes.DWORD),
            ("ullTotalPhys", ctypes.c_ulonglong), ("ullAvailPhys", ctypes.c_ulonglong),
            ("ullTotalPageFile", ctypes.c_ulonglong), ("ullAvailPageFile", ctypes.c_ulonglong),
            ("ullTotalVirtual", ctypes.c_ulonglong), ("ullAvailVirtual", ctypes.c_ulonglong),
            ("ullAvailExtendedVirtual", ctypes.c_ulonglong),
        ]

    def win_mem():
        st = _MemStatus()
        st.dwLength = ctypes.sizeof(_MemStatus)
        try:
            ctypes.windll.kernel32.GlobalMemoryStatusEx(ctypes.byref(st))
            return st
        except Exception:
            return None

    class _PowerStatus(ctypes.Structure):
        # Windows SYSTEM_POWER_STATUS 里前 4 个都是 BYTE（无符号）。
        # 用 c_byte 会把"无电池"的 255 解析成 -1。
        _fields_ = [
            ("ACLineStatus", ctypes.c_ubyte), ("BatteryFlag", ctypes.c_ubyte),
            ("BatteryLifePercent", ctypes.c_ubyte), ("Reserved1", ctypes.c_ubyte),
            ("BatteryLifeTime", wintypes.DWORD), ("BatteryFullLifeTime", wintypes.DWORD),
        ]

    class _FileTime(ctypes.Structure):
        _fields_ = [("dwLowDateTime", wintypes.DWORD), ("dwHighDateTime", wintypes.DWORD)]

    def _ft_int(ft):
        return (ft.dwHighDateTime << 32) | ft.dwLowDateTime

    def win_cpu_times():
        """返回 (idle, total) 的 100ns 计数值；GetSystemTimes 的 kernel 已含 idle。"""
        idle, kern, user = _FileTime(), _FileTime(), _FileTime()
        try:
            ok = ctypes.windll.kernel32.GetSystemTimes(
                ctypes.byref(idle), ctypes.byref(kern), ctypes.byref(user))
            if not ok:
                return None
            return _ft_int(idle), _ft_int(kern) + _ft_int(user)
        except Exception:
            return None

    _ifaces_cache = None

    def win_ifaces():
        """[(网卡名, 'ip/前缀长'), ...]。解析 ipconfig（独立 exe ~50ms，零 PS），
        拿不到再退 Get-NetIPAddress。
        同一次运行内缓存结果，wf_ip 和 wf_vpn 共用，避免 -c all 下跑两次 ipconfig。"""
        global _ifaces_cache
        if _ifaces_cache is not None:
            return _ifaces_cache
        res = win_adapters()
        if res:
            _ifaces_cache = res
            return res
        # 兜底：Get-NetIPAddress（冷启 PS ~2s，正常不会走到）
        import csv as _csv, io as _io
        script = ("Get-NetIPAddress -AddressFamily IPv4 | "
                  "Where-Object {$_.IPAddress -notlike '127.*'} | "
                  "Select-Object InterfaceAlias,IPAddress,PrefixLength | "
                  "ConvertTo-Csv -NoTypeInformation")
        try:
            for row in _csv.DictReader(_io.StringIO(win_ps(script))):
                alias = (row.get("InterfaceAlias") or "").strip()
                ip = (row.get("IPAddress") or "").strip()
                plen = (row.get("PrefixLength") or "").strip()
                if alias and ip and ip != "0.0.0.0":
                    res.append((alias, f"{ip}/{plen}"))
        except Exception:
            pass
        _ifaces_cache = res
        return res

    # ---- 字段实现 --------------------------------------------------------

    def wf_user():
        user = os.environ.get("USERNAME") or "?"
        host = os.environ.get("COMPUTERNAME") or platform.node()
        return f"{user}@{host}", None

    def wf_os():
        base = r"SOFTWARE\Microsoft\Windows NT\CurrentVersion"
        prod = win_reg(base, "ProductName")
        disp = win_reg(base, "DisplayVersion")
        build = win_reg(base, "CurrentBuild")
        ubr = win_reg(base, "UBR")
        name = prod
        if build and build.isdigit() and int(build) >= 22000 and "Windows 10" in prod:
            name = prod.replace("Windows 10", "Windows 11")
        bits = [n for n in (name, disp) if n]
        ver = f"{build}.{ubr}" if build and ubr else (build or "")
        s = f"{' '.join(bits)} ({ver})" if bits else f"Windows ({platform.version()})"
        return f"{s} ({platform.machine()})", None

    def wf_kern():
        return f"Windows NT {platform.version()}", None

    def wf_host():
        mfr, model = win_sysinfo()
        mfr = re.sub(r"\s+", " ", mfr).strip()
        model = re.sub(r"\s+", " ", model).strip()
        # 精简冗长厂商名
        for long, short in (
            ("MICRO-STAR INTERNATIONAL CO., LTD.", "MSI"),
            ("ASUSTeK COMPUTER INC.", "ASUS"),
            ("Gigabyte Technology Co., Ltd.", "Gigabyte"),
            ("Dell Inc.", "Dell"), ("HP", "HP"),
            ("LENOVO", "Lenovo"), ("System Manufacturer", ""),
        ):
            mfr = mfr.replace(long, short)
        mfr = re.sub(r"\s+", " ", mfr).strip()
        if model and model.lower() not in ("system manufacturer", "to be filled by o.e.m.", "unknown"):
            return f"{mfr} {model}".strip(), None
        return os.environ.get("COMPUTERNAME", platform.node()), None

    def wf_wm():
        return "Windows Shell (DWM)", None

    def wf_de():
        return None, None

    def wf_shell():
        # 父进程名的 NtQueryInformationProcess ctypes 在某些机器上会触发访问冲突
        # (0xC0000005)，且通过 SSH/cmd 间接启动时父进程本是 python/sshd，无意义。
        #
        # 改用环境推断：PowerShell 会把 PSModulePath 注入子进程并一路继承，
        # 靠它区分 pwsh 7 / Windows PowerShell 5.1 / cmd。WT_SESSION 只说明
        # 外层终端是 Windows Terminal，不反映当前 shell——以前拿它判断，
        # 导致 Shell 和 Terminal 永远同值。
        ps = os.environ.get("PSModulePath", "")
        if "powershell\\7" in ps.lower() or os.environ.get("POWERSHELL_DISTRIBUTION_CHANNEL"):
            return "pwsh", None
        if ps:
            return "Windows PowerShell", None
        return os.path.basename(os.environ.get("ComSpec", "")) or "cmd", None

    def wf_term():
        v, _ = f_term()
        return (v or "Windows Console"), None

    def win_core_count():
        """物理核数：GetLogicalProcessorInformationEx(RelationProcessorCore) 逐记录数。

        不能用 CentralProcessor 注册表子键数估算 —— Windows 是按**逻辑处理器**
        建子键的，子键数恒等于 os.cpu_count()，于是「逻辑数≈2×物理核」那半边
        永远成立，无超线程的 CPU（i5-12400、多数 Ryzen 5）核数会被腰斩。
        这个 API 是 Vista+ 标配，两次调用（问大小 + 取数据），失败返回 0 降级。"""
        try:
            fn = ctypes.windll.kernel32.GetLogicalProcessorInformationEx
            length = wintypes.DWORD(0)
            fn(0, None, ctypes.byref(length))
            if not length.value:
                return 0
            buf = ctypes.create_string_buffer(length.value)
            if not fn(0, buf, ctypes.byref(length)):
                return 0
            return count_core_records(buf.raw, length.value)
        except Exception:
            return 0

    def wf_cpu():
        name = re.sub(r"\s+", " ", win_cpu_name()).strip()
        threads = os.cpu_count() or 0
        cores = win_core_count()
        if name and threads:
            if cores and cores != threads:
                return f"{name} ({cores}c/{threads}t)", None
            return f"{name} ({threads}t)", None
        return (name or platform.processor() or None), None

    def wf_cpu_usage():
        try:
            a = win_cpu_times()
            if not a:
                return None, None
            time.sleep(0.3)
            b = win_cpu_times()
            if not b:
                return None, None
            dt, di = b[1] - a[1], b[0] - a[0]
            if dt <= 0:
                return None, None
            pct = max(0.0, min(100.0, (1 - di / dt) * 100))
            return f"{pct:.0f}%", pct
        except Exception:
            return None, None

    def wf_gpu():
        # 注册表枚举：零 PS，且能列出 WMI 看不到的真实独显（如这台机的 GTX1060）。
        lines = win_gpu_names()
        if not lines:
            return None, None
        virtual_kw = ("basic display", "virtual display", "gameviewer", "microsoft remote",
                      "rdp", "hyper-v", "mirror", "dummy", "sunshine", "mu mu", "mumu",
                      "todesk", "oray", "zako")
        real = [l for l in lines if not any(k in l.lower() for k in virtual_kw)]
        pick = real[0] if real else lines[0]
        pick = re.sub(r"\s+", " ", pick).strip()
        return pick, None

    def wf_mem():
        st = win_mem()
        if not st:
            return None, None
        total, avail = st.ullTotalPhys, st.ullAvailPhys
        used = total - avail
        pct = used / total * 100 if total else 0
        return f"{human_bytes(used)} / {human_bytes(total)} ({pct:.0f}%)", pct

    def win_drives():
        """固定/可移动盘的盘符，按字母序。

        GetLogicalDrives 的掩码里也包含断开的网络盘和空光驱，必须再用
        GetDriveTypeW 过滤：对它们调 disk_usage 会慢到几秒甚至抛异常。
        """
        try:
            k32 = ctypes.windll.kernel32
            k32.GetLogicalDrives.restype = ctypes.c_uint
            k32.GetDriveTypeW.argtypes = [ctypes.c_wchar_p]
            k32.GetDriveTypeW.restype = ctypes.c_uint
            mask = k32.GetLogicalDrives()
        except Exception:
            return []
        out = []
        for i in range(26):
            if not (mask >> i) & 1:
                continue
            letter = chr(65 + i)
            try:
                # 2=可移动 3=固定；网络盘(4)/光驱(5)/内存盘(6) 一律跳过
                if k32.GetDriveTypeW(letter + ":\\") in (2, 3):
                    out.append(letter)
            except Exception:
                continue
        return out

    def wf_disk():
        """一个分区一行；默认只报系统盘和用户目录盘，-c all 时全列。

        之前写死 SystemDrive，多盘机器的 D:/E: 完全看不见——1.0.7 给 Linux
        修了多分区，Windows 这半边一直没跟上。
        """
        letters = win_drives()
        if not letters:
            letters = [(os.environ.get("SystemDrive") or "C:")[:1].upper()]
        sysdrv = (os.environ.get("SystemDrive") or "C:")[:1].upper()
        try:
            homedrv = os.path.splitdrive(os.path.expanduser("~"))[0][:1].upper() or sysdrv
        except Exception:
            homedrv = sysdrv
        keep = {sysdrv, homedrv}
        rows = []
        for letter in letters:
            if not _DISK_SHOW_ALL and letter.upper() not in keep:
                continue
            try:
                u = shutil.disk_usage(letter + ":\\")
            except Exception:
                continue
            if not u.total:
                continue
            pct = u.used / u.total * 100
            rows.append((f"Disk ({letter})",
                         f"{human_bytes(u.used)} / {human_bytes(u.total)} ({pct:.0f}%)", pct))
        return (rows or None), None

    def wf_up():
        try:
            # GetTickCount64 返回 64 位毫秒。ctypes 默认 restype 是 c_int（有符号 32 位），
            # 不显式设置的话，开机超过 2^31 ms（约 24.8 天）会被截成负数，uptime 显示成负值。
            ctypes.windll.kernel32.GetTickCount64.restype = ctypes.c_ulonglong
            up = ctypes.windll.kernel32.GetTickCount64() / 1000.0
            h, rem = divmod(int(up), 3600)
            m, s = divmod(rem, 60)
            if h >= 24:
                d, h = divmod(h, 24)
                return f"{d}d {h}h {m}m", None
            return f"{h}h {m}m {s}s", None
        except Exception:
            return None, None

    def wf_pkgs():
        n = 0
        if winreg is not None:
            roots = [
                (winreg.HKEY_LOCAL_MACHINE, r"SOFTWARE\Microsoft\Windows\CurrentVersion\Uninstall"),
                (winreg.HKEY_CURRENT_USER, r"SOFTWARE\Microsoft\Windows\CurrentVersion\Uninstall"),
            ]
            # 64 位进程才额外读 WOW6432Node：32 位进程访问 HKLM\SOFTWARE 时已被 WOW64
            # 重定向到该节点，再显式读一遍会把 32 位程序数两次。
            if struct.calcsize("P") == 8:
                roots.append((winreg.HKEY_LOCAL_MACHINE,
                              r"SOFTWARE\WOW6432Node\Microsoft\Windows\CurrentVersion\Uninstall"))
            for root, p in roots:
                try:
                    k = winreg.OpenKey(root, p)
                    n += winreg.QueryInfoKey(k)[0]
                    winreg.CloseKey(k)
                except Exception:
                    pass
        return (f"{n} (registry)" if n else None), None

    def wf_res():
        try:
            w = ctypes.windll.user32.GetSystemMetrics(0)
            h = ctypes.windll.user32.GetSystemMetrics(1)
            if w and h:
                return f"{w}x{h}", None
        except Exception:
            pass
        return None, None  # 注册表无可靠分辨率；GetSystemMetrics 已覆盖常见情况

    def wf_theme():
        v = win_reg(r"SOFTWARE\Microsoft\Windows\CurrentVersion\Themes\Personalize",
                    "AppsUseLightTheme", "HKCU")
        return ({"1": "Light", "0": "Dark"}.get(v)), None

    def wf_rice():
        v = win_reg(r"SOFTWARE\Microsoft\Windows\DWM", "AccentColor", "HKCU")
        try:
            abgr = int(v) & 0xFFFFFF
            return f"#{abgr & 0xFF:02x}{(abgr >> 8) & 0xFF:02x}{(abgr >> 16) & 0xFF:02x}", None
        except Exception:
            return None, None

    def wf_ip():
        ips = [f"{iface}: {cidr}" for iface, cidr in win_ifaces()]
        return (", ".join(ips) if ips else None), None

    def wf_vpn():
        kws = ("tun", "tap", "wg", "wireguard", "tailscale", "zerotier", "zt",
               "easytier", "ppp", "vpn", "virtual")
        ips = [f"{iface}: {cidr}" for iface, cidr in win_ifaces()
               if (any(k in iface.lower() for k in kws) or
                   iface.lower().startswith("et_") or           # EasyTier 网卡 et_xxxx
                   cidr.startswith("10.144."))]                 # EasyTier 默认网段兜底
        return (", ".join(ips) if ips else None), None

    def wf_wifi():
        # 直接调 netsh.exe（独立进程 ~50ms），不经过 PowerShell（冷启 ~2s）。
        try:
            out = subprocess.run(["netsh", "wlan", "show", "interfaces"],
                                 capture_output=True, timeout=4)
            raw = out.stdout or b""
            text = raw.decode("utf-8", "replace")
            if "\ufffd" in text:  # 中文 SSID 在 GBK 终端下 utf-8 会出替换字符，回退重解
                text = raw.decode("gbk", "replace")
            m = re.search(r"^\s*SSID\s*:\s*(.+)$", text, re.M)
            if m:
                ssid = m.group(1).strip()
                return (ssid if ssid and ssid.lower() != "<unknown>" else None), None
        except Exception:
            pass
        return None, None

    def wf_bat():
        st = _PowerStatus()
        try:
            ctypes.windll.kernel32.GetSystemPowerStatus(ctypes.byref(st))
        except Exception:
            return None, None
        pct = st.BatteryLifePercent
        # BatteryFlag 的 bit 7 (0x80) = 无电池；pct=255 也是无电池标志。
        # 注意 pct=0 是合法电量（耗尽），不能当无电池跳过。
        if (st.BatteryFlag & 0x80) or pct == 255 or pct > 100:
            return None, None
        ac = {0: "Discharging", 1: "AC"}.get(st.ACLineStatus, "")
        return (f"{pct}% [{ac}]" if ac else f"{pct}%"), pct

    def wf_load():
        return None, None

    def wf_procs():
        n = win_proc_count()
        return (str(n) if n else None), None

    def wf_swap():
        st = win_mem()
        if not st:
            return None, None
        total, free = st.ullTotalPageFile, st.ullAvailPageFile
        if not total:
            return None, None
        used = total - free
        pct = used / total * 100
        return f"{human_bytes(used)} / {human_bytes(total)} ({pct:.0f}%)", pct

    _wmi_temp_cache = [None, False]  # [值, 是否已查]

    def wf_temp():
        # WMI 温度要冷启 PowerShell(~2s)，且台式机多数读不到（MSAcpi 类常不存在）。
        # 默认跳过以保证速度；需要时设 NF_WIN_WMI_TEMP=1 开启。
        if os.environ.get("NF_WIN_WMI_TEMP") != "1":
            return None, None
        if not _wmi_temp_cache[1]:
            out = win_cim("MSAcpi_ThermalZoneTemperature", "CurrentTemperature")
            m = re.search(r"(\d+)", out)
            _wmi_temp_cache[0] = (int(m.group(1)) / 10.0 - 273.15) if m else None
            _wmi_temp_cache[1] = True
        c = _wmi_temp_cache[0]
        if c is None:
            return None, None
        return f"CPU: {c:.0f}°C", None

    def wf_init():
        return None, None

    def wf_locale():
        # 用户区域：环境变量 → 注册表（零 PS），最后才退回 Get-Culture。
        v = (os.environ.get("LANG") or os.environ.get("LC_ALL") or
             win_reg(r"CONTROL PANEL\INTERNATIONAL", "LocaleName", "HKCU") or
             win_reg(r"CONTROL PANEL\INTERNATIONAL", "Locale"))
        return (v or None), None

    def wf_fonts():
        try:
            n = len([f for f in os.listdir(r"C:\Windows\Fonts")
                     if f.lower().endswith((".ttf", ".otf", ".ttc", ".fon"))])
            return (f"{n} (Windows Fonts)" if n else None), None
        except Exception:
            return None, None

    def wf_datetime():
        return time.strftime("%Y-%m-%d %H:%M:%S %Z"), None

    def wf_pubip():
        return f_pubip()

    # 字段分发表：build_lines 在 IS_WIN 时用这里的函数替换 FIELDS 里的
    WIN_FIELDS = {
        "user": wf_user, "os": wf_os, "kern": wf_kern, "host": wf_host,
        "wm": wf_wm, "de": wf_de, "shell": wf_shell, "term": wf_term,
        "cpu": wf_cpu, "cpu_usage": wf_cpu_usage, "gpu": wf_gpu,
        "mem": wf_mem, "disk": wf_disk, "up": wf_up, "pkgs": wf_pkgs,
        "res": wf_res, "theme": wf_theme, "rice": wf_rice,
        "ip": wf_ip, "vpn": wf_vpn, "wifi": wf_wifi, "bat": wf_bat,
        "load": wf_load, "procs": wf_procs, "swap": wf_swap,
        "temp": wf_temp, "init": wf_init, "locale": wf_locale,
        "fonts": wf_fonts, "datetime": wf_datetime, "pubip": wf_pubip,
    }

# --------------------------------------------------------------------------
# Logo 库（ASCII）
# --------------------------------------------------------------------------

LOGOS = {
    # 默认：fastfetch 经典 arch 大三角（19 行原版，实心精致；来源见 NOTICE）
    "arch": [
        r"                  -`                 ",
        r"                 .o+`                ",
        r"                `ooo/                ",
        r"               `+oooo:               ",
        r"              `+oooooo:              ",
        r"              -+oooooo+:             ",
        r"            `/:-:++oooo+:            ",
        r"           `/++++/+++++++:           ",
        r"          `/++++++++++++++:          ",
        r"         `/+++ooooooooooooo/`        ",
        r"        ./ooosssso++osssssso+`       ",
        r"       .oossssso-````/ossssss+`      ",
        r"      -osssssso.      :ssssssso.     ",
        r"     :osssssss/        osssso+++.    ",
        r"    /ossssssss/        +ssssooo/-    ",
        r"  `/ossssso+/:-        -:/+osssso+-  ",
        r" `+sso+:-`                 `.-/+oso: ",
        r"`++:.                           `-/+/",
        r".`                                 `/",
    ],
    # 虚线线条版（--logo arch-line）：行数少，窄屏顶置时更省高度
    "arch-line": [
        r"       /\       ",
        r"      /  \      ",
        r"     / /\ \     ",
        r"    / /  \ \    ",
        r"   / /____\ \   ",
        r"  / /\    /\ \  ",
        r" / /  \  /  \ \ ",
        r"/_/    \/    \_\ ",
    ],
    # 紧凑版：终端窄、或 classic/minimal 时用（--logo arch-small）
    "arch-small": [
        r"       /\       ",
        r"      /  \      ",
        r"     / /\ \     ",
        r"    / /  \ \    ",
        r"   /_/    \_\   ",
    ],
    "linux": [
        '    .--.',
        '   |o_o |',
        '   |:_/ |',
        '  //   \\ \\',
        ' (|     | )',
        "/'\\_   _/`\\",
        '\\___)=(___/',
    ],
    "ubuntu": [
        "            .-/+oossssoo+/-.",
        "        `:+osssssssssssssssss+:",
        "      -+sssssssssssssssssyysss+",
        "    .osssssssssssssssssdMMMNysssso",
        "   /ssssssssshdmmNNmmyNMMMMhsssss",
        "  +ssssssssshmydMMMMMMMNddddyssssss",
        " /sssssssshNMMMyhhyyyyhmNMMMNhssssss",
        ".sssssssdMMMNhsssssssssshNMMMdssssss",
        "+sssshhhyNMMNysssssssssssyNMMMyssss+",
        "ossyNMMMNyMMhssssssssssssshmmmhsssso",
        "+sssshhhyNMMNysssssssssssyNMMMyssss+",
        ".sssssssdMMMNhsssssssssshNMMMdssssss",
        " /sssssssshNMMMyhhyyyyhdNMMMNhssssss",
        "  +sssssssssdmydMMMMMMMMddddysssss+",
        "   /ssssssssssshdmNNNNmyNMMMMhsssss",
        "    .osssssssssssssssssdMMMNysssso",
        "      -+ssssssssssssssssyysssss+-",
        "        `:+ssssssssssssssssss+:",
        "            .-/+oossssoo+/-.",
    ],
    # 窄终端用：18 列。三个缺口落在上、左下、右下，对应原图的三条「朋友」手臂
    "ubuntu-small": [
        "      ..  ..",
        "   .sNss..ssNs.",
        "  sNs        sNs",
        " sNs          sNs",
        " NN            NN",
        " sN.          .Ns",
        "   ss        ss",
        "   .sNssssssNs.",
        "      ..ss..",
    ],
    "debian": [
        '        _,met$$$$$gg.',
        '     ,g$$$$$$$$$$$$$$$P.',
        '   ,g$$P""       """Y$$.".',
        "  ,$$P'              `$$$.",
        "',$$P       ,ggs.     `$$b:",
        '`d$$\'     ,"\'   .    $$$$',
        ' $$P      d     ,    $$P',
        " $$:      $   -    ,d$$'",
        " $$;      Y._   _,d'",
        ' Y$$.    `.`"Y$$$$P"\'',
        ' `$$b      "-.__',
        '  `Y$$b',
        '   `Y$$.',
    ],
    # 窄终端用：20 列的四格窗口。--logo windows 是后面那幅 36 列的四色版，
    # 放不下时自动换到这幅
    "windows-small": [
        r"  ████████████████  ",
        r"  ████████████████  ",
        r"  ████████████████  ",
        r"  ████████████████  ",
        r"  ████████████████  ",
        r"  ████████████████  ",
        r"  ████████████████  ",
        r"                    ",
        r"  ██████    ██████  ",
        r"  ██████    ██████  ",
        r"  ██████    ██████  ",
        r"  ██████    ██████  ",
        r"  ██████    ██████  ",
        r"  ██████    ██████  ",
    ],
    "android": [
        '         -o          o-',
        '          +hydNNNNdyh+',
        '        +mMMMMMMMMMMMMm+',
        '      `dMMm:NMMMMMMN:mMMd`',
        '      hMMMMMMMMMMMMMMMMMMh',
        '  ..  yyyyyyyyyyyyyyyyyyyy  ..',
        '.mMMm`MMMMMMMMMMMMMMMMMMMM`mMMm.',
        ':MMMM-MMMMMMMMMMMMMMMMMMMM-MMMM:',
        ':MMMM-MMMMMMMMMMMMMMMMMMMM-MMMM:',
        ':MMMM-MMMMMMMMMMMMMMMMMMMM-MMMM:',
        ':MMMM-MMMMMMMMMMMMMMMMMMMM-MMMM:',
        '-MMMM-MMMMMMMMMMMMMMMMMMMM-MMMM-',
        ' +yy+ MMMMMMMMMMMMMMMMMMMM +yy+',
        '      mMMMMMMMMMMMMMMMMMMm',
        '      `/++MMMMh++hMMMM++/`',
        '          MMMMo  oMMMM',
        '          MMMMo  oMMMM',
        '          oNMm-  -mMNs',
    ],
}
LOGOS["arch-full"] = LOGOS["arch"]  # 兼容旧用法：arch 现在就是原版

# 经典 Windows 四色窗口 logo：字符层 + 颜色层逐格上色（空格=不上色）。
# 每格用 5x3 的 █ 块，格间留白，四格红绿蓝黄，避免连成一整条实心色带。
WINDOWS_COLOR_LOGO = [
    ('        ,.=:!!t3Z3z.,               ', '        rrrrrrrrrrrrr               '),
    ('       :tt:::tt333EE3               ', '       rrrrrrrrrrrrrr               '),
    ('       Et:::ztt33EEEL @Ee.,      ..,', '       rrrrrrrrrrrrrr ggggg      ggg'),
    ('      ;tt:::tt333EE7 ;EEEEEEttttt33#', '      rrrrrrrrrrrrrr ggggggggggggggg'),
    ('     :Et:::zt333EEQ. $EEEEEttttt33QL', '     rrrrrrrrrrrrrrr ggggggggggggggg'),
    ('     it::::tt333EEF @EEEEEEttttt33F ', '     rrrrrrrrrrrrrr ggggggggggggggg '),
    ('    ;3=*^```"*4EEV :EEEEEEttttt33@. ', '    rrrrrrrrrrrrrr gggggggggggggggg '),
    ('    ,.=::::!t=., ` @EEEEEEtttz33QF  ', '    bbbbbbbbbbbb r ggggggggggggggg  '),
    ('   ;::::::::zt33)   "4EEEtttji3P*   ', '   bbbbbbbbbbbbbb   ggggggggggggg   '),
    ('  :t::::::::tt33.:Z3z..  `` ,..g.   ', '  bbbbbbbbbbbbbbbyyyyyy  gg yyyyy   '),
    ('  i::::::::zt33F AEEEtttt::::ztF    ', '  bbbbbbbbbbbbbb yyyyyyyyyyyyyyy    '),
    (' ;:::::::::t33V ;EEEttttt::::t3     ', ' bbbbbbbbbbbbbb yyyyyyyyyyyyyyy     '),
    (' E::::::::zt33L @EEEtttt::::z3F     ', ' bbbbbbbbbbbbbb yyyyyyyyyyyyyyy     '),
    ('{3=*^```"*4E3) ;EEEtttt:::::tZ`     ', 'bbbbbbbbbbbbbb yyyyyyyyyyyyyyyy     '),
    ('             ` :EEEEtttt::::z7      ', '             b yyyyyyyyyyyyyyy      '),
    ('                 "VEzjt:;;z>*`      ', '                 yyyyyyyyyyyyy      '),
]
WINDOWS_LOGO_RGB = {
    "r": (241, 112, 91),    # 红
    "g": (91, 193, 110),    # 绿
    "b": (55, 148, 232),    # 蓝
    "y": (247, 191, 61),    # 黄
}

# 四色版并进 LOGOS，--list-logos、--help 和窄屏回退才认它；颜色层单独放，
# LOGOS 里各幅的形状保持一致
LOGOS["windows"] = [text for text, _ in WINDOWS_COLOR_LOGO]
LOGO_COLORS = {"windows": [crow for _, crow in WINDOWS_COLOR_LOGO]}

# --------------------------------------------------------------------------
# Sixel 图片协议：纯标准库 PNG 解码 + Sixel 编码。
# 与 kitty 的 t=f（让终端读本地路径）不同，Sixel 是把像素编码进数据流直传，
# SSH 到 Windows/cmd 时本地 Windows Terminal 能直接显示，无需本地存在该文件。
# --------------------------------------------------------------------------

# 图片 logo 是外部输入，又是纯 Python 解码：像素数超过这个值的 PNG 不收，
# 不然一张图要算好几秒
MAX_PIXELS = 1_000_000


def _png_decode(data):
    """安全解码非隔行 PNG；拒绝损坏、超大或超出支持范围的输入。"""
    # 图片 logo 是外部输入：限制压缩文件、尺寸和解压后的数据量，避免内存耗尽。
    max_file = 20 * 1024 * 1024
    max_decoded = 32 * 1024 * 1024
    if not isinstance(data, (bytes, bytearray)) or len(data) < 33 or len(data) > max_file:
        return None
    if data[:8] != b"\x89PNG\r\n\x1a\n":
        return None

    pos, idat, plte, trns, ihdr = 8, bytearray(), None, None, None
    seen_iend = False
    try:
        while pos + 12 <= len(data):
            ln = struct.unpack(">I", data[pos:pos + 4])[0]
            typ = bytes(data[pos + 4:pos + 8])
            end = pos + 12 + ln
            if end > len(data):
                return None
            chunk = bytes(data[pos + 8:pos + 8 + ln])
            crc = struct.unpack(">I", data[pos + 8 + ln:end])[0]
            if (zlib.crc32(typ + chunk) & 0xffffffff) != crc:
                return None
            pos = end

            if ihdr is None and typ != b"IHDR":
                return None
            if typ == b"IHDR":
                if ihdr is not None or ln != 13:
                    return None
                ihdr = struct.unpack(">IIBBBBB", chunk)
            elif typ == b"PLTE":
                if ihdr is None or ln == 0 or ln > 768 or ln % 3:
                    return None
                plte = chunk
            elif typ == b"tRNS":
                trns = chunk
            elif typ == b"IDAT":
                if ihdr is None:
                    return None
                idat.extend(chunk)
                if len(idat) > max_file:
                    return None
            elif typ == b"IEND":
                if ln != 0:
                    return None
                seen_iend = True
                break
            elif typ and 65 <= typ[0] <= 90:
                # 未知 critical chunk 不能安全忽略。
                return None

        if not ihdr or not seen_iend or not idat:
            return None
        w, h, bd, ct, comp, filt, inter = ihdr
        if (w <= 0 or h <= 0 or w * h > MAX_PIXELS or
                w > 20000 or h > 20000 or comp != 0 or filt != 0 or inter != 0):
            return None
        allowed_depths = {
            0: (1, 2, 4, 8, 16),
            2: (8, 16),
            3: (1, 2, 4, 8),
            4: (8, 16),
            6: (8, 16),
        }
        if ct not in allowed_depths or bd not in allowed_depths[ct]:
            return None
        ch = {0: 1, 2: 3, 3: 1, 4: 2, 6: 4}[ct]
        if ct == 3 and (plte is None or len(plte) // 3 > (1 << bd)):
            return None
        if ct == 0 and trns is not None and len(trns) != 2:
            return None
        if ct == 2 and trns is not None and len(trns) != 6:
            return None
        if ct == 3 and trns is not None and len(trns) > len(plte) // 3:
            return None
        if ct in (4, 6) and trns is not None:
            return None

        bpix = ch * bd
        stride = (w * bpix + 7) // 8
        expected = (stride + 1) * h
        if expected <= 0 or expected > max_decoded:
            return None
        dec = zlib.decompressobj()
        raw = dec.decompress(bytes(idat), expected + 1)
        if len(raw) != expected or dec.unconsumed_tail or not dec.eof or dec.unused_data:
            return None

        bpp = max(1, (bpix + 7) // 8)
        maxv = (1 << bd) - 1
        rows, prev, p = [], bytearray(stride), 0

        def sample(scan, x, component):
            sample_index = x * ch + component
            if bd == 16:
                return (scan[sample_index * 2] << 8) | scan[sample_index * 2 + 1]
            if bd == 8:
                return scan[sample_index]
            bitpos = sample_index * bd
            return (scan[bitpos >> 3] >> (8 - bd - (bitpos & 7))) & maxv

        def to8(value):
            return value * 255 // maxv

        def unpack(scan):
            """逐像素取值，低位深和 16 位走这里；索引越界返回 None。"""
            row = []
            for x in range(w):
                if ct == 0:
                    gray = sample(scan, x, 0)
                    alpha = 0 if trns is not None and gray == int.from_bytes(trns, "big") else 255
                    g = to8(gray)
                    row.append((g, g, g, alpha))
                elif ct == 2:
                    r, g, b = (sample(scan, x, i) for i in range(3))
                    transparent = (trns is not None and
                                   (r, g, b) == tuple(int.from_bytes(trns[i:i + 2], "big")
                                                      for i in (0, 2, 4)))
                    row.append((to8(r), to8(g), to8(b), 0 if transparent else 255))
                elif ct == 3:
                    pi = sample(scan, x, 0)
                    if pi * 3 + 2 >= len(plte):
                        return None
                    alpha = trns[pi] if trns is not None and pi < len(trns) else 255
                    row.append((plte[pi * 3], plte[pi * 3 + 1],
                                plte[pi * 3 + 2], alpha))
                elif ct == 4:
                    gray, alpha = sample(scan, x, 0), sample(scan, x, 1)
                    g = to8(gray)
                    row.append((g, g, g, to8(alpha)))
                elif ct == 6:
                    r, g, b, a = (sample(scan, x, i) for i in range(4))
                    row.append((to8(r), to8(g), to8(b), to8(a)))
            return row

        for _y in range(h):
            f = raw[p]
            p += 1
            if f > 4:
                return None
            scan = bytearray(raw[p:p + stride])
            p += stride
            # 去滤波按类型各写一个循环。以前每个字节都先把 a/b/c 取齐再判断类型，
            # 类型判断又嵌在最里层，Paeth 行的耗时大半花在这上面。
            if f == 1:
                for i in range(bpp, stride):
                    scan[i] = (scan[i] + scan[i - bpp]) & 255
            elif f == 2:
                for i in range(stride):
                    scan[i] = (scan[i] + prev[i]) & 255
            elif f == 3:
                for i in range(stride):
                    a = scan[i - bpp] if i >= bpp else 0
                    scan[i] = (scan[i] + ((a + prev[i]) >> 1)) & 255
            elif f == 4:
                # 头 bpp 个字节左边没有邻居，predictor 就是正上方那个
                for i in range(bpp):
                    scan[i] = (scan[i] + prev[i]) & 255
                for i in range(bpp, stride):
                    a = scan[i - bpp]
                    b = prev[i]
                    c = prev[i - bpp]
                    # p = a + b - c，所以 |p-a| 就是 |b-c|，|p-b| 就是 |a-c|
                    pa = abs(b - c)
                    pb = abs(a - c)
                    pc = abs(a + b - 2 * c)
                    if pa <= pb and pa <= pc:
                        scan[i] = (scan[i] + a) & 255
                    elif pb <= pc:
                        scan[i] = (scan[i] + b) & 255
                    else:
                        scan[i] = (scan[i] + c) & 255

            if bd == 8:
                # 8 位是绝大多数 PNG 的位深。按通道切片取像素，比逐像素调 sample() 快一个数量级
                if ct == 6:
                    row = list(zip(scan[0::4], scan[1::4], scan[2::4], scan[3::4]))
                elif ct == 2:
                    if trns is None:
                        row = [px + (255,) for px in zip(scan[0::3], scan[1::3], scan[2::3])]
                    else:
                        key = tuple(int.from_bytes(trns[i:i + 2], "big") for i in (0, 2, 4))
                        row = [(r, g, b, 0 if (r, g, b) == key else 255)
                               for r, g, b in zip(scan[0::3], scan[1::3], scan[2::3])]
                elif ct == 4:
                    row = [(g, g, g, a) for g, a in zip(scan[0::2], scan[1::2])]
                elif ct == 3:
                    if max(scan) * 3 + 2 >= len(plte):
                        return None
                    row = [(plte[pi * 3], plte[pi * 3 + 1], plte[pi * 3 + 2],
                            trns[pi] if trns is not None and pi < len(trns) else 255)
                           for pi in scan]
                else:
                    gray = int.from_bytes(trns, "big") if trns is not None else None
                    row = [(v, v, v, 255 if v != gray else 0) for v in scan]
            else:
                row = unpack(scan)
                if row is None:
                    return None
            rows.append(row)
            prev = scan
        return w, h, rows
    except (ValueError, IndexError, OverflowError, struct.error, zlib.error):
        return None


def _img_resize(w, h, rows, tw, th):
    """区域平均缩放；拒绝异常目标尺寸，限制输出像素数量。"""
    max_output_pixels = 500_000
    if (w <= 0 or h <= 0 or tw <= 0 or th <= 0 or
            w > 20000 or h > 20000 or tw * th > max_output_pixels):
        raise ValueError("image dimensions exceed safety limits")
    if len(rows) != h or any(len(row) != w for row in rows):
        raise ValueError("invalid pixel buffer")
    out = []
    for ty in range(th):
        y0, y1 = ty * h // th, max(ty * h // th + 1, (ty + 1) * h // th)
        row = []
        for tx in range(tw):
            x0, x1 = tx * w // tw, max(tx * w // tw + 1, (tx + 1) * w // tw)
            sr = sg = sb = sa = 0
            for yy in range(y0, min(y1, h)):
                for xx in range(x0, min(x1, w)):
                    r, g, b, a = rows[yy][xx]
                    sr += r * a
                    sg += g * a
                    sb += b * a
                    sa += a
            row.append((sr // sa, sg // sa, sb // sa,
                        sa // ((x1 - x0) * (y1 - y0))) if sa else (0, 0, 0, 0))
        out.append(row)
    return out

def _img_quantize(w, h, rows, max_colors=256):
    """5-5-5 直方图取高频色 + 最近邻映射；透明像素索引 -1。返回 (palette, idx)。"""
    hist = Counter()
    for y in range(h):
        for x in range(w):
            r, g, b, a = rows[y][x]
            if a >= 128:
                hist[((r >> 3) << 10) | ((g >> 3) << 5) | (b >> 3)] += 1
    top = [k for k, _ in hist.most_common(max_colors)]
    if not top:
        return [], [[-1] * w for _ in range(h)]
    palette = [(((k >> 10) & 31) * 255 // 31, ((k >> 5) & 31) * 255 // 31,
                (k & 31) * 255 // 31) for k in top]
    cache = {}
    def nearest(r, g, b):
        key = (r >> 3, g >> 3, b >> 3)
        if key in cache:
            return cache[key]
        best, bd = 0, 1 << 60
        for i, (pr, pg, pb) in enumerate(palette):
            d = (r - pr) ** 2 + (g - pg) ** 2 + (b - pb) ** 2
            if d < bd:
                bd, best = d, i
        cache[key] = best
        return best
    idx = [[(-1 if rows[y][x][3] < 128 else nearest(*rows[y][x][:3]))
            for x in range(w)] for y in range(h)]
    return palette, idx

# sixel 字符 = 0x3F + 6bit 掩码
SIXEL_CHARS = tuple(chr(63 + i) for i in range(64))
# 行程编码：连续 2~255 个相同字符折成 !N。上限 255，更长的行程 sub 会分段各折一次
SIXEL_RLE = re.compile(r"(.)\1{1,254}")


def _sixel_encode(w, h, idx, palette):
    parts = ["#%d;2;%d;%d;%d" % (i, r * 100 // 255, g * 100 // 255, b * 100 // 255)
             for i, (r, g, b) in enumerate(palette)]
    cur = None
    for by in range(0, h, 6):
        # 一趟扫完这 6 行，把每列的掩码按颜色分进各自的缓冲区。以前是每种颜色
        # 都重扫一遍整行，颜色一多光编码就要两秒多。
        masks = {}
        for dy, line in enumerate(idx[by:by + 6]):
            bit = 1 << dy
            for x, color in enumerate(line):
                if color >= 0:
                    m = masks.get(color)
                    if m is None:
                        m = masks[color] = [0] * w
                    m[x] |= bit
        for color, m in sorted(masks.items()):
            if color != cur:
                parts.append("#%d" % color)
                cur = color
            s = "".join([SIXEL_CHARS[v] for v in m])
            parts.append(SIXEL_RLE.sub(lambda run: "!%d%s" % (len(run[0]), run[1]), s))
            # 同一 band 内换色：Sixel 的回车符是 "$"（不是 CR 0x0D，也不是 BS）。
            # DCS 里的裸控制字符会被终端当成真正的控制符执行，轻则位置错乱，
            # 重则整段数据被当成正文吐出来——WT 上就是"一堆乱码 + 图不显示"。
            parts.append("$")
        # 关键：一个 band 画完必须用 "-" 推进到下一 band（同时回到左边界）。
        # 少了这个，所有 band 都会叠在第一条 6 像素高的带子上，图只剩一条彩线。
        parts.append("-")
    return "".join(parts)

def sixel_cell_px():
    """每个字符格的像素尺寸 (宽, 高)，用来把 --logo-image-width（列数）换算成像素。

    Sixel 按像素绘制，终端再把它映射回字符格，所以格子尺寸猜错会让图和文字
    错位：宁可略小也别撑破布局。Windows Terminal 默认字体约 10×20；
    Konsole / foot 的等宽字体常见 8×17、8×16。
    """
    if os.environ.get("WT_SESSION"):
        return 10, 20
    kv = os.environ.get("KONSOLE_VERSION", "")
    if kv.isdigit() and int(kv) >= 220400:
        return 8, 17
    return 8, 16


def sixel_image_escape(path, width=40, px_per_col=10, px_per_row=20):
    """把 PNG 编码成 Sixel 数据流。返回 (序列, 占用行数, 占用列数)；失败 (None,0,0)。
    px_per_col / px_per_row：字符格的像素尺寸，Windows Terminal 默认约 10×20。
    """
    try:
        with open(os.path.expanduser(path), "rb") as fh:
            # 先限制输入文件本身，避免超大文件在解码器拒绝前就被完整读入内存。
            data = fh.read(20 * 1024 * 1024 + 1)
    except OSError:
        return None, 0, 0
    if len(data) > 20 * 1024 * 1024:
        return None, 0, 0
    dec = _png_decode(data)
    if dec is None:
        return None, 0, 0
    w, h, rows = dec
    pw = max(1, min(200, int(width)) * max(1, int(px_per_col)))
    ph = max(1, round(pw * h / w))
    if pw * ph > 500_000:
        scale = (500_000 / (pw * ph)) ** 0.5
        pw, ph = max(1, int(pw * scale)), max(1, int(ph * scale))
    rows = _img_resize(w, h, rows, pw, ph)
    palette, idx = _img_quantize(pw, ph, rows)
    body = _sixel_encode(pw, ph, idx, palette)
    # DCS 参数：P1=9 表示像素 1:1（缺省是 2:1，竖图会被拉成两倍高）；
    # P2=1 保留背景处理为不透明；不再把宽高塞进 P3——P3 是"水平网格大小"，
    # 塞像素尺寸只会让严格实现的终端算错位置。
    seq = "\033P9;1q" + body + "\033\\"
    cell_h = max(1, int(px_per_row))
    return seq, max(1, (ph + cell_h - 1) // cell_h), width

def sixel_ok():
    """当前终端是否支持 Sixel 图形协议。

    Windows Terminal 从 1.22 起内置 Sixel（ConPTY 侧解析，不需要额外插件），
    Konsole 22.04 起也支持。这两个是最常见的场景。

    判断只靠环境变量，因为没法向终端发 DA1 查询又等回复——那会引入超时和
    用户按键竞争。SSH 会把大部分终端标识过滤掉，所以远端一律当不支持，
    退回字符 logo：误判成支持的代价是满屏乱码，比没图更难受。
    拿不准的用户可以 --logo-protocol sixel 强制指定，或设
    NAGISAFETCH_NO_SIXEL=1 关掉自动检测。
    """
    if os.environ.get("NAGISAFETCH_NO_SIXEL"):
        return False
    # Windows Terminal：版本号拿不到，只能按存在性判断（1.22 以下会忽略序列）
    if os.environ.get("WT_SESSION"):
        return True
    kv = os.environ.get("KONSOLE_VERSION", "")
    if kv.isdigit() and int(kv) >= 220400:   # Konsole 22.04 起
        return True
    if os.environ.get("TERM_PROGRAM") == "iTerm.app":
        return True
    term = os.environ.get("TERM", "").lower()
    if term.startswith(("foot", "mlterm", "yaft", "contour", "xterm-sixel")):
        return True
    return False

def png_size(header):
    """PNG 文件头（前 24 字节）里的 (宽, 高)；签名或 IHDR 不对返回 None。"""
    if len(header) != 24 or header[:8] != b"\x89PNG\r\n\x1a\n" or header[12:16] != b"IHDR":
        return None
    return struct.unpack(">II", header[16:24])


def kitty_image_escape(path, width=40, height=None, align="left"):
    """用 kitty graphics 协议的 kitty-direct 方式显示图片，做法参照 fastfetch image.c:387。

    fastfetch 的 kitty-direct 走 t=f：base64 编码的是【文件路径】，让终端自己读文件、
    自己按 c=width 缩放。之前用 t=d（数据直传）+ c/r 缩放不可靠，图片会铺满/裁切——
    根因是 f=100 数据直传时 kitty 不按 c/r 缩放。t=f 是 fastfetch 验证过的方式，
    效果与 fastfetch 完全一致（前提是终端能访问该路径，本机 kitty 满足）。
    返回 (序列字符串, 占用行数)；文件不存在返回 (None, 0)。
    """
    p = Path(os.path.expanduser(path)).resolve()
    if not p.is_file():
        return None, 0
    try:
        with p.open("rb") as fh:
            size = png_size(fh.read(24))
    except OSError:
        return None, 0
    # 像素数不设上限：图由终端自己读、自己缩，这边只看文件头
    if not size or not all(size) or max(size) > 20000:
        return None, 0
    iw, ih = size
    width = max(1, min(200, int(width)))
    # fastfetch: kitty-direct 通过文件路径让终端读取 PNG。
    b64 = base64.b64encode(str(p).encode("utf-8")).decode("ascii")
    head = f"\033_Ga=T,f=100,t=f,c={width}"
    # 明确占用行数，避免终端按不同的字符宽高比另算；不让图片移动光标。
    rows = max(1, height or round(width * ih / iw / 2))
    rows = min(rows, max(1, shutil.get_terminal_size().lines - 1))
    return head + f",r={rows},C=1;" + b64 + "\033\\", rows

def kitty_graphics_ok():
    """当前终端是否支持 kitty graphics 协议（决定 --logo-image 能否显示）。

    只有 kitty 系终端能解码 \033_G 序列；xterm/Konsole/Windows Terminal 收到
    会直接丢弃，但配套的清屏+右移定位照常生效，结果是「图没了、logo 也没了、
    文字还被推到右边」。所以图片模式下必须先确认终端支持，否则退回 ASCII。
    SSH 到 kitty 时 KITTY_WINDOW_ID 不透传，但 TERM 会保留 xterm-kitty；
    WezTerm、Ghostty 也实现了同款协议，它们不做 sixel，按 TERM_PROGRAM 认。
    """
    if os.environ.get("KITTY_WINDOW_ID") or os.environ.get("KITTY_LISTEN_ON"):
        return True
    if os.environ.get("TERM", "").startswith("xterm-kitty"):
        return True
    if os.environ.get("TERM_PROGRAM", "").lower() in ("wezterm", "ghostty"):
        return True
    return False

def detect_logo():
    """按 /etc/os-release 猜一个 logo；Termux 下用 android；Windows 用 windows。"""
    if IS_WIN:
        return "windows"
    if is_termux():
        return "android"
    rel = read_file("/etc/os-release").lower()
    # ID 才是权威字段：Ubuntu 的 ID_LIKE 是 debian，先按整串搜 debian 会把它抢走。
    ident = ""
    for line in rel.splitlines():
        if line.startswith("id="):
            ident = line.split("=", 1)[1].strip('"')
            break
    if ident in ("arch", "ubuntu", "debian"):
        return ident
    for key, name in (("arch", "arch"), ("ubuntu", "ubuntu"), ("debian", "debian"),
                      ("fedora", "linux")):
        if key in rel:
            return name
    return "linux"

# --------------------------------------------------------------------------
# 字段检测器：每个函数返回 (value_str, pct_or_None)
# value_str 为 None 时该字段自动跳过（fastfetch 风格：检测不到就不显示）
# pct 用于画占用条；None 表示不画条
# --------------------------------------------------------------------------

def f_user():
    # Termux 默认不设 $USER；$HOSTNAME 也常为空，platform.node() 是 localhost。
    # 用户名退到 whoami / id -un（u0_aXXX），hostname 优先 getprop net.hostname。
    user = os.environ.get("USER") or ""
    if not user:
        user = run(["whoami"]) or run(["id", "-un"]) or "?"
    host = platform.node()
    if is_termux():
        host = getprop("net.hostname") or host
    return f"{user}@{host}", None

def f_os():
    if is_termux():
        # Termux 没有 /etc/os-release，从 getprop 读 Android 版本
        ver = getprop("ro.build.version.release")
        sdk = getprop("ro.build.version.sdk")
        parts = []
        if ver:
            parts.append(f"Android {ver}")
        else:
            parts.append("Android")
        if sdk:
            parts.append(f"SDK {sdk}")
        parts.append("Termux")
        return (" ".join(parts) + f" ({platform.machine()})"), None
    pretty = ""
    for line in read_file("/etc/os-release").splitlines():
        if line.startswith("PRETTY_NAME="):
            pretty = line.split("=", 1)[1].strip('"')
            break
    return (pretty or platform.system()) + f" ({platform.machine()})", None

def f_kernel():
    # 先读 /proc/version，不挂在 is_termux() 上：Android 的
    # platform.release() 返回的是 Android 大版本号（16），不是内核版本；
    # Termux / chroot / 普通 Linux 这条路都通。/proc/version 读不到
    # （个别 ROM 对 app 收紧了 /proc）就退到 uname -r，它走系统调用，
    # 不依赖 /proc；再不行才落回 platform.release()（Windows 走这里）。
    v = read_file("/proc/version")
    m = re.search(r"Linux version\s+(\S+)", v)
    if m:
        return m.group(1), None
    k = run(["uname", "-r"])
    if k:
        return k, None
    return platform.release(), None

# build.prop 里的 MTK 平台占位值，不是真机型/品牌
_BUILD_PROP_PLACEHOLDERS = {"alps", "mgvi_64_armv82", "mt6878"}


def _build_prop_model():
    """从 build.prop 文件里找机型，返回 '品牌 机型' / '机型' / 空串。

    getprop 在 chroot 里连不上属性服务，只能读文件；/system、/vendor 的
    build.prop 常常没有 ro.product.model，真值多在 product / odm 分区里。
    chroot 时再透过 /proc/1/root 看宿主的根文件系统。
    """
    roots = ["", "/proc/1/root"] if is_chroot() else [""]
    for root in roots:
        props = {}
        for p in ("/product/etc/build.prop", "/odm/etc/build.prop",
                  "/vendor/build.prop", "/system/build.prop",
                  "/system_ext/etc/build.prop"):
            for line in read_file(root + p).splitlines():
                line = line.strip()
                if not line or line.startswith("#") or "=" not in line:
                    continue
                k, v = line.split("=", 1)
                k, v = k.strip(), v.strip()
                # 同名 key 会出现两次：前面是 MTK 平台占位（alps /
                # mgvi_64_armv82），真值在后面，所以要覆盖、不能 setdefault；
                # 占位值本身跳过，免得把别的文件里读到的真值冲掉。
                if v.lower() in _BUILD_PROP_PLACEHOLDERS:
                    continue
                props[k] = v
        model = (props.get("ro.product.model")
                 or props.get("ro.product.vendor.model")
                 or props.get("ro.product.odm.model"))
        if model:
            brand = (props.get("ro.product.brand")
                     or props.get("ro.product.vendor.brand"))
            return f"{brand} {model}" if brand else model
    return ""


def f_host():
    if is_termux():
        model = getprop("ro.product.model")
        brand = getprop("ro.product.brand")
        if model and brand:
            return f"{brand} {model}", None
        if model:
            return model, None
        return platform.node(), None
    if is_android():
        # chroot / proot 里 getprop 多半返回空，顺序往下退：build.prop 文件、
        # device-tree 的 SoC 名，都比 hostname 的 "linux" 强。
        model = getprop("ro.product.model")
        if model:
            brand = getprop("ro.product.brand")
            return (f"{brand} {model}" if brand else model), None
        found = _build_prop_model()
        if found:
            return found, None
        dt = read_file("/proc/device-tree/model").replace("\x00", "").strip()
        if dt:
            return dt, None
    for p in ("/sys/class/dmi/id/product_name", "/sys/class/dmi/id/board_name"):
        v = read_file(p)
        if v:
            return v, None
    return platform.node(), None

def f_wm():
    """从运行中的进程判断当前 WM/DE，比写死的 rice 靠谱。"""
    wm_map = {
        "Hyprland": "Hyprland", "hyprland": "Hyprland",
        "niri": "niri", "sway": "sway", "i3": "i3", "bspwm": "bspwm",
        "kwin_wayland": "KWin", "kwin_x11": "KWin",
        "gnome-shell": "GNOME Shell",
        "xfwm4": "XFWM4", "mutter": "Mutter", "labwc": "labwc",
    }
    try:
        out = subprocess.run(["ps", "-eo", "comm="], capture_output=True,
                             text=True, timeout=3).stdout.splitlines()
        procs = {p.strip() for p in out}
        for proc, name in wm_map.items():
            if proc in procs:
                return name, None
    except Exception:
        pass
    if is_termux():
        return "Termux", None
    return os.environ.get("XDG_CURRENT_DESKTOP", "Unknown"), None

def f_shell():
    sh = os.path.basename(os.environ.get("SHELL", ""))
    if sh:
        return sh, None
    # $SHELL 未设置时（如 alpine 容器的非登录 sh）从父进程反推；
    # 只接受已知 shell 名，避免父进程是包装命令时误报。
    comm = read_file(f"/proc/{os.getppid()}/comm")
    if comm in ("sh", "bash", "dash", "ash", "zsh", "fish", "ksh", "csh", "tcsh"):
        return comm, None
    return "?", None

def f_term():
    if os.environ.get("KITTY_WINDOW_ID") or os.environ.get("KITTY_LISTEN_ON"):
        return "kitty", None
    if os.environ.get("TERM_PROGRAM"):
        return os.environ["TERM_PROGRAM"], None
    if os.environ.get("WT_SESSION"):
        return "Windows Terminal", None
    if os.environ.get("SSH_TTY") or os.environ.get("SSH_CONNECTION"):
        term = os.environ.get("TERM", "")
        return ("ssh" + (f" ({term})" if term else "")), None
    term = os.environ.get("TERM", "")
    return (term if term and term != "unknown" else None), None

# ARM64 的 cpuinfo 没有 model name，只有 implementer / part 编号。
# 只收录 ARM 官方核（implementer 0x41）里常见的 part 编号。
_ARM_PART_NAMES = {
    0xD03: "Cortex-A53", 0xD04: "Cortex-A35", 0xD05: "Cortex-A55",
    0xD07: "Cortex-A57", 0xD08: "Cortex-A72", 0xD09: "Cortex-A73",
    0xD0A: "Cortex-A75", 0xD0B: "Cortex-A76", 0xD0C: "Neoverse N1",
    0xD0D: "Cortex-A77", 0xD41: "Cortex-A78", 0xD44: "Cortex-X1",
    0xD46: "Cortex-A510", 0xD47: "Cortex-A710", 0xD48: "Cortex-X2",
    0xD49: "Neoverse N2",
}


def _arm_cpu_model(cpuinfo, soc, freq_of):
    """把 ARM64 cpuinfo 拼成 'MT6878 (4×Cortex-A78@2.6GHz + 4×Cortex-A55@2.0GHz)'。

    freq_of(cpu 序号) 返回该核最高频率（GHz），读不到返回 None。
    认不出的 part 直接跳过；一个簇都拼不出返回空串。
    """
    sections = []  # [(implementer, part), ...]，按 processor 出现顺序
    impl = part = None

    def _flush():
        if impl is not None or part is not None:
            sections.append((impl, part))

    for line in cpuinfo.splitlines():
        if line.startswith("processor"):
            _flush()
            impl = part = None
        elif line.startswith("CPU implementer"):
            impl = line.split(":", 1)[1].strip()
        elif line.startswith("CPU part"):
            part = line.split(":", 1)[1].strip()
    _flush()

    clusters = {}  # part 值 -> [核数, 最高频]
    for i, (im, pa) in enumerate(sections):
        if im != "0x41" or not pa:
            continue
        try:
            pv = int(pa, 16)
        except ValueError:
            continue
        if pv not in _ARM_PART_NAMES:
            continue
        c = clusters.setdefault(pv, [0, None])
        c[0] += 1
        f = freq_of(i)
        if f is not None:
            c[1] = f if c[1] is None else max(c[1], f)
    if not clusters:
        return ""
    # 大核在前：先按频率降序；没频率时按 part 编号（A7x 的编号大于 A5x）
    ordered = sorted(clusters.items(), key=lambda kv: (kv[1][1] or 0, kv[0]),
                     reverse=True)
    detail = " + ".join(
        f"{n}×{_ARM_PART_NAMES[pv]}" + (f"@{f:.1f}GHz" if f else "")
        for pv, (n, f) in ordered)
    return f"{soc} ({detail})" if soc else detail


def f_cpu():
    """线程数用 os.cpu_count()；物理核数从 cpuinfo 的 physical id+core id 去重。
    Android cpuinfo 通常没有这两项、也没有 model name，fallback 到 Hardware/Processor。
    """
    cpuinfo = read_file("/proc/cpuinfo")
    model = ""
    for line in cpuinfo.splitlines():
        if line.startswith("model name"):
            model = line.split(":", 1)[1].strip()
            break
    # Android/ARM fallback
    if not model:
        for line in cpuinfo.splitlines():
            if line.startswith(("Hardware", "Processor", "CPU model")):
                model = line.split(":", 1)[1].strip()
                break
    # ARM64 且 cpuinfo 只有 part 编号：按核型 + 频率拼，比光秃秃的 aarch64 强
    if not model and "CPU part" in cpuinfo:
        soc = read_file("/proc/device-tree/model").replace("\x00", "").strip()
        if not soc and is_termux():
            soc = getprop("ro.hardware")

        def _freq_of(i):
            v = read_file(f"/sys/devices/system/cpu/cpu{i}/cpufreq/cpuinfo_max_freq")
            try:
                return int(v) / 1e6
            except (TypeError, ValueError):
                return None

        composed = _arm_cpu_model(cpuinfo, soc, _freq_of)
        if composed:
            return composed, None
    if not model and is_termux():
        model = getprop("ro.hardware") or None

    threads = os.cpu_count() or 0
    # 数 (physical id, core id) 对得到真实物理核数。
    # 每个 processor 段结束（或下一段开始）时才记一对：physical id 先更新、
    # core id 还没更新时记，会把“新 socket + 旧 core”这个不存在的组合也记进去，
    # 非对称多路 CPU 上核数会超过线程数。
    phys_id = core_id = None
    pairs = set()

    def _flush_pair():
        if phys_id is not None and core_id is not None:
            pairs.add((phys_id, core_id))

    for line in cpuinfo.splitlines():
        if line.startswith("processor"):
            _flush_pair()
            phys_id = core_id = None
        elif line.startswith("physical id"):
            phys_id = line.split(":", 1)[1].strip()
        elif line.startswith("core id"):
            core_id = line.split(":", 1)[1].strip()
    _flush_pair()
    cores = len(pairs) if pairs else None
    model = re.sub(r"\s+", " ", model).strip() if model else model
    if model and threads:
        if cores and cores != threads:
            return f"{model} ({cores}c/{threads}t)", None
        return f"{model} ({threads}t)", None
    return (model or platform.processor() or None), None

OFFLINE = False

# -c all 时才列出全部显卡；默认预设只取第一张，保持字段紧凑
_GPU_SHOW_ALL = False

# 同理：默认只报 / 和 /home，-c all 才铺开所有分区
_DISK_SHOW_ALL = False

def _gpu_mobile():
    """Android/ARM 的 GPU：没有 lspci，走 sysfs。
    Mali 看 mali0 的 gpuinfo（第一个词就是型号，如 Mali-G615）；
    Adreno 看 kgsl 的 gpu_model。都读不到返回 None。"""
    info = read_file("/sys/class/misc/mali0/device/gpuinfo")
    if info:
        name = info.split()[0]
        if name.startswith("Mali"):
            return name
    name = read_file("/sys/class/kgsl/kgsl-3d0/gpu_model")
    if name:
        return re.sub(r"\s+", " ", name).strip()
    info = read_file("/sys/kernel/gpu/gpu_model")
    if info:
        name = info.split()[0]
        if name.startswith("Mali"):
            return name
        if "adreno" in info.lower():
            return re.sub(r"\s+", " ", info).strip()
    return None


def f_gpu():
    if not shutil.which("lspci"):
        return _gpu_mobile(), None
    out = run(["lspci"])
    matches = [l for l in out.splitlines() if re.search(r"vga|3d|display", l, re.I)]
    if not matches:
        return _gpu_mobile(), None

    def _short(line):
        name = re.sub(r"^.*?: ", "", line).split(" (")[0]
        # 精简冗长厂商前缀（lspci 的 vendor 全称太占宽度）
        for long, short in (
            ("Advanced Micro Devices, Inc. [AMD/ATI]", "AMD/ATI"),
            ("Advanced Micro Devices, Inc. [AMD]", "AMD"),
            ("NVIDIA Corporation", "NVIDIA"),
            ("Intel Corporation", "Intel"),
            ("Matrox Electronics Systems Ltd.", "Matrox"),
        ):
            name = name.replace(long, short)
        return re.sub(r"\s+", " ", name).strip()

    if not _GPU_SHOW_ALL:
        return _short(matches[0]), None
    # all：一张卡常同时有 VGA/3D 两行，按名字去重保序
    names = []
    for line in matches:
        n = _short(line)
        if n and n not in names:
            names.append(n)
    return (" + ".join(names) if names else None), None

# (total, idle, 取样时刻)。build_lines 开头先取一次，轮到 CPU Usage 时再取一次，
# 中间跑其他字段的时间就是采样间隔，不用再干等。
_cpu_sample = None


def _cpu_stat():
    """/proc/stat 第一行的 (total, idle)，读不到返回 None。"""
    stat = read_file("/proc/stat")
    first = stat.splitlines()[0] if stat else ""
    m = re.match(r"^cpu\s+(.+)", first)
    if not m:
        return None
    vals = [int(x) for x in m.group(1).split()[:8]]
    if len(vals) < 4:
        return None
    return sum(vals), vals[3] + (vals[4] if len(vals) > 4 else 0)


def f_cpu_usage():
    """CPU 实时占用率：/proc/stat 前后两次读数的差。

    第一次在 build_lines 开头取，这里只补第二次。两次隔得太近时（--field cpu_usage）
    凑够 0.1s 再读，不然差值只有一两个 jiffy，百分比不是 0 就是 100。
    Android/Termux 上 /proc/stat 常被拒，返回 None 让该字段自动跳过。"""
    try:
        if not _cpu_sample:
            return None, None
        total, idle, taken = _cpu_sample
        rest = 0.1 - (time.monotonic() - taken)
        if rest > 0:
            time.sleep(rest)
        stat = _cpu_stat()
        if not stat:
            return None, None
        dt, di = stat[0] - total, stat[1] - idle
        if dt <= 0:
            return None, None
        pct = max(0.0, min(100.0, (1 - di / dt) * 100))
        return f"{pct:.0f}%", pct
    except Exception:
        return None, None

def f_mem():
    info = {}
    for line in read_file("/proc/meminfo").splitlines():
        parts = line.split(":")
        if len(parts) == 2:
            info[parts[0]] = int(parts[1].strip().split()[0])
    total = info.get("MemTotal", 0) * 1024
    avail = info.get("MemAvailable", info.get("MemFree", 0)) * 1024
    used = total - avail
    if not total:
        return None, None
    pct = used / total * 100
    return f"{human_bytes(used)} / {human_bytes(total)} ({pct:.0f}%)", pct

# 真实块设备的文件系统。tmpfs/proc/sysfs/overlay/fuse.xxx 这些是内存或虚拟的，
# 列出来只会把真正的分区淹没。
REAL_FS = {"ext2", "ext3", "ext4", "xfs", "btrfs", "zfs", "f2fs", "vfat", "exfat",
           "ntfs", "ntfs3", "fuseblk", "jfs", "reiserfs", "hfsplus", "apfs", "bcachefs"}


def _unescape_mount(path):
    """mounts(5) 把空格、制表符、换行、反斜杠写成 \\040 \\011 \\012 \\134。"""
    return re.sub(r"\\([0-7]{3})", lambda m: chr(int(m.group(1), 8)), path)


# Android 的系统分区挂载点（apex、动态分区），对 Disk 字段来说都是伪挂载
_ANDROID_PSEUDO_MOUNTS = {"/apex", "/system", "/vendor", "/product", "/odm",
                          "/system_ext", "/vendor_dlkm", "/system_dlkm",
                          "/odm_dlkm"}
_ANDROID_PSEUDO_PREFIXES = tuple(m + "/" for m in _ANDROID_PSEUDO_MOUNTS)


def _is_android_pseudo(mnt):
    """Android 伪挂载判断。apex 不只挂在 /apex 下：还有 /bootstrap-apex，
    chroot 的 apex 从宿主看是 /data/local/linux/ubuntu/apex/…，
    所以按路径段认（段名恰好是 apex / bootstrap-apex）。
    不能用 "apex" 子串匹配——"/apex/" 不是 "/bootstrap-apex/" 的子串，
    而裸 "apex" 又会误伤 /data/apexdata 这种真目录。"""
    segs = mnt.split("/")
    if "apex" in segs or "bootstrap-apex" in segs:
        return True
    return mnt in _ANDROID_PSEUDO_MOUNTS or mnt.startswith(_ANDROID_PSEUDO_PREFIXES)


# 宿主上装 chroot 发行版的常见位置。从宿主视角看，那是另一个系统的
# 根目录，挂在那里和它下面的真实文件系统都不该算作宿主的盘；
# 在 chroot 内部跑时挂载表里是 /、/proc 这些路径，不受影响。
_CHROOT_ROOTS = ("/data/local/linux", "/data/local/chroot")


def _is_chroot_rootfs(mnt):
    return any(mnt == p or mnt.startswith(p + "/") for p in _CHROOT_ROOTS)


def real_mounts():
    """真实分区挂载点，/ 排第一，其余按路径字母序。同一设备只留一处。"""
    found = {}
    for line in read_file("/proc/mounts").splitlines():
        parts = line.split()
        if len(parts) < 3:
            continue
        dev, mnt, fstype = parts[0], _unescape_mount(parts[1]), parts[2]
        if fstype not in REAL_FS:
            continue
        # Android 的 apex 和动态分区各是独立的 dm 设备，st_dev 去重挡不住，
        # -c all 能刷出几十行系统分区，不是用户关心的盘，一律滤掉
        if _is_android_pseudo(mnt):
            continue
        # chroot 发行版的根和它内部的挂载同理，是别的系统的盘
        if _is_chroot_rootfs(mnt):
            continue
        # ZFS 的设备名是 pool/dataset，不走 /dev/；其余必须是块设备
        if fstype != "zfs" and not dev.startswith("/dev/"):
            continue
        try:
            st = os.stat(mnt)
        except OSError:
            continue
        # bind mount 会让同一个设备出现在多个路径上，留路径最短的那个
        if st.st_dev in found and len(found[st.st_dev]) <= len(mnt):
            continue
        found[st.st_dev] = mnt
    return sorted(found.values(), key=lambda m: (m != "/", m))


def disk_line(mnt, label):
    st = os.statvfs(mnt)
    total = st.f_blocks * st.f_frsize
    if total <= 0:
        return None
    # f_bfree 含 root 保留块，f_bavail 是普通用户真正能用的。占用率按
    # used/(used+avail) 算，和 df 一致；拿 total 当分母会把保留块算成已用。
    free = st.f_bfree * st.f_frsize
    avail = st.f_bavail * st.f_frsize
    used = total - free
    pct = used / (used + avail) * 100 if used + avail > 0 else 0.0
    return f"Disk ({label})", f"{human_bytes(used)} / {human_bytes(total)} ({pct:.0f}%)", pct


def f_disk():
    """默认只报 / 和 /home；-c all 时铺开所有真实分区。

    每个挂载点单独兜底：NFS 掉线、权限不足、挂载点刚被卸载都会让 statvfs
    抛异常，一个分区读不到不该把整个 Disk 字段拖没。
    """
    if is_termux():
        # Termux 的 / 是只读 bootstrap 分区，常年 100%，没信息量；
        # /data 才是用户分区。/data 读不到才退回 $HOME（同一分区，数字一样）。
        row = _safe_disk_line("/data", "/data") or \
            _safe_disk_line(os.environ.get("HOME", "/"), "~")
        rows = [row] if row else []
    else:
        mounts = real_mounts()
        if "/" not in mounts:
            # chroot 的 / 是 bind mount，dev 不是 /dev/ 开头，real_mounts 认不出。
            # 同一设备已有挂载点在列表里（如 /opt 和 / 同在 dm-55 上）就不补，
            # 免得两行一模一样的盘；没有才把 / 补回来。
            try:
                root_dev = os.stat("/").st_dev
                same = False
                for m in mounts:
                    try:
                        same = same or os.stat(m).st_dev == root_dev
                    except OSError:
                        continue
                if not same:
                    mounts = ["/"] + mounts
            except OSError:
                pass
        android = is_android()
        if android and not is_chroot():
            # 宿主视角的 / 是只读系统分区，常年 100%，和 Termux 的 / 同理：
            # 去掉，默认模式改看 /data。chroot 的 / 是用户 rootfs，不动。
            mounts = [m for m in mounts if m != "/"]
        if not _DISK_SHOW_ALL:
            keep = ("/", "/home", "/data") if android else ("/", "/home")
            mounts = [m for m in mounts if m in keep]
        if not mounts:
            # 容器里根是 overlay，一个真实块设备都找不到，至少别让字段消失
            mounts = ["/"]
        rows = [_safe_disk_line(m, m) for m in mounts]
    rows = [r for r in rows if r]
    return (rows or None), None


def _safe_disk_line(mnt, label):
    try:
        return disk_line(mnt, label)
    except (OSError, ValueError):
        return None

def f_up():
    try:
        up = float(read_file("/proc/uptime").split()[0])
        h, rem = divmod(int(up), 3600)
        m, s = divmod(rem, 60)
        if h >= 24:
            d, h = divmod(h, 24)
            return f"{d}d {h}h {m}m", None
        return f"{h}h {m}m {s}s", None
    except Exception:
        return None, None

def f_pkgs():
    if shutil.which("pacman"):
        n = len(run(["pacman", "-Q"]).splitlines())
        return f"{n} (pacman)", None
    if shutil.which("dpkg"):
        # dpkg -l 开头有 5 行表头，只数 ^ii（已安装）行，避免包数偏大
        n = len([l for l in run(["dpkg", "-l"]).splitlines() if l.startswith("ii")])
        return f"{n} (dpkg)", None
    return None, None

def f_res():
    # 优先从 DRM sysfs 读，不依赖 display 环境（SSH 里也能拿到）
    for p in sorted(Path("/sys/class/drm").glob("card*-*/modes")):
        first = read_file(str(p)).splitlines()
        if first:
            m = re.match(r"(\d{3,4})x(\d{3,4})", first[0])
            if m:
                return f"{m.group(1)}x{m.group(2)}", None
    out = run(["xrandr", "--current"] if shutil.which("xrandr") else ["wlr-randr"])
    m = re.search(r"(\d{3,4})x(\d{3,4})", out)
    return (f"{m.group(1)}x{m.group(2)}" if m else None), None

def f_theme():
    """GTK 主题（若有）。"""
    v = run(["gsettings", "get", "org.gnome.desktop.interface", "gtk-theme"])
    v = v.strip("'") if v else ""
    return (v or None), None

def f_rice():
    """auto-detect rice：显式配置 > nyxniri 主题 > WM 名。跨 WM 通用。"""
    # 1) 用户在任意 WM 配置里显式写的 rice = "..."（最高优先）
    for cfg in ("~/.config/hypr/hyprland.lua", "~/.config/niri/config.kdl",
                "~/.config/niri/config.niri"):
        m = re.search(r'rice\s*=\s*["\']([^"\']+)["\']', read_file(cfg))
        if m:
            return m.group(1), None

    # 2) nyxniri rice 项目（跨 Niri/MangoWM/Hyprland + Noctalia/自研 shell）
    nyx_markers = (
        "~/.local/state/NyxNiri/nyxniri.link",
        "~/.local/share/fcitx5/themes/nyxmellow/theme.conf",
        "~/.config/noctalia/noctalia-config.toml",
    )
    if any(os.path.isdir(os.path.expanduser(m)) or os.path.isfile(os.path.expanduser(m))
           for m in nyx_markers):
        themes_dir = os.path.expanduser("~/.local/share/fcitx5/themes")
        try:
            for d in sorted(os.listdir(themes_dir)):
                if d.lower().startswith("nyx") and \
                   os.path.isdir(os.path.join(themes_dir, d)):
                    return "Nyx" + d[3:].capitalize(), None
        except OSError:
            pass
        return "NyxNiri", None

    # 3) 没有 rice 就不出这一行。以前拿 WM 名兜底，普通用户会看到 WM 和 rice
    #    两行一模一样。
    return None, None

# ---- 以下字段默认不显示，只在 -c all 或 --field 显式指定时出现 ----------------

def _udp_local_ip():
    """用 UDP connect 拿本机出口 IPv4：只让内核按路由表选源地址，不发包、不需要
    netlink/root。这是 Termux 非 root 下唯一稳定的办法。"""
    for target in (("223.5.5.5", 53), ("8.8.8.8", 80)):
        try:
            s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
            try:
                s.connect(target)  # UDP connect 不发包，仅确定源地址
                ip = s.getsockname()[0]
            finally:
                s.close()
            if ip and not ip.startswith("127."):
                return ip
        except OSError:
            continue
    return None

def _net_ifaces():
    """枚举 (接口名, IPv4/CIDR) 列表。返回 [(iface, '10.0.0.5/24'), ...]。

    PC:       iproute2 的 -br / addr show。
    Termux:   Android 的 ip 命令在非 root 下会报
              "Cannot bind netlink socket: Permission denied"，
              全程绕开 netlink：getprop → UDP 连接法 → 读 /proc/net/fib_trie。
    """
    result = []

    # ---- Termux / Android：不碰 ip 命令（netlink 无权限） ----
    if is_termux():
        # 1) getprop：部分 ROM 会把 wlan0 地址写进 dhcp.wlan0.ipaddress
        for key in ("dhcp.wlan0.ipaddress", "dhcp.wlan0.ip", "dhcp.eth0.ipaddress"):
            raw = getprop(key)
            if not raw:
                continue
            for tok in re.split(r"[\s,]+", raw):
                if "/" in tok:
                    ip, mask = tok.split("/", 1)
                else:
                    ip, mask = tok, "24"
                if re.match(r"^\d+\.\d+\.\d+\.\d+$", ip) and not ip.startswith("127."):
                    iface = "eth0" if "eth0" in key else "wlan0"
                    if (iface, f"{ip}/{mask}") not in result:
                        result.append((iface, f"{ip}/{mask}"))
            if result:
                return result

        # 2) UDP connect：内核按路由表选源地址，不发包、不需要 root/netlink
        ip = _udp_local_ip()
        if ip:
            # UDP 只能确定路由选择的源地址，不能证明接口名或网络前缀。
            # 不要把未知信息伪装成 wlan0/24。
            return [("", ip)]

        # 3) 兜底：解析 /proc/net/fib_trie（纯读文件，无 netlink）
        try:
            lines = Path("/proc/net/fib_trie").read_text(errors="replace").splitlines()
            for i, line in enumerate(lines):
                if "/32 host LOCAL" not in line or i == 0:
                    continue
                prev = lines[i - 1]
                if "|-- 127." in prev:
                    continue
                m = re.search(r"\|\-\- (\d+\.\d+\.\d+\.\d+)", prev)
                if m:
                    ip = m.group(1)
                    if not ip.startswith("127.") and not any(ip == x[1].split("/")[0] for x in result):
                        # fib_trie 的 /32 host LOCAL 也不是接口真实掩码。
                        result.append(("", ip))
        except OSError:
            pass
        return result

    # ---- 普通 Linux：原逻辑 ----
    out = run(["ip", "-4", "-br", "addr"])
    if out:  # iproute2 风格: "eth0  UP  192.168.1.5/24"
        for line in out.splitlines():
            parts = line.split()
            if len(parts) >= 3:
                iface = parts[0].rstrip(":").split("@")[0]
                for tok in parts[2:]:
                    if re.match(r"^\d+\.\d+\.\d+\.\d+/\d+$", tok):
                        result.append((iface, tok))
    if not result:  # 老 ip "ip -4 addr show" / ifconfig
        out = run(["ip", "-4", "addr", "show"]) or run(["ifconfig", "-a"])
        iface = None
        for line in out.splitlines():
            m = re.match(r"^\d+:\s+([\w@.\-]+):", line)
            if not m:
                m = re.match(r"^([a-zA-Z][\w.\-]*)\s+Link\s+encap", line)
            if m:
                iface = m.group(1).split("@")[0]
                continue
            m = re.search(r"inet\s+(?:addr:)?(\d+\.\d+\.\d+\.\d+)(?:/(\d+))?", line)
            if m and iface and iface != "lo":
                ip = m.group(1)
                plen = m.group(2)
                if plen is None:
                    # ifconfig 不带 /前缀：从同行的 Mask: 换算，没有就按 /32。
                    # "ip -4 addr show" 自带 /24，走上面 group(2) 的分支。
                    mm = re.search(r"Mask:(\d+\.\d+\.\d+\.\d+)", line)
                    if mm:
                        plen = str(sum(bin(int(x)).count("1")
                                       for x in mm.group(1).split(".")))
                    else:
                        plen = "32"
                result.append((iface, f"{ip}/{plen}"))
    return result

def f_ip():
    """本机非回环 IPv4，多个用逗号分隔。"""
    ips = []
    for iface, cidr in _net_ifaces():
        if iface == "lo" or cidr.startswith("127."):
            continue  # 回环地址不算（Termux/toybox 的 ip -br 常把 lo 混进来）
        ips.append(f"{iface}: {cidr}" if iface else cidr)
    return (", ".join(ips) if ips else None), None

def f_vpn():
    """单独的 VPN 虚拟网卡 IP（tun/wg/tailscale/zerotier/easytier）。"""
    ips = [f"{iface}: {cidr}" if iface else cidr for iface, cidr in _net_ifaces()
           if (re.match(r"^(tun|tap|wg|tailscale|zerotier|zt|ppp|et_|easytier)",
                        iface, re.I)
               or cidr.startswith("10.144."))]  # EasyTier 默认网段兜底
    return (", ".join(ips) if ips else None), None

def _binder_battery_prop(prop_id):
    """照 fastfetch：app UID 下 /sys/class/power_supply 对用户封闭，
    走 Binder 服务 batteryproperties 的 IBatteryPropertiesRegistrar.getProperty。
    事务码 1 = getProperty；Parcel = [exception][ret][hasValue][int64 value]，
    容量/状态的 int64 在小端 offset 12 处。返回 int 或 None。"""
    svc = "/system/bin/service"
    if not os.path.isfile(svc):
        return None
    out = run([svc, "call", "batteryproperties", "1", "i32", str(prop_id)], timeout=4)
    if "Parcel(" not in out or "NULL" in out or "Error" in out:
        return None
    # 抓 0x00000000: 行里的 4 组 8-hex word；值在第 4 组（offset 12）
    words = re.findall(r"0x[0-9a-fA-F]{8}:\s+((?:[0-9a-fA-F]{8}\s+){3,4})", out)
    if not words:
        return None
    row = words[0].split()
    if len(row) < 4:
        return None
    try:
        val = int(row[3], 16)  # 低 32 位即容量/状态（高 32 位为 0）
        # 负数按 64 位补码还原；0x80000000 以上且高位非 0 视为无效
        if val > 0x7FFFFFFF:
            return None
        return val
    except ValueError:
        return None

def f_battery():
    """电池容量。Termux 照 fastfetch 走 Binder + getprop（sysfs 对 app 封闭）。"""
    if is_termux():
        # 状态：fastfetch 读 debug.tracing.battery_status（1未知 2充电 3放电 4未充 5满）
        status_map = {"1": "Unknown", "2": "Charging", "3": "Discharging",
                      "4": "Not charging", "5": "Full"}
        st = getprop("debug.tracing.battery_status")
        plug = getprop("debug.tracing.plug_type")  # bitmask: 1 AC 2 USB 4 wireless
        plug_txt = ""
        if plug and plug.isdigit():
            p = int(plug)
            plug_txt = ", ".join(x for x, bit in (("AC", 1), ("USB", 2), ("Wireless", 4)) if p & bit)
        # 容量：Binder getProperty(4)
        pct = _binder_battery_prop(4)
        if pct is not None:
            label = status_map.get(st, "")
            extra = label or plug_txt
            return (f"{pct}% [{extra}]" if extra else f"{pct}%"), pct
        # 次选：termux-api（若 app 已授权）
        out = run(["termux-battery-status"], timeout=3)
        if out:
            try:
                d = json.loads(out)
                pct = d.get("percentage")
                if pct is not None:
                    extra = d.get("status") or d.get("plugged") or ""
                    return (f"{pct}% [{extra}]" if extra and extra != "UNPLUGGED" else f"{pct}%"), pct
            except Exception:
                pass
    # Linux / root Termux: 走 sysfs（BAT* 或 Android 小写 battery）
    supply = Path("/sys/class/power_supply")
    candidates = list(supply.glob("BAT*")) + list(supply.glob("battery")) + \
                 list(supply.glob("Battery*"))
    for p in sorted(candidates):
        cap = read_file(str(p / "capacity"))
        if cap:
            status = read_file(str(p / "status"))
            return (f"{cap}% [{status}]" if status else f"{cap}%"), None
    return None, None

def f_wifi():
    """Wi-Fi SSID。Termux 走 termux-wifi-connectioninfo，Linux 走 iwgetid/nmcli。"""
    if is_termux():
        out = run(["termux-wifi-connectioninfo"], timeout=3)
        if out:
            try:
                ssid = json.loads(out).get("ssid")
                if ssid and ssid != "<unknown ssid>":
                    return ssid, None
            except Exception:
                pass
        return None, None
    ssid = run(["iwgetid", "-r"], timeout=2)
    if not ssid and shutil.which("nmcli"):
        # nmcli: 从 "*:SSID" 或 "SSID" 行里取当前连接的那个
        out = run(["nmcli", "-t", "-f", "IN-USE,SSID", "dev", "wifi"], timeout=3)
        for line in out.splitlines():
            # 只接受 IN-USE 列为 * 的当前连接；普通扫描结果不是已连接网络。
            in_use, sep, name = line.partition(":")
            if sep and in_use.strip() == "*":
                # nmcli -t 会把 SSID 中的冒号和反斜杠转义。
                ssid = name.replace(r"\:", ":").replace(r"\\", "\\").strip()
                if ssid:
                    break
    return (ssid or None), None

def f_loadavg():
    v = read_file("/proc/loadavg")
    if v:
        parts = v.split()
        if len(parts) >= 3:
            return " ".join(parts[:3]), None
    # Android/Termux 上 /proc/loadavg 是 Permission denied，从 uptime 抠
    out = run(["uptime"])
    m = re.search(r"load averages?:\s*([\d., ]+)", out, re.I)
    if m:
        vals = [x.strip() for x in re.split(r"[,\s]+", m.group(1).strip()) if x.strip()][:3]
        if vals:
            return " ".join(vals), None
    return None, None

def f_datetime():
    """日期时间：date 命令（Android 上比读文件通用）。"""
    out = run(["date", "+%Y-%m-%d %H:%M:%S %Z"])
    return (out or None), None

def f_pubip():
    """公网出口 IP：仅在联网模式下访问 HTTPS 服务，失败静默跳过。"""
    if OFFLINE or not shutil.which("curl"):
        return None, None
    # 只保留 HTTPS，且每次请求使用短超时；-c all 不应因为网络问题卡很久。
    for url in ("https://api.ipify.org", "https://ipv4.icanhazip.com"):
        out = run(["curl", "-fsSL", "--connect-timeout", "1", "--max-time", "2", url], timeout=3)
        raw = (out or "").strip()
        try:
            ip = ipaddress.ip_address(raw)
        except ValueError:
            continue
        if ip.version == 4:
            return str(ip), None
    return None, None

def f_procs():
    try:
        procs = [p for p in os.listdir("/proc") if p.isdigit()]
        threads = 0
        for p in procs:
            status = read_file(f"/proc/{p}/status")
            m = re.search(r"^Threads:\s+(\d+)", status, re.M)
            if m:
                threads += int(m.group(1))
        return (f"{len(procs)} ({threads} threads)" if threads else str(len(procs))), None
    except Exception:
        return None, None

def f_swap():
    info = {}
    for line in read_file("/proc/meminfo").splitlines():
        parts = line.split(":")
        if len(parts) == 2:
            info[parts[0]] = int(parts[1].strip().split()[0])
    total = info.get("SwapTotal", 0) * 1024
    if not total:
        return None, None
    free = info.get("SwapFree", 0) * 1024
    used = total - free
    pct = used / total * 100
    return f"{human_bytes(used)} / {human_bytes(total)} ({pct:.0f}%)", pct

# 同理：默认只报最高温的 zone，-c all 才列关键的几个
_TEMP_SHOW_ALL = False


def _format_temps(zones):
    """zones 是 [(label, 摄氏度), ...]。默认只取最高温；
    -c all 时只列 soc/cpu/gpu/battery 这几类关键 zone，降序最多 3 个。"""
    if not zones:
        return None
    if not _TEMP_SHOW_ALL:
        label, v = max(zones, key=lambda z: z[1])
        return f"{label}: {v:.0f}°C"
    best = {}
    for label, v in zones:
        if label not in best or v > best[label]:
            best[label] = v
    # zone 名各家不一（cpu-big-core3-1、soc_max、…），逐核的 zone 一堆，
    # 全列出来会被行宽截断。只留 soc / cpu / gpu / battery 这几类关键的，
    # 按温度取前 3；一个都不沾边就退回全部 zone，别为了筛选把字段弄空。
    key = {k: v for k, v in best.items()
           if any(s in k.lower() for s in ("soc", "cpu", "gpu", "battery"))}
    pool = key or best
    top = sorted(pool.items(), key=lambda kv: kv[1], reverse=True)[:3]
    return ", ".join(f"{label}: {v:.0f}°C" for label, v in top)


def f_temp():
    """温度：遍历 thermal zone。默认报最高的那个，-c all 列关键 zone。"""
    zones = []
    for p in sorted(Path("/sys/class/thermal").glob("thermal_zone*/temp")):
        try:
            v = int(read_file(str(p))) / 1000
            label = read_file(str(p.parent / "type")) or "thermal"
            zones.append((label, v))
        except Exception:
            continue
    return _format_temps(zones), None

def f_de():
    """桌面环境：优先 XDG_CURRENT_DESKTOP（图形会话里最准），
    SSH/TTY 下该变量为空，退而从运行中的进程判断（和 f_wm 同一套思路）。"""
    v = os.environ.get("XDG_CURRENT_DESKTOP")
    if v:
        return v, None
    # 兜底：从进程反推 DE（取第一个匹配，避免 GNOME Shell 等把 mutter 也算进去）
    de_map = {
        "plasmashell": "KDE", "kwin_wayland": "KDE",
        "gnome-shell": "GNOME", "xfce4-session": "XFCE",
        "lxqt-session": "LXQt", "mate-session": "MATE",
        "cinnamon": "Cinnamon", "budgie-daemon": "Budgie",
    }
    try:
        out = subprocess.run(["ps", "-eo", "comm="], capture_output=True,
                             text=True, timeout=3).stdout.splitlines()
        procs = {p.strip() for p in out}
        for proc, name in de_map.items():
            if proc in procs:
                return name, None
    except Exception:
        pass
    return None, None

def f_init():
    """Init 系统（从 PID 1 的 comm 猜）。"""
    init = read_file("/proc/1/comm")
    if not init:
        return None, None
    ver = run([init, "--version"], timeout=2)
    first = ver.splitlines()[0] if ver else ""
    if first and first.lower().startswith(init.lower()):
        # "systemd --version" 首行本身就是 "systemd 255 …"，再拼 init 名
        # 会变成 "systemd systemd 255 …"。
        return first, None
    return (f"{init} {first}" if first else init), None

def f_locale():
    loc = os.environ.get("LC_ALL") or os.environ.get("LANG")
    return (loc or None), None

def f_fonts():
    if shutil.which("fc-list"):
        n = len(run(["fc-list", ":"], timeout=5).splitlines())
        return (f"{n} (fontconfig)" if n else None), None
    return None, None

FIELDS = {
    "user": ("User", f_user), "os": ("OS", f_os), "kern": ("Kernel", f_kernel),
    "host": ("Host", f_host), "wm": ("WM", f_wm), "de": ("DE", f_de),
    "shell": ("Shell", f_shell), "term": ("Terminal", f_term),
    "cpu": ("CPU", f_cpu), "cpu_usage": ("CPU Usage", f_cpu_usage),
    "gpu": ("GPU", f_gpu),
    "mem": ("Memory", f_mem), "disk": ("Disk (/)", f_disk), "up": ("Uptime", f_up),
    "pkgs": ("Packages", f_pkgs), "res": ("Resolution", f_res),
    "theme": ("Theme", f_theme), "rice": ("rice", f_rice),
    # all 专属
    "ip": ("Local IP", f_ip), "vpn": ("VPN IP", f_vpn), "wifi": ("Wi-Fi", f_wifi),
    "bat": ("Battery", f_battery), "load": ("Load Average", f_loadavg),
    "procs": ("Processes", f_procs), "swap": ("Swap", f_swap),
    "temp": ("Temperature", f_temp), "init": ("Init System", f_init),
    "locale": ("Locale", f_locale), "fonts": ("Fonts", f_fonts),
    "datetime": ("Date & Time", f_datetime), "pubip": ("Public IP", f_pubip),
}

DEFAULT_GROUPS = {
    "system": ["os", "host", "kern", "wm", "shell", "term", "pkgs", "theme"],
    "hardware": ["cpu", "cpu_usage", "gpu", "res", "mem", "disk", "up", "rice"],
}

ALL_GROUPS = {
    "system": ["user", "os", "host", "kern", "init", "wm", "de", "shell", "term",
               "theme", "locale", "pkgs", "fonts", "up", "load", "procs", "datetime"],
    "hardware": ["cpu", "cpu_usage", "temp", "gpu", "res", "mem", "swap", "disk", "bat", "rice"],
    "network": ["ip", "pubip", "vpn", "wifi"],
}

# 预设：照 fastfetch -c PRESET 的机制。all 列出全部字段（检测不到的自动跳过）。
SORA_GROUPS = {
    "hardware": ["cpu", "cpu_usage", "gpu", "mem", "disk", "temp"],
    "software": ["os", "kern", "pkgs", "shell", "theme"],
    "desktop": ["wm", "de", "rice", "term", "res"],
    "time": ["up", "load", "procs"],
}

PRESETS = {
    "default": {"style": "grouped", "groups": DEFAULT_GROUPS},
    "minimal": {"style": "classic", "fields": ["os", "host", "kern", "wm", "cpu", "gpu", "mem", "up"]},
    # 快速启动预设：只采集稳定且本地可得的基础字段，不扫 WM、不测 CPU 占用、不联网。
    "quick": {"style": "classic", "fields": ["os", "kern", "cpu", "mem", "up"]},
    "all": {"style": "grouped", "groups": ALL_GROUPS},
    # 照 s0raLin/fastfetch-config 的四组配色布局（配 --theme sora 出四色效果）
    "sora": {"style": "grouped", "groups": SORA_GROUPS},
}

THEMES = {
    "arch": (23, 147, 209),
    "nord": (136, 192, 208),
    "dracula": (189, 147, 249),
    "gruvbox": (215, 153, 112),
    "kanagawa": (106, 198, 211),
    "rose": (233, 163, 201),
    "sora": (189, 147, 249),  # accent 取品红（time 组色），logo 跟着走
    # CLANNAD 彩蛋：浅粉取团子外皮，暗红取发夹/豆沙（见 GROUP_THEMES）
    "nagisa": (247, 182, 194),
    "dango": (247, 182, 194),  # 别名，指向同一套配色
}

NAGISA_TITLE = "古河渚"

# 台词池：程序本体不放任何原作台词，改从外部文件读。默认空，用户自己往里写。
# 查找顺序：$NAGISAFETCH_QUOTES → ~/.config/nagisafetch/quotes.txt → 仓库 examples/quotes.txt
def quote_sources():
    """环境变量指定路径时只认它，避免"文件写错位置却悄悄读了别的"这种迷惑行为。"""
    env = os.environ.get("NAGISAFETCH_QUOTES", "")
    if env:
        return (env,)
    return (
        "~/.config/nagisafetch/quotes.txt",
        os.path.join(os.path.dirname(os.path.abspath(__file__)), "examples", "quotes.txt"),
    )


def load_quotes():
    """读台词池；文件不存在就继续找下一个，存在但没内容则返回空列表。"""
    for cand in quote_sources():
        if not cand:
            continue
        p = Path(os.path.expanduser(cand))
        try:
            if not p.is_file():
                continue
            lines = [ln.strip() for ln in
                     p.read_text(encoding="utf-8", errors="replace").splitlines()]
        except OSError:
            continue
        return [ln for ln in lines if ln and not ln.startswith("#")]
    return []


def pick_quote(lines):
    """按日期取一句：同一天里连按几次都是同一句，隔天换。"""
    if not lines:
        return ""
    t = time.localtime()
    return lines[(t.tm_year * 366 + t.tm_yday) % len(lines)]

# 分组配色：硬件绿 / 软件黄 / 桌面蓝 / 时间品红（来自 s0raLin/fastfetch-config）
# 键同时兼容 default/all 预设的组名（system/network），让 --theme sora 在任何预设下都上色
GROUP_THEMES = {
    "sora": {
        "hardware": (114, 209, 114),  # 绿
        "software": (249, 196, 86),   # 黄
        "desktop": (88, 166, 255),    # 蓝
        "time": (189, 147, 249),      # 品红
        "system": (249, 196, 86),     # 兼容 default/all 的 system 组 → 黄
        "network": (88, 166, 255),    # 兼容 all 的 network 组 → 蓝
    },
    # 暗红重音：红色发夹 / 豆沙馅，盖住各预设的全部组名
    "nagisa": {g: (198, 84, 104) for g in
               ("hardware", "software", "desktop", "time", "system", "network")},
    # 三色团子：抹茶绿 / 樱粉 / 米白，时间组用豆沙红收尾（dango 串上的那点馅）
    "dango": {
        "hardware": (134, 179, 120),
        "software": (247, 182, 194),
        "desktop": (245, 240, 230),
        "time": (198, 84, 104),
        "system": (134, 179, 120),
        "network": (247, 182, 194),
    },
}

# --------------------------------------------------------------------------
# 渲染
# --------------------------------------------------------------------------

def label_for(key, label):
    """按环境微调标签。"""
    if key == "disk" and is_termux():
        return "Disk (~)"
    if key == "disk" and IS_WIN:
        return f"Disk ({os.environ.get('SystemDrive', 'C:').rstrip(':')})"
    return label

def build_lines(cfg, args, pal):
    """返回 (label, value, pct) 行；value 为 None 的字段自动跳过。"""
    groups = cfg.get("groups", DEFAULT_GROUPS)
    fields = cfg.get("fields")
    rows = []

    global _cpu_sample
    # 只有布局确实包含 cpu_usage 时才采样；quick/--field 等轻量模式不应为
    # 一个未显示的字段读取 /proc 两次。
    _cpu_sample = None
    wanted = set(fields if fields is not None else
                 (key for group in groups.values() for key in group))
    if "cpu_usage" in wanted:
        stat = _cpu_stat()
        if stat:
            _cpu_sample = stat + (time.monotonic(),)

    if args.style == "classic":
        # fields 显式给了（哪怕全是无效名、过滤后为空）也不回默认预设：
        # 空列表用 `or` 会被当成“没给”，全写错时静默渲染默认预设。
        order = fields if fields is not None else [k for g in groups.values() for k in g]
        for key in order:
            if key not in FIELDS:
                continue
            label, fn = FIELDS[key]
            if IS_WIN:
                fn = WIN_FIELDS.get(key, lambda: (None, None))
            try:
                val, pct = fn()
            except Exception:
                if DEBUG:
                    traceback.print_exc()
                continue
            if val is None:
                continue
            if isinstance(val, list):
                # 一个字段展开成多行（磁盘按分区），行内已自带标签
                rows.extend(val)
            else:
                rows.append((label_for(key, label), val, pct))
    else:
        for gname, keys in groups.items():
            got = []
            for key in keys:
                if key not in FIELDS:
                    continue
                label, fn = FIELDS[key]
                if IS_WIN:
                    fn = WIN_FIELDS.get(key, lambda: (None, None))
                try:
                    val, pct = fn()
                except Exception:
                    if DEBUG:
                        traceback.print_exc()
                    continue
                if val is None:
                    continue
                if isinstance(val, list):
                    got.extend(val)
                else:
                    got.append((label_for(key, label), val, pct))
            if got:
                rows.append((f"__GROUP__{gname}", "", None))
                rows.extend(got)
    return rows

def render(cfg, args, pal):
    rows = build_lines(cfg, args, pal)
    indent = "  "

    # 图片 logo 支持 left/top/auto，与字符 logo 使用相同的布局语义。
    img_seq = getattr(args, "_img_seq", None)
    if img_seq:
        img_w = args._img_cols
        text_lines = []
        if cfg.get("title"):
            text_lines.append(pal.bold + pal.key(cfg["title"]) + pal.reset)
            if cfg.get("subtitle"):
                text_lines.append(pal.dim + cfg["subtitle"] + pal.reset)
        cur = None
        for label, val, pct in rows:
            if label.startswith("__GROUP__"):
                cur = label.split("__GROUP__", 1)[1]
                text_lines.append(pal.group_key(cur, "✦ ") + pal.group_key(cur, cur))
            else:
                label_str = pal.group_key(cur, label) + pal.sep()
                if args.bars and pct is not None:
                    # 值后面追加条，百分比已经在值里，条不再重复报一次
                    rendered = f"{pal.val(val)} {pal.bar(pct, with_pct=False)}"
                else:
                    rendered = pal.val(val)
                text_lines.append(indent + label_str + rendered)

        try:
            cols = shutil.get_terminal_size(fallback=(80, 24)).columns
        except Exception:
            cols = 80
        gap = 2
        text_w = max((visible_len(t) for t in text_lines), default=20)
        position = getattr(args, "logo_position", "auto")
        if position == "auto":
            position = "top" if img_w + gap + text_w >= cols else "left"
        elif position == "left" and img_w + gap + 24 > cols:
            position = "top"  # 同字符 logo：并排塞不下就回退顶部，别整屏换行

        # 从当前行开始。下移光标到屏幕底部不会滚屏，所以先用换行预留
        # 图像区域，再相对上移；画图后恢复原位，不回屏幕左上角。
        img_rows = max(1, int(args._img_rows))
        reserve = min(img_rows, max(0, shutil.get_terminal_size().lines - 1))
        out = "\033[2J\033[3J\033[H" if args.clear_images else ""
        out += "\r\033[2K" + "\r\n\033[2K" * reserve
        if reserve:
            out += f"\033[{reserve}A"
        out += "\0337" + img_seq + "\0338"

        top = position == "top"
        if top:
            out += "\r\n" * img_rows
        offset = 0 if top else img_w + gap
        avail = cols if top else max(1, cols - offset - 1)
        for i, t in enumerate(text_lines):
            if i:
                out += "\r\n"
            # 左侧已画图的行只擦右边，避免清掉图片本身。
            out += f"\033[{offset + 1}G\033[K"
            out += (t if args.no_trim else trim_visible(t, avail)).rstrip()
        if not top:
            # print 自带最后一个换行，提示符应落在图文中较高的一侧下方。
            out += "\r\n" * max(0, img_rows - max(1, len(text_lines)))
        return out

    # 四色 logo 是（字符行, 颜色层）成对的，其余 logo 没有颜色层
    logo_src = ([(l, None) for l in LOGOS.get(args.logo, [])]
                if args.logo != "off" else [])
    if args.logo in LOGO_COLORS:
        logo_src = list(zip(LOGOS[args.logo], LOGO_COLORS[args.logo]))
    logo = [pair[0] for pair in logo_src]
    logo_w = max((len(l) for l in logo), default=0)

    # 终端宽度（SSH / 管道下 get_terminal_size 会 fallback 到 80）
    try:
        cols = shutil.get_terminal_size(fallback=(80, 24)).columns
    except Exception:
        cols = 80

    # 终端比 logo 还窄：先找同名的小号（ubuntu → ubuntu-small），实在没有才不画
    if logo and logo_w > cols:
        small = LOGOS.get(f"{args.logo}-small")
        if small:
            logo_src = [(l, None) for l in small]
            logo = [pair[0] for pair in logo_src]
            logo_w = max((len(l) for l in logo), default=0)
        if logo_w > cols:
            logo_src, logo, logo_w = [], [], 0

    # 先把文字行拼好（未截断），用于测量自然宽度并给两种布局复用
    text_rows = []
    current_group = None
    for label, val, pct in rows:
        if label.startswith("__GROUP__"):
            gname = label.split("__GROUP__", 1)[1]
            current_group = gname
            # 组标题和字段 key 都按组色上色（普通主题无组色配置时回退到 accent）
            text_rows.append(f"{pal.group_key(gname, '✦')} {pal.group_key(gname, gname)}")
        else:
            label_str = pal.group_key(current_group, label) + pal.sep()
            if args.bars and pct is not None:
                rendered = f"{pal.val(val)} {pal.bar(pct, with_pct=False)}"
            else:
                rendered = pal.val(val)
            text_rows.append(indent + label_str + rendered)
    text_w = max((visible_len(t) for t in text_rows), default=20)

    # logo 位置：照 fastfetch 的 --logo-position auto —— 窄到并排放不下就把 logo 挪到顶部
    position = getattr(args, "logo_position", "auto")
    if position == "auto":
        position = "top" if (logo and logo_w + 3 + text_w > cols) else "left"
    elif position == "left" and logo and logo_w + 3 + 24 > cols:
        # 显式要 left，但终端窄到连 24 列文字都塞不下：并排必然整屏换行，回退顶部
        position = "top"

    title_lines = []
    if cfg.get("title"):
        title_lines.append(pal.bold + pal.key(cfg["title"]) + pal.reset)
        if cfg.get("subtitle"):
            title_lines.append(pal.dim + cfg["subtitle"] + pal.reset)

    out_lines = []
    if position == "top" and logo:
        # 顶部布局：logo 独占上方，文字用整行宽度（省略号更少）
        for _i, _l in enumerate(logo):
            out_lines.append(pal.logo_line(_l.rstrip(), logo_src[_i][1]))
        if title_lines:
            out_lines.append("")
            out_lines.extend((indent + t) if args.no_trim else trim_visible(indent + t, cols)
                             for t in title_lines)
        if text_rows:
            out_lines.append("")
        for text in text_rows:
            out_lines.append((text if args.no_trim else trim_visible(text, cols)).rstrip())
    else:
        # 并排布局：文字截断到终端剩余宽度，防止回绕压到 logo 上
        avail = min(cols, max(cols - logo_w - 3, 24)) if logo else cols
        title_pad = (" " * (logo_w + 3)) if logo else indent
        for t in title_lines:
            line = title_pad + t
            out_lines.append(line if args.no_trim else trim_visible(line, cols))
        if title_lines:
            out_lines.append("")
        nlines = max(len(text_rows), len(logo))
        for i in range(nlines):
            if i < len(logo):
                logo_part = pal.logo_line(logo[i].rstrip().ljust(logo_w), logo_src[i][1])
            else:
                logo_part = " " * logo_w
            text = text_rows[i] if i < len(text_rows) else ""
            if text and not args.no_trim:
                text = trim_visible(text, avail)
            # 没有 logo 时不能再拼那 3 格间隔，否则文字无端右移、还会顶出终端
            out_lines.append(f"{logo_part}   {text}".rstrip() if logo else text.rstrip())
    return "\n".join(out_lines)

# --------------------------------------------------------------------------
# main
# --------------------------------------------------------------------------

def _validate_config(cfg):
    """校验用户配置结构，避免合法 JSON 触发 Python TypeError/AttributeError。"""
    if not isinstance(cfg, dict):
        sys.exit(f"config error: root must be an object, got {type(cfg).__name__}")
    if "style" in cfg and cfg["style"] not in ("grouped", "classic"):
        sys.exit("config error: style must be grouped or classic")
    if "fields" in cfg:
        if not isinstance(cfg["fields"], list) or not all(isinstance(x, str) for x in cfg["fields"]):
            sys.exit("config error: fields must be an array of strings")
    if "groups" in cfg:
        groups = cfg["groups"]
        if not isinstance(groups, dict):
            sys.exit(f"config error: groups must be an object, got {type(groups).__name__}")
        for name, fields in groups.items():
            if not isinstance(name, str) or not isinstance(fields, list) or not all(isinstance(x, str) for x in fields):
                sys.exit(f"config error: groups.{name} must be an array of strings")
    return cfg

def load_config(path):
    """-c 既可接预设名，也可接 JSON 配置文件路径（同 fastfetch）。"""
    if path in PRESETS:
        cfg = json.loads(json.dumps(PRESETS[path]))  # deep copy
        cfg["_preset"] = path
        return cfg
    cfg = dict(groups=DEFAULT_GROUPS)
    if path:
        p = Path(os.path.expanduser(path))
        # 路径敲错、JSON 写坏都直接退出。以前只警告一声就按 default 渲染，
        # 输出看着正常，配置却一点没生效。
        if not p.exists():
            sys.exit(f"config not found: {path}")
        try:
            loaded = json.loads(p.read_text(encoding="utf-8"))
            _validate_config(loaded)
            cfg.update(loaded)
        except SystemExit:
            raise
        except Exception as e:
            sys.exit(f"config error: {e}")
        if "fields" in cfg and "style" not in cfg:
            # fields 只在 classic 风格下生效，grouped 只认 groups
            cfg["style"] = "classic"
        bad = [k for k in cfg.get("fields", []) if k not in FIELDS]
        if cfg.get("fields") and not [k for k in cfg["fields"] if k in FIELDS]:
            # 全写错时不再静默渲染默认预设：和“路径写错、JSON 写坏直接退出”一致。
            # sys.exit(字符串) 本身就会把消息打到 stderr，这里不再另行打印，避免重复。
            sys.exit(f"unknown field(s) in config: {', '.join(bad)}")
        if bad:
            # 和 --field 一样只警告不退出。写错的字段名以前直接跳过，输出里少一行
            # 也没人知道为什么（kernel / kern 就很容易拼错）
            print(f"unknown field(s) in config: {', '.join(bad)}", file=sys.stderr)
    return cfg

def main():
    # Windows 控制台默认 GBK，输出 █ ✦ ° 等字符会抛 UnicodeEncodeError。
    # 强制切 UTF-8；reconfigure 在 Python 3.7+ 可用，老版本忽略。
    if IS_WIN:
        for stream in (sys.stdout, sys.stderr):
            try:
                stream.reconfigure(encoding="utf-8", errors="replace")
            except Exception:
                pass
    # logo 名单从 LOGOS 现算，加新 logo 就不用再回来改 help（1.0.7 之前就是漏了 ubuntu）
    _logo_names = " / ".join(sorted(k for k in LOGOS if k != "arch-full"))
    ap = argparse.ArgumentParser(
        description="nagisafetch — 零依赖、可换主题的系统信息小工具",
        formatter_class=argparse.RawDescriptionHelpFormatter,
        epilog=(
            "预设:\n"
            "  default   常用字段（默认）\n"
            "  all       全部已实现字段，检测不到的自动跳过\n"
            "  minimal   只留最核心几行\n"
            "  quick     快速启动（不扫描 WM、不采集 CPU 占用）\n"
            "  sora      四组布局（硬件/软件/桌面/时间），配 --theme sora 出四色\n"
            f"\n主题: {' / '.join(THEMES)}\n"
            "\n示例:\n"
            "  nagisafetch                        默认\n"
            "  nagisafetch -c all                 全部字段\n"
            "  nagisafetch --logo ubuntu          指定字符 logo\n"
            "  nagisafetch -c all --theme sora    四色分组\n"
            "\n更多: --list-presets / --list-themes / --list-fields / --list-logos"
        ),
    )
    ap.add_argument("--version", action="version", version=f"nagisafetch {__version__}")
    ap.add_argument("-c", "--config", default="default",
                    help=f"预设名 ({'|'.join(PRESETS)}) 或 JSON 配置文件路径；默认 default")
    ap.add_argument("--theme", choices=list(THEMES), default="arch", metavar="NAME",
                    help=f"配色主题，默认 arch。可选: {' / '.join(THEMES)}")
    ap.add_argument("--logo", default=None,
                    help=f"字符 logo: {_logo_names} / off；默认按系统发行版自动检测")
    ap.add_argument("--logo-image", metavar="PNG",
                    help="用 PNG 图片代替字符 logo（协议由 --logo-protocol 决定）；"
                         "显式给了 --logo 时以 --logo 为准")
    ap.add_argument("--logo-protocol", default="auto", metavar="auto|kitty|sixel",
                    help="图片协议：auto 自动选（kitty > sixel）；"
                         "sixel 需 Windows Terminal 1.22+ / Konsole 22.04+；"
                         "kitty 需 kitty/WezTerm/Ghostty（旧值 ansi 已移除，退回字符 logo）")
    ap.add_argument("--logo-image-width", type=int, default=40,
                    help="图片 logo 字符宽度，默认 40（高度按比例推算）")
    ap.add_argument("--logo-position", choices=("auto", "left", "top"), default="auto",
                    help="auto 按终端宽度自适应（窄屏 logo 挪到顶部），left/top 强制")
    ap.add_argument("--no-color", action="store_true",
                    help="禁用 ANSI 颜色与图片 logo（管道、日志里用）")
    ap.add_argument("--offline", action="store_true",
                    help="禁止公网查询（例如 -c all 中的 Public IP）")
    ap.add_argument("--clear-images", action="store_true",
                    help="图片 logo 渲染前清除屏幕和滚动历史（默认不清除）")
    ap.add_argument("--style", choices=("grouped", "classic"), default=None,
                    help="排版风格；默认跟随预设")
    ap.add_argument("--bars", choices=("on", "off"), default="off",
                    help="内存/磁盘/CPU 画占用条；默认 off")
    ap.add_argument("--no-trim", action="store_true",
                    help="不按终端宽度截断长字段（默认截断，防止回绕压 logo）")
    ap.add_argument("--field", nargs="+", metavar="KEY",
                    help="只显示指定字段（覆盖预设的字段列表）")
    ap.add_argument("--title", help="覆盖顶部标语")
    ap.add_argument("--list-presets", action="store_true", help="列出可用预设")
    ap.add_argument("--list-themes", action="store_true", help="列出可用主题")
    ap.add_argument("--list-fields", action="store_true", help="列出可用字段名")
    ap.add_argument("--list-logos", action="store_true", help="列出可用字符 logo")
    # 默认参数文件：~/.config/nagisafetch/default-args 里写命令行参数（shell 风格，支持引号）。
    # 前置到 argv，用户显式参数在后会覆盖。文件不存在则无影响（AstrBot/Termux 不受牵连）。
    # 兼容旧路径 ~/.config/sysfetch/default-args（老用户升级不丢配置）。
    # Windows 额外认 %APPDATA%\nagisafetch\default-args（安装脚本写这里）
    defaults_path = None
    _cands = ["~/.config/nagisafetch/default-args", "~/.config/sysfetch/default-args"]
    if IS_WIN and os.environ.get("APPDATA"):
        _cands.insert(0, os.path.join(os.environ["APPDATA"], "nagisafetch", "default-args"))
    for _cand in _cands:
        _p = Path(os.path.expanduser(_cand))
        if _p.is_file():
            defaults_path = _p
            break
    try:
        if defaults_path is not None:
            # utf-8-sig：安装器和记事本存出来的文件带 BOM。按 utf-8 读，BOM 会粘在
            # 第一个参数前面，argparse 报 unrecognized arguments，每次启动都失败。
            extra = split_args(defaults_path.read_text(encoding="utf-8-sig", errors="replace"))
            sys.argv = [sys.argv[0]] + extra + sys.argv[1:]
    except Exception as e:
        print(f"default-args 读取失败，忽略: {e}", file=sys.stderr)
    args = ap.parse_args()
    global OFFLINE
    OFFLINE = args.offline
    # 显式给了 --logo（包括 --logo off）就以它为准：--logo 默认是 None，
    # 解析后非 None 说明它在命令行或 default-args 里出现过。只看命令行
    # 会漏掉 default-args 里的 --logo，--logo-image 照样生效并把字符
    # logo 顶掉，用户会以为 --logo 没起作用。
    if args.logo is not None:
        args.logo_image = None
    # 防止极端宽度参数令图片渲染申请过多内存；也不能比终端还宽——Sixel 是按列
    # 定位的，超出终端宽度会被裁掉，图和文字就对不上了。
    try:
        _term_cols = shutil.get_terminal_size(fallback=(80, 24)).columns
    except Exception:
        _term_cols = 80
    args.logo_image_width = max(1, min(200, _term_cols, args.logo_image_width))

    if args.list_presets:
        print("available presets:", ", ".join(PRESETS))
        return
    if args.list_themes:
        print("available themes:", ", ".join(THEMES))
        return
    if args.list_fields:
        print("available fields:", ", ".join(sorted(FIELDS)))
        return
    if args.list_logos:
        # 顺带报出每个 logo 的宽度，窄终端一眼看出塞不塞得下
        for name, art in LOGOS.items():
            w = max((len(line) for line in art), default=0)
            print(f"{name:<14} {w} cols")
        return

    global _GPU_SHOW_ALL, _DISK_SHOW_ALL, _TEMP_SHOW_ALL
    cfg = load_config(args.config)
    # all 专属的展开（全部 GPU / 全部磁盘）不能只认 "-c all" 这四个字：
    # JSON 配置写得和 all 预设等价时也要触发——groups 等于 ALL_GROUPS，
    # 或 fields 盖满全部 31 个字段。default / minimal / sora 仍是 False。
    _GPU_SHOW_ALL = _DISK_SHOW_ALL = _TEMP_SHOW_ALL = (
        cfg.get("_preset") == "all"
        or cfg.get("groups") == ALL_GROUPS
        or set(cfg.get("fields") or ()) >= set(FIELDS)
    )
    # --field 覆盖：切到 classic 风格，只渲染指定字段
    if args.field:
        bad = [k for k in args.field if k not in FIELDS]
        cfg["fields"] = [k for k in args.field if k in FIELDS]
        if not cfg["fields"]:
            # 全写错时直接退出，不静默渲染默认预设（和 -c 路径/JSON 写坏一致）。
            # sys.exit(字符串) 本身就会把消息打到 stderr，这里不再另行打印，避免重复。
            sys.exit(f"unknown field(s): {', '.join(bad)}")
        if bad:
            print(f"unknown field(s): {', '.join(bad)}", file=sys.stderr)
        cfg.pop("groups", None)
        args.style = "classic"
    if args.style is None:
        args.style = cfg.get("style", "grouped")
    if args.title:
        cfg["title"] = args.title
    # CLANNAD 彩蛋主题：只在缺 title/subtitle 时补上，用户自带配置优先。
    # 台词一律来自外部 quotes.txt，程序里不留原作文本。
    if args.theme in ("nagisa", "dango"):
        cfg.setdefault("title", NAGISA_TITLE)
        if not cfg.get("subtitle"):
            quote = pick_quote(load_quotes())
            if quote:
                cfg["subtitle"] = quote
    if args.logo is None:
        args.logo = detect_logo()
    if args.logo != "off" and args.logo not in LOGOS:
        print(f"unknown logo: {args.logo} (可用: off, {', '.join(LOGOS)})", file=sys.stderr)
        args.logo = "off"
    # 图片 logo 校验与编码：先定协议，再编码成数据流，结果缓存给 render 复用。
    # 必须先确认终端/编码成功——否则收到不支持的转义序列时，配套的清屏+右移
    # 照做，结果是图没画出来、ASCII logo 也被跳过，等于整个 logo 都没了。
    args._img_seq = args._img_rows = args._img_cols = None
    if args.no_color and args.logo_image:
        # --no-color 是给管道和日志准备的，图片 logo 吐的都是转义序列，
        # 重定向到文件就是满屏乱码。干脆退回字符 logo，并说明一句，
        # 免得用户以为 --logo-image 配置没生效。
        print("logo-image: --no-color 下不渲染图片，改用字符 logo", file=sys.stderr)
        args.logo_image = None
    if args.logo_image and args.logo_protocol == "ansi":
        # 兼容老的 default-args：ansi 半块图观感太差，1.1.0 起移除，
        # 但老配置里写着这个值时不能直接崩，提示一句退回字符 logo。
        print("logo-image: ansi 半块图已移除（观感太差），退回字符 logo", file=sys.stderr)
        args.logo_image = None
    if args.logo_image:
        want = args.logo_protocol
        if want == "auto":
            # kitty 终端用原生协议（画质最好，数据走文件路径让终端自己读）；
            # 其次是 Sixel——Windows Terminal 1.22+ / Konsole 22.04+ 原生支持。
            # 两者都不可用就不画图：ANSI 半块马赛克已移除，直接用字符 logo。
            if kitty_graphics_ok():
                proto = "kitty"
            elif not IS_WIN and os.environ.get("TERM", "").lower() in ("", "dumb"):
                # 管道/哑终端：吐转义没有意义。Windows 上 TERM 天然为空
                # （ConPTY 不设这个变量），不能拿它当「没有终端」的证据。
                proto = None
            elif sixel_ok():
                proto = "sixel"
            else:
                proto = "none"
        elif want in ("kitty", "sixel"):
            proto = want
            # 显式 kitty 但终端不支持：给出更具体的提示（下面不重复打通用提示）
            if want == "kitty" and not kitty_graphics_ok():
                print("logo-image: 当前终端不支持 kitty 协议（需 kitty/WezTerm/Ghostty），"
                      "退回字符 logo", file=sys.stderr)
                proto = "off"
        else:
            print(f"logo-image: 未知协议 {want}，退回字符 logo", file=sys.stderr)
            proto = "off"
        if proto is None:
            print("logo-image: 当前终端无可用的图形输出，退回字符 logo", file=sys.stderr)
            args.logo_image = None
        elif proto == "none":
            print("logo-image: 当前终端不支持 kitty/sixel，退回字符 logo", file=sys.stderr)
            args.logo_image = None
        elif proto == "off":
            args.logo_image = None
        else:
            # 图片是外部输入：任何解码/编码异常都当渲染失败退回 ASCII，
            # 不能让堆栈冒到用户面前把整个程序打崩。
            try:
                if proto == "kitty":
                    seq, rows = kitty_image_escape(args.logo_image, width=args.logo_image_width)
                    cols = args.logo_image_width
                else:
                    _cw, _ch = sixel_cell_px()
                    seq, rows, cols = sixel_image_escape(
                        args.logo_image, width=args.logo_image_width,
                        px_per_col=_cw, px_per_row=_ch)
            except (ValueError, IndexError, OverflowError, struct.error, zlib.error) as exc:
                print(f"logo-image: 渲染失败，退回 ASCII（{exc}）", file=sys.stderr)
                seq, rows, cols = None, 0, 0
            if seq is None:
                # 文件不存在 / 是 JPEG / 非 PNG / 太大：给出明确提示后退回 ASCII
                try:
                    with open(os.path.expanduser(args.logo_image), "rb") as _fh:
                        head = _fh.read(24)
                except OSError:
                    print(f"logo-image: 读不到文件: {args.logo_image}（退回 ASCII）",
                          file=sys.stderr)
                else:
                    if head[:3] == b"\xff\xd8\xff":
                        print("logo-image: 是 JPEG——只支持 PNG，请先转成 PNG"
                              "（如 magick in.jpg out.png）", file=sys.stderr)
                    else:
                        size = png_size(head)
                        if proto == "sixel" and size and size[0] * size[1] > MAX_PIXELS:
                            # 超限和「不是 PNG」以前是同一句提示，合法的大图也被说成文件坏了
                            print(f"logo-image: 图片 {size[0]}x{size[1]}，共 "
                                  f"{size[0] * size[1] / 1e4:.0f} 万像素，超过 Sixel 的上限 "
                                  f"{MAX_PIXELS / 1e4:.0f} 万（纯 Python 解码太慢），"
                                  "先缩小一点（退回 ASCII）", file=sys.stderr)
                        else:
                            print(f"logo-image: 不是有效 PNG: {args.logo_image}（退回 ASCII）",
                                  file=sys.stderr)
                args.logo_image = None
            else:
                args.img_protocol_used = proto
                args._img_seq, args._img_rows, args._img_cols = seq, rows, cols
    args.bars = args.bars == "on"

    accent = (0, 0, 0) if args.no_color else THEMES[args.theme]
    group_colors = {} if args.no_color else GROUP_THEMES.get(args.theme, {})
    pal = Palette(accent, group_colors)
    if args.no_color:
        pal.key = lambda s: s
        pal.group_key = lambda g, s: s
        pal.logo = lambda s: s
        pal.logo_line = lambda s, c=None: s
        pal.sep = lambda s=": ": s
        pal.bold = pal.dim = pal.reset = ""
        def _plain_bar(pct, width=10, with_pct=True):
            # 无色模式也要画出条，只去掉颜色；之前这里直接退化成百分比，条整块没了
            filled = max(0, min(width, int(round(pct / 100 * width))))
            body = "█" * filled + "░" * (width - filled)
            return f"{body} {pct:.0f}%" if with_pct else body
        pal.bar = _plain_bar

    global pal_reset_cache
    pal_reset_cache = pal.reset
    print(render(cfg, args, pal))

if __name__ == "__main__":
    main()
