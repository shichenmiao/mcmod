# 02 · 本体技能全表与动画清单（epicfight 20.14.17）

> 数据来源：`yesman/epicfight/gameasset/EpicFightSkills.java`（注册与配装）、`skill/**`（实现）、`assets/epicfight/lang/zh_cn.json`（中文名）、`data/epicfight/skill_parameters/*.json`（数值）。
> **共 42 个技能 = 42 份 skill_parameters**。下表「中文名」栏标 `—` 的是本体 zh_cn **没有**该条目，游戏内会回退英文 key，属正常现象（不是汉化包坏了）。

---

## 1. 基础 / 闪避 / 格挡（7 个）

| id | 中文名 | 槽 | ActivateType | Resource | 机制 | 实现类 |
|---|---|---|---|---|---|---|
| `basic_attack` | 普通攻击 | BASIC_ATTACK | ONE_SHOT | STAMINA | 普攻入口，管连招计数；参数含 `dash_attack_consumption`、`air_attack_consumption` | `BasicAttack` |
| `knockdown_wakeup` | 击倒起身 | KNOCKDOWN_WAKEUP | ONE_SHOT | — | 倒地后左右起身 | `KnockdownWakeupSkill` |
| `roll` | 翻滚 | DODGE | ONE_SHOT | STAMINA | 前/后翻滚，全程无敌 | `DodgeSkill` |
| `step` | 跨步 | DODGE | ONE_SHOT | STAMINA | 四向短距滑步，无敌 | `DodgeSkill` |
| `guard` | 防守 | GUARD | TOGGLE | STAMINA | 右键格挡正面；持续格挡耐力消耗递增（`PENALTY`） | `GuardSkill` |
| `parrying` | 招架 | GUARD | TOGGLE | STAMINA | 掐时机的格挡：成功不耗耐力、可挡远程 | `ParryingSkill` |
| `impact_guard` | 冲击防御 | GUARD | TOGGLE | STAMINA | 降低格挡耐力消耗；可挡爆炸/火/魔法/弹射物（效率见 tooltip `%d%%`） | `ImpactGuardSkill` |

> 格挡族共用数据键：`PENALTY`（格挡惩罚）、`PENALTY_RESTORE_COUNTER`、`LAST_ACTIVE`、`PARRY_MOTION_COUNTER`。做「完美格挡」类被动时**优先订阅 `PARRY_MOTION_COUNTER` 或第三方 `efperfectblock` 的事件**，别自己计时。

---

## 2. 被动（14 个，占 PASSIVE1-3 三个槽）

