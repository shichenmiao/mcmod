# MC 窗口自动化小工具：定位窗口 / 前置 / 截图 / 发送按键与鼠标
# 用法：. .\_tools\mcwin.ps1  然后调用 Focus-Mc / Save-McScreen "out.png" / Send-McKey "E" 等
Add-Type -AssemblyName System.Drawing
Add-Type -AssemblyName System.Windows.Forms

Add-Type @"
using System;
using System.Runtime.InteropServices;
public class Win32Mc {
    [DllImport("user32.dll")] public static extern IntPtr FindWindow(string cls, string title);
    [DllImport("user32.dll")] public static extern bool EnumWindows(EnumWindowsProc cb, IntPtr lParam);
    public delegate bool EnumWindowsProc(IntPtr hWnd, IntPtr lParam);
    [DllImport("user32.dll")] public static extern int GetWindowText(IntPtr hWnd, System.Text.StringBuilder text, int count);
    [DllImport("user32.dll")] public static extern bool IsWindowVisible(IntPtr hWnd);
    [DllImport("user32.dll")] public static extern bool SetForegroundWindow(IntPtr hWnd);
    [DllImport("user32.dll")] public static extern bool BringWindowToTop(IntPtr hWnd);
    [DllImport("user32.dll")] public static extern bool SetWindowPos(IntPtr hWnd, IntPtr after, int x, int y, int cx, int cy, uint flags);
    [DllImport("user32.dll")] public static extern bool GetWindowRect(IntPtr hWnd, out RECT rect);
    [DllImport("user32.dll")] public static extern bool GetClientRect(IntPtr hWnd, out RECT rect);
    [DllImport("user32.dll")] public static extern bool ClientToScreen(IntPtr hWnd, ref POINT pt);
    [DllImport("user32.dll")] public static extern void keybd_event(byte bVk, byte bScan, uint dwFlags, UIntPtr dwExtraInfo);
    [DllImport("user32.dll")] public static extern void mouse_event(uint dwFlags, int dx, int dy, uint dwData, UIntPtr dwExtraInfo);
    [DllImport("user32.dll")] public static extern bool SetCursorPos(int x, int y);
    [StructLayout(LayoutKind.Sequential)] public struct RECT { public int Left, Top, Right, Bottom; }
    [StructLayout(LayoutKind.Sequential)] public struct POINT { public int X, Y; }
}
"@

$script:McHwnd = [IntPtr]::Zero

function Get-McHwnd {
    param([switch]$Force)
    if (-not $Force -and $script:McHwnd -ne [IntPtr]::Zero -and [Win32Mc]::IsWindowVisible($script:McHwnd)) { return $script:McHwnd }
    $found = [IntPtr]::Zero
    $cb = [Win32Mc+EnumWindowsProc]{
        param($h, $l)
        if ([Win32Mc]::IsWindowVisible($h)) {
            $sb = New-Object System.Text.StringBuilder 512
            [void][Win32Mc]::GetWindowText($h, $sb, 512)
            $t = $sb.ToString()
            if ($t -match 'Minecraft') { $script:McHwnd = $h; return $false }
        }
        return $true
    }
    [void][Win32Mc]::EnumWindows($cb, [IntPtr]::Zero)
    return $script:McHwnd
}

function Focus-Mc {
    $h = Get-McHwnd -Force
    if ($h -eq [IntPtr]::Zero) { return $false }
    [void][Win32Mc]::SetWindowPos($h, [IntPtr]::Zero, 0, 0, 0, 0, 0x0001 -bor 0x0002 -bor 0x0040)
    [void][Win32Mc]::BringWindowToTop($h)
    [void][Win32Mc]::SetForegroundWindow($h)
    Start-Sleep -Milliseconds 250
    return $true
}

function Get-McClientRect {
    $h = Get-McHwnd
    $pt = New-Object Win32Mc+POINT
    $pt.X = 0; $pt.Y = 0
    [void][Win32Mc]::ClientToScreen($h, [ref]$pt)
    $rc = New-Object Win32Mc+RECT
    [void][Win32Mc]::GetClientRect($h, [ref]$rc)
    return [pscustomobject]@{ Left = $pt.X; Top = $pt.Y; Width = $rc.Right; Height = $rc.Bottom }
}

