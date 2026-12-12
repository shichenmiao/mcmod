# 生成「极限切割」技能图标（32x32 RGBA PNG）。
#
# 为什么是 PowerShell 而不是 Pillow
# ---------------------------------
# tools/gen_class_icons.py 与 gen_calamity_icon.py 用的是 Pillow，但这台机器上
# `python` 只是 Windows 应用商店的占位别名（实际解释器不存在），所以这一张改用
# 系统自带的 System.Drawing，输出规格与那两张完全一样（32x32、RGBA、透明底、1px 描边）。
#
# 为什么全程 SetPixel 手绘、不用 Graphics+Pen
# -------------------------------------------
# 1) Pen 走的是几何光栅化，会带抗锯齿/半透明边缘，和既有图标的硬边像素画不一致；
# 2) 本机 PowerShell 5.1 下对 Pen 的几次调用实测会抛 "pen 为 null"，换成逐像素画就没有这个坑。
#
# 图案语义（第一版把两道弧叠在刀身上，8 倍放大后看起来只是「红色血迹」，已改版）：
#   * 竖直匕首 = 「切割」本体（与灾兆群袭图标同一套匕首画法）；
#   * 右侧两道同心弧 = 0.4 秒完美招架窗口（内、亮）与 0.7 秒招架窗口（外、暗）；
#   * 刀尖白点 = 「极限」这一瞬间。
# 用法（本机执行策略禁止直接跑脚本，需要 Bypass）：
#   powershell -NoProfile -ExecutionPolicy Bypass -File tools/gen_extreme_slash_icon.ps1

Add-Type -AssemblyName System.Drawing

$Size = 32
$OutDir = Join-Path (Split-Path -Parent $PSScriptRoot) 'src/main/resources/assets/isekai_life/textures/gui'
$OutFile = Join-Path $OutDir 'skill_extreme_slash.png'

$OutlineColor = [System.Drawing.Color]::FromArgb(255, 0x14, 0x10, 0x10)
$Steel = [System.Drawing.Color]::FromArgb(255, 0x9A, 0xA6, 0xB4)
$SteelLight = [System.Drawing.Color]::FromArgb(255, 0xE4, 0xEC, 0xF6)
$GuardColor = [System.Drawing.Color]::FromArgb(255, 0x7A, 0x5A, 0x2E)
$Hilt = [System.Drawing.Color]::FromArgb(255, 0x3C, 0x22, 0x14)
$WindowFar = [System.Drawing.Color]::FromArgb(255, 0x7A, 0x24, 0x32)
$WindowNear = [System.Drawing.Color]::FromArgb(255, 0xD1, 0x3A, 0x3A)
$Spark = [System.Drawing.Color]::FromArgb(255, 0xFF, 0xF2, 0xC8)

$bmp = New-Object System.Drawing.Bitmap($Size, $Size, [System.Drawing.Imaging.PixelFormat]::Format32bppArgb)

function Set-Px([int]$x, [int]$y, $color) {
    if ($x -ge 0 -and $x -lt $Size -and $y -ge 0 -and $y -lt $Size) {
        $bmp.SetPixel($x, $y, $color)
    }
}

# --- 匕首：竖直，刀尖朝上（与灾兆群袭同一套轮廓） ---
# 刀身 x=15..17、y=4..19；左上受光面画在 x=15。
for ($y = 4; $y -le 19; $y++) {
    Set-Px 15 $y $Steel
    Set-Px 16 $y $Steel
    Set-Px 17 $y $Steel
    Set-Px 15 $y $SteelLight
}
# 刀尖收尖
Set-Px 16 3 $Steel
Set-Px 16 2 $Spark
# 护手（横线）+ 柄（深色）
for ($x = 12; $x -le 20; $x++) {
    Set-Px $x 20 $GuardColor
    Set-Px $x 21 $GuardColor
}
for ($y = 22; $y -le 27; $y++) {
    Set-Px 15 $y $Hilt
    Set-Px 16 $y $Hilt
}

# --- 右侧两道同心弧：外 = 0.7 秒招架窗口，内 = 0.4 秒完美窗口 ---
# 屏幕坐标 y 向下，所以用 (cx + r·cosθ, cy − r·sinθ) 画在右半边。
$cx = 16.0
$cy = 16.0
for ($i = 0; $i -le 260; $i++) {
    $angle = (-62.0 + ($i / 260.0) * 124.0) * [Math]::PI / 180.0
    $x = [int][Math]::Round($cx + 13.5 * [Math]::Cos($angle))
    $y = [int][Math]::Round($cy - 13.5 * [Math]::Sin($angle))
    Set-Px $x $y $WindowFar
}
for ($i = 0; $i -le 220; $i++) {
    $angle = (-56.0 + ($i / 220.0) * 112.0) * [Math]::PI / 180.0
    $x = [int][Math]::Round($cx + 10.0 * [Math]::Cos($angle))
    $y = [int][Math]::Round($cy - 10.0 * [Math]::Sin($angle))
    Set-Px $x $y $WindowNear
    Set-Px ($x + 1) $y $WindowNear
}

# --- 1px 描边：alpha == 0 且 8 邻域有可见像素时补描边色 ---
$solid = New-Object 'bool[,]' $Size, $Size
for ($y = 0; $y -lt $Size; $y++) {
    for ($x = 0; $x -lt $Size; $x++) {
        $solid[$x, $y] = $bmp.GetPixel($x, $y).A -gt 0
    }
}
$neighbours = @(
    @(-1, -1), @(0, -1), @(1, -1),
    @(-1, 0), @(1, 0),
    @(-1, 1), @(0, 1), @(1, 1)
)
for ($y = 0; $y -lt $Size; $y++) {
    for ($x = 0; $x -lt $Size; $x++) {
        if ($solid[$x, $y]) { continue }
        $touch = $false
        foreach ($n in $neighbours) {
            $nx = $x + $n[0]
            $ny = $y + $n[1]
            if ($nx -ge 0 -and $nx -lt $Size -and $ny -ge 0 -and $ny -lt $Size -and $solid[$nx, $ny]) {
                $touch = $true
                break
            }
        }
        if ($touch) { $bmp.SetPixel($x, $y, $OutlineColor) }
    }
}

if (-not (Test-Path $OutDir)) { New-Item -ItemType Directory -Path $OutDir -Force | Out-Null }
$bmp.Save($OutFile, [System.Drawing.Imaging.ImageFormat]::Png)
$bmp.Dispose()

Write-Output ("wrote {0} ({1}x{2})" -f $OutFile, $Size, $Size)
