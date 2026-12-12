# 史诗战斗（Epic Fight）体系总览 · 索引

> 来源：`D:\mc\史诗战斗\versions\测试`（测试整合包，唯一权威环境）实测扫描 + 反编译源码核对
> 生成日期：2026-11-21
> 用途：做「异世界生活」狂战士及其后续职业内容时的**引用手册**。每条结论都标了出处，改代码前先查这里，别再重新试错。

---

## 0. 这份文档解决什么问题

整合包 `mods/` 里共 55 个 jar，其中 **34 个与史诗战斗相关**（自动扫描命中 29 个；`epicfight-skilltree`、`guardfix`、`efr_patch`、`SL-Library` 不含 `yesman/epicfight` 路径但直接改 EF 行为；`Epicfight-ClashBlade`、`CombatEvolution-MoreExecutionAnimations` 提供机制与动画素材——去掉本工程自身后是 34 个）。它们各自往 Epic Fight 上挂了技能、动画类型、武器能力、事件、mixin。
本文档回答三个问题：

1. **本体（epicfight 20.14.17）提供哪些官方扩展点**——技能注册、动画注册、武器/实体补丁注册、两层事件系统、数据包格式。
2. **每个附属 mod 又提供了什么**——它自己的钩子（公开类/接口/事件）和它注册的技能清单（含中文名）。
3. **做狂战士时该用哪一个**——需求到钩子的映射表，以及优先级（配置 > 数据包 > 公开 API > mixin）。

---

## 1. 文件导航

| 文件 | 内容 | 什么时候看 |
|---|---|---|
| `README.md`（本文） | 索引 + 一页速查表 + 版本基线 | 每次开工先扫一眼 |
| [`01-core-api.md`](01-core-api.md) | 本体架构：注册面、事件表、Capability、Skill 生命周期、数据包格式、关键类方法 | 写 Java 技能/被动/武器时 |
| [`02-builtin-skills.md`](02-builtin-skills.md) | 本体 41 个技能全表（id/中文名/类别/资源/机制）+ 动画常量清单 | 挑动画、抄被动实现、对齐数值 |
| [`03-addons.md`](03-addons.md) | 29 个附属 mod 逐个拆：定位、公开钩子、注册技能、配置项、复用建议 | 想复用现成东西、或怀疑冲突时 |
| [`04-berserker.md`](04-berserker.md) | 狂战士开发手册：需求→钩子映射、可复用技能、三条落地路线、坑 | 真正动手做狂战士时 |

配套的**可复现数据**（脚本产出，别手改）：

```
tools/ef-scan.json                     # 29 个 jar 的 modId/类清单/lang 原文
tools/ef-extract/classes.txt           # 按 jar 分组的类名清单（含包路径）
tools/ef-extract/lang-skill.txt        # 各 jar 的 skill.* 词条（中文名来源）
tools/ef-extract/api-signatures.txt    # 本体核心类的 public 签名 + 动画常量
tools/ef-extract/ef-data/              # 本体 data/epicfight/**（技能参数、capabilities）
tools/ef-extract/ef-lang/skill-keys.txt# 本体 zh_cn 的全部 skill.* 词条
tools/scan_ef_jars.ps1                 # 重新扫描整合包（换整合包后跑它）
tools/dump_jar_entries.ps1             # 从任意 jar 按模式抽文本条目
tools/extract_skills.ps1               # 从 ef-scan.json 生成 classes/lang 清单
tools/extract_ef_api.ps1               # 从反编译源码抽签名
```

换整合包 / 升级 Epic Fight 后，按顺序重跑这四个脚本即可刷新全部结论：

```powershell
cd 'D:\mc\mod\异世界生活'
# 注意：脚本文件是 UTF-8 无 BOM，Windows PowerShell 会把中文按 ANSI 读坏，
# 所以中文路径必须从命令行参数传进来（脚本内部不要写中文）。
powershell -NoProfile -ExecutionPolicy Bypass -File '.\tools\scan_ef_jars.ps1' `
    -ModsDir 'D:\mc\史诗战斗\versions\测试\mods' -Out 'D:\mc\mod\异世界生活\tools\ef-scan.json'
powershell -NoProfile -ExecutionPolicy Bypass -File '.\tools\extract_skills.ps1' `
    -Scan 'D:\mc\mod\异世界生活\tools\ef-scan.json' -OutDir 'D:\mc\mod\异世界生活\tools\ef-extract'
```

> ⚠ 坑：`powershell -File` 读无 BOM 的 UTF-8 脚本会按 ANSI 解码，脚本里的中文路径会变成乱码路径。
> 所以**参数从命令行传、脚本内只写英文**。这个坑在本工程踩过一次（第一次扫描返回 0 个 jar）。

---

## 2. 版本基线（2026-11-21 实机）

| 项 | 值 |
|---|---|
| 游戏 / 加载器 | Minecraft 1.20.1 / Forge 47.4.20 |
| Epic Fight 本体 | `epic-fight-20.14.17-mc1.20.1-forge.jar`，modId `epicfight` |
| 反编译源码（核对签名用） | `D:\mc\moddev\epicfight-src`（811 个 .java，包根 `yesman/epicfight`） |
| 历史分析产物 | `D:\mc\moddev\analysis\{ef,ehw,nfi,nightfall,peril,wom_cls,wom_guard}` |
| 本工程构建依赖（compileOnly） | `EpicFight-Resurrection-forge1.20.1-0.20.12.2.jar`（`cdmoveset`）、`CombatEvolution-2.3.6-Forge-1.20.1.jar`（`combat_evolution`） |

