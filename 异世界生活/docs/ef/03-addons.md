# 03 · 附属 mod 逐个拆解（测试整合包 32 个外部相关 jar + 本工程）

> 数据来源：`tools/ef-scan.json`、`tools/ef-extract/classes.txt`、`tools/ef-extract/lang-skill.txt`、`config/*.toml` 实读。
> 标注约定：**「钩子」= 该 mod 对外暴露、可被别的 mod 调用的类/接口/事件**；**「推断」= 只从类名与中文技能描述得出，未逐行读实现**。

---

## 0. 总表

| # | jar | modId | 类型 | 对狂战士的价值 |
|---|---|---|---|---|
| 1 | `epic-fight-20.14.17` | `epicfight` | 本体 | ★★★★★ 全部基础 |
| 2 | `EF-ExtendedDatapacks-2.5.6` | `epicfight_edp` | 数据包平台 | ★★★★★ 零 Java 做技能/连段/特效 |
| 3 | `EpicFight Nightfall-3.4.2` | `efn` | 内容包 | ★★★★★ 狂战系现成技能与动画最多 |
| 4 | `WeaponsOfMiracles-2.0.171` | `wom` | 内容包 | ★★★★☆ `TrueBerserk`/`Unbreakable` 等 |
| 5 | `EpicFight-Resurrection-0.20.12.2` | `cdmoveset` | 内容包+处决 | ★★★★☆ 处决系统唯一来源 |
| 6 | `CombatEvolution-2.3.6` | `combat_evolution` | 战斗系统 | ★★★★☆ 处决/背刺/连段事件 |
| 7 | `epicfight_awaken-1.2.8` | `epicfight_awaken` | 内容包 | ★★★★☆ 狂战系被动一批 |
| 8 | `epicfight-extra-1.2.1` | `epicfightx` | 内容包 | ★★★☆☆ 战斗精通/长柄武器 |
| 9 | `EpicfightDd-20.14.1.19.2` | `epicfight_dd` | 内容包 | ★★★☆☆ 黎明之日 + 兼容层范式 |
| 10 | `1.3.1-WeaponsOfHarmony` | `woh` | 内容包 | ★★☆☆☆ 和风武器 |
| 11 | `EpicFight-AnnoyingVillagers-1.5.2` | `epicfight_annoyingvillagers` | 内容包 | ★★☆☆☆ 大量武器固有技 |
| 12 | `epic-fight-invincible-lib-20.14.8.2` | `invincible` | 框架 | ★★★★☆ 连段系统 + 数据包技能 |
| 13 | `SLM-EpicFight-1.4.1` (+ `SL-Library-PRE-2.0`) | `slm_epicfight` / `sl_library` | 框架 | ★★★★☆ 技能事件接口 + 扩展被动 |
| 14 | `epicfight-skilltree-forge-20.2.9` | `epicskills` | UI/系统 | ★★★☆☆ **与本工程技能树功能重叠** |
| 15 | `efas-0.13.0-beta.1` | `efas` | 工具 | ★★★☆☆ 游戏内动画编辑/导入 |
| 16 | `zylob-forge1.20.1-20.14.14` | `zylob` | 渲染框架 | ★★☆☆☆ 武器拖尾 |
| 17 | `epicfight_harmony-0.1.6` | `epicfight_harmony` | 框架 | ★★☆☆☆ 动态武器能力 |
| 18 | `p1nero_bow-forge1.20.1-20.14.1.6` | `p1nero_bow` | 内容包 | ★☆☆☆☆ 弓 |
| 19 | `refm-0.3.11` | `refm` | 内容包 | ★★☆☆☆ 细剑 + 兼容范式 |
| 20 | `epicfighttinkercompat-20.2.10` | `epicfighttinkercompat` | 兼容 | ★★☆☆☆ 匠魂武器接 EF |
| 21 | `epic_fight_avalon-20.12.6.4` | `epic_fight_avalon` | 框架/特效 | ★★★☆☆ 动画攻击事件 API |
| 22 | `WOLegendaryMonsters-1.1.0` | `wolm` | 内容包 | ★☆☆☆☆ 单技能 |
| 23 | `efperfectblock-1.3.0` | `efperfectblock` | 补丁 | ★★★★☆ 完美格挡/闪避事件（刺客已用） |
| 24 | `epicfight_globalstun-1.20.1-1.1` | `epicfight_globalstun` | 补丁 | ★★★☆☆ 全局硬直可配 |
| 25 | `cataclysm_epicfight_stun_compat-1.0` | `cataclysm_epicfight_stun_compat` | 补丁 | ★☆☆☆☆ |
| 26 | `efm_extended-1.1-guardcompat` | `efm_extended` | 补丁 | ★★☆☆☆ 受伤事件 + 拖尾 mixin |
| 27 | `efr_patch-1.4.1` | `efr_patch` | 补丁 | ★★☆☆☆ mixin 修 Resurrection |
| 28 | `guardfix-1.0.123` | `guardfix` | 补丁/调试 | ★★☆☆☆ 格挡修复 + 调试命令 |
| 29 | `autosetting_for_epicfight-7.0` | `autosetting_for_epicfight` | 工具 | ★☆☆☆☆ |
| 30 | `epictinkersarmorfix-forge-20.0.0` | `epictinkersarmorfix` | 补丁 | ☆ |
| 31 | `EpicFight x Curios Compat 4.0` | `epicfight_curios_compat` | 兼容 | ★★☆☆☆ 饰品槽武器 |
| 32 | `easy_npc-forge-1.20.1-7.20.0` | `easy_npc` | 系统 | ★★☆☆☆ 给 NPC 播 EF 动画 |
| 33 | `isekai_life-0.3.0` / `tachiaddon-0.1.0` | `isekai_life` | 本工程 | — |
| 34 | `Epicfight-ClashBlade-1.20.1-2.1.jar` | `efclash_blade` | 机制扩展 | ★★★★☆ 拼刀系统（并发性手感） |
| 35 | `CombatEvolution-MoreExecutionAnimations-1.20.1-1.5.jar` | `combat_evolution_resurrection` | 资源包 | ★★★☆☆ 十余套处决动画素材 |

