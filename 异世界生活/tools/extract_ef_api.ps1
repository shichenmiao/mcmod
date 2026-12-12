# 从 EpicFight 反编译源码里抽取「给狂战士开发要用的」签名与常量，写成 UTF-8 文本。
# 为什么抽签名而不是贴整份源码：本工程只需要"有哪些方法可调、参数是什么"，整份源码几千行读不完。
# 用法: powershell -NoProfile -ExecutionPolicy Bypass -File extract_ef_api.ps1 -Src <epicfight-src 根> -Out <txt>

param(
    [string]$Src = 'D:\mc\moddev\epicfight-src\yesman\epicfight',
    [string]$Out = 'D:\mc\mod\异世界生活\tools\ef-extract\api-signatures.txt'
)

$lines = New-Object System.Collections.Generic.List[string]

function Dump-Methods($rel, $title) {
    $p = Join-Path $Src $rel
    if (-not (Test-Path $p)) { $lines.Add("!! 缺失: $rel"); return }
    $lines.Add("")
    $lines.Add("===== $title  ($rel) =====")
    # 只抓 public/protected 的字段与方法声明行，跳过 import/注释/注解
    Select-String -Path $p -Pattern '^\s*(public|protected)\s' -Context 0,0 |
        ForEach-Object { $lines.Add("  " + $_.Line.Trim()) }
}

# 1. 动画常量名（狂战士做招式时要挑现成动画复用）
$anim = Join-Path $Src 'gameasset\Animations.java'
if (Test-Path $anim) {
    $lines.Add("===== Animations 常量（按类型） =====")
    Select-String -Path $anim -Pattern 'public static AnimationAccessor<([^>]+)>\s+([A-Z0-9_]+)\s*;' |
        ForEach-Object {
            if ($_.Line -match 'AnimationAccessor<([^>]+)>\s+([A-Z0-9_]+)\s*;') {
                $lines.Add(("  {0,-12} {1}" -f $Matches[1], $Matches[2]))
            }
        }
}

# 2. 核心能力/补丁类的方法面
Dump-Methods 'world\capabilities\entitypatch\player\PlayerPatch.java'        'PlayerPatch'
Dump-Methods 'world\capabilities\entitypatch\player\ServerPlayerPatch.java'  'ServerPlayerPatch'
Dump-Methods 'world\capabilities\item\CapabilityItem.java'                   'CapabilityItem'
Dump-Methods 'world\capabilities\entitypatch\LivingEntityPatch.java'         'LivingEntityPatch'
Dump-Methods 'api\animation\AnimationManager.java'                           'AnimationManager'
Dump-Methods 'api\animation\property\AnimationProperty.java'                 'AnimationProperty'
Dump-Methods 'api\animation\property\AnimationParameters.java'               'AnimationParameters'
Dump-Methods 'world\damagesource\ExtraDamageInstance.java'                   'ExtraDamageInstance'
Dump-Methods 'world\capabilities\skill\CapabilitySkill.java'                 'CapabilitySkill'
Dump-Methods 'api\utils\math\ValueModifier.java'                             'ValueModifier'
Dump-Methods 'api\forgeevent\EntityPatchRegistryEvent.java'                  'EntityPatchRegistryEvent'
Dump-Methods 'api\forgeevent\InitAnimatorEvent.java'                         'InitAnimatorEvent'
Dump-Methods 'api\forgeevent\ChangePlayerModeEvent.java'                     'ChangePlayerModeEvent'
Dump-Methods 'api\forgeevent\EntityStunEvent.java'                           'EntityStunEvent'
Dump-Methods 'api\forgeevent\InnateSkillChangeEvent.java'                    'InnateSkillChangeEvent'
Dump-Methods 'world\entity\eventlistener\TakeDamageEvent.java'               'TakeDamageEvent'
Dump-Methods 'world\entity\eventlistener\DealDamageEvent.java'               'DealDamageEvent'
Dump-Methods 'world\entity\eventlistener\SkillCastEvent.java'                'SkillCastEvent'
Dump-Methods 'world\entity\eventlistener\MovementInputEvent.java'            'MovementInputEvent'
Dump-Methods 'world\entity\eventlistener\ComboCounterHandleEvent.java'       'ComboCounterHandleEvent'

[System.IO.File]::WriteAllLines($Out, $lines, [System.Text.UTF8Encoding]::new($false))
Write-Host ("写好 {0} 行 -> {1}" -f $lines.Count, $Out)