| id | 中文名 | ActivateType | Resource | 机制（源码/参数） | 实现类 |
|---|---|---|---|---|---|
| `berserker` | 狂战士 | ONE_SHOT | NONE | 每缺 1% 血 → +0.5% 攻速、+0.3% 伤害（`speed_bonus`/`damage_bonus`）；攻速 clamp 5.0；学得时 +6 耐力上限（`epicfight:staminar`）；客户端叠红色覆盖层 + 低血冒烟粒子 | `BerserkerSkill` |
| `vengeance` | —（未本地化，可译「复仇」） | DURATION | NONE | `max_duration=200`（10 秒）；`damage_bonus=0.3`；属性：+3 最大生命、攻击伤害 `multiply_total 0.075` | `VengeanceSkill` |
| `adrenaline_fiend` | —（未本地化，可译「肾上腺素狂徒」） | ONE_SHOT | NONE | 击杀时若「耐力回复等待」>0：清零等待，记 tick；30 tick 内 `ACTION_EVENT_SERVER` 重置动作 tick（=连招更顺） | `AdrenalineFiendSkill` |
| `forbidden_strength` | 禁忌之力 | ONE_SHOT | NONE | 耐力不足时改用生命支付（消耗量 = 耐力需求） | `ForbiddenStrengthSkill` |
| `hypervitality` | 超强活力 | TOGGLE | COOLDOWN | 武器充能不满时用耐力顶替；消耗 = 20% 武器充能 | `HyperVitalitySkill` |
| `endurance` | 耐力 | DURATION | COOLDOWN | 准备攻击时被击中：按已消耗耐力给硬直抗性，持续 `max_duration` | `EnduranceSkill` |
| `death_harvest` | 死亡收割 | ONE_SHOT | NONE | 用固有武器技能击杀 → 回复武器充能 | `DeathHarvestSkill` |
| `stamina_pillager` | 耐力掠夺者 | ONE_SHOT | NONE | 击杀回复已消耗耐力的 `%s%%` | `StaminaPillagerSkill` |
| `swordmaster` | 剑圣 | ONE_SHOT | NONE | 直接 +`%s%%` 攻速 | `SwordmasterSkill` |
| `technician` | 技巧大师 | ONE_SHOT | NONE | 在敌人攻击命中前闪避 → 回耐力 | `TechnicianSkill` |
| `emergency_escape` | 紧急逃生 | ONE_SHOT | NONE | 耐力不足也能闪避；可取消攻击动作闪避（限定拳/剑/打刀/匕首） | `EmergencyEscapeSkill` |
| `adaptive_skin` | —（未本地化，可译「自适应皮肤」） | ONE_SHOT | NONE | 按 `RESISTING_DAMAGE_TYPE` 记录最近受伤类型并叠 `STACKS`，对该类型减伤 | `AdaptiveSkinSkill` |
| `bonebreaker` | —（未本地化，可译「碎骨者」） | ONE_SHOT | NONE | 用 `ENTITY_ID` + `STACKS` 对**同一目标**叠层（连打同一目标的增伤/破防） | `BonebreakerSkill` |
| `catharsis` | —（未本地化，可译「宣泄」） | ONE_SHOT | NONE | 未细读实现（tooltip 缺失）；`CatharsisSkill` 字段只有 builder | `CatharsisSkill` |

> **狂战士最该抄的两个**：`berserker`（缺失血量→增益，含客户端红色覆盖层 `EntityDecorations.BERSERKER_OVERLAY` 与粒子 `BERSERKER_PARTICLE`）和 `vengeance`（定时增益 + 属性修饰符）。

---

## 3. 武器固有（17 个，WEAPON_INNATE 槽）

伤害数值直接取自 `EpicFightSkills#buildSkillEvent` 里的 `newProperty()` 链（**精确值**，可直接引用）。