> 表内 #1 本体不单列章节（由 `01-core-api.md` / `02-builtin-skills.md` 覆盖）；#2–#35 在下面 §1–§5 逐个展开。
> 未命中自动扫描但直接改 EF 行为的 4 个：`epicfight-skilltree`（§2.1）、`efr_patch`（§4.5）、`guardfix`（§4.6）、`SL-Library`（§1.3）。

---

## 1. 平台 / 框架型（优先复用）

### 1.1 EF-ExtendedDatapacks（`epicfight_edp`）★★★★★

**定位**：把 Epic Fight 的技能、动画、事件全部「数据包化」的平台。类数 487，是除 Nightfall 外最大的扩展面。

**四类公开注册器**（`sleys.efedp.forge.api.registry.*`）：

| 类 | 作用 |
|---|---|
| `ExtendedDatapacksRegistry` | 总入口 |
| `RegistryAnimationsTrackers` | 动画注册器追踪 |
| `RegistryInnateSkillTrackers` | 武器固有技注册器（combo / timed / holdable / conditional / sequential / per-combo 等 12 种） |
| `RegistrySkillTrackers` / `RegistryWeaponTrackers` | 技能 / 武器 |
| `RegistryThirdPartiesTrackers` | 第三方兼容（已内置 `combat_evolution` 支持：`RegistryExecutionAnimations`） |

**事件系统**（`forge/core/events/`，这是它最值钱的部分）：
- 注册层：`EventTypeRegistry` / `IEventType` / `EventInvocation` / `IEventParams`
- 分组：`DataEvents`、`EntityEvents`、`GameEvents`、`GameplayEvents`、`ParticleEvents`、`SummonEvents`、`TaskableGameplayEvents`、`VisualEvents`
- 现成事件举例：`TeleportEvent`（含 `TeleportMode`）、`TranslateEvent`、`InvulnerabilityEvent`、`PlayAnimationEvent`、`CommandEvent`、`OnTargetEntityEvent`、`RandomDiceEvent`、`Laser*(World/Target/Line/Floor)DamageEvent`、`SummonThunderEvent`、`SummonEntityOnTargetEvent`、`JointShootProjectileEvent`、`EntityAfterImageEvent`、`WhiteAfterImageEvent`、`CameraTransitionEvent`、`FractureGroundEvent`、`CircleParticleEvent`、`ColumnEvent`、`DirectionalBurstEvent`、`ShapeParticleEvent`、`RadialFloorExpandEvent`、`SmallExplosionEvent`、`WeaponShapeParticleEvent`、`EntityPairingEvent`、`AdrenalinePairEvent`、`FlashWhitePairEvent`
- 控制层：`EventControl` + `ControlableEventTypeRegistry` + `AnimationPhaseEventController`（把事件挂到具体动画相位）

**数据包层技能**（`forge/system/skills/**`）：`WComboInnateSkill`、`WTimedInnateSkill`、`WTimedAdvancedInnateSkill`、`WHoldableInnateSkill`、`WHoldableConditionalInnateSkill`、`WConditionalInnateSkill`、`WConditionalDataInnateSkill`、`WConditionalStackInnateSkill`、`WSequentialInnateSkill`、`WPerComboInnateSkill`、`WSimpleInnateSkill` —— 全部可 JSON 定义，`ModifyPassivesApplier` / `ModifyGuardsApplier` 还能改现成被动与格挡。
动画侧：`AnimationAccessorRegistry`（15 种 accessor 类型）、`AnimationGroupRegistry`、`PlaySpeedModifierTypeRegistry`、`EpicFightArmatureTypes`。

**复用建议**：想「加技能但不写 Java」，这是唯一现成答案。狂战士的「重击连段」「蓄力斩」完全可以用 `WComboInnateSkill` + 事件 JSON 拼出来。

### 1.2 epic-fight-invincible-lib（`invincible`）★★★★☆

**定位**：p1nero 写的「连段 + 多阶段攻击动画」框架。

**钩子**：
- `InvincibleSkillManager`、`AbstractInvincibleInnateSkill`、`SimpleCustomInnateSkill`（+`Builder`）、`ComboBasicAttack`（+`Builder`）
- 连段：`ComboNode`（`ComboTypes`）、`ComboNodeManager`、`ComboType`、`ComboWeaponCapability`（+`Builder`）
- 动画：`MultiPhaseAttackAnimation`、`MultiPhaseBasicAttackAnimation`、`MultiPhaseDashAttackAnimation`、`MultiPhaseAirSlashAnimation`、`ScanAttackAnimation`
- 事件：`BaseEvent` / `BaseConsumer` / `HitEvent` / `TimeStampedEvent` / `TimePeriodEvent` / `Side`、`EventPresets`
- 数据：`SkillJsonLoader`（**连段可 JSON 定义**）
- Capability：`InvinciblePlayer` / `InvincibleEntity` + Provider
- mixin：`SkillContainerMixin`、`AnimationPlayerMixin`、`AnimationManagerAccessor`

**复用建议**：要做「AAA→AAB→AAC」这种分支连段，用它的 `ComboNode` 比自己在 `onInitiate` 里数 tick 可靠得多。

