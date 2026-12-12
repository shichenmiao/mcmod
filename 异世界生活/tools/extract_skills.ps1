# 从 ef-scan.json 里抽取「技能 / 事件 / 注册类」清单，写成 UTF-8 文本供阅读。
# 为什么用文件而不是直接 stdout：Windows PowerShell 控制台编码会把中文打成乱码，写 UTF-8 再用编辑器读才可靠。
# 用法: powershell -NoProfile -ExecutionPolicy Bypass -File extract_skills.ps1 -Scan <ef-scan.json> -OutDir <dir>

param(
    [string]$Scan   = 'D:\mc\mod\异世界生活\tools\ef-scan.json',
    [string]$OutDir = 'D:\mc\mod\异世界生活\tools\ef-extract'
)

New-Item -ItemType Directory -Force -Path $OutDir | Out-Null
$j = [System.IO.File]::ReadAllText($Scan, [System.Text.Encoding]::UTF8) | ConvertFrom-Json

$skillLines  = New-Object System.Collections.Generic.List[string]
$eventLines  = New-Object System.Collections.Generic.List[string]
$langLines   = New-Object System.Collections.Generic.List[string]

foreach ($r in $j) {
    $skillLines.Add("")
    $skillLines.Add("=== $($r.jar) ===")
    foreach ($c in $r.keyClasses) {
        # 只留与「技能 / 动画 / 事件 / 注册 / capability」有关、且不是第三方内部 util 的类
        if ($c -match '(?i)(skill|animation|event|registry|capabilit|patch)') {
            $short = $c -replace '^.*/(yesman/epicfight/(api/)?)?', ''
            $skillLines.Add("  $c")
        }
    }
}

# lang：把所有含 skill 的 key 抽出来（技能中文名），按 jar 分组
foreach ($r in $j) {
    $langLines.Add("")
    $langLines.Add("=== $($r.jar) ===")
    foreach ($k in $r.lang.PSObject.Properties.Name) {
        if ($k -notmatch 'zh_cn') { continue }
        try { $obj = $r.lang.$k | ConvertFrom-Json } catch { continue }
        foreach ($p in $obj.PSObject.Properties) {
            if ($p.Name -match '(?i)(skill|anim|weapon_cap|moveset)') {
                $langLines.Add(("{0}`t{1}" -f $p.Name, $p.Value))
            }
        }
    }
}

[System.IO.File]::WriteAllLines("$OutDir\classes.txt", $skillLines, [System.Text.UTF8Encoding]::new($false))
[System.IO.File]::WriteAllLines("$OutDir\lang-skill.txt", $langLines, [System.Text.UTF8Encoding]::new($false))
Write-Host ("写好了: {0}\classes.txt ({1} 行), {0}\lang-skill.txt ({2} 行)" -f $OutDir, $skillLines.Count, $langLines.Count)
