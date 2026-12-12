# 测试整合包的 Epic Fight 技能清单与「完美格挡」判定对照

> 调研对象：`D:\mc\史诗战斗\versions\测试`（MC 1.20.1 / Forge 47.4.28 / Epic Fight 20.14.17）
> 方法：从各 jar 的 `data/*/skill_parameters/*.json` 提取技能 id，`assets/*/lang/*.json` 提取名称，关键类用 CFR 反编译
> 规模：**14 个 Epic Fight 相关模组、257 个技能**（含本体 42 个）

---

## 一、「反击」（Counter Attack）自带的完美格挡判定

### 1.1 它是什么

| 项 | 值 |
|---|---|
| 技能 id | `wom:counter_attack` |
| 所属模组 | **Weapons of Miracles (WOM) 2.0.171**（`WeaponsOfMiracles-2.0.171-mc1.20.1-forge.jar`） |
| 实现类 | `reascer.wom.skill.guard.CounterAttack extends GuardSkill` |
| 英文名 / tooltip | `Counter attack` / **"Perfect Guard will trigger a counter attack based on weapons attacks."** |
| 中文名 | 「反击」（WOM 本体没有 `zh_cn.json`，中文来自整合包汉化 / 自动翻译模组） |
| 技能参数 | `data/wom/skill_parameters/counter_attack.json`：`{"xp_requirement": 8, "penalizer": 4.0}` |

它的 tooltip 直接写着依赖 **Perfect Guard**——所以 WOM 内部有一套自己的「完美格挡」判定，与本模组的判定**是两套独立实现**。

### 1.2 它的完美格挡判定：不是按时间算，而是「招架姿态是否 armed」

WOM 用三个自定义数据键（`WOMSkillDataKeys`）维护状态：`LAST_ACTIVE`（int 倒计时）、`PARRYING`（boolean 招架姿态）、`HOLDING_RMB`（客户端同步的"按住格挡键"）。

**① 每 tick 在 `updateContainer()` 里 arm（服务端）**

```java
if (LAST_ACTIVE > 0) LAST_ACTIVE -= 1;                       // 每 tick 递减
if (LAST_ACTIVE == 0 && !HOLDING_RMB) PARRYING = false;       // 松手且倒计时归零 → 收招

if (HOLDING_RMB && !PARRYING && stamina > 0
        && ADVANCED_GUARD 可用 && LAST_ACTIVE == 0
        && !isUsingItem && 不在 FALL && canUseSkill && canBasicAttack) {

    PARRYING = true;
    播放招架姿态动画（SWORD_GUARD_ACTIVE_HIT1/2/3、LONGSWORD_GUARD_ACTIVE_HIT1/2 等，按武器类型分支）
    consumeForSkill(this, STAMINA, 3.0);                      // 每次 arm 固定 3 点体力
    LAST_ACTIVE = 20;                                         // ← 核心：给 20 tick 的倒计时
    PARRYING = true;
}
```

**② 受击时在 `TAKE_DAMAGE_EVENT_ATTACK`（priority = 2）里判定**

```java
if (LAST_ACTIVE > 10 && PARRYING) {          // ← 「完美格挡」的全部条件
    PARRYING = false;
    // 再判正面（toSourceLocation · viewVector > 0）
    guard(container, itemCapability, event, knockback, impact, false);   // 内部走 ADVANCED_GUARD
}
```

**③ `guard()` 内部**：`successParrying = LAST_ACTIVE > 10` → `BlockType.ADVANCED_GUARD` → 播放招架动画、额外 CLASH 声、`timing/10` 缩放耐力惩罚（越晚招架越费体力）。

### 1.3 所以它的窗口是「10 tick = 0.5 秒」，而且会循环刷新

- 窗口 = `LAST_ACTIVE` 从 **20 递减到 10** 之间，即 arm 之后的**前 10 tick**。
- 第 11 tick 起 `LAST_ACTIVE <= 10` → 同样的攻击只会当普通格挡（`BlockType.GUARD`）。
- **关键差异**：每次成功招架后 `PARRYING = false`，下一 tick 只要还按着格挡、体力够、可动作，就会**重新 arm**（`LAST_ACTIVE` 回到 20）。
  所以 WOM 的完美格挡是「每 10 tick 一个窗口、持续循环」，不是"一次按住只算一次"。