### 1.3 SLM-EpicFight（`slm_epicfight`）+ SL-Library（`sl_library`）★★★★☆

**定位**：Sleys 的「技能事件接口化」框架，把 EP 的每个时机抽成接口。

**钩子（接口，技能实现即可被回调）**：
`IOnAnimationPhaseEFSkillEvent`、`IOnAttackEntityEFSkillEvent`、`IOnAttackSpeedEFSkillEvent`、`IOnLivingDamageEFSkillEvent`、`IOnLivingIncomingDamageEFSkillEvent`、`IOnLivingDeathEFSkillEvent`、`IOnLivingKnockBackEFSkillEvent`、`IOnLivingUseTotemEFSkillEvent`、`IOnLivingBreathEFSkillEvent`、`IOnLivingFallEFSkillEvent`、`IOnMovementInputEFSkillEvent`、`IOnPlayerUseInputEFSkillEvent`、`IOnLivingDropsEFSkillEvent`、`IOnLivingExperienceDropEFSkillEvent`、`IOnTargetEntityEFSkillEvent`、`IOnLivingHealEFSkillEvent`、`IOnMobEffectEFSkillEvent`
基类/扩展：`ExtendedPassiveSkill`、`ExtendedInnateSkill`、`IRenderModule`、`IUpdateContainerModule`、`IUseIdleAnimations`
事件类：`EFPlayerAnimationEvent`、`EFPlayerAttackSpeedEvent`、`EFPlayerInteractionEvent`、`EFKeyUseInputEvent`（Client/Server 两个子类）、`EFOnTargetEvent`、`EFCapabilityAuditEvent`
工具：`VirtualAnimationRegistry`、`AnimationHelper`、`PatchPlayerHelper`
mixin：`CapabilityItemMixin`、`AnimationManagerAccessor`、`AnimationAccessorImplInvoker`

**复用建议**：它的接口比 EF 原生的匿名 lambda 更好读，但**多引一层依赖**。本工程已直接用 EF 原生 `EventType`，除非要用它的 `VirtualAnimationRegistry`（运行期生成动画）否则不必引入。
⚠ `SL-Library` 是纯数据驱动库（`sleys/sl/datadriven/**`，330 条目），与本工程无关，不要混用。

### 1.4 epicfight_harmony（`epicfight_harmony`）★★☆☆☆

**定位**：Harmony 系列 capability（动态武器能力）。
**钩子**：`HarmonyDynamicWeaponCap`、`HarmonyLivingCapability`（+Provider）、`HarmonyPlayerCapability`（+Provider）、`HarmonyWeaponCapabilityProvider`。
**复用建议**：只有当武器能力需要「随状态变形」时才需要；普通职业武器用本体 `CapabilityItem.Builder` 就够。

### 1.5 zylob（`zylob`）★★☆☆☆

**定位**：武器拖尾（trail）渲染框架。
**钩子**：`ITrailData` / `ITrailRuleData` / `ITrailTextureData` + 三个 Provider；`TrailData`、`TrailRuleData`、`TrailTextureData`；客户端 `RenderEvents`、`StaticParticleRender`、`WeaponConfigReader`。
**复用建议**：做「巨剑挥砍红色残影」时用它，比自己写 RenderType 省事。注意它有自己的内置资源包（`BuiltinPackAutoEnable`）。

---

## 2. 工具 / UI

### 2.1 epicfight-skilltree（`epicskills`）★★★☆☆ ⚠ 与本工程重叠

**定位**：官方作者 Yesssssman 系（`com.yesman.epicskills`）的技能树系统。
**提供**：`SkillTreeScreen`（含 `TreePage`/`NodeButton`/`AbilityPointsMeter`/`ExpToAbilityPointConverstionButton`）、`SkillInfoScreen`（`LearnButton`）、`SkillTreeToast`、`ability_stone` 物品、经验→技能点转换、`loot_modifier`（`abiliity_stone_loot_modifier`，拼写如此）。
**数据包**：`data/epicskills/epicskills/entry/<node>.json`（节点）+ `tree/<tree>.json`（树），自带两棵树 `battleborn`、`infernal_might`。
**⚠ 与本工程冲突点**：本工程的职业天赋已有自己的 `SkillTreeScreen` + `SkillTreeData` + `SkillTreeRules`（见 `04-berserker.md` §5）。两套 UI 各自绑按键、互不知晓，**同时存在会让玩家以为有两套技能系统**。当前仓库的选择是「保留自研、不依赖 epicskills」——如果以后要合并，方向应是「把职业树迁成 epicskills 的数据包」，而不是反过来。

### 2.2 efas（`efas`）★★★☆☆

**定位**：Epic Fight Animation Studio——**游戏内**动画工程编辑器。
**提供**：`studio.efas.editor.AnimationExportScreen` / `AnimationImportScreen`、`AnimationClipExporter`（含 `Refinement`/`Frame`/`Endpoint`）、`AnimationClipImporter`（`ImportResult`/`UnknownJointPolicy`）、`AnimationProject`、`AnimationSampler`、`RigSnapshot`、`PoseOperations`（含 `MirrorResult`）；技能 `efas:studio_dodge`（用当前数据包配置的闪避动作）。
**配置**：`config/efas-client.toml`。
**复用建议**：做新动画时用它导入/预览，比手写 JSON 快；导出的 clip 可直接被 `AnimationManager` 注册。

---

## 3. 内容包（技能/动画来源）

### 3.1 EpicFight Nightfall（`efn`）★★★★★