function Save-McScreen {
    param([string]$Path)
    [void](Focus-Mc)
    $r = Get-McClientRect
    $bmp = New-Object System.Drawing.Bitmap $r.Width, $r.Height
    $g = [System.Drawing.Graphics]::FromImage($bmp)
    $g.CopyFromScreen($r.Left, $r.Top, 0, 0, $bmp.Size)
    $dir = Split-Path $Path -Parent
    if ($dir -and -not (Test-Path $dir)) { New-Item -ItemType Directory -Force -Path $dir | Out-Null }
    $bmp.Save($Path, [System.Drawing.Imaging.ImageFormat]::Png)
    $g.Dispose(); $bmp.Dispose()
    return $Path
}

function Send-McKey {
    param([string]$Key, [int]$HoldMs = 60)
    [void](Focus-Mc)
    $map = @{
        'ESC' = 0x1B; 'ENTER' = 0x0D; 'SPACE' = 0x20; 'SHIFT' = 0x10; 'CTRL' = 0x11
        'TAB' = 0x09; 'BACK' = 0x08
        'R' = 0x52; 'T' = 0x54; 'E' = 0x45; 'F' = 0x46; 'V' = 0x56; 'K' = 0x4B
        'W' = 0x57; 'A' = 0x41; 'S' = 0x53; 'D' = 0x44
        '1' = 0x31; '2' = 0x32; '3' = 0x33; '4' = 0x34; '5' = 0x35; '6' = 0x36
        '7' = 0x37; '8' = 0x38; '9' = 0x39; '0' = 0x30
        'F5' = 0x74; 'F3' = 0x72; 'F1' = 0x70
    }
    $k = $Key.ToUpper()
    $vk = if ($map.ContainsKey($k)) { $map[$k] } else { [int][char]$k }
    [Win32Mc]::keybd_event([byte]$vk, 0, 0, [UIntPtr]::Zero)
    Start-Sleep -Milliseconds $HoldMs
    [Win32Mc]::keybd_event([byte]$vk, 0, 2, [UIntPtr]::Zero)
    Start-Sleep -Milliseconds 120
}

function Send-McText {
    param([string]$Text)
    [void](Focus-Mc)
    foreach ($ch in $Text.ToCharArray()) {
        $s = [string]$ch
        if ($ch -cmatch '[A-Z]') { [Win32Mc]::keybd_event(0x10, 0, 0, [UIntPtr]::Zero) }
        [System.Windows.Forms.SendKeys]::SendWait($s)
        if ($ch -cmatch '[A-Z]') { [Win32Mc]::keybd_event(0x10, 0, 2, [UIntPtr]::Zero) }
        Start-Sleep -Milliseconds 25
    }
}

function Click-Mc {
    param([int]$X, [int]$Y, [int]$Button = 0, [int]$HoldMs = 60)
    [void](Focus-Mc)
    $r = Get-McClientRect
    [void][Win32Mc]::SetCursorPos($r.Left + $X, $r.Top + $Y)
    Start-Sleep -Milliseconds 120
    $down = if ($Button -eq 0) { 0x0002 } else { 0x0008 }
    $up = if ($Button -eq 0) { 0x0004 } else { 0x0010 }
    [Win32Mc]::mouse_event($down, 0, 0, 0, [UIntPtr]::Zero)
    Start-Sleep -Milliseconds $HoldMs
    [Win32Mc]::mouse_event($up, 0, 0, 0, [UIntPtr]::Zero)
    Start-Sleep -Milliseconds 150
}

function Hold-McMouse {
    param([int]$Button = 0, [int]$HoldMs = 800)
    [void](Focus-Mc)
    $down = if ($Button -eq 0) { 0x0002 } else { 0x0008 }
    $up = if ($Button -eq 0) { 0x0004 } else { 0x0010 }
    [Win32Mc]::mouse_event($down, 0, 0, 0, [UIntPtr]::Zero)
    Start-Sleep -Milliseconds $HoldMs
    [Win32Mc]::mouse_event($up, 0, 0, 0, [UIntPtr]::Zero)
    Start-Sleep -Milliseconds 150
}

# 鼠标侧键（XBUTTON）：which=1 是第一个侧键（MC 的「鼠标按键4」），which=2 是第二个（「鼠标按键5」）
function Press-McSide {
    param([int]$Which = 1, [int]$HoldMs = 80)
    [void](Focus-Mc)
    $x = if ($Which -eq 1) { 1 } else { 2 }
    [Win32Mc]::mouse_event(0x0080, 0, 0, $x, [UIntPtr]::Zero)
    Start-Sleep -Milliseconds $HoldMs
    [Win32Mc]::mouse_event(0x0100, 0, 0, $x, [UIntPtr]::Zero)
    Start-Sleep -Milliseconds 150
}