### 1.4 与本模组（efperfectblock）的完美格挡对比

| 维度 | WOM `CounterAttack` 的 Perfect Guard | 本模组 `efperfectblock` |
|---|---|---|
| 窗口起点 | `LAST_ACTIVE = 20` 的那一刻（按住格挡 + 可招架 + 体力>0） | GUARD 容器 `isActivated()` 的上升沿（按下格挡） |
| 窗口长度 | **10 tick（0.5 s）** | **8 tick（0.4 s）**，`perfect_block.windowSeconds` 可配 |
| 刷新方式 | 每次招架后重新 arm，**循环刷新** | 一次按住只评价一次，不刷新 |
| 触发条件 | `LAST_ACTIVE > 10 && PARRYING`（自家字段） | 事件最终「被取消 + `BLOCKED`」+ 窗口内 |
| 额外代价 | 每次 arm 扣 3 体力，耐力惩罚随时机缩放 | 无（只读事件） |
| 表现 | 招架动画 + 额外 CLASH 音效 | 「叮」+ 屏幕中央 HUD |
| 事件层级 | priority **2**（替代原版 GuardSkill 的 1） | priority **-1**（旁听，最后执行） |
| 是否修改战斗 | 是（消耗体力、换动画） | 否（纯旁观） |

**两套判定共存、互不干扰**：WOM 在 priority 2 里把事件 `setCanceled(true) + setResult(BLOCKED)`，
本模组在 priority -1 之后读到这个最终结果再决定要不要「叮」。装备「反击」时：

- 第 1–8 tick 命中 → WOM 招架动画 + 本模组「叮」+ HUD（两者都触发）
- 第 9–10 tick 命中 → WOM 仍算完美格挡（招架帧），但本模组已超出 0.4 s → 只有招架声，没有「叮」
- 想让两者对齐：把 `perfect_block.windowSeconds` 调成 `0.5`

> 注意：`CounterAttack.onInitiate` 会 `removeListener(TAKE_DAMAGE_EVENT_ATTACK, GuardSkill.EVENT_UUID, 1)`
> 把原版 `GuardSkill` 的监听从玩家身上摘掉，换成自己的 priority 2。本模组的监听器用的是独立 UUID + priority -1，
> 不受这次移除影响，所以即使玩家装备了「反击」，本模组的完美格挡依旧工作（已在本工程 v1.2/v1.3 实测中验证过同机制）。

### 1.5 整合包里其实有三套「完美 / 招架」判定

| 实现 | 所属 | 窗口 | 判定方式 | 代价 / 表现 |
|---|---|---|---|---|
| **Counter Attack 的 Perfect Guard** | WOM `wom:counter_attack` | **10 tick（0.5 s）**：`LAST_ACTIVE` 20→10 | `LAST_ACTIVE > 10 && PARRYING`，每次招架后重新 arm（循环） | 每次 arm 扣 3 体力；招架动画 + CLASH |
| **EFN Parry 的完美招架** | Nightfall `efn:efn_parry` / `murasama_parry` | **6 tick（0.3 s）**：`parry_window: 6` | `currentTick - EFN_LAST_ACTIVE <= currentParryWindow`（见 `EFNParryingSkill#startParryWindow`） | 抖刀惩罚（`shake_penalty_multiplier 0.5`，最低 1 tick）；`parry_delay_protection 2` |
| **本模组完美格挡** | `efperfectblock` | **8 tick（0.4 s，可配）** | 事件最终「被取消 + BLOCKED」+ 姿态起点在窗口内 | 无额外代价；「叮」+ HUD |

另外几个**依赖**上述判定、但本身不算"完美窗口"的技能：

