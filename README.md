# nagisafetch

![tests](https://github.com/ibukifuuko-arch/nagisafetch/actions/workflows/tests.yml/badge.svg)
![Python 3.8+](https://img.shields.io/badge/Python-3.8%2B-3776AB?logo=python&logoColor=white)
![License MIT](https://img.shields.io/badge/License-MIT-yellow)
![Zero dependencies](https://img.shields.io/badge/dependencies-zero-brightgreen)
![Linux / Termux / Windows](https://img.shields.io/badge/Platform-Linux%20%7C%20Termux%20%7C%20Windows-4B5563)

查系统信息的小工具。纯 Python 标准库写的，一个依赖都不用装。Linux / Termux / Windows 三端共用同一份脚本，Windows 下自动切到原生适配层。

布局这套是从 [fastfetch](https://github.com/fastfetch-cli/fastfetch) 那儿学来的，`-c PRESET` 选预设，检测不到的字段直接跳过，不写死某个发行版或桌面环境。31 个字段、9 套主题、8 个 ASCII logo，也能贴一张 PNG 当 logo（kitty / ansi / sixel 三种图片协议）。

```
✦ hardware
  CPU:        Intel(R) Core(TM) i3 CPU M 380 @ 2.53GHz (2c/4t)
  CPU Usage:  16%
  GPU:        AMD/ATI Park [Mobility Radeon HD 5430]
  Memory:     2.6 GiB / 3.7 GiB (70%)
  Disk (/):   19.1 GiB / 31.2 GiB (61%)
  Temperature: acpitz: 58°C
✦ software
  OS:         Arch Linux (x86_64)
  Kernel:     6.18.63-3-lts
  Packages:   1152 (pacman)
  Shell:      fish
✦ desktop
  WM:         niri
  Terminal:   kitty
  Resolution: 1366x768
✦ time
  Uptime:     2h 34m
  Load Average: 0.12 0.28 0.59
  Processes:  244
```

## 它能干什么

- 预设照着 fastfetch 做。`-c default|minimal|all|sora`，`-c all` 把所有字段都列出来。
- 9 套主题。arch、nord、dracula、gruvbox、kanagawa、rose 是单色，sora 是分组四色，nagisa 和 dango 是 Clannad 彩蛋配色。
- 自动检测发行版、WM 等，读不到就跳过这一项。
- Termux 上也能跑。
- 图片 logo 用 `--logo-image` 传 PNG，支持 kitty graphics、Sixel、ansi 真彩半块三种协议；kitty 系终端与 Windows Terminal 1.22+ 自动走原生协议，SSH 和其余终端退回 ansi，抗重绘不崩坏
- 窗口窄的时候 logo 自动挪到顶上，不跟文字挤一块。

## 安装

Python 3.8 以上。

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
irm https://cnb.cool/ibukifuuko/nagisafetch/-/git/raw/master/install-cn.ps1 | iex
```

它会从 CNB 下载脚本本体再安装，不用先手动拿文件。要是提示文字出现乱码，那是 PowerShell 5.1 解 UTF-8 的老毛病，把脚本存下来跑就正常：

```powershell
powershell -ExecutionPolicy Bypass -File .\install-cn.ps1
```

Python 不在 PATH 里（绿色版解压的、装了多个版本想指定某一个），显式给路径：

```powershell
# 存文件方式，两个脚本都认 -Python
powershell -ExecutionPolicy Bypass -File .\install-cn.ps1 -Python "C:\py312\python.exe"

# 一行装方式传不了参数，改用环境变量
$env:NF_PYTHON = "C:\py312\python.exe"
irm https://cnb.cool/ibukifuuko/nagisafetch/-/git/raw/master/install-cn.ps1 | iex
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
nagisafetch -c sora --theme sora # 四色分组布局
nagisafetch --theme rose         # 换主题色
nagisafetch --bars on            # 内存/磁盘/CPU 在值后面追加进度条
nagisafetch --field cpu mem gpu  # 只显示指定字段
nagisafetch --logo off           # 不要 logo
nagisafetch --list-fields        # 列出所有可用字段
```

完整参数看 `nagisafetch --help`。

### 图片 logo（kitty / ansi / sixel）

```bash
# kitty / WezTerm：自动识别，走 kitty graphics 协议
nagisafetch --logo-image ~/wallpaper.png --logo-image-width 22

# Windows Terminal 1.22+ / Konsole 22.04+：自动识别，走 Sixel（像素级真彩）
nagisafetch --logo-image ~/wallpaper.png --logo-image-width 22

# 其他终端（含 SSH）：自动退回 ansi 真彩半块
nagisafetch --logo-image ~/wallpaper.png --logo-image-width 22
```

只收 PNG，JPEG 得先转一下。`--logo-protocol` 四个值：

| 值 | 行为 |
|---|---|
| `auto`（默认） | 按终端能力选：kitty > sixel > ansi |
| `kitty` | 强制 kitty graphics，终端不支持就退回 ASCII |
| `sixel` | 强制 Sixel，画质最好，但终端不支持时会留一块空白 |
| `ansi` | 真彩半块字符画图片，SSH 和一切终端最稳，不会崩坏 |

Sixel 的自动检测看环境变量：`WT_SESSION`（Windows Terminal）、`KONSOLE_VERSION` ≥ 220400、`TERM` 为 `foot`/`mlterm`/`yaft`、`TERM_PROGRAM=iTerm.app`。SSH 会把这些标识过滤掉，所以远端一律当不支持，走 ansi——这是故意的，误判成支持的代价是终端里一块空白，比画质差更难受。

终端明明支持却被判成不支持（或者反过来），显式指定就好：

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
- Windows Terminal 1.22 起原生支持 Sixel，图片 logo 会自动走 Sixel；更老的版本（以及 ConHost）走 `--logo-protocol ansi`。SSH 到本机跑时拿不到终端标识，一律 ansi，本地也不需要放那张图。
- 字体建议 Nerd Font（如 JetBrainsMono NFM）。
- 默认参数文件除了 `~\.config\nagisafetch\default-args`，也认 `%APPDATA%\nagisafetch\default-args`。

## 更新

1.0.9 修了几个算错和漏掉的地方。`Disk` 的占用率一直偏高：之前拿 `f_bavail`（去掉 root 保留块之后的可用空间）当剩余，又拿总容量当分母，ext4 默认 5% 的保留块被算进已用，`/home` 报 95% 而 `df` 是 84%。现在改用 `used / (used + avail)`，和 `df` 同一个口径；每个挂载点单独兜底，一个分区 `statvfs` 失败不会再让整个 `Disk` 字段消失。`--bars on` 之前会把字段值整个换成百分比，`1.1 GiB / 3.7 GiB (31%)` 只剩 `31%`；无色模式下更彻底，条被换成一个纯百分比字符串，一个块字符都画不出来。现在值和条一起显示，无色也照样用 `█` `░` 画。同一版里 Windows 的 `Disk` 补上了多盘：以前写死 `SystemDrive`，五个分区的机器只看得到 C:，现在按盘符逐个读，默认报系统盘和用户目录所在盘，`-c all` 才铺开全部，某个盘没就绪只跳过它自己。`--no-color` 之前只关了文字颜色，配置里若设了 `--logo-image`，图片那串真彩色转义序列照样吐出来，重定向到文件就是满屏乱码；现在无色模式直接退回字符 logo 并说明一句。中文 `ipconfig` 里虚拟网卡的「未知适配器」前缀也剥掉了，`et_xxxx` 这类名字不再带着半句中文，VPN 识别不受影响。

1.0.8 补了一份版权声明文件。ASCII 字符画来自 fastfetch，MIT 要求分发时把版权行和许可全文一起附上，之前只在 README 里提了一句，现在单列 NOTICE，LICENSE 末尾也指向它。README 的 License 段补了归属，并写明本项目与各发行版官方、Key / VisualArts 都没有关联。代码只动了注释措辞，行为没有变化。

1.0.7 修了两个 logo 的老毛病。Ubuntu 机器上一直显示 Debian 的螺旋：`/etc/os-release` 里 `ID_LIKE=debian` 排在前面被整串匹配先命中，写好的 ubuntu 分支从 1.0.0 起就没执行过，现在先看 `ID=` 字段。并排布局下文字会跟着 logo 每行长度左右跳：拼文字前没有把 logo 行补齐到最宽，Arch、Debian 这种宽窄不一的字符画会排成好几条竖线，现在补齐了。顺带给 Ubuntu 补上它自己的「朋友之环」logo（`--logo ubuntu`）。另外，`default-args` 里配了 `--logo-image` 之后，命令行再敲 `--logo` 一直没反应，图片会把它顶掉，`--logo off` 也关不掉，现在显式写了 `--logo` 就以它为准。`Disk` 以前只算 `/`，分区装在别处的机器完全看不到。现在按 `/proc/mounts` 读真实分区，默认报 `/` 和 `/home` 两个，`-c all` 才铺开全部；tmpfs、overlay、fuse 这类虚拟挂载会被过滤掉。`--help` 也补全了：logo、预设、主题现在从代码里现算，不会再漏。补了对应的回归测试，覆盖列对齐、发行版识别、参数优先级、磁盘解析和帮助文本。

1.0.6 修了一批只在特定环境下才现形的问题。Windows 的默认参数文件里写反斜杠路径（`--logo-image C:\...`）会被当成转义符吃掉，现在按字面解析；参数文件统一按 UTF-8 读，中文标题不再抛异常。中文和全角字符按两列计算宽度，40 列的终端里 nagisa 主题的标题会正常截断而不是折行。Windows 上无超线程的 CPU 不再把核数报成一半，网卡名去掉了残留的 `adapter` / `适配器` 前缀，`Shell` 字段也不会再把终端名当成 shell。两个安装脚本支持用 `-Python` 指定解释器，修了中文提示乱码和 `.cmd` 缺代码页切换的问题，PATH 写入会顺手清掉旧版留下的空条目。

1.0.4 改了几处。Wi-Fi 只显示真正连着的那个 SSID，不再把扫描到的热点当成当前网络。PNG 解码加了 CRC、尺寸和解压长度校验，坏图直接跳过，不会拖垮程序。图片 logo 现在也认 `--logo-position left|top|auto`，kitty 下行高估算也补上了。另外加了 PNG 回归测试，CI 在 3.8 / 3.11 / 3.14 上跑。

## License

MIT，全文见 [LICENSE](LICENSE)。

本项目包含来自 [fastfetch](https://github.com/fastfetch-cli/fastfetch) 的 ASCII 字符画，fastfetch 的 MIT 许可与版权声明见 [NOTICE](NOTICE)。

发行版名称与标志归各自所有者，本项目仅在显示当前系统的场景下描述性使用；Clannad 及其角色、台词归 Key / VisualArts 所有。本项目与上述任何一方均无关联。
