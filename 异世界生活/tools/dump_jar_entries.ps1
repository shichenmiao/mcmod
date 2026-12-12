# 从单个 jar 里按路径模式抽取文本条目（默认输出 UTF-8 到指定目录），用于看数据包/语言文件。
# 为什么不用解包：jar 几十 MB，解包后再删容易留垃圾；直接读 zip 流即可。
# 用法: powershell -NoProfile -ExecutionPolicy Bypass -File dump_jar_entries.ps1 -Jar <x.jar> -Pattern 'data/.*/skill_parameters/.*' -OutDir <dir>

param(
    [Parameter(Mandatory=$true)][string]$Jar,
    [string]$Pattern = 'data/.*/skill_parameters/.*\.json$',
    [string]$OutDir  = 'D:\mc\mod\异世界生活\tools\ef-extract\jar'
)

Add-Type -AssemblyName System.IO.Compression.FileSystem
New-Item -ItemType Directory -Force -Path $OutDir | Out-Null
$zip = [System.IO.Compression.ZipFile]::OpenRead($Jar)
$n = 0
try {
    foreach ($e in $zip.Entries) {
        if ($e.FullName -notmatch $Pattern) { continue }
        if ($e.FullName.EndsWith('/')) { continue }
        $sr = New-Object System.IO.StreamReader($e.Open())
        $txt = $sr.ReadToEnd(); $sr.Dispose()
        $safe = $e.FullName -replace '[\\/:*?"<>|]', '_'
        $dest = Join-Path $OutDir $safe
        [System.IO.File]::WriteAllText($dest, $txt, [System.Text.UTF8Encoding]::new($false))
        $n++
    }
} finally { $zip.Dispose() }
Write-Host ("抽取 {0} 个条目 -> {1}" -f $n, $OutDir)