- WOM `manipulator`：按格挡时机返还体力（tooltip：`Perfect block = 60% missing stamina / Regular block = 0~30%`）——它读的是 WOM 自己的完美格挡结果。
- EFN `precise_parry`：在 Parry 生效的前提下，**更精确的时机**给更强的增益（tooltip：`Triggering parry at the perfect moment grants significant buffs ... within 0.7s`）。
- EFN `aetherialdusk`：tooltip 写 `Perfect dodges enable quick counters with attack buffs`——它有自己的"完美闪避"概念（由 EFN 的闪避判定驱动）。
- `epicfight_awaken` 的 `*_skill` 系列：`[Defensive Counter] D after Parry`、`[Dodge Counter] H D` —— 全部挂在"parry / dodge"之后。
- `EpicfightDd` `riposte`：`If you parry an attack, your next strike will deal %s%% more damage.`
- `CombatEvolution` `shield_counter`：Shield Counter。

**给本模组的启示**：整合包里「完美格挡」这个概念被 WOM（0.5 s）和 EFN（0.3 s）各自实现了不同窗口，
本模组是第三套（0.4 s，默认值刚好在两者之间）。三者互不修改对方数据，可以共存；
要让「叮」的时机与某一套完全一致，只需把 `perfect_block.windowSeconds` 调成 `0.5`（对齐 WOM）或 `0.3`（对齐 EFN）。

---

## 二、整合包里带「防御 / 闪避判定」的技能（本模组的完美判定覆盖这些）

本模组不按技能 id 判定，而是按「防御姿态 / 闪避姿态」+ 官方结果判定，因此下面这些技能的动作**都会进入完美判定**：

| 模组 | 防御类技能（带防御判定） | 闪避类技能（带闪避判定） |
|---|---|---|
| **Epic Fight 本体** | `guard`（GuardSkill）、`impact_guard`（ImpactGuardSkill）、`parrying`（ParryingSkill）、`liechtenauer`（LiechtenauerSkill，武器被动，不在 GUARD 槽） | `roll`、`step`（均为 DodgeSkill → DodgeAnimation）、`knockdown_wakeup`（起身翻滚，也是 DodgeAnimation） |
| **WOM** | `counter_attack`、`perfect_bulwark`、`vengeful_parry`、`dread_full_buster`、`shulker_cloak`、`soul_protection`（`skill/guard/` 下 6 个类） | `dodge_master`、`precise_roll`、`shadow_step`、`ender_step`、`ender_obscuris`、`time_travel`、`punishment_kick`、`ravanger_force`（`skill/dodges/` 下 9 个类） |
| **EpicFight Nightfall (EFN)** | `EFNParryingSkill`、`MurasamaParry`（`guard/` 2 个类） | `EFNDodgeSkill_Roll`、`EFNDodgeSkill_Step`、`MurasamaDodge`、`YamatoDodge`、`WeaponDodgeSkill` 等 6 个类 |
| **Resurrection (cdmoveset)** | `CorruptWeaponsGuardSkill`（`guard/`） | `Dodge`、`SStep`、`EXYamatoDodge`（`Dodge/` 4 个类） |
| **Refm** | `RapierCompatWoM/Skills/EFN`、`AmethystCompatWoM/Skills/EFN`（6 个兼容类） | — |
| **EpicfightDd** | 无独立 guard 包（其 33 个技能多为武器/架势相关） | 无独立 dodge 包 |

> 判定依据（源码核对）：EF 里「防御判定」的通用信号是 `TAKE_DAMAGE_EVENT_ATTACK` 被取消且 `result == BLOCKED`；
> 「闪避判定」是 `EntityState.ATTACK_RESULT` 返回 `MISSED`。只要技能走这两条路，不论在哪个槽位、哪个模组，都会被覆盖。
> 反例：`KnockdownAnimation`（倒地的 `ATTACK_RESULT` 也返回 BLOCKED）不取消事件，因此不会被误判成完美格挡。

---

## 三、全部史诗战斗相关技能清单（按模组分组，共 257 个）

### Epic Fight 本体 20.14.17（42 个）