规模最大（797 类，51 MB）。**它不只是武器包，还提供了可复用的框架层**：

| 层 | 类 | 说明 |
|---|---|---|
| 武器能力 | `AdvanceWeaponCapability`（+`AdvanceBuilder`） | 比本体 `CapabilityItem` 更强的武器能力（多招式、条件切换） |
| 原技能记忆 | `OriginalSkillCapability`（+`IOriginalSkillMemory`/`Provider`）、`OriginalSkillEvents` | 记住「换武器前的技能」，换回来能恢复——做武器切换职业很有用 |
| 武器级闪避/格挡 | `WeaponDodgeSkill`、`WeaponDodgeInnateSkill`、`WeaponDodgeRequest`、`WeaponGuardInnateSkill`、`WeaponGuardRequest`、`EFNParryingSkill`（含 `AttackDirection`/`AttackType`） | **把闪避/格挡做成武器绑定的**，不是全局技能；狂战士「专属格挡动作」可抄这个 |
| 动画类型 | `BroadBladeAttackAnimation`、`DeferredDamageAttackAnimation`、`MoveAttackAnimation`、`ScanAttackAnimation`、`SelectiveMovementAnimation`、`EFNGuardAnimation`、`EFNStunAnimation`、`VFXBB*Animation`、`Murasama*`/`Yamato*`/`Zansetsu*` 系列 | 大量可直接继承的攻击动画 |
| 角色技能 | `ExecuteSkill`、`StompSkill`、`JudgmentCutEndSkill`、`ZansetsuSkill`、`AvatarSkill` | 处决/践踏/终结技范式 |
| 被动 | `ParryMasterPassive`、`PreciseParryPassive`、`IndestructiblePassive` | 招架系被动 |
| 技能树 | `skill_tree.efn.efn_skills`、`epicfight.skill_slot.efn_arts`/`efn_sekiro`/`efn_zansetsu`/`judgmentcut_end` | 它自己扩了 `SkillSlots`（**新增槽位是可以做的**） |

**注册的技能**（lang 有中文名，`skill.efn.*`）：
`ruinsgreatsword`（抗争）、`meenlance`（余火）、`aetherialdusk`（处刑）、`pioneer`（溃防连击）、`bloodlust`（血癫狂）、`yamato`（阎魔刀）、`murasama`（罗德里格斯-新阴流）、`exsiliumgladius`（放逐之刃）、`kusabimaru`（苇名流）、`thornwheel`（基萨的刺轮）、`scythe_skill`（血腥收割）、`beastclaw`（狂野爪）、`shortsword`（重演）、`crescentmoon`（融魂）、`broadblade`（破锋）、`efn_dodge`（类魂闪避）、`efn_step`（类魂跨步）、`yamato_step`（瞬身）、`parry_master`（招架大师）、`indestructible`（坚不可摧）、`precise_parry`（精准招架）、`judgementcutend`（次元斩绝）、`zansetsu`（斩切模式）、`stomp`（重力践踏）、`execution`（猎魂）、`efn_parry`（招架）、`murasama_parry`、`mortal_blade`（不死斩-拜泪）。

**狂战士相关可抄**：`broadblade`（破锋：铁骨=前摇霸体、决意=单目标 1.5 倍、破军=群伤、浴血=击杀回血加速、死战=致命伤后 15 秒续行、英魂=击杀 100 后免负面、革命=30% 无视闪避、处决=目标 20% 血以下触发）——**这是一整套狂战士设计**，比凭空设计强得多。

**配置**：`config/efn-common.toml`（7.3 KB）、`efn-client.toml`（8.1 KB，含 `animation_blacklist`/`whitelist`、相机动画开关）。

### 3.2 WeaponsOfMiracles（`wom`）★★★★☆

**定位**：奇迹武器包（332 类），技能数量仅次于 Nightfall。
**钩子**：`WOMWeaponCapabilityPresets`、`WOMWeaponCategories`、`GesetzCapability`、`WOMSkillDataKeys`、`WomAnimationProperty`；动画类型 `BasicMultipleAttackAnimation`、`SpecialAttackAnimation`、`UltimateAttackAnimation`、`CancelableDodgeAnimation`、`EnderblasterShootAttackAnimation` 等；`PatchedRegisterModBusEvents`/`PatchedRendererRegisterEvents` 展示「用 EF 的 Patched* 事件挂渲染」的范式。

**狂战士直接相关技能**：
`weaponinnate/TrueBerserkSkill`（真狂化）、`UnbreakableSkill`（不屈）、`DemonicAscensionSkill`、`RageOf…`；被动 `AdrenalineSkill`、`PainAnticipationSkill`（痛觉预判）、`VampirizeSkill`（吸血）、`HeartShieldSkill`、`InnerGrowthSkill`、`LatentRetributionSkill`（潜在报应）、`LethalFocusSkill`、`DopamineSkill`；防御 `VengefulParry`、`CounterAttack`、`PerfectBulwarkSkill`、`DreadFullBusterSkill`、`ShulkerCloakSkill`、`SoulProtectionSkill`；身份 `AvatarOfMightSkill`（力量化身）、`AllEyesOnMe/You`、`LunaticVivacitySkill`（疯狂活力）、`ProximityExploiterSkill`。
**中文名**：`wom` 的 zh_cn 未命中我的扫描（lang 文件可能叫 `zh_cn.json` 但 key 前缀不是 `skill.*`），所以上面是**类名直译**，游戏内显示需实测。

**配置**：`config/wom.toml`、`wom-client.toml`。

### 3.3 EpicFight-Resurrection（`cdmoveset`）★★★★☆

