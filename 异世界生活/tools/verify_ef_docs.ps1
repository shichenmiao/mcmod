# Verify the EpicFight system docs against the real integration pack.
#   1) STRICT : every skill id in 02-builtin-skills.md must have a skill_parameters json
#   2) INFO   : which jars in mods/ are not mentioned in 03-addons.md (heuristic, never fails)
#   3) STRICT : every Java class path in 03 (`pkg.Clazz`) must exist inside some jar
# ASCII output only (Windows PowerShell console encoding mangles CJK).

param(
    [string]$Mods    = 'D:\mc\史诗战斗\versions\测试\mods',
    [string]$DataDir = 'D:\mc\mod\异世界生活\tools\ef-extract\ef-data',
    [string]$Docs    = 'D:\mc\mod\异世界生活\docs\ef'
)

$fail = 0

# ---------- 1) skill ids ----------
$have = Get-ChildItem $DataDir -Filter '*skill_parameters*' |
        ForEach-Object { ($_.BaseName -replace '^data_epicfight_skill_parameters_','') }
$md02 = [System.IO.File]::ReadAllText((Join-Path $Docs '02-builtin-skills.md'), [System.Text.Encoding]::UTF8)
$ids = [regex]::Matches($md02, '\| `([a-z0-9_]+)` \|') |
       ForEach-Object { $_.Groups[1].Value } | Sort-Object -Unique
$missing = $ids | Where-Object { $have -notcontains $_ }
Write-Host ("[1] STRICT skill ids in doc02: {0}; params files: {1}; missing: {2}" -f
            $ids.Count, $have.Count, $(if ($missing) { $missing -join ',' } else { '-' }))
if ($missing) { $fail++ }

$md03 = [System.IO.File]::ReadAllText((Join-Path $Docs '03-addons.md'), [System.Text.Encoding]::UTF8)

# ---------- 2) INFO: jar coverage ----------
$jars = Get-ChildItem $Mods -Filter *.jar | ForEach-Object { $_.Name }
$efHints = 'epicfight','epic_fight','epic-fight','nightfall','efn','combat_evolution','combatevolution',
           'cdmoveset','resurrection','invincible','zylob','harmony','avalon','refm','tinker',
           'awaken','skilltree','extendeddatapacks','guardfix','perfectblock','globalstun',
           'cataclysm_epicfight','easy_npc','curios','wom','woh','p1nero','efas','efm_extended',
           'efr_patch','clashblade','wolm'
$efJars = $jars | Where-Object {
    $n = $_.ToLower()
    ($efHints | Where-Object { $n.Contains($_) } | Select-Object -First 1)
}
$notMentioned = @()
foreach ($j in $efJars) {
    # use the longest alphanumeric token of the file name as the search key
    $token = ([regex]::Matches($j, '[A-Za-z0-9_]{5,}') | ForEach-Object { $_.Value } |
              Sort-Object Length -Descending | Select-Object -First 1)
    if ($md03 -notlike "*$token*") { $notMentioned += $j }
}
Write-Host ("[2] INFO   EF-related jars: {0}; not mentioned in doc03: {1}" -f
            $efJars.Count, $(if ($notMentioned) { $notMentioned -join '; ' } else { '-' }))

# ---------- 3) STRICT: java class paths ----------
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zipIndex = @{}
foreach ($j in Get-ChildItem $Mods -Filter *.jar) {
    $z = $null
    try { $z = [System.IO.Compression.ZipFile]::OpenRead($j.FullName) } catch { continue }
    $zipIndex[$j.Name] = ($z.Entries | ForEach-Object { $_.FullName })
    $z.Dispose()
}
# only dotted paths that end with a Capitalized class/InnerClass name and have >=3 segments
$classes = [regex]::Matches($md03, '`((?:com|net|sleys|de|studio|reascer|yesman|saga)\.[A-Za-z0-9_\.]+\.[A-Z][A-Za-z0-9_$]*)`') |
           ForEach-Object { $_.Groups[1].Value } | Sort-Object -Unique
$badClasses = @()
foreach ($c in $classes) {
    $needle = ($c -replace '\.','/') + '.class'
    $found = $false
    foreach ($k in $zipIndex.Keys) {
        if ($zipIndex[$k] -contains $needle) { $found = $true; break }
    }
    if (-not $found) { $badClasses += $c }
}
Write-Host ("[3] STRICT java classes in doc03: {0}; not found in any jar: {1}" -f
            $classes.Count, $(if ($badClasses) { $badClasses -join '; ' } else { '-' }))
if ($badClasses) { $fail++ }

Write-Host ""
Write-Host ("RESULT: {0}" -f $(if ($fail -eq 0) { 'OK - strict checks passed' } else { "FAIL - $fail strict check(s)" }))