| 技能 id | 英文名 | 中文名 |
|---|---|---|
| `adaptive_skin` | Adaptive Skin | — |
| `adrenaline_fiend` | Adrenaline Fiend | — |
| `basic_attack` | — | — |
| `battojutsu` | Battojutsu | 拔刀技术 |
| `battojutsu_passive` | — | — |
| `berserker` | Berserker | 狂战士 |
| `blade_rush` | Blade Rush | 刀锋舞者 |
| `bonebreaker` | Bonebreaker | — |
| `catharsis` | Catharsis | — |
| `dancing_edge` | Dancing Edge | 边缘之舞 |
| `death_harvest` | Death Harvest | 死亡收割 |
| `demolition_leap` | Demolition Leap | 毁坏跳跃 |
| `emergency_escape` | Emergency Escape | 紧急逃生 |
| `endurance` | Endurance | 耐力 |
| `everlasting_allegiance` | Everlasting Allegiance | 永远的忠诚 |
| `eviscerate` | Eviscerate | 剔骨 |
| `forbidden_strength` | Forbidden Strength | 禁忌之力 |
| `grasping_spire` | Grasping Spire | 抓握尖塔 |
| `guard` | Guard | 防守 |
| `heartpiercer` | Heartpiercer | 穿心者 |
| `hypervitality` | Hyper Vitality | 超强活力 |
| `impact_guard` | Impact Guard | 冲击防御 |
| `knockdown_wakeup` | — | — |
| `liechtenauer` | Liechtenauer | 扎实剑法 |
| `meteor_slam` | Meteor Slam | 流星猛击 |
| `parrying` | Parrying | 招架 |
| `phantom_ascent` | Phantom Ascent | 幻影跳跃 |
| `relentless_combo` | Relentless Combo | 无情连击 |
| `revelation` | Revelation | 天启 |
| `roll` | Roll | 翻滚 |
| `rushing_tempo` | Rushing Tempo | 急速节奏 |
| `sharp_stab` | Sharp Stab | 尖锐刺击 |
| `stamina_pillager` | Stamina Pillager | 耐力掠夺者 |
| `steel_whirlwind` | Steel Whirlwind | 钢铁旋风 |
| `step` | Step | 跨步 |
| `sweeping_edge` | Sweeping Edge | 横扫之刃 |
| `swordmaster` | Swordmaster | 剑圣 |
| `technician` | Technician | 技巧大师 |
| `the_guillotine` | The Guillotine | 断头斧 |
| `tsunami` | Tsunami | 海啸 |
| `vengeance` | Vengeance | — |
| `wrathful_lighting` | Wrathful Lightning | 愤怒闪电 |

### EpicfightDd 20.14.1.19.2（第三方 EF 扩展，modId 也是 epicfight）（33 个）

| 技能 id | 英文名 | 中文名 |
|---|---|---|
| `air_dash` | Air Dash | — |
| `beast_eye` | Beast's Eye | — |
| `blood_dance` | Blood Dance | — |
| `brutal_dash` | Brutal Dash | — |
| `champions_might` | Champions Might | — |
| `evil_beam` | — | — |
| `furious_cut` | Furious Cut | — |
| `gentle_nudge` | Gentle Nudge | — |
| `gloria_maxima` | Gloria Maxima | — |
| `greater_harvest` | Greater Harvest | — |
| `groundslam` | Groundslam | — |
| `head_knocker` | Headknocker | — |
| `impailing_thrust` | Impailing Thrust | — |
| `incisura_vitrea` | Incisura Vitrea | — |
| `piercing_fang` | Piercing Fang | — |
| `piercing_strike` | Piercing Strike | — |
| `powerful_kick` | Iron Kick | — |
| `quick_rush` | Weed Cut | — |
| `quick_step` | Quickstep | — |
| `rahhh` | — | — |
| `rapid_retreat` | Rapid Retreat | — |
| `redemption` | Redemption | — |
| `restocking` | Restocking | — |
| `riposte` | Riposte | — |
| `sepukku` | Sepukku | — |
| `sharp_stabs` | Sharp Stabs | — |
| `skull_rupture` | Skull Rupture | — |
| `spearing_strike` | Spearing Strike | — |
| `spinning_shadow` | Spinning Shadow | — |
| `tremedeous_retaliation` | Tremendous Retaliation | — |
| `whirlwind` | Whirlwind | — |
| `wild_strikes` | Wild Strikes | — |
| `wild_strikes_dual` | Wild Strikes Dual | — |

### Weapons of Miracles (WOM) 2.0.171（58 个）

