# 扫描测试整合包 mods 目录里的 EpicFight 相关 jar：
# 1) 读出每个 jar 的 mods.toml（modId / version / 依赖）
# 2) 统计类所在包，挑出 Skill / Animation / Event / Registry 相关类名
# 3) 抽取 assets/**/lang/zh_cn.json 全文（技能中文名的主要来源）
# 用法: pwsh -File scan_ef_jars.ps1 -ModsDir D:\mc\史诗战斗\versions\测试\mods -Out D:\mc\mod\异世界生活\tools\ef-scan.json
# 说明: 全程只读 zip 流，不把 jar 解包到磁盘（Nightfall 解包后 300MB+，没必要）。

param(
    [string]$ModsDir = 'D:\mc\史诗战斗\versions\测试\mods',
    [string]$Out     = 'D:\mc\mod\异世界生活\tools\ef-scan.json'
)

Add-Type -AssemblyName System.IO.Compression.FileSystem

# 判定「与史诗战斗相关」：jar 内出现了 epicfight / yesman 的包路径，或类名带 ef 特征
$result = @()

foreach ($jar in Get-ChildItem $ModsDir -Filter *.jar) {
    $zip = $null
    try { $zip = [System.IO.Compression.ZipFile]::OpenRead($jar.FullName) } catch { continue }

    $entries = $zip.Entries
    $names   = $entries | ForEach-Object { $_.FullName }

    $isEf = ($names | Where-Object { $_ -match '(^|/)yesman/epicfight/' } | Select-Object -First 1) -or
            ($names | Where-Object { $_ -match 'epicfight' } | Select-Object -First 1)
    if (-not $isEf) { $zip.Dispose(); continue }

    # ---- mods.toml / MANIFEST 版本信息 ----
    $toml = ''
    $te = $entries | Where-Object { $_.FullName -eq 'META-INF/mods.toml' } | Select-Object -First 1
    if ($te) {
        $sr = New-Object System.IO.StreamReader($te.Open())
        $toml = $sr.ReadToEnd(); $sr.Dispose()
    }

    # ---- class 清单 ----
    $classes = $names | Where-Object { $_ -like '*.class' -and $_ -notlike 'META-INF/*' }
    $pkgCount = @{}
    foreach ($c in $classes) {
        $p = ($c -replace '/[^/]+$', '')
        if ($pkgCount.ContainsKey($p)) { $pkgCount[$p]++ } else { $pkgCount[$p] = 1 }
    }

    $keys = $classes | Where-Object {
        $_ -match '/(skill|Skill|animation|Animation|event|Event|registry|Registry|capabilit|Capabilit|patch|Patch)'
    }

    # ---- lang/zh_cn ----
    $lang = @{}
    foreach ($le in ($entries | Where-Object { $_.FullName -match 'assets/.+/lang/(zh_cn|en_us)\.json$' })) {
        $sr = New-Object System.IO.StreamReader($le.Open())
        $txt = $sr.ReadToEnd(); $sr.Dispose()
        $lang[$le.FullName] = $txt
    }

    $result += [pscustomobject]@{
        jar      = $jar.Name
        sizeMB   = [math]::Round($jar.Length / 1MB, 2)
        modsToml = $toml
        clsCount = @($classes).Count
        packages = $pkgCount.GetEnumerator() | Sort-Object Value -Descending | Select-Object -First 25 |
                   ForEach-Object { "$($_.Key) [$($_.Value)]" }
        keyClasses = @($keys | Sort-Object)
        lang       = $lang
    }
    $zip.Dispose()
}

$json = $result | ConvertTo-Json -Depth 6
[System.IO.File]::WriteAllText($Out, $json, [System.Text.UTF8Encoding]::new($false))

Write-Host ("扫描完成: {0} 个相关 jar -> {1}" -f $result.Count, $Out)
$result | Select-Object jar, sizeMB, clsCount | Format-Table -AutoSize