| id | 中文名 | 动画 | 分段数值 | 实现类 |
|---|---|---|---|---|
| `sweeping_edge` | 横扫之刃 | `SWEEPING_EDGE` | 命中 +1、伤害 ×2.0、破甲 +20、冲击 ×1.6、硬直 LONG | `SimpleWeaponInnateSkill` |
| `dancing_edge` | 边缘之舞 | `DANCING_EDGE` | 3 段，每段命中 +1、冲击 ×1.2 | `SimpleWeaponInnateSkill` |
| `the_guillotine` | 断头斧 | `THE_GUILLOTINE` | 命中固定 1、伤害 ×2.5、破甲 +20、冲击 ×2.0、硬直 LONG；目标血低于 `%s` 直接处决 | `GuillotineAxeSkill` |
| `grasping_spire` | 抓握尖塔 | `GRASPING_SPIRAL_FIRST/SECOND` | 段1：命中固定 3、冲击 4.0、硬直 HOLD；段2：命中 +4、伤害 ×1.25、冲击 ×1.2（按命中数击退） | `GraspingSpireSkill` |
| `heartpiercer` | 穿心者 | `HEARTPIERCER` | 破甲 +10、硬直 HOLD（三连刺） | `SimpleWeaponInnateSkill` |
| `steel_whirlwind` | 钢铁旋风 | `STEEL_WHIRLWIND` | 冲击 ×1.4；**可蓄力**（HELD，蓄力增范围/速度） | `SteelWhirlwindSkill` |
| `battojutsu` | 拔刀技术 | `BATTOJUTSU` / `BATTOJUTSU_DASH` | 伤害 ×2.0、破甲 +50、命中 +6、硬直 HOLD；**冲刺施放走第二套动画**（`ConditionalWeaponInnateSkill` selector = isSprinting ? 1 : 0） | `BattojutsuSkill` |
| `battojutsu_passive` | 拔刀被动 | — | WEAPON_PASSIVE / COOLDOWN / ONE_SHOT | `BattojutsuPassive` |
| `rushing_tempo` | 急速节奏 | `RUSHING_TEMPO1-3` | 破甲 +50、命中 +2、伤害 ×1.7、硬直 HOLD（每次普攻末尾追加一击，可叠 `%s` 次） | `RushingTempoSkill` |
| `relentless_combo` | 无情连击 | `RELENTLESS_COMBO` | 伤害 ×0.6、命中固定 1、硬直 HOLD | `SimpleWeaponInnateSkill` |
| `sharp_stab` | 尖锐刺击 | `SHARP_STAB` | 伤害 ×0.4、冲击 ×0.5、tag `GUARD_PUNCTURE`（无视防御） | `SimpleWeaponInnateSkill` |
| `liechtenauer` | 扎实剑法 | `LONGSWORD_LIECHTENAUER_AUTO1-3` + `BIPED_HOLD_LIECHTENAUER` | DURATION；持续期内攻击可反弹正面所有攻击，击杀延长；期间不能疾跑 | `LiechtenauerSkill` |
| `eviscerate` | 剔骨 | `EVISCERATE_FIRST/SECOND` | 段1：命中 1、冲击 2.0、HOLD；段2：额外伤害 `EVISCERATE_LOST_HEALTH(0.1)`、破甲 +50、LONG | `EviscerateSkill` |
| `blade_rush` | 刀锋舞者 | `BLADE_RUSH_COMBO1-3` + `BLADE_RUSH_EXECUTE_BIPED` | 段1 命中 1；段2 tag `EXECUTION`+`BYPASSES_ARMOR`、硬直 NONE；给目标 5 秒「不稳定」，3 层即处决 | `BladeRushSkill` |
| `wrathful_lighting` | 愤怒闪电 | `WRATHFUL_LIGHTING` | 段1 命中 1；段2 伤害固定 8.0、命中 3、破甲 +100、硬直 KNOCKDOWN；有概率改天气 | `SimpleWeaponInnateSkill` |
| `tsunami` | 海啸 | `TSUNAMI` / `TSUNAMI_REINFORCED` | 破甲 +100、硬直 KNOCKDOWN；**下雨/入水走强化动画**（selector = isInWaterOrRain） | `ConditionalWeaponInnateSkill` |
| `everlasting_allegiance` | 永远的忠诚 | `EVERLASTING_ALLEGIANCE_CALL/CATCH` | 破甲 +30、伤害 ×1.4、硬直 HOLD；召回三叉戟 | `EverlastingAllegiance` |

---

## 4. 身份（2 个，IDENTITY 槽）与移动（2 个，MOVER 槽）

| id | 中文名 | 槽 | ActivateType | Resource | 机制 |
|---|---|---|---|---|---|
| `meteor_slam` | 流星猛击 | IDENTITY | ONE_SHOT | STAMINA | 空中砸地：下落高度→伤害/消耗；`FALL_DISTANCE` 记录，落地保护 `PROTECT_NEXT_FALL`；摔落伤害超过耐力上限会掉血 |
| `revelation` | 天启 | IDENTITY | ONE_SHOT | STAMINA | 格挡/招架/闪避叠 `STACKS`，满层打反击 |
| `demolition_leap` | 毁坏跳跃 | MOVER | HELD | STAMINA | 蓄力把自己发射出去，减免 50% 摔落伤害 |
| `phantom_ascent` | 幻影跳跃 | MOVER | ONE_SHOT | COOLDOWN | 空中额外跳跃 `%d` 次（`JUMP_COUNT`） |

---

## 5. 技能参数文件一览（改数值先看这里）

`data/epicfight/skill_parameters/` 下 42 份，和上表 id 一一对应。
拿本工程最常改的几份举例：