| 技能 id | 英文名 | 中文名 |
|---|---|---|
| `adrenaline` | Adrenaline | — |
| `agony_plunge` | Sky dive | — |
| `all_eyes_on_me` | All Eyes on Me | — |
| `all_eyes_on_you` | All Eyes on You | — |
| `aqua_maneuvre` | Aqua maneuver | — |
| `arrow_tenacity` | Arrow tenacity | — |
| `back_and_forth` | Back and ... FORTH ! | — |
| `bull_charge` | Ravanger force | — |
| `buster_parade` | Dread full buster | — |
| `charybdis` | Charybdis into Scylla | — |
| `counter_attack` | Counter attack | — |
| `critical_knowledge` | Critical knowledge | — |
| `dancing_blade` | Dancing blade | — |
| `demon_mark_passive` | — | — |
| `demonic_ascension` | Demonic Ascension | — |
| `dodge_master` | Dodge master | — |
| `dopamine` | Dopamine | — |
| `ender_blast` | Ender blast | — |
| `ender_fusion` | Ender fusion | — |
| `ender_obscuris` | Ender obscuris | — |
| `ender_step` | Ender step | — |
| `flash_mutilation` | Flash mutilation | — |
| `heart_shield` | Heart shield | — |
| `inner_growth` | Inner Growth | — |
| `latent_retribution` | Latent retribution | — |
| `lethal_focus` | Lethal Focus | — |
| `lunar_eclipse` | Lunar Eclipse | — |
| `lunatic_vivacity` | Lunatic Vivacity | — |
| `manipulator` | Manipulator | — |
| `meditation` | Meditation | — |
| `mindset` | Mindset | — |
| `natural_sprinter` | Natural Sprinter | — |
| `orbital_beam` | Orbital beam | — |
| `pain_anticipation` | Pain anticipation | — |
| `perfect_bulwark` | Perfect bulwark | — |
| `plunder_perdition` | Ender Ritual | — |
| `precise_roll` | Precise roll | — |
| `proximity_exploiter` | Proximity Exploiter | — |
| `punishment_kick` | Punishment kick | — |
| `rechargement` | Rechargement | — |
| `regierung` | Regierung | — |
| `ruine_passive` | — | — |
| `sakura_state` | Sakura state | — |
| `satsujin_passive` | — | — |
| `shadow_step` | Shadow step | — |
| `shooting_style` | Shooting Style | — |
| `shulker_cloak` | Shulker cloak | — |
| `solar_arcano` | Solar Arcano | — |
| `solar_passive` | — | — |
| `soul_protection` | Soul protection | — |
| `spider_techniques` | Spider techniques | — |
| `time_travel` | Time travel | — |
| `torment_passive` | — | — |
| `true_berserk` | True Wrath | — |
| `unbreakable` | Unbreakable | — |
| `vampirize` | Essence Extortion | — |
| `vengeful_parry` | Vengeful parry | — |
| `voodoo_magic` | Voodoo magic | — |

### EpicFight x AnnoyingVillagers 1.5.2（55 个）