**关键判断**：`epicfight-src` 的 `mods.toml` 里是未替换的模板变量（`${mod_id}`），说明它是从 maven/源码包解出来的；版本号以 jar 文件名为准（20.14.17）。若要严格核对某个方法是否存在于 20.14.17，用：

```powershell
$env:JAVA_HOME='D:\mc\moddev\jdk\jdk-17.0.20+8'
& "$env:JAVA_HOME\bin\javap.exe" -p -classpath 'D:\mc\史诗战斗\versions\测试\mods\epic-fight-20.14.17-mc1.20.1-forge.jar' `
    yesman.epicfight.skill.passive.BerserkerSkill
```

---

## 3. 一页速查表：我要做 X，该动哪里

| 需求 | 首选方案 | 落点 |
|---|---|---|
| 加一个被动（如「狂暴」） | 继承 `PassiveSkill` + `PlayerEventListener` | `01-core-api.md` §2.5 / §4.3 |
| 加一个主动招式 | 继承 `SimpleWeaponInnateSkill` / `WeaponInnateSkill`，配 `AttackPhaseProperty` | `01-core-api.md` §2、`02-builtin-skills.md` §3 |
| 只调数值（倍率、消耗、冷却） | **数据包** `data/<ns>/skill_parameters/<id>.json`，不写 Java | `01-core-api.md` §6 |
| 加一把职业武器 | `WeaponCapabilityPresetRegistryEvent` + `CapabilityItem.Builder` | `01-core-api.md` §5.1 |
| 给怪物/NPC 加动作 | `EntityPatchRegistryEvent` + `MobPatchReloadListener` | `01-core-api.md` §5.2 |
| 做「血量越低越强」 | 抄 `BerserkerSkill`（本体已有，别重写） | `02-builtin-skills.md` §2 |
| 做「受伤时触发」 | `TakeDamageEvent.Hurt` / `DealDamageEvent.Hurt`（服务端） | `01-core-api.md` §4.3 |
| 做「攻速/伤害修正」 | `MODIFY_ATTACK_SPEED_EVENT` / `MODIFY_DAMAGE_EVENT` + `ValueModifier` | `01-core-api.md` §4.3 |
| 做「招架/完美格挡触发」 | 本体 `ParryingSkill` 事件；或 `efperfectblock` 的完美格挡事件（刺客已用） | `03-addons.md` §3.7 |
| 做「处决」 | Resurrection `cdmoveset` 的 `Execute`；或 CombatEvolution 的 `tryAssassinate/tryExecute` | `03-addons.md` §3.5 / §3.6 |
| 做技能树界面 | 本工程已有（`SkillTreeScreen`），不要改用 EF 技能书 | `04-berserker.md` §5 |
| 只想要数据包驱动的技能（零 Java） | `epicfight_edp`（EF-ExtendedDatapacks） | `03-addons.md` §3.9 |
| 想做连段系统 | `invincible` 的 `ComboNode`/`ComboNodeManager`；或 EDp 的 combo innate | `03-addons.md` §3.10 |
| 想要拖尾特效 | `zylob` 的 `ITrailData` capability | `03-addons.md` §3.18 |

**优先级铁律**（与全局规范一致）：能改配置 → 能写数据包 → 能用公开 API → 才 mixin。本体系里 80% 的「新被动」用「继承 + 事件订阅」就够，不需要 mixin。

---

## 4. 30 秒读懂本体系（给第一次接触的人）

Epic Fight 把「原版近战」整个替换成**动画驱动的动作游戏**：

```
输入 → ControlEngine(客户端) → CPSkillRequest 包 → SkillContainer.requestCasting(服务端)
                                                        ↓
                                                  Skill.executeOnServer
                                                        ↓
                                      SkillContainer.activate() → Animator 播放 AnimationAccessor
                                                        ↓
                       AttackAnimation 的 AttackPhase（anticipation/pre-delay/contact/recovery）
                                                        ↓
                                    碰撞体命中 → EpicFightDamageSource → 原版 LivingHurtEvent
```

四层可扩展面：

1. **技能层**——`Skill` 子类 + `SkillBuilder`（类别/资源/激活方式）+ `SkillContainer`（槽位、冷却、堆叠）。
2. **动画层**——`AnimationManager` 注册 `AnimationAccessor`，动画带 `AttackPhaseProperty`（伤害倍率、破甲、冲击、硬直类型）与 `ActionAnimationProperty`（位移、不可打断窗口）。
3. **能力层（Capability）**——`CapabilityItem`（武器能力：连招动画、固有技能、格挡动作、碰撞体）、`EntityPatch`（生物补丁：动画器、AI、硬直），经 Forge Capability 挂在物品/实体上。
4. **事件层**——`PlayerEventListener.EventType`（26 个，按侧启用、可取消、带优先级）+ ModBus 的 8 个注册事件。

> 记住一件事：**EF 的「技能槽」只有 11 个**（`SkillSlots` 枚举：BASIC_ATTACK / DODGE / PASSIVE1-3 / WEAPON_PASSIVE / WEAPON_INNATE / GUARD / KNOCKDOWN_WAKEUP / MOVER / IDENTITY）。本工程的职业天赋走的是**自己的技能树 + 效果层**（`SkillEffects`），不占用 EF 槽位——这个分界在 `04-berserker.md` §5 会再强调一次。
