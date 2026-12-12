# 在「测试」整合包实例里用 java 直接拉起 Forge 客户端（不依赖启动器）
# 用途：把 efperfectblock 的新 jar 放进 mods 后，做真实环境的手动验收（按 K 开技能编辑器核对）。
# 为什么手拼：整合包目录里没有启动器 exe，但 测试.json 是完整版本 json（含 117 个 libraries 与
#   BootstrapLauncher 参数），所以按 json 拼出 -cp / -p / 启动参数即可，等价于启动器的做法。
# ⚠ 坑1：libraries 里有 linux/macos 专用条目，在这台机器上不存在，必须按 rules 过滤后再拼 classpath。
# ⚠ 坑2：jvm args 里带 ${...} 占位符，少替换一个，Forge 会在启动期抛 IllegalArgumentException。
# ⚠ 坑3：游戏目录要指到 versions\测试（版本隔离），否则 mods/config 会找到别处去。
# ⚠ 坑4：不要弹 java 控制台窗口（-WindowStyle Hidden），否则它会抢焦点，后面发鼠标点击会打到它上面。
param(
    [switch]$DryRun,
    [string]$InstanceRoot = 'D:\mc\史诗战斗',
    [string]$VersionName = '测试',
    [string]$JavaExe = 'D:\mc\moddev\jdk\jdk-17.0.20+8\bin\java.exe',
    [string]$Username = 'Dev',
    [string]$Memory = '4G',
    # 直接进存档（等价启动器的 --quickPlaySingleplayer），留空则停在主菜单
    [string]$QuickPlayWorld = ''
)

$ErrorActionPreference = 'Stop'

$versionDir = Join-Path $InstanceRoot "versions\$VersionName"
$jsonPath   = Join-Path $versionDir "$VersionName.json"
$clientJar  = Join-Path $versionDir "$VersionName.jar"
$libsRoot   = Join-Path $InstanceRoot 'libraries'
$assetsRoot = Join-Path $InstanceRoot 'assets'
$natives    = Join-Path $versionDir 'natives'

if (-not (Test-Path $jsonPath))   { throw "找不到版本 json: $jsonPath" }
if (-not (Test-Path $clientJar))  { throw "找不到客户端 jar: $clientJar" }
if (-not (Test-Path $natives))    { throw "找不到 natives 目录: $natives" }

$version = Get-Content $jsonPath -Raw | ConvertFrom-Json

# ---- 1) 按 rules 过滤 libraries（只保留当前 Windows 可用的条目）----
function Test-RulesAllows([object]$rules) {
    if ($null -eq $rules) { return $true }
    $allowed = $false
    foreach ($rule in $rules) {
        $os = $rule.os
        $match = $true
        if ($null -ne $os) {
            if ($os.name -and $os.name -ne 'windows') { $match = $false }
        }
        if ($match) {
            if ($rule.action -eq 'allow') { $allowed = $true }
            elseif ($rule.action -eq 'disallow') { return $false }
        }
    }
    return $allowed
}

$classPathEntries = New-Object System.Collections.Generic.List[string]
foreach ($lib in $version.libraries) {
    if (-not (Test-RulesAllows $lib.rules)) { continue }
    if ($null -eq $lib.downloads -or $null -eq $lib.downloads.artifact) { continue }
    $relative = $lib.downloads.artifact.path -replace '/', '\'
    $full = Join-Path $libsRoot $relative
    if (Test-Path $full) { $classPathEntries.Add($full) }
    else { Write-Warning "跳过不存在的 library: $relative" }
}
$classPathEntries.Add($clientJar)

# ---- 2) 占位符替换 ----
$vars = @{
    '${natives_directory}'   = $natives
    '${library_directory}'   = $libsRoot
    '${classpath_separator}' = ';'
    '${classpath}'           = ($classPathEntries -join ';')
    '${launcher_name}'       = 'PCL2'
    '${launcher_version}'    = '2.8.0'
    '${version_name}'        = $VersionName
    '${auth_player_name}'    = $Username
    '${auth_uuid}'           = '00000000000000000000000000000000'
    '${auth_access_token}'   = '0'
    '${clientid}'            = '0'
    '${auth_xuid}'           = '0'
    '${user_type}'           = 'legacy'
    '${version_type}'        = 'release'
    '${game_directory}'      = $versionDir
    '${assets_root}'         = $assetsRoot
    '${assets_index_name}'   = $version.assetIndex.id
}

function Expand-Placeholders([string]$text) {
    $out = $text
    foreach ($k in $vars.Keys) { $out = $out.Replace($k, [string]$vars[$k]) }
    return $out
}

# ---- 3) 组装 jvm 参数 ----
$jvmArgs = New-Object System.Collections.Generic.List[string]
$jvmArgs.Add("-Xmx$Memory")
foreach ($entry in $version.arguments.jvm) {
    if ($entry -is [string]) {
        $jvmArgs.Add((Expand-Placeholders $entry))
    } elseif ($null -ne $entry.value) {
        if (-not (Test-RulesAllows $entry.rules)) { continue }
        foreach ($v in $entry.value) { $jvmArgs.Add((Expand-Placeholders ([string]$v))) }
    }
}

# ---- 4) 组装游戏参数（跳过 quickPlay / 分辨率 / demo 等占位符）----
$gameArgs = New-Object System.Collections.Generic.List[string]
foreach ($entry in $version.arguments.game) {
    if ($entry -is [string]) {
        $gameArgs.Add((Expand-Placeholders $entry))
    } elseif ($null -ne $entry.value) {
        continue
    }
}

if ($QuickPlayWorld) {
    $gameArgs.Add('--quickPlaySingleplayer')
    $gameArgs.Add($QuickPlayWorld)
}

$allArgs = @()
$allArgs += $jvmArgs
$allArgs += $version.mainClass
$allArgs += $gameArgs

if ($DryRun) {
    "java: $JavaExe"
    "classpath 条目数: $($classPathEntries.Count)"
    "参数条数: $($allArgs.Count)"
    "quickPlay: $QuickPlayWorld"
    return
}

# ---- 5) 启动（工作目录设成版本目录，日志落在 logs\latest.log）----
$logDir = Join-Path $versionDir 'logs'
if (-not (Test-Path $logDir)) { New-Item -ItemType Directory -Path $logDir | Out-Null }
$stdoutLog = Join-Path $logDir 'launcher-stdout.log'
$stderrLog = Join-Path $logDir 'launcher-stderr.log'

$process = Start-Process -FilePath $JavaExe -ArgumentList $allArgs -WorkingDirectory $versionDir `
    -RedirectStandardOutput $stdoutLog -RedirectStandardError $stderrLog -WindowStyle Hidden -PassThru
"started pid=$($process.Id)"
"stdout: $stdoutLog"
"stderr: $stderrLog"