| 技能 id | 英文名 | 中文名 |
|---|---|---|
| `arm_blade` | Skyfall Vortex | 天幕漩涡 |
| `battle_axe` | Battle Slam | 战斗猛击 |
| `bedrock_weapon` | §7Unbreakable Guard§r | §7坚不可摧的守卫§r |
| `black_fire_sword` | Black fire | 黑火 |
| `blackscratcher` | Dustbuster Rend | 除尘器 Rend |
| `blue_flame_sword` | Blue Flame | 蓝色火焰 |
| `chipped_longsword` | Ruine Redemption | 废墟救赎 |
| `claw` | Claw Air Slash | 空中爪击 |
| `cleaver` | Cleaver | 克利弗 |
| `clow_sword` | Lapis Liberation | 拉比斯解放 |
| `demoniac_voltage_reaver` | §5Snake Blade§r | §5蛇刃§r |
| `diamond_attractor_sword` | Magnetic Pull | 磁力 |
| `diamond_blaster_sword` | Magnetic Repulse | 磁斥力 |
| `diamond_laevateinn` | Blossom Flurry | 花朵纷飞 |
| `diamond_sabre` | Quad Sting | 刺四倍 |
| `diamond_warblade` | Sword Qi | 剑气 |
| `dnax_hook_sword` | Forced Obedience | 强制服从 |
| `dual_axe_spin` | Twin Axe Cyclone | 双斧旋风 |
| `dual_dnax_hook_sword` | Forced Obedience | 强制服从 |
| `dual_falchion` | Twin Phantom Dance | 双子幻影舞 |
| `dual_hook_sword` | Disarming Hook | 解除武装钩 |
| `dual_knife` | Whirledge | 旋风 |
| `dual_sword` | Awakened Dancing Edge | 觉醒边缘的舞蹈 |
| `dual_thunder_diamond_blade` | Thunder Dancing Edge | 雷霆舞刃 |
| `earth_axe` | Earth Splitter | 地球分裂器 |
| `ender_aegis` | §5Shock Wave§r | §5激波§r |
| `ender_glaive` | §5Ender Explosion§r | §5末影爆炸§r |
| `ender_slayer_scythe` | §5Dragon Command§r | §5龙之指挥部§r |
| `falchion` | Phantom Dance | 魅影之舞 |
| `flanker_hook_sword` | Banana Disarming Hook | 香蕉缴械钩 |
| `giant_axe` | Giant Slam | 巨型大满贯 |
| `great_sword` | §7Unbreakable Shield§r | §7坚不可摧的护盾§r |
| `greataxe` | Great Slam | 大满贯 |
| `guandao` | Crescent Step | 新月台阶 |
| `hacker_sword` | Overclocked Slam | 超频猛击 |
| `halberd` | Seismic Impact | 地震影响 |
| `helicopter` | Helicopter Whirl | 直升机旋风 |
| `hook_sword` | Disarming Hook | 解除武装钩 |
| `killer_axe` | Killer Cleave | 杀手级屠夫 |
| `knife` | Thief's Steal | 小偷的偷窃 |
| `legendary_sword` | §6Awakening Strike§r | §6觉醒打击§r |
| `longsword` | Falling Shadow | 坠落的阴影 |
| `moon_blade` | Lunar Cyclone | 月球旋风 |
| `null_weapon` | — | — |
| `obsidian_sledgehammer` | §5Meteor Slash§r | §5流星斩§r |
| `obsidian_weapon` | §7Obsidian Wall§r | §7黑曜石墙§r |
| `red_axe` | Red Axe Crash | 红色斧头撞击 |
| `shadow_obsidian_pillar` | §7Shadow Obsidian Streak Summoning§r | §7暗影黑曜石条纹召唤§r |
| `shadow_obsidian_pillar_sword` | §7Shadow Obsidian Streak Ring Summoning§r | §7暗影黑曜石条纹戒指召唤§r |
| `shadow_obsidian_sword` | §7Shadow Obsidian Slam§r | §7暗影黑曜石猛击§r |
| `shadow_obsidian_sword_dual` | §7Shadow Obsidian Ring Summoning§r | §7暗影黑曜石戒指召唤§r |
| `sword` | Awakened Sweeping Edge | 觉醒扫刃 |
| `thunder_diamond_blade` | Thunder Sweeping Edge | 雷霆横扫刃 |
| `trident_festival` | §bTrident Festival§r | §b三叉戟节§r |
| `woopie_the_sword` | §6Woopie Whirl§r | §6Woopie旋转§r |

### EpicFight Nightfall (EFN) 3.4.2（29 个）

| 技能 id | 英文名 | 中文名 |
|---|---|---|
| `aetherialdusk` | — | — |
| `beastclaw` | — | — |
| `bloodlust` | — | — |
| `broadblade` | — | — |
| `crescentmoon` | — | — |
| `efn_dodge` | §o§l『soul-like dodge』 | §o§l『类魂闪避』 |
| `efn_parry` | §l『Parry』 | §l『招架』 |
| `efn_step` | §o§l 『soul-like step』 | §o§l『类魂跨步』 |
| `example` | — | — |
| `execution` | §l『Soul Hunt』 | §l『猎魂』 |
| `hf_blade` | — | — |
| `hf_blade_passive` | — | — |
| `judgementcutend` | §l『Judgement Cut End』 | §l『次元斩绝』 |
| `kusabimaru` | — | — |
| `meenlance` | — | — |
| `mortal_blade` | §l『Mortal Blade-HaiRui』 | §l『不死斩-拜泪』 |
| `murasama` | — | — |
| `murasama_dodge` | — | — |
| `murasama_parry` | §l『Parry-MURASAMA』 | §l『招架-高频村雨』 |
| `murasama_passive` | — | — |
| `parry_master` | §l『PARRY_MASTER』 | §l『招 架 大 师』 |
| `pioneer` | — | — |
| `ruinsgreatsword` | — | — |
| `shortsword` | — | — |
| `stomp` | §l『Gravity Stomp』 | §l『重力践踏』 |
| `thornwheel` | — | — |
| `yamato` | — | — |
| `yamato_passive` | — | — |
| `zansetsu` | 『Blade Mode』 | 『斬切模式』 |