**定位**：处决系统 + 武士刀/大剑武器包。**本工程刺客的处决就是调它**。
**钩子**：
`api/animation/types/ExecuteAnimation`、`ExecutedAnimation`、`PowerAnimation`、`ParryBreakAnimation`、`SeeThroughAnimation`、`ThrowSkillAnimation`、`InvincibleAttackAnimation`、`KatanaAttackanimation`、`YamatoDodge`、`YamatoParryAnimation`、`YamtoCounterAttackAnimation`；`CDSkillDataKeys`；`skill/identity/Execute.java`（`#executeTarget` 是处决入口）、`FatalFlash`、`SeeThrough`；`Passive/BloodWolf`（狼魂）；`skill/ExSkill`、`SlowTime`。
**技能**（lang）：`bloodwolf`（狼魂）、`dual_slash`（边缘之舞）、`greatsword_dual_skill`（裂地斩）、`guardparry`（绝对防御）、`katanaskill`/`katanaspskill`（会心一击）、`lethalslicing`（致命切割）、`wolf_dodge`（狼神之跃）、`shiled_slahs`（盾击）、`spearslash`（枪舞）、`sstep`（跨步·生物版）、`sword_slash`（强化横扫之刃）、`wind_slash`（钢铁旋风）、`yamato_step`（幻影）、`bstep`（更好的跨步）、`yamatoskill`、`ex_yamato_step`、`fatalfalsh`（一闪）、`greeat_tachiskill`（血刃裂空）。
**配置**：`config/resurrection-common.toml`。
⚠ `efr_patch` 就是给它的几个 mixin 打补丁（`BasicAttackMixin`、`KatanaAttackanimationMixin`、`SStepMixin`、`CPSkillRequestMixin`、`SkillContainerClientMixin`）。

### 3.4 CombatEvolution（`combat_evolution`）★★★★☆

**定位**：战斗系统扩展（304 类），提供处决/背刺/AI 行为事件 + **可视化数据包编辑器**。
**钩子**：
`api/event/OnExecutionStartEvent`、`RegisterCustomExecutionEvent`、`RegisterHUDTypeEvent`、`RegisterBossBarTypeEvent`、`ShowExecutionIconEvent`；`ai/event/*`（`HitEvent`、`GuardHitEvent`、`BlockedEvent`、`CounterStartEvent`、`BeforeCounterEvent`、`BehaviorStartEvent`、`OnHurtEvent`、`TimeEvent` + `CEMobEventManager`）；动画 `ExecutionAttackAnimation`（`ExecutionPhase`）、`ExecutionHitAnimation`、`MultiPhaseAttackAnimation`；技能 `CEShieldCounter`（盾牌反击）、`CESkills`/`CESkillCategories`/`CESkillSlots`（它自己也扩了槽位）。
**配置**：`combat_evolution-common.toml` / `-client.toml`；支持在游戏内编辑 `datapack` 的动画/事件/条件（`config.combat_evolution.datapack_*` 一大片词条）。
**本工程用法**：`CombatEvolutionBridge`（纯反射）调 `entityForceExecute(a,t,false)` 与 `tryAssassinate`；两个 mixin 拦它自己的右键处决/背刺。

### 3.5 epicfight_awaken（`epicfight_awaken`）★★★★☆

**定位**：觉醒流派内容包（134 类），**狂战士被动最密集的一个**。
**钩子**：`EFAAttackAnimation`、`EFADodgeAnimation`、`EFAKnockBackAttackAnimation`（含 `KnockBackPhase`）、`EFAPlayerDamageEvent`、`EFAPlayerStunEvent`；钥匙位 `key.epicfight_awaken.skill1/skill2`；`skill_tree.epicfight_awaken.awaken`。
**技能**：
- 武器固有：`darknight_pursuiters`（暗夜逐猎者）、`wok_skill`（王之意志）、`rof_skill`（烈焰之怒）、`wr_skill`（雷与火之剑）
- 主动：`thunder_punishment`（雷霆惩戒）
- 被动：`indestructible`（坚不可摧：掉血给伤害吸收，50% 血以下翻倍）、`focused_strike`（专注剑法：命中叠攻速）、`rhythmic_endurance`（耐力流转）、`vulnerability_strike`（弱点打击）、`revitalize`（重振精神）、`unyielding_will`（不屈意志：致命伤减免 + 回 40% 血 + 抗性 IV）
**复用建议**：`unyielding_will`/`indestructible` 与「狂战士不死」定位完全吻合，先抄实现再调数值。

### 3.6 epicfight-extra（`epicfightx`）★★★☆☆

**定位**：本体技能的「增强版」集合（94 类）。
**钩子**：`WeaponCapabilityPresetsX`、`BowCapability`、`CrossbowCapability`、`GloveCapability`、`ShieldCapability`、`TridentCapabilityX`；动画 `DodgeAttackAnimation`、`ThrowAttackAnimation`、`SheathedWeapon*Animation`、`EFXStunAnimation`、`DirectMovementAnimation`；`EFXDodgeSkill`、`EFXWeaponInnateBase`；mixin `CapabilityItemMixin`、`SkillMixin`。
**技能**：`combat_mastery_i`（战斗精通 I：攻击中可闪避、闪避后接攻击）、`combat_mastery_ii`（战斗精通 II：闪避后奔跑进入疾行）、`katana_skill`（架势流转）、`scythe_skill`（枭首/黑夜礼赞）、`PickaxeSkill`、`GreatSwordDaggerSkill`、`GreatTachiSkill`，以及一批本体技能 X 版（`BladeRushSkillX`、`SteelWhirlwindSkillX`…）。
⚠ 它的 `combat_mastery_i` 与本体 `emergency_escape` 功能重叠，二选一。