```json
// berserker.json —— 血量换攻速/伤害
{ "speed_bonus": 0.5, "damage_bonus": 0.3,
  "attribute_modifiers": [ { "attribute": "epicfight:staminar", "name": "berserker_skill_stat",
     "uuid": "fdc09ee8-fcfc-11eb-9a03-0242ac130003", "operation": "addition", "amount": 6.0 } ] }

// vengeance.json —— 定时增伤 + 属性
{ "max_duration": 200, "damage_bonus": 0.3,
  "attribute_modifiers": [
    { "attribute": "minecraft:generic.max_health", "name": "vengeance_skill_stat",
      "uuid": "bcb1f110-c987-412e-9e40-5831c62eba2e", "operation": "addition", "amount": 3.0 },
    { "attribute": "minecraft:generic.attack_damage", "name": "vengeance_skill_stat",
      "uuid": "bcb1f110-c987-412e-9e40-5831c62eba2e", "operation": "multiply_total", "amount": 0.075 } ] }

// basic_attack.json —— 普攻消耗
{ "consumption": 0.0, "dash_attack_consumption": 0.0, "air_attack_consumption": 2.0 }
```

**做狂战士想改「血量换伤害」的斜率**：不用改 Java，覆盖一份同名 `skill_parameters` 到你自己的命名空间行不通（key 必须等于 `epicfight:berserker`），正确做法是
① 数据包放 `data/epicfight/skill_parameters/berserker.json` 覆盖本体那份（推荐，零代码）；
② 或自己注册一个新技能 id，复制实现。

> 覆盖本体数据包文件是**数据包优先级**决定的：`<存档>/datapacks/` > `global_packs/required_data` > mod 内置。测试整合包里 `global_packs/required_data` 已存在，可直接放。

---

## 6. 动画常量清单（`gameasset/Animations.java`，共 337 个）

完整清单在 `tools/ef-extract/api-signatures.txt` 第 1–338 行（格式：`类型 常量名`）。下面按**狂战士会用到**分组摘录。

### 6.1 通用姿态 / 移动

```
BIPED_IDLE BIPED_WALK BIPED_RUN BIPED_SNEAK BIPED_SWIM BIPED_FLOAT BIPED_KNEEL
BIPED_FALL BIPED_JUMP BIPED_HIT_SHORT BIPED_HIT_LONG BIPED_LANDING BIPED_KNOCKDOWN
BIPED_BLOCK BIPED_DEATH
```

### 6.2 闪避 / 位移

```
BIPED_ROLL_FORWARD BIPED_ROLL_BACKWARD
BIPED_STEP_FORWARD BIPED_STEP_BACKWARD BIPED_STEP_LEFT BIPED_STEP_RIGHT
BIPED_KNOCKDOWN_WAKEUP_LEFT BIPED_KNOCKDOWN_WAKEUP_RIGHT
BIPED_DEMOLITION_LEAP_CHARGING BIPED_DEMOLITION_LEAP
BIPED_PHANTOM_ASCENT_FORWARD BIPED_PHANTOM_ASCENT_BACKWARD
```

### 6.3 武器攻击组（做职业武器时选 `WeaponCategories` 就等于选这一组）

