# nagisafetch Windows 一键安装（PowerShell）
# 用法：
#   1) 把仓库里的 nagisafetch（无扩展名）和本脚本放在同一目录，然后
#      powershell -ExecutionPolicy Bypass -File .\install.ps1
#   2) 用绿色版 / 非标准路径的 Python，加 -Python 参数
#      powershell -ExecutionPolicy Bypass -File .\install.ps1 -Python "C:\py312\python.exe"
# 零第三方依赖：只需系统里有 Python 3.8+。

param(
    [string]$Python = ""
)

$ErrorActionPreference = "Stop"
$InstallDir = Join-Path $env:LOCALAPPDATA "nagisafetch"
$ScriptPath = Join-Path $InstallDir "nagisafetch.py"
$CmdPath    = Join-Path $InstallDir "nagisafetch.cmd"
$Src        = Join-Path $PSScriptRoot "nagisafetch"

function Fail($msg) {
    Write-Host "  错误：$msg" -ForegroundColor Red
    exit 1
}

function Test-Py($exe, [string[]]$pre) {
    # 命令不存在时 & 会抛 CommandNotFoundException，catch 掉继续试下一个
    try {
        $out = & $exe @pre --version 2>&1
        if ($LASTEXITCODE -eq 0 -and "$out" -match "Python 3\.([89]|1\d)") { return $true }
    } catch {}
    return $false
}

Write-Host "==> nagisafetch Windows 安装"

# 0) 本地安装需要同目录的脚本本体
if (-not (Test-Path $Src)) {
    Fail "同目录下找不到 nagisafetch。请把仓库里的 nagisafetch（无扩展名）和本脚本放在一起；只想要一行装的话用 install-cn.ps1。"
}

# 1) 找 Python
if ($Python) {
    if (-not (Test-Path $Python)) { Fail "指定的路径不存在：$Python" }
    $pyExe  = (Resolve-Path $Python).Path
    $pyArgs = @()
    if (-not (Test-Py $pyExe $pyArgs)) { Fail "$pyExe 不是 Python 3.8 以上。" }
} else {
    $pyExe = $null
    $pyArgs = @()
    foreach ($c in @(@{e = "py"; a = @("-3") }, @{e = "python"; a = @() }, @{e = "python3"; a = @() })) {
        if (Test-Py $c.e $c.a) { $pyExe = $c.e; $pyArgs = $c.a; break }
    }
    if (-not $pyExe) {
        Fail "没找到 Python 3.8+。装一个：winget install Python.Python.3.12；或用官方绿色版解压后加 -Python 参数指定 python.exe。"
    }
}
$pyVer = & $pyExe @pyArgs --version 2>&1
Write-Host "    Python: $pyExe $($pyArgs -join ' ') ($pyVer)"

# 32 位进程访问 HKLM\SOFTWARE 会被 WOW64 重定向，包数量会算两遍，先提醒
$bits = (& $pyExe @pyArgs -c "import struct;print(struct.calcsize('P')*8)" 2>&1 | Out-String).Trim()
if ($bits -eq "32") {
    Write-Host "    注意：这是 32 位 Python，-c all 里的包数量会重复统计，建议换 64 位。" -ForegroundColor Yellow
}

# 2) 建目录、拷贝脚本
New-Item -ItemType Directory -Force -Path $InstallDir | Out-Null
Copy-Item -Force $Src $ScriptPath
Write-Host "    脚本: $ScriptPath"

# 3) 写 .cmd 包装
# chcp 65001：nagisafetch 内部强制 stdout 为 UTF-8，控制台留在 936 会把 █ ✦ ° 显示成乱码。
# 按 UTF-8（带 BOM）写，cmd 会跳过 BOM，路径含中文也不会乱。
# 以前按系统 ANSI 写，chcp 一换码，路径那行就按 UTF-8 读，中文直接乱掉。
$prefix = "`"$pyExe`""
if ($pyArgs.Count -gt 0) { $prefix += " " + ($pyArgs -join ' ') }
$cmdText = "@echo off`r`nchcp 65001 >nul 2>&1`r`n$prefix `"%~dp0nagisafetch.py`" %*`r`n"
[IO.File]::WriteAllText($CmdPath, $cmdText, [Text.Encoding]::UTF8)
Write-Host "    启动器: $CmdPath"

# 4) 把安装目录加进用户 PATH（幂等，保留 REG_EXPAND_SZ）
# 不用 [Environment]::SetEnvironmentVariable：它会把 %USERPROFILE% 之类展开成字面路径，
# 并把值类型改成 REG_SZ，PATH 一长就容易被截断。
$key = [Microsoft.Win32.Registry]::CurrentUser.OpenSubKey("Environment", $true)
$rawPath = $key.GetValue("Path", "", [Microsoft.Win32.RegistryValueOptions]::DoNotExpandEnvironmentNames)
$kind = [Microsoft.Win32.RegistryValueKind]::ExpandString
try { $kind = $key.GetValueKind("Path") } catch {}
$rawParts = @($rawPath -split ';')
$parts = @($rawParts | Where-Object { $_.Trim() -ne "" })
# PATH 里可能是 %LOCALAPPDATA% 没展开的写法，直接比会认不出，先展开、去尾斜杠再比。
$hasDir = @($parts | ForEach-Object { ([Environment]::ExpandEnvironmentVariables($_)).TrimEnd('\') }) -contains $InstallDir.TrimEnd('\')
if ($hasDir) {
    # 旧版脚本用 [Environment]::SetEnvironmentVariable 直接拼，原值尾部的 ';'
    # 会让新条目前面多出一个空项（a;;C:\...\nagisafetch）。已包含时也规范化一次。
    if ($parts.Count -ne $rawParts.Count) {
        $key.SetValue("Path", ($parts -join ';'), $kind)
        Write-Host "    PATH 已包含安装目录（顺带清掉空条目）"
    } else {
        Write-Host "    PATH 已包含安装目录"
    }
} else {
    $newPath = (@($parts) + $InstallDir) -join ';'
    if ($newPath.Length -gt 1800) {
        Write-Host "    注意：用户 PATH 已到 $($newPath.Length) 字符，接近系统上限。" -ForegroundColor Yellow
    }
    $key.SetValue("Path", $newPath, $kind)
    $env:Path += ";$InstallDir"
    Write-Host "    已加入用户 PATH（新开终端生效）"
}
$key.Close()

# 5) 默认参数：sora 四色 + Nerd Font 方块 logo（Windows 没有 kitty 图片协议，走 ASCII）
$cfgDir = Join-Path $env:APPDATA "nagisafetch"
New-Item -ItemType Directory -Force -Path $cfgDir | Out-Null
$argsFile = Join-Path $cfgDir "default-args"
if (-not (Test-Path $argsFile)) {
    [IO.File]::WriteAllText($argsFile, "-c sora --theme sora --bars on`r`n", [Text.Encoding]::UTF8)
    Write-Host "    默认参数: $argsFile"
}

# 6) 验证：外部程序的非 0 退出码不会让 Stop 生效，必须手动查
Write-Host "==> 验证"
& $pyExe @pyArgs $ScriptPath --version
if ($LASTEXITCODE -ne 0) { Fail "自检失败：脚本起不来，检查 Python 版本和路径。" }
& $pyExe @pyArgs $ScriptPath --no-color -c minimal
if ($LASTEXITCODE -ne 0) { Fail "自检失败：渲染阶段报错，把上面的输出发我。" }

Write-Host "==> 完成。重开终端后直接敲 nagisafetch"
Write-Host "    提示：字体用 JetBrainsMono NFM 时，方块 logo 与 ✦ 分组标记显示最佳"
