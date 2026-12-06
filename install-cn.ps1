# nagisafetch Windows 一键安装（PowerShell，CNB 源，国内直连，不依赖 GitHub）
# 用法（二选一）：
#   一行装:  irm https://cnb.cool/ibukifuuko/nagisafetch/-/git/raw/master/install-cn.ps1 -OutFile $env:TEMP\install-cn.ps1; if ($?) { powershell -ExecutionPolicy Bypass -File $env:TEMP\install-cn.ps1 }
#   存成文件: powershell -ExecutionPolicy Bypass -File install-cn.ps1
#   指定解释器（绿色版 / 非标准路径）：
#       存文件方式：powershell -ExecutionPolicy Bypass -File install-cn.ps1 -Python "C:\py312\python.exe"
#       一行装方式：后面再加 -Python "C:\py312\python.exe"，或先设 $env:NF_PYTHON 再执行
# 别用 irm ... | iex：脚本带 UTF-8 BOM，PS 5.1 的 iex 不认，第一行就报错。
# 零第三方依赖：只需系统里有 Python 3.8+。

$ErrorActionPreference = "Stop"
$InstallDir = Join-Path $env:LOCALAPPDATA "nagisafetch"
$ScriptPath = Join-Path $InstallDir "nagisafetch.py"
$CmdPath    = Join-Path $InstallDir "nagisafetch.cmd"
$SourceUrl  = "https://cnb.cool/ibukifuuko/nagisafetch/-/git/raw/master/nagisafetch"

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

Write-Host "==> nagisafetch Windows 安装（CNB 源）"

# 0) 下载脚本（按字节写文件，避免 UTF-8 被转成系统编码）
#    文件名带随机串。写死名字的话，多用户机器上别的用户可以抢先往 %TEMP% 放一个同名文件
$tmpScript = Join-Path $env:TEMP ("nagisafetch-" + [IO.Path]::GetRandomFileName())
try {
    [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
    $wc = New-Object System.Net.WebClient
    $wc.DownloadFile($SourceUrl, $tmpScript)
    $wc.Dispose()
} catch {
    Fail "从 CNB 下载失败：$($_.Exception.Message)"
}
if (-not (Test-Path $tmpScript) -or (Get-Item $tmpScript).Length -lt 1000) {
    Fail "下载的文件不完整，检查网络后重试。"
}
Write-Host "    已下载脚本: $tmpScript"

# 1) 找 Python
# 这里不用 param()：-Python 走 $args 解析，也认 $env:NF_PYTHON 环境变量。
#   -File 方式：-File install-cn.ps1 -Python "C:\py312\python.exe"
#   环境变量：先 $env:NF_PYTHON = "C:\py312\python.exe" 再执行
$override = $env:NF_PYTHON
if (-not $override -and $args.Count -ge 2) {
    for ($i = 0; $i -lt $args.Count - 1; $i++) {
        if ("$($args[$i])" -ieq "-Python") { $override = "$($args[$i + 1])"; break }
    }
}
if ($override) {
    if (-not (Test-Path $override)) { Fail "NF_PYTHON 指定的路径不存在：$override" }
    $pyExe  = (Resolve-Path $override).Path
    $pyArgs = @()
    if (-not (Test-Py $pyExe $pyArgs)) { Fail "$pyExe 不是 Python 3.8 以上。" }
} else {
    $pyExe = $null
    $pyArgs = @()
    foreach ($c in @(@{e = "py"; a = @("-3") }, @{e = "python"; a = @() }, @{e = "python3"; a = @() })) {
        if (Test-Py $c.e $c.a) { $pyExe = $c.e; $pyArgs = $c.a; break }
    }
    if (-not $pyExe) {
        Fail "没找到 Python 3.8+。装一个：winget install Python.Python.3.12；或用绿色版，先设 `$env:NF_PYTHON 再跑。"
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
Copy-Item -Force $tmpScript $ScriptPath
Remove-Item $tmpScript -Force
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