### 3.7 EpicfightDd（`epicfight_dd`，黎明之日）★★★☆☆

**定位**：内容包 + **兼容层最佳范式**（84 类）。
**钩子**：`ApplyStunEvent`、`DeathSoundEvent`、`DrainedEffect`、`IronFistEvent`；武器 `DawnDayWeaponCapabilityPreset`、`DawnDayWeaponCategories`、`WeaponCategoryMapper`；动画 `SelectiveAnimationProxy`、`SelectiveExecutionAttackProxy`、`SelectiveExecutionHitAnimation`、`AnimationBuildNexus`、`JointTrack`、`AnimUtils`；
**兼容层（重点）**：`skill_compats/CombatEvoCompat`、`NightfallCompat`、`WoMCompat`、`DefaultEpicFightSkillCompat` —— **这就是「自己的技能要和别人家的处决/招架共存」该怎么写**。本工程的 `AssassinRules.executionRoute` 是同思路。
**技能**：`AirDashSkill`、`RapidRetreatSkill`、`RedemptionSkill`、`RestockingSkill`、`Riposte`、`WingStanceSkill`、`BloodDanceSkill`、`FuriousCutSkill`、`GloriaMaximaSkill`、`Quickstep`、`Sepukku`、`SkullRuptureSkill`、`TremedeousRetaliationSkill`。
**配置**：`epicfight_dd-common.toml`。

### 3.8 WeaponsOfHarmony（`woh`）★★☆☆☆

**定位**：和风武器包（108 类）：`ArbitersBlade`、`Shotogatana`、`Tessen`、`Tsume`、`Wakizashi`、`Odachi` 六套武器 + 各自动画注册类。
**钩子**：`BasisAttackAnimation`（+`ClientEvents`）/`BasisDashAttackAnimation`/`BasisAirAttackAnimation`（可继承的基类）、`WohColliderPreset`、`WohWeaponTiers`、`WohSounds`；技能 `ArbitersSlashSkill`、`KatajutsaPassive`、`ShotogatanaSkillInnate`（+`EventHandler`）、`TessenAimSkill`（+`CommonEvents`）、`TsumeSkillInnate`（+`EventHandler`）。
**复用建议**：想加「和风武器」直接抄它的注册结构；`EventHandler` 内部类的写法值得学（一个技能带多个事件）。

### 3.9 EpicFight-AnnoyingVillagers（`epicfight_annoyingvillagers`）★★☆☆☆

**定位**：恼人村民武器包（283 类），**46 个武器固有技能**——几乎是一把武器一个技能。
**技能**：`kick`（踢）、`stun_escape`（眩晕逃脱）+ 一大批 `skill.epicfight_annoyingvillagers.<武器>`（`bedrock_weapon` 坚不可摧的守卫、`demoniac_voltage_reaver` 蛇刃、`ender_glaive` 末影爆炸、`ender_slayer_scythe` 龙之指挥部、`great_sword` 坚不可摧的护盾、`obsidian_sledgehammer` 流星斩、`woopie_the_sword`、`trident_festival` 三叉戟节、`cleaver`、`diamond_attractor_sword` 磁力、`hacker_sword`、`earth_axe` 地球分裂器、`greataxe` 大满贯、`halberd` 地震影响、`moon_blade` 月球旋风、`guandao` 新月台阶…）。
**复用建议**：当作「技能写法大全」读——它把 `SimpleWeaponInnateSkill` 的所有变体都用了遍。**不要直接依赖**（体量大、动画风格统一，改起来费劲）。

### 3.10 p1nero_bow（`p1nero_bow`）★☆☆☆☆

弓专属：`BowCapability`、`MortisBowCapability`、`OblivionisBowCapability`、`MortisBowInnateSkill`、`OblivionisInnateSkill`、`ScanAttackAnimation`。与狂战士无关，列此处仅为完整。

### 3.11 refm（`refm`）★★☆☆☆

**定位**：细剑（rapier）武器包 + 兼容范式。
**钩子**：`WeaponCapabilityPresets`、`RapierWeaponCategories`、`WeaponCategoryMapper`、`RapierSkillDataKeys`、`RapierStaminaConfig`/`RapierStaminaPresets`、`JointTrack`；
**兼容层**：`AmethystCompatEFN`/`AmethystCompatWoM`/`AmethystCompatSkills`、`RapierCompatEFN`/`RapierCompatWoM`/`RapierCompatSkills` —— **同一把武器对 EFN/WoM 各写一个兼容分支**，值得学。
**技能**：`DeadlyBackflipSkill`（+`_Amethyst`/`_Ender`/`_Ocean`/`_Wither` 变体）、`EnderRapierPassive`、`OceanRapierPassive`、`WitherRapierPassive`。

### 3.12 epicfighttinkercompat（`epicfighttinkercompat`）★★☆☆☆

**定位**：把匠魂（Tinkers）工具接进 EF。
**钩子**：`TCWeaponCapability`（+`Builder`）、`TCWeaponCapabilityPresets`、`TCWeaponUtils`、`TinkerCrossbowCapability`、`TinkerWeaponCapabilityProvider`、`SkillToItemDictionary`（+`WeaponSpoofProfile`，把匠魂武器伪装成原版物品以复用能力）、`EFTSkillDataKeys`、`PersistentWeaponInnateSkill`、`AutoGuardPassiveSkill`、`ArrowTempestSkill`/`SeekingTempestSkill`/`HomingArrowTracker`/`TempestArrowTracker`；mixin `MixinGuardSkill`/`MixinSkillContainer`/`MixinSkillContainerClient`。
**复用建议**：若狂战士要用匠魂武器（整合包里有 TConstruct），这是必需桥梁；`SkillToItemDictionary` 的思路（武器伪装）能省很多注册。