### EpicFight Resurrection (cdmoveset) 0.20.12.2（19 个）

| 技能 id | 英文名 | 中文名 |
|---|---|---|
| `blade_rush_finisher` | — | — |
| `bstep` | Better Step | 更好的跨步 |
| `dual_slash` | Edge Dance | 边缘之舞 |
| `ex_yamato_step` | Yamato step (cannot be learned) | Yamato step(无法学习) |
| `fatalslash` | — | — |
| `greatsword_dual_skill` | Earth Splitting Slash | 裂地斩 |
| `greeat_tachiskill` | Blood Blade | 血刃裂空 |
| `guardparry` | Absolute Defense | 绝对防御 |
| `katanaskill` | Critical Strike | 会心一击 |
| `katanaspskill` | Critical Strike | 会心一击 |
| `lethalslicing` | Lethal Slash | 致命切割 |
| `shiled_slahs` | Shield Bash!!!! | 盾击!!!! |
| `spearslash` | Spear Dance | 枪舞 |
| `sstep` | Step (for creatures, bosses, etc.) | 跨步(为生物,boss,等准备) |
| `sword_slash` | Enhanced Sweeping Blade | 强化横扫之刃 |
| `wind_slash` | Steel Whirlwind | 钢铁旋风 |
| `wolf_dodge` | Wolf God Leap | 狼神之跃 |
| `yamato_step` | Phantom | 幻影 |
| `yamatoskill` | During the preparation phase of normal skill usage, being attacked by the enemy can trigger a counterattack. After 1a, 2a, 3a, you can release additional combos, and after a parry, you can release the Illusory Blade Realm for a counterattack. | 普通技能在使用过程的准备阶段受到敌人的攻击可以反击,1a,2a,3a后均可释放追加连段,在招架之后可以释放虚幻刀界进行反击 |

### EpicFight Extra 1.2.1（6 个）

| 技能 id | 英文名 | 中文名 |
|---|---|---|
| `battojutsu_passive` | — | — |
| `katana_skill` | — | — |
| `otachi_skill` | — | — |
| `pickaxe_skill` | — | — |
| `rushing_tempo` | — | — |
| `scythe_skill` | — | — |

### Refm 0.3.11（Rapier/Armethyst EFN/WoM 兼容）（5 个）

| 技能 id | 英文名 | 中文名 |
|---|---|---|
| `deadlybackflip` | Deadly Backflip | — |
| `deadlybackflip_amethyst` | Amethyst Crystal Crush | — |
| `deadlybackflip_ender` | The Ender Dance | — |
| `deadlybackflip_ocean` | The Ocean Flow | — |
| `deadlybackflip_wither` | The Wither Rage | — |

### EpicFight Awaken 1.2.8（4 个）

| 技能 id | 英文名 | 中文名 |
|---|---|---|
| `focused_strike` | Focused Strike | 专注剑法 |
| `rhythmic_endurance` | Rhythmic Endurance | 耐力流转 |
| `unyielding_will` | Unyielding Will | 不屈意志 |
| `vulnerability_strike` | Vulnerability Strike | 弱点打击 |

### WO Legendary Monsters 1.1.0（2 个）

| 技能 id | 英文名 | 中文名 |
|---|---|---|
| `toxicus_obliteration_sword` | Toxicus Obliteration  | — |
| `toxicus_obliteration_swordshield` | Toxicus Obliteration  | — |

### EFAS 0.13.0-beta.1（1 个）

