# nagisafetch

![tests](https://github.com/ibukifuuko-arch/nagisafetch/actions/workflows/tests.yml/badge.svg)
![Python 3.8+](https://img.shields.io/badge/Python-3.8%2B-3776AB?logo=python&logoColor=white)
![License MIT](https://img.shields.io/badge/License-MIT-yellow)
![Zero dependencies](https://img.shields.io/badge/dependencies-zero-brightgreen)
![Linux / Termux / Windows](https://img.shields.io/badge/Platform-Linux%20%7C%20Termux%20%7C%20Windows-4B5563)

查系统信息的小工具。纯 Python 标准库写的，一个依赖都不用装。Linux / Termux / Windows 三端共用同一份脚本，Windows 下自动切到原生适配层。

## NagisaFetch for Android

原生 Material Design 3 Android 客户端位于 [`android/`](android/)。它保留 NagisaFetch 的主题、立绘和台词约定，并提供动态设备信息、可选 Shizuku/Root 只读采样与前台自动重连。

详见 [`android/README.md`](android/README.md)。

## 版本线

NagisaFetch 的命令行版和 Android 版是同一项目下的两条独立版本线，不强行共用一个版本号：

| 产品 | 当前版本 | 工程目录 | 发布说明 |
|---|---:|---|---|
| NagisaFetch CLI | `1.1.3` | 仓库根目录 | Python 标准库命令行工具 |
| NagisaFetch for Android | `0.5.2` | [`android/`](android/) | 原生 Java、Android Views、Material Design 3 |

Android 版的版本号不会跟随 CLI 的 `1.1.x` 递增。发布 Android 版本时使用独立的版本标题和标签，例如 `NagisaFetch for Android 0.5.2` / `android-v0.5.2`，不要把它误写成 CLI 的 `v1.1.3`。这样 PyPI、命令行安装包和 Android APK 的更新记录就不会混在一起。

### NagisaFetch for Android

Android 客户端提供动态设备信息、MD3 设置页、四套主题、用户自带立绘与台词、可选 Shizuku/Root 只读采样，以及已授权增强采样的前台自动重连。发行包不捆绑角色图片或台词，详细构建说明见 [`android/README.md`](android/README.md)。


布局这套是从 [fastfetch](https://github.com/fastfetch-cli/fastfetch) 那儿学来的，`-c PRESET` 选预设，检测不到的字段直接跳过，不写死某个发行版或桌面环境。31 个字段、9 套主题、10 个 ASCII logo，也能贴一张 PNG 当 logo（kitty / sixel 两种图片协议）。

`nagisafetch -c sora`，去了颜色：

```
✦ hardware
  CPU: Intel(R) Core(TM) i3 CPU M 380 @ 2.53GHz (2c/4t)
  CPU Usage: 16%
  GPU: AMD/ATI Park [Mobility Radeon HD 5430]
  Memory: 2.6 GiB / 3.7 GiB (70%)
  Disk (/): 19.1 GiB / 31.2 GiB (61%)
  Temperature: acpitz: 58°C
✦ software
  OS: Arch Linux (x86_64)
  Kernel: 6.18.63-3-lts
  Packages: 1152 (pacman)
  Shell: fish
✦ desktop
  WM: niri
  Terminal: kitty
  Resolution: 1366x768
✦ time
  Uptime: 2h 34m
  Load Average: 0.12 0.28 0.59
  Processes: 244
```

## 它能干什么

- 预设照着 fastfetch 做。`-c default|minimal|quick|all|sora`，`-c all` 把所有字段都列出来；`quick` 只采集基础字段，适合 Shell 启动。
- 9 套主题。arch、nord、dracula、gruvbox、kanagawa、rose 是单色，sora 是分组四色，nagisa 是浅粉单色，dango 是三色团子（抹茶绿 / 樱粉 / 米白，时间组豆沙红）。
- 自动检测发行版、WM 等，读不到就跳过这一项。
- Termux 上也能跑。
- 图片 logo 用 `--logo-image` 传 PNG，支持 kitty graphics、Sixel 两种协议；kitty 系终端与 Windows Terminal 1.22+ 自动走原生协议，其余终端（含 SSH）只画字符 logo
- 窗口窄的时候 logo 自动挪到顶上，不跟文字挤一块。

## 安装

Python 3.8 以上。

### PyPI

已发布到 PyPI，推荐使用 `pipx` 或 `uv` 安装：

```bash
pipx install nagisafetch
# 或
uv tool install nagisafetch
```

也可以直接使用 pip：

```bash
pip install nagisafetch
```

### Linux / Termux

跑一键脚本，自动装好并验证。**国内网络推荐 CNB 源**（GitHub 有时连不上）：

```bash
curl -fsSL https://cnb.cool/ibukifuuko/nagisafetch/-/git/raw/master/install-cn.sh | bash
```

能访问 GitHub 的话，用原始源也一样：

```bash
curl -fsSL https://raw.githubusercontent.com/ibukifuuko-arch/nagisafetch/master/install.sh | bash
```

不想跑脚本，手动也行（把链接换成 GitHub 源同样可以）：

```bash
mkdir -p ~/.local/bin
curl -fsSL https://cnb.cool/ibukifuuko/nagisafetch/-/git/raw/master/nagisafetch \
  -o ~/.local/bin/nagisafetch
chmod +x ~/.local/bin/nagisafetch
```

记得把 `~/.local/bin` 加进 `PATH`，然后直接敲 `nagisafetch`。

### Windows 10/11

系统里有 Python 3.8+ 就行：winget 装的、微软商店的、绿色版解压出来的都可以。

CNB 源一行装，PowerShell 里贴：

```powershell
irm https://cnb.cool/ibukifuuko/nagisafetch/-/git/raw/master/install-cn.ps1 -OutFile $env:TEMP\install-cn.ps1; if ($?) { powershell -ExecutionPolicy Bypass -File $env:TEMP\install-cn.ps1 }
```

Python 不在 PATH 里（绿色版解压的、装了多个版本想指定某一个），显式给路径：

```powershell
# 一行装：后面加 -Python 就行
irm https://cnb.cool/ibukifuuko/nagisafetch/-/git/raw/master/install-cn.ps1 -OutFile $env:TEMP\install-cn.ps1; if ($?) { powershell -ExecutionPolicy Bypass -File $env:TEMP\install-cn.ps1 -Python "C:\py312\python.exe" }

# 存文件也一样
powershell -ExecutionPolicy Bypass -File .\install-cn.ps1 -Python "C:\py312\python.exe"

# 或者先设环境变量
$env:NF_PYTHON = "C:\py312\python.exe"
irm https://cnb.cool/ibukifuuko/nagisafetch/-/git/raw/master/install-cn.ps1 -OutFile $env:TEMP\install-cn.ps1; if ($?) { powershell -ExecutionPolicy Bypass -File $env:TEMP\install-cn.ps1 }
```

绿色版去[华为云镜像](https://mirrors.huaweicloud.com/python/3.12.10/)下 `python-3.12.10-embed-amd64.zip`，解压到任意目录就能用，不用安装。

能访问 GitHub 的话走本地方式：把仓库里那个 `nagisafetch`（无扩展名的）和 `install.ps1` 放同一目录，

```powershell
powershell -ExecutionPolicy Bypass -File .\install.ps1
```

装完做了这些事：脚本拷到 `%LOCALAPPDATA%\nagisafetch\nagisafetch.py`，旁边生成 `nagisafetch.cmd` 启动器（内含 `chcp 65001`，免得方块字符和 `✦` 在 936 代码页的控制台里变乱码），目录加进用户 PATH，写一份 `%APPDATA%\nagisafetch\default-args`，最后跑一次自检。**重开终端**后敲 `nagisafetch`。

不想用了删三处：`%LOCALAPPDATA%\nagisafetch\` 目录、`%APPDATA%\nagisafetch\` 目录、用户 PATH 里那一条。

## 用法

```bash
nagisafetch                      # 默认预设
nagisafetch -c all               # 全部字段（检测不到的自动跳过）
nagisafetch -c minimal           # 精简
nagisafetch -c quick             # 快速启动（不扫描 WM、不采集 CPU 占用）
nagisafetch -c sora --theme sora # 四色分组布局
nagisafetch --theme rose         # 换主题色
nagisafetch --bars on            # 内存/磁盘/CPU 在值后面追加进度条
nagisafetch --field cpu mem gpu  # 只显示指定字段
nagisafetch --logo off           # 不要 logo
nagisafetch --offline            # 禁止 -c all 查询公网 IP
nagisafetch --clear-images       # 图片 logo 前清屏（默认不清除终端历史）
nagisafetch --list-fields        # 列出所有可用字段
nagisafetch --list-logos         # 列出所有 logo 和各自的列宽
nagisafetch --logo ubuntu-small  # 窄终端用的小号 logo
```

完整参数看 `nagisafetch --help`。

哪个字段该出来却没出来，加 `NAGISAFETCH_DEBUG=1` 跑一次，字段函数抛的异常会打到 stderr。

`-c all` 默认会通过 HTTPS 查询公网 IPv4；不希望联网时使用 `--offline`。图片 logo 默认不会清除终端滚动历史，只有显式传 `--clear-images` 才会清屏。

### 图片 logo（kitty / sixel）

```bash
# kitty / WezTerm / Ghostty：自动识别，走 kitty graphics 协议
nagisafetch --logo-image ~/wallpaper.png --logo-image-width 22

# Windows Terminal 1.22+ / Konsole 22.04+：自动识别，走 Sixel（像素级真彩）
nagisafetch --logo-image ~/.config/nagisafetch/logo.png --logo-image-width 22
```

只收 PNG，JPEG 得先转一下。Sixel 这边是纯 Python 解码，100 万像素以上的图不收，会提示你先缩小；kitty 那边图交给终端自己读，不设限。两者都不支持时（SSH、老终端、手机）不画图，退回字符 logo。半块字符图是上一版的妥协，22 列宽只有 22 个横向采样点，看着像马赛克，1.1.0 起移除。

`--logo-protocol` 三个值：

| 值 | 行为 |
|---|---|
| `auto`（默认） | 按终端能力选：kitty > sixel；都没有就不画图 |
| `kitty` | 强制 kitty graphics，终端不支持就退回字符 logo |
| `sixel` | 强制 Sixel，画质最好；终端不支持时会把序列当正文吐出来，满屏乱码 |

Sixel 的自动检测看环境变量：`WT_SESSION`（Windows Terminal）、`KONSOLE_VERSION` ≥ 220400、`TERM` 为 `foot`/`mlterm`/`yaft`、`TERM_PROGRAM=iTerm.app`。SSH 会把这些标识过滤掉，所以远端一律当不支持，直接画字符 logo——这是故意的，误判成支持的代价是满屏乱码，比没图更难受。

终端明明支持却被判成不支持，显式指定就好：

```bash
nagisafetch --logo-protocol sixel --logo-image ~/wallpaper.png   # 强制
NAGISAFETCH_NO_SIXEL=1 nagisafetch                                # 关掉自动检测
```

宽度用 `--logo-image-width` 调，高度按比例算。

### 默认参数文件

在 `~/.config/nagisafetch/default-args` 里写命令行参数，按 shell 的风格写，每次启动自动带上：

```
-c sora --theme rose --logo-image ~/.config/nagisafetch/logo.png --logo-image-width 22
```

命令行里显式传的参数会盖掉文件里的同名参数。

### 台词池

`--theme nagisa` / `--theme dango` 会在标题下面放一句台词，但 nagisafetch 本体一句都不带，全从外部文件读：

| 顺序 | 位置 |
|---|---|
| 1 | `$NAGISAFETCH_QUOTES` 指向的文件（设了就只认它） |
| 2 | `~/.config/nagisafetch/quotes.txt` |
| 3 | 仓库里的 `examples/quotes.txt` |

一行一句，`#` 开头是注释，空行忽略。同一天里反复运行是同一句，隔天换下一句。三个位置都没有文件时不显示副标题，也不会报错。

## 主题与预设

| 预设 | 说明 |
|---|---|
| `default` | 常用字段，分组布局 |
| `minimal` | 只留核心几行 |
| `all` | 全部 31 个字段 |
| `sora` | 四组布局（硬件/软件/桌面/时间），配 `--theme sora` 出四色效果 |

| 主题 | 颜色 |
|---|---|
| `arch` | Arch 蓝 |
| `nord` | Nord 冰蓝 |
| `dracula` | Dracula 紫 |
| `gruvbox` | Gruvbox 橙 |
| `kanagawa` | Kanagawa 青 |
| `rose` | 玫瑰粉 |
| `sora` | 分组四色（需配 sora 预设） |
| `nagisa` | 浅粉单色 + 顶部「古河渚」标题 |
| `dango` | 三色团子：硬件抹茶绿 / 软件樱粉 / 桌面米白 / 时间豆沙红 |

## 字段

`--list-fields` 列出全部。常用的这些：OS、Host、Kernel、Uptime、Load Average、Processes、CPU、CPU Usage、GPU、Temperature、Memory、Swap、Disk、Battery、Packages、Shell、Terminal、WM、DE、Resolution、Locale、Fonts、Local/Public IP、VPN、Wi-Fi、Date & Time。

## 平台

- Linux：Arch、Debian/Ubuntu、Fedora 都能跑；包数只认 pacman 和 dpkg，Fedora 上这一项会是空的
- Android (Termux)：适配过，温度、进程、`/proc/stat` 这几项受 Android 权限限制，读不到就自动跳过
- Windows 10/11：原生支持，不用 WSL。

## Windows 注意事项

- 启动快，不冷启 PowerShell。
- 台式机没电池时 `Battery` 字段自动跳过，不会显示 `-1%`。
- 温度默认跳过，设 `NF_WIN_WMI_TEMP=1` 可开启。
- Windows Terminal 1.22 起原生支持 Sixel，图片 logo 会自动走 Sixel；更老的版本（以及 ConHost）不画图，只显示字符 logo。SSH 到本机跑时拿不到终端标识，同样只显示字符 logo，本地也不需要放那张图。
- 字体建议 Nerd Font（如 JetBrainsMono NFM）。
- 默认参数文件除了 `~\.config\nagisafetch\default-args`，也认 `%APPDATA%\nagisafetch\default-args`。

## License

MIT，全文见 [LICENSE](LICENSE)。

本项目包含来自 [fastfetch](https://github.com/fastfetch-cli/fastfetch) 和 [neofetch](https://github.com/dylanaraps/neofetch) 的 ASCII 字符画，两者的 MIT 许可与版权声明见 [NOTICE](NOTICE)。

发行版名称与标志归各自所有者，本项目仅在显示当前系统的场景下描述性使用；Clannad 及其角色、台词归 Key / VisualArts 所有。本项目与上述任何一方均无关联。