| 类别 | 普攻 | 冲刺 | 空中 | 格挡 | 格挡受击 |
|---|---|---|---|---|---|
| GREATSWORD（巨剑） | `GREATSWORD_AUTO1/2` | `GREATSWORD_DASH` | `GREATSWORD_AIR_SLASH` | `GREATSWORD_GUARD` | `GREATSWORD_GUARD_HIT` |
| AXE（斧） | `AXE_AUTO1/2` | `AXE_DASH` | `AXE_AIRSLASH` | — | — |
| SWORD（剑） | `SWORD_AUTO1-3` | `SWORD_DASH` | `SWORD_AIR_SLASH` | `SWORD_GUARD` | `SWORD_GUARD_HIT` |
| LONGSWORD（长剑） | `LONGSWORD_AUTO1-3` | `LONGSWORD_DASH` | `LONGSWORD_AIR_SLASH` | `LONGSWORD_GUARD` | `LONGSWORD_GUARD_HIT` |
| SPEAR（长枪） | `SPEAR_TWOHAND_AUTO1/2`、`SPEAR_ONEHAND_AUTO` | `SPEAR_DASH` | `SPEAR_*_AIR_SLASH` | `SPEAR_GUARD` | `SPEAR_GUARD_HIT` |
| TACHI（太刀） | `TACHI_AUTO1-3` | `TACHI_DASH` | — | — | — |
| UCHIGATANA（打刀） | `UCHIGATANA_AUTO1-3`、`UCHIGATANA_SHEATHING_AUTO` | `UCHIGATANA_DASH`、`UCHIGATANA_SHEATHING_DASH` | `UCHIGATANA_AIR_SLASH`、`UCHIGATANA_SHEATH_AIR_SLASH` | `UCHIGATANA_GUARD` | `UCHIGATANA_GUARD_HIT` |
| DAGGER（匕首） | `DAGGER_AUTO1-3`、`DAGGER_DUAL_AUTO1-4` | `DAGGER_DASH`、`DAGGER_DUAL_DASH` | `DAGGER_AIR_SLASH`、`DAGGER_DUAL_AIR_SLASH` | — | — |
| FIST（拳） | `FIST_AUTO1-3` | `FIST_DASH` | `FIST_AIR_SLASH` | — | — |
| TRIDENT（三叉戟） | `TRIDENT_AUTO1-3` | — | — | — | — |
| TOOL（工具） | `TOOL_AUTO1/2` | `TOOL_DASH` | — | — | — |

> **狂战士首选 GREATSWORD 或 AXE**：巨剑组动画最全（普攻 2 段 + 冲刺 + 空中 + 格挡 + 格挡受击 + `GREATSWORD_GUARD_BREAK`），斧组缺格挡动作（斧本来不能格挡，符合定位）。

### 6.4 技能专用动画（可直接借用做新技能）

```
THE_GUILLOTINE SWEEPING_EDGE DANCING_EDGE HEARTPIERCER
GRASPING_SPIRAL_FIRST GRASPING_SPIRAL_SECOND
STEEL_WHIRLWIND_CHARGING STEEL_WHIRLWIND
BATTOJUTSU BATTOJUTSU_DASH
RUSHING_TEMPO1 RUSHING_TEMPO2 RUSHING_TEMPO3 RELENTLESS_COMBO
EVISCERATE_FIRST EVISCERATE_SECOND
BLADE_RUSH_COMBO1 BLADE_RUSH_COMBO2 BLADE_RUSH_COMBO3 BLADE_RUSH_HIT
BLADE_RUSH_EXECUTE_BIPED BLADE_RUSH_TRY BLADE_RUSH_FAILED
WRATHFUL_LIGHTING TSUNAMI TSUNAMI_REINFORCED
EVERLASTING_ALLEGIANCE_CALL EVERLASTING_ALLEGIANCE_CATCH SHARP_STAB
METEOR_SLAM REVELATION_ONEHAND REVELATION_TWOHAND
```

### 6.5 生物动画（做 boss / 怪物时用）

```
ZOMBIE_* SKELETON_* ENDERMAN_* SPIDER_* GOLEM_* HOGLIN_* ILLAGER_* VINDICATOR_*
PIGLIN_* RAVAGER_* VEX_* WITCH_DRINKING WITHER_SKELETON_* WITHER_* DRAGON_* CREEPER_*
```

> 取用方式：`Animations.GREATSWORD_AUTO1`（静态字段即 `AnimationAccessor`），**不要**改字段值；`AnimationManager.byKey("epicfight:...")` 也能按字符串取。

---

## 7. 一句话结论

- 想「零代码」调平衡 → 改 `skill_parameters` 数据包。
- 想「新机制」→ 抄 `BerserkerSkill`/`VengeanceSkill` 的结构（`setParams` 读参数 + `onInitiate` 挂监听 + `onRemoved` 清理 + 客户端覆盖层）。
- 想「新招式」→ 挑一组 `Animations` 常量 + `SimpleWeaponInnateSkill` + `AttackPhaseProperty`，先跑通再调数值。