| 技能 id | 英文名 | 中文名 |
|---|---|---|
| `studio_dodge` | Studio Dodge | 动作工坊闪避 |

### Combat Evolution 2.3.6（1 个）

| 技能 id | 英文名 | 中文名 |
|---|---|---|
| `shield_counter` | Shield Counter | 盾牌反击 |

### P1nero Bow 20.14.1.6（1 个）

| 技能 id | 英文名 | 中文名 |
|---|---|---|
| `mortis_innate` | — | — |

### EpicFight Invincible Lib 20.14.8.2（1 个）

| 技能 id | 英文名 | 中文名 |
|---|---|---|
| `combo_demo` | — | — |


## 四、统计与附注

### 4.1 各模组技能数量

| 模组 | 技能数 | 备注 |
|---|---|---|
| Epic Fight 本体 20.14.17 | 42 | 与 `EpicFightSkills` 里 `modRegistry.build(...)` 的注册数一致（42 个） |
| EpicfightDd 20.14.1.19.2 | 33 | modId 也叫 `epicfight`，与本体同命名空间，容易混淆 |
| Weapons of Miracles 2.0.171 | 58 | 防御 6 + 闪避 9 + 武器固有/被动/身份技能 |
| EpicFight x AnnoyingVillagers 1.5.2 | 55 | 大量角色/怪物技能 |
| EpicFight Nightfall 3.4.2 | 29 | 防御 2 + 闪避 6 + 风格（sekiro）技能 |
| Resurrection (cdmoveset) 0.20.12.2 | 19 | 防御 1 + 闪避 4 |
| EpicFight Extra 1.2.1 | 6 | 无独立技能的类包结构（数据驱动） |
| Refm 0.3.11 | 5 | 刺剑/紫水晶兼容层，全是 guard 类 |
| EpicFight Awaken 1.2.8 | 4 | 被动类 |
| WO Legendary Monsters 1.1.0 | 2 | 武器固有 |
| EFAS 0.13.0-beta.1 | 1 | 附属动作/技能扩展 |
| Combat Evolution 2.3.6 | 1 | 处决相关 |
| P1nero Bow 20.14.1.6 | 1 | 弓相关 |
| Invincible Lib 20.14.8.2 | 1 | 连招库 |
| **合计** | **257** | |

### 4.2 关于名字缺失的 40 个技能

这些技能在 `lang` 里没有 `skill.<ns>.<id>` 键（例如本体 `basic_attack`、`battojutsu_passive`、`knockdown_wakeup`），
它们通常没有技能书条目（基础攻击、内部被动、起身动作），在游戏内不显示名字，不影响功能。

### 4.3 与本模组的关系（一句话总结）

- 「完美格挡 / 完美闪避」在本模组里是**一套通用判定**：只看「防御姿态/闪避姿态 + 官方结果」，
  所以上表里所有走 `setCanceled+BLOCKED` 或 `ATTACK_RESULT=MISSED` 的技能都能触发，不需要逐个适配。
- WOM「反击」等技能**自带**的 Perfect Guard 是它们自己的机制（0.5 s、循环 arm、耗体力、换招架动画），
  与本模组并存：它们负责"招架动作与体力"，本模组负责"叮 + 屏幕提示 + 对外事件"。
- 如果希望「叮」和 WOM 的招架时机完全一致，把 `perfect_block.windowSeconds` 设为 `0.5` 即可；
  想更严格（只认前 0.2 s）就调到 `0.2`。

### 4.4 复现方式

```powershell
# 1) 提取技能 id + 名称（本次调研用的脚本产物）
D:\mc\moddev\analysis\ep_skills_raw.tsv

# 2) 反编译 WOM 反击技能
#    输出：D:\mc\moddev\analysis\wom_counter\CounterAttack.java
& 'D:\mc\moddev\jdk\jdk-17.0.20+8\bin\java.exe' -jar 'D:\mc\moddev\cfr-0.152.jar' `
  'D:\mc\moddev\analysis\wom_counter\cls\CounterAttack.class'

# 3) 关键常量（判断窗口大小用）
#    LAST_ACTIVE 初始 20，判定条件 > 10  →  10 tick = 0.5 s
```