### 3.13 epic_fight_avalon（`epic_fight_avalon`）★★★☆☆

**定位**：特效 + 动画攻击事件 API（98 类）。
**钩子（这是它最值钱的）**：
`AnimationAttackEvent`（+`SimpleEvent`/`AttackHandler`）、`AnimationAttackResultEvent`、`AnimationBeAttackEvent`（+`InPeriodEvent`）、`AnimationRenderEvent`；`IAvalonPatch`、`AvalonRendererPatch`、`AvalonVFXRendererPatch`；`AnimationTextureVFXEntity` + `AnimationTextureAvalonVFXManager`（动画贴图特效）；`IAvalonAnimationItem` + `AvalonAnimationItemManager`；动画基类 `AvalonAttackAnimation`（+`AvalonPhase`）、`AvalonMovementAnimation`、`AutoDiscard*Animation`。
**复用建议**：想做「挥砍时地面出现裂纹/刀光贴图」，用它的事件 + VFX，比纯粒子好。

### 3.14 WOLegendaryMonsters（`wolm`）★☆☆☆☆

单技能包：`ToxicusObliteration`（`skill/weapon_innate`）+ `SkillTOblitCombo` + `ToxicusObliterationPlayerEvents` + `ToxicusObliterationData`。**它展示了「技能 + 数据 + 事件 + 连段」四件套的最小完整结构**，适合当模板读。

### 3.15 Epicfight-ClashBlade（`efclash_blade`）★★★★☆

**定位**：拼刀（Clash Blade）系统——双方攻击相撞时互相抵消并弹开。

**为什么重要**：
1. 它是本整合包里**唯一**演示「新增 `SkillSlot` + `SkillCategory`」的 mod（`EFClashBladeSkillSlots` / `EFClashBladeSkillCategories`）——说明 EF 的槽位枚举 `ExtendableEnum` 机制对外可用。
2. 它把「镜头震动」做成了网络包（`CPApplyShake` + `client/CameraEngine`（含 `ShakeEntry`）/`ScreenShakeUtil`），做法可直接抄给狂战士的重击/爆发演出。

**钩子**：`ClashBladeSkill`、`EFClashBladeSkills`（注册）、`event/AddStarterSkillEvent`、`event/MobClashBladeEvent`、`config/EFClashBladeConfig`。

**配置**（`config/efclash_blade-server.toml`，实测）：
```toml
blackList = ["nightfall_invade"]   # 不参与拼刀的实体
breakWeaponValueOnClash = 1        # 每次拼刀掉多少武器耐久（0=关）
clashChance = 1.0                  # 拼刀概率
shakeScreen = true                 # 拼刀时震屏
```

**复用建议**：狂战士的「巨斧对撞」直接用它的机制，不要自己写碰撞判定。

### 3.16 CombatEvolution-MoreExecutionAnimations（`combat_evolution_resurrection`）★★★☆☆

**定位**：纯资源包（58 条目），给 CombatEvolution 补处决动画。
**内容**（按武器分，每套含 `*_execute.json` + `*_execute_hit.json` + `data/*_execute.json`）：
`dagger`、`dual_dagger`、`greatsword`、`dual_greatsword`、`katana`、`longsword`、`spear`、`sword`、`tachi`、`yamato`、`fist`，另有 `dual_stab`、`stab`。
**复用建议**：狂战士做大剑/斧处决时，`greatsword_execute` 与 `greatsword_execute_hit` 是现成素材——注册动画时把 accessor 指到 `combat_evolution_resurrection:biped/cdmoveset_clone/greatsword_execute` 即可（前提是它已注册，见 `03-addons.md` §3.4 的 `ExecutionAttackAnimation`）。

---

## 4. 补丁 / 兼容型

### 4.1 efperfectblock（`efperfectblock`）★★★★☆

**定位**：完美格挡 / 完美闪避判定 + 提示。**本工程刺客「完美招架」就靠它**。
**配置**（`config/efperfectblock-common.toml`，实测键名）：
```toml
windowSeconds = 0.4          # 完美窗口
perfectBlockText = ""        # 屏幕文字（空=不显示）
perfectDodgeText = ""
perfectBlockColor = "FFD54A" # 颜色
perfectDodgeColor = "6FD8FF"
fadeMilliseconds = 1600
anyEvasiveAction = true      # 任意闪避都算
enabled = true
playSound / soundPitch / volume / soundScope
particles / logPerfectBlock / debugCommands / exampleListenerLog
```
**钩子**：它对外提供「完美格挡组」事件（本工程 `PerfectBlockBridge` 调的），3.0 起接口有变动（`1.3.0` 版本，见 HANDOFF §⑭）。
**复用建议**：狂战士的「招架反击」直接用它的窗口判定，不要自己计时。

### 4.2 epicfight_globalstun（`epicfight_globalstun`）★★★☆☆

**定位**：给「本没有硬直」的伤害源统一加硬直。
**配置**（`config/epicfight_globalstun-common.toml`）：`mode`（`WHITELIST`/…）、`entityIds`、`classes`、`tags`、`msgIds`、`damageTypes`、`applyToProjectiles`、`applyToSubEntities`、`impact`、`stunTime`（多组预设，例如 0.4 秒/impact 3.0、1.0 秒/impact 5.0）。
**复用建议**：想让狂战士的「重击让 Boss 硬直」，先在这里加白名单，比写代码快。

### 4.3 cataclysm_epicfight_stun_compat（`cataclysm_epicfight_stun_compat`）★☆☆☆☆

`CataclysmStunEffectEventHandler`：把 L_Enders Cataclysm 的眩晕效果转成 EF 硬直。配置 `cataclysm_epicfight_stun_compat-common.toml`。

### 4.4 efm_extended（`efm_extended`）★★☆☆☆
`events/HurtEvents`、`events/ClientEvents`、`events/PlayerSetup`、`mixins/AnimationTrailMixin`。名字是「guardcompat」→ 给格挡加兼容 + 拖尾。体量小（28 类），可读作「最小兼容补丁」范例。

### 4.5 efr_patch（`efr_patch`）★★☆☆☆
纯 mixin 补丁（16 条目）：`BasicAttackMixin`、`CPSkillRequestMixin`、`KatanaAttackanimationMixin`、`SStepMixin`、`SkillContainerClientMixin`。用途：修 Resurrection 的普攻/技能请求/太刀动画/跨步。**看它的 mixin 目标就知道 Resurrection 有哪些坑**。

### 4.6 guardfix（`guardfix`）★★☆☆☆
107 条目，格挡修复 + 调试工具：`GuardFixConfig`、`GuardFixNet`（含 `ParCoolStateReport`）、`FtbTeamsBridge`、`ChargePriority`、`DashAttackMovementTracker`、`EventAuditCommand`、`DelayedTaskScheduler`、`EquipChangeUtil`、`AnimTraceLog`/`AsyncFileLog`/`DebugLog`、`BuiltinOverridePacks`、`CreativeTabAdditions`。
**复用建议**：`EventAuditCommand` / `DrainTraceLog` 这类调试命令在排查「事件有没有触发」时很好用。

### 4.7 autosetting_for_epicfight（`autosetting_for_epicfight`）★☆☆☆☆
5 个类，自动配置项（键位/设置）。`autosetting_for_epicfight-7.0 (text fix).jar` 名字带 `(text fix)`，说明是修过文本的版本。

### 4.8 epictinkersarmorfix（`epictinkersarmorfix`）☆
8 个类，修匠魂护甲在 EF 下的显示/属性。忽略即可。

---

## 5. 系统级

### 5.1 easy_npc（`easy_npc`）★★☆☆☆
1130 类，NPC 系统。与 EF 的交集：`api/animation/ModelAnimationAPI`、`ModelAnimationInfo`、`data/animation/AnimationData`（`Animation`/`Bone`）、`AnimationDataReader`、`AnimationCommand` —— **可以让 NPC 播自定义动画**。做「狂战士 NPC 导师」时会用到。
同目录还有两个附属：`easy_npc_bundle`（合集包，0.02 MB）、`easy_npc_config_ui`（配置界面，1.09 MB），都不提供 EF 钩子，可忽略。

### 5.2 EpicFight x Curios Compat（`epicfight_curios_compat`）★★☆☆☆
81 类，把饰品槽物品当武器/被动用。如果狂战士要做「戒指/护符提供被动」，这是现成通道。

---

## 6. 配置项速查（`D:\mc\史诗战斗\versions\测试\config\`）

| 文件 | 关键项 |
|---|---|
| `epicfight-common.toml` | `[loot]` 技能书掉落修正；`[default_gamerule]`：`globalStun`、`keepSkills`、`hasFallAnimation`、`disapleEntityUI`（拼写如此）、`canSwitchPlayerMode`、`stiffComboAttacks`、`noMobsInBossfight`、`initialMode`（0 原版/1 EF）、`weightPenalty`、`epicDrop`、`skillReplaceCooldown`（6000）、`allow_vanilla_melee` |
| `epicfight-client.toml` | 客户端表现/按键 |
| `efperfectblock-common.toml` | 完美窗口 0.4s、文字/颜色/音效（见 §4.1） |
| `epicfight_globalstun-common.toml` | 硬直白名单/影响/时长（见 §4.2） |
| `efn-common.toml` / `efn-client.toml` | Nightfall 动画黑白名单、相机动画 |
| `combat_evolution-*.toml` | 处决/HUD/BossBar/数据包编辑 |
| `resurrection-common.toml` | 处决参数 |
| `epicfight_dd-common.toml` / `wom.toml` / `efas-client.toml` / `efx-common.toml` | 各自内容包 |

---

## 7. 依赖关系（装错会崩的那种）

```
epicfight（本体，必需）
├── cdmoveset ── 需要 efollow 支持的 EF 版本；被 efr_patch 打补丁
├── combat_evolution ── 独立；被 EFEDP 内置兼容（RegistryExecutionAnimations）
├── efn（Nightfall）── 自带 AdvanceWeaponCapability，其他包有 NightfallCompat
├── wom（WoM）── 其他包有 WoMCompat
├── epicfight_edp ── 依赖 epicfight；内置对 combat_evolution 的兼容
├── slm_epicfight ── 依赖 sl_library
├── epicfighttinkercompat ── 依赖 TConstruct + epicfight
├── epicskills ── 独立技能树，自带数据包
└── invincible / zylob / avalon / harmony / p1nero_bow / refm / woh / epicfightx / epicfight_dd / epicfight_awaken / epicfight_annoyingvillagers / wolm ── 各自独立
```

**判断冲突的实操方法**：看 `logs/latest.log` 里 `Mixing <类> from <mixin配置>` 的行。同一个 EF 类被两个 mod 的 mixin 改（本工程踩过 `SkillContainerMixin` 被 invincible / SLM / epicfightx **三方**同时 mixin），行为不可预测——这类冲突只能靠「只装一个」或「用它们的公开 API 替代」解决。
