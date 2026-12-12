# 04 · 狂战士开发手册（把需求映射到现成钩子）

> 本文分两半：**上半「现状」是从本工程源码读出来的事实**（`berserker/` 包、`skill/` 包）；**下半「映射与建议」是设计参考**，标了「未实现」的都没写代码。

---

## 1. 现状：狂战士已经做了什么（源码事实）

### 1.1 六个技能节点（`data` 里的技能树）

| id | 中文名 | 机制（lang 原文） | 实现位置 |
|---|---|---|---|
| `unbreakable` | 无惧痛苦 | 护甲值全部转化为额外血量，造成伤害时等额回填；装备仍在身上，保护附魔照常生效 | `BerserkerHandler` + `BerserkerAttributes` |
| `blood_tempering` | 血之淬炼 | 单次命中最多回填池上限的 25%（原 20%） | `BerserkerMath` 常量 |
| `ironhide` | 铁皮 | 护甲换血的池上限提高 10% | `BerserkerHandler#recomputeCap` |
| `pain_feast` | 痛觉盛宴 | 造成伤害时的回填系数提高 10% | `BerserkerHandler#grantRecovery` |
| `second_wind` | 二次呼吸 | 池上限再提高 10%，与铁皮叠乘 | `BerserkerHandler#applySecondCap` |
| `blood_demon_wrath` | 血魔之怒 | 护甲只发挥 40% 效率；造成伤害的 50% 转生命；**与无惧痛苦互斥** | `BerserkerHandler#modeOf` → `SkillEffects.Mode` |

### 1.2 机制实现要点（读代码得出，改之前必须知道）

- **护甲不是脱掉，是用修饰器压成 0/40%**：`BerserkerAttributes.ARMOR_NULL`（`MULTIPLY_TOTAL = -1.0`），UUID 固定 `4a1b2c3d-0001-4000-8000-00000000beef`。
  - 用 `addTransientModifier`（不写 NBT）——重登自动 reconcile，是「永久 0 甲」bug 的最后防线。
  - `applyArmorEfficiency` 里先判「是不是已经是这个效率」，避免每 tick 触发属性脏标记。
- **采样护甲必须排除自己**：`armorWithoutSelf()` 用 `BerserkerMath.attributeValue(base, samples, 排除UUID, 0, 30)` 反算，因为技能生效时 `getAttributeValue(ARMOR)` 恒为 0。**这个坑 HANDOFF 里专门记过（§④ 护甲采样不能读最终值）**。
- **池上限**：`recomputeCap` = f(护甲点数 × 系数 × 铁皮 × 二次呼吸)，`SECOND_LEDGER` 存每玩家池值，`DIRTY` + `LAST_SYNC` 做脏标记与限频同步（`SyncBerserkerPacket`）。
- **回填**：`onLivingDamage(LivingDamageEvent)` → `absorbIntoPool`（受击时把伤害吸进池/或按形态算）+ `grantRecovery`（造成伤害按系数回填）。
- **生命周期**：登录/重生/换维度/登出/死亡/clone/停服/卸载 一共 8 个钩子都做了 reconcile（`onLoggedIn`/`onRespawn`/`onChangedDimension`/`onLoggedOut`/`onDeath`/`onClone`/`onServerStopped`/`onLevelUnload`），`reconcileNow` 是手动入口。
- **HUD**：`client/BerserkerHud` + `ClientBerserkerData`（客户端镜像），命令 `/isekai state` 输出验收数字。

### 1.3 一个关键事实（决定了后续怎么加内容）

> 现在的池机制挂在 **Forge 的 `LivingDamageEvent`** 上，**没有订阅 Epic Fight 的 `DealDamageEvent` / `TakeDamageEvent`**。

后果：
- 任何来源的伤害都会进池/回填（包括摔落、魔法、原版攻击）——对「护甲换血」这个定位是**对的**。
- 但如果要做「只有 EF 招式命中才叠怒气」「只有招架成功才触发」这类**动作游戏语义**，必须再接 EF 的事件（见 §3）。

---

## 2. 狂战士还缺什么（设计空间，按投入产出排序）

### 2.1 低成本、高收益（推荐先做）

| 想法 | 落地方式 | 需要动的东西 |
|---|---|---|
| 血量越低攻速越高 | **本体 `berserker` 技能已经在做**（缺 1% 血 → +0.5% 攻速 / +0.3% 伤害）。直接给玩家发这个技能，或覆盖它的 `skill_parameters` 调斜率 | 数据包 or `/epicfight skill add` |
| 受伤时叠「怒气」资源 | 自己写一个 `SkillDataKey` + `TakeDamageEvent.Hurt` 监听；怒气用来开大招 | 新 `Skill` 子类，约 80 行 |
| 击杀回血/回耐力 | 本体 `stamina_pillager`（击杀回耐力）+ Nightfall `broadblade` 的「浴血」现成实现 | 抄现成 |
| 重击让 Boss 硬直 | `epicfight_globalstun` 白名单 + 本体 `STUN_TYPE=KNOCKDOWN` | 改 toml + 动画属性 |
| 蓄力斩 | 本体 `steel_whirlwind`（HELD + 蓄力）现成范式 | 抄现成 |

### 2.2 中成本（需要新技能 + 动画）

| 想法 | 现成可抄 |
|---|---|
| 狂暴形态（一段时间内增伤/减伤/吸血） | 本体 `vengeance`（DURATION + 属性修饰符）、awaken `unyielding_will`（致命伤减免+回血） |
| 处决（低血斩杀） | Resurrection `Execute#executeTarget`、本体 `the_guillotine`（血低于 %s 直接处决）、Nightfall `ExecuteSkill` |
| 招架反击 | `efperfectblock` 完美窗口 + WoM `VengefulParry` / `CounterAttack` |
| 群体横扫 | 本体 `sweeping_edge`（命中 +1、伤害 ×2.0、硬直 LONG） |
| 血怒（受伤叠层 → 爆发） | WoM `LatentRetributionSkill`、Nightfall `bloodlust`（血癫狂：持续掉血换增伤） |
| 不死续行 | Nightfall `broadblade` 的「死战」（致命伤后 15 秒续行，结束后死亡） |

### 2.3 高成本（要做新动画/新武器）

- 专属武器（巨斧/巨剑）→ `WeaponCapabilityPresetRegistryEvent` + `CapabilityItem.Builder` + 一组 `GREATSWORD_*`/`AXE_*` 动画（`02-builtin-skills.md` §6.3）。
- 全新连段（AAA→AAB→AAC）→ `invincible` 的 `ComboNode`，或 `epicfight_edp` 的 `WComboInnateSkill`。
- 全新动画 → `efas` 游戏内编辑器导出 clip，再 `AnimationManager` 注册。

---

## 3. 需求 → 钩子映射表（这张表是干活时最常查的）

| 触发时机 | 用哪个钩子 | 侧 | 备注 |
|---|---|---|---|
| 我造成伤害（任意来源） | Forge `LivingDamageEvent`（**现状用法**） | S | 已被 `BerserkerHandler` 占用 |
| 我造成伤害（EF 语义，含招式/相位） | `PlayerEventListener.EventType.DEAL_DAMAGE_EVENT_ATTACK/HURT/DAMAGE` | S | 能拿到 `getDamageSource()`/`getTarget()` |
| 我受到伤害 | Forge `LivingDamageEvent`/`LivingHurtEvent`（现状）或 EF `TAKE_DAMAGE_EVENT_HURT`（可 `attachValueModifier` 减伤） | S | 要做「受伤减伤」用 EF 的 Hurt |
| 我的攻击命中某一帧结束 | `ATTACK_PHASE_END_EVENT` | S | 做「命中后」逻辑最准 |
| 我的动作播完 | `ANIMATION_END_EVENT` / `ATTACK_ANIMATION_END_EVENT` | 双/S | |
| 我击杀了一个生物 | `PLAYER_KILLED_EVENT` | S | 本体 `AdrenalineFiendSkill` 用它 |
| 我闪避成功 | `DODGE_SUCCESS_EVENT` | S | 完美闪避类被动 |
| 完美招架/格挡成功 | `efperfectblock` 的完美格挡事件（本工程 `PerfectBlockBridge`） | S | 3.0+ 接口有变动，见 HANDOFF §⑭ |
| 招架成功（非完美） | 本体 `ParryingSkill` 的 `PARRY_MOTION_COUNTER` 数据键，或读 `TAKE_DAMAGE_EVENT_ATTACK#isParried()` | S | |
| 攻速增减 | `MODIFY_ATTACK_SPEED_EVENT` | 双 | 上限建议自己 clamp 5.0 |
| 伤害倍率增减 | `MODIFY_DAMAGE_EVENT` + `ValueModifier` | 双 | 本体 `berserker` 就是这么做的 |
| 耐力消耗变化 | `STAMINA_CONSUME_EVENT` | S | |
| 技能施放前拦截 | `SKILL_CAST_EVENT#setSkillExecutable(false)` | 双 | 做「条件不满足就拒绝」 |
| 技能资源不足时换资源 | 覆写 `Skill#resourcePredicate` / `#checkExecuteCondition` | 双 | 本体 `forbidden_strength`（血代耐力）、`hypervitality`（耐力代充能）是范例 |
| 切武器换固有技能 | `InnateSkillChangeEvent` | — | |
| 换 EF/原版模式 | `ChangePlayerModeEvent` | — | |

---

## 4. 三条落地路线（选之前先看代价）

### 路线 A：纯 Java 技能（最灵活，改动最多）

```java
// 骨架：与 BerserkerHandler 互补——它管「池」，技能管「EF 层语义」
public class BloodFrenzySkill extends PassiveSkill {
    private static final UUID UUID_ = UUID.fromString("……");
    public BloodFrenzySkill(SkillBuilder<? extends PassiveSkill> b) { super(b); }

    @Override public void setParams(CompoundTag p) { super.setParams(p); /* 读自定义字段 */ }

    @Override public void onInitiate(SkillContainer c) {
        super.onInitiate(c);
        c.getExecutor().getEventListener().addEventListener(EventType.MODIFY_DAMAGE_EVENT, UUID_, e -> {
            float missing = 1F - e.getPlayerPatch().getOriginal().getHealth()
                                  / e.getPlayerPatch().getOriginal().getMaxHealth();
            e.attachValueModifier(ValueModifier.multiplier(1F + 0.3F * missing));
        });
    }
    @Override public void onRemoved(SkillContainer c) {
        super.onRemoved(c);
        c.getExecutor().getEventListener().removeListener(EventType.MODIFY_DAMAGE_EVENT, UUID_);
    }
}
```
+ 注册：`SkillBuildEvent`（`01-core-api.md` §2.1）
+ 代价：要处理「玩家没装这个技能」的所有分支；EF 只有 3 个 PASSIVE 槽。

### 路线 B：数据包（零 Java，改数值/搭连段）

- 调数值 → 覆盖 `data/epicfight/skill_parameters/<id>.json`（放 `global_packs/required_data` 或存档 `datapacks/`）。
- 做新技能 → `epicfight_edp` 的 `WComboInnateSkill` / `WTimedInnateSkill` 等 + 它的事件 JSON（`03-addons.md` §1.1）。
+ 代价：调试靠日志，写错只报「datapack error」，没有断点。

### 路线 C：复用附属库（最快，最依赖第三方）

- 处决 → `cdmoveset` 的 `Execute`
- 连段 → `invincible` 的 `ComboNode`
- 招架窗口 → `efperfectblock`
- 现成狂战被动 → `wom` / `epicfight_awaken` / `efn`
+ 代价：**版本绑定**。这些包升级会破（本工程处决链路已换过两次：0.4.3 换到 Resurrection，0.5.19 又加 CombatEvolution 通道）。

**推荐组合**：本职天赋继续走「自有技能树 + 效果层」（现状），EF 层只用来**借动画和事件**；只有当某个机制必须占用 EF 槽位（如格挡、闪避、武器固有）时才注册 EF 技能。

---

## 5. 与现有两套技能系统划清界限（重要）

| 系统 | 归属 | 数据 | 玩家看到什么 |
|---|---|---|---|
| **本工程职业天赋** | `isekai_life`（`skill/SkillTree*` + `SkillEffects`） | `PlayerData` 的 NBT | 按按键打开「职业/技能树」界面，学节点、花技能点、可遗忘退点 |
| **EF 原生技能** | `epicfight`（`SkillContainer`/`SkillSlots`） | `CapabilitySkill#serialize` | 战斗 HUD 图标、技能书物品、`/epicfight skill add` |
| **epicskills 技能树** | 附属 `epicskills`（`03-addons.md` §2.1） | `data/epicskills/epicskills/**` | 另一套技能树界面 + `ability_stone` |

**当前选择**：职业天赋**不**注册成 EF 技能，所以不占 3 个 PASSIVE 槽，也不受 EF 技能书掉落影响。这条边界在 `04` 之后的开发里不要破——一旦把天赋注册成 EF 技能，玩家就得在「EF 技能书」和「职业树」之间做重复投资。

**例外**：如果某个狂战士能力本质是「武器固有技」（右键招式），那它属于 `WEAPON_INNATE` 槽，注册成 EF 技能是**合理**的（每个武器只能有一个固有技，正好符合「流派招式」定位）。

---

## 6. 狂战士可直接复用的现成清单（按来源）

### 6.1 本体

- 被动：`berserker`（血量换攻速/伤害，含红色覆盖层与粒子）、`vengeance`（定时增伤+属性）、`forbidden_strength`（血代耐力）、`hypervitality`（耐力代充能）、`endurance`（硬直抗性）、`stamina_pillager`（击杀回耐力）、`death_harvest`（击杀回充能）
- 固有技：`the_guillotine`（处决阈值）、`sweeping_edge`（群伤）、`steel_whirlwind`（蓄力）、`wrathful_lighting`（击倒）、`blade_rush`（叠层处决）
- 身份/移动：`meteor_slam`（空中砸地）、`demolition_leap`、`phantom_ascent`
- 动画：`GREATSWORD_*`、`AXE_*`、`METEOR_SLAM`、`THE_GUILLOTINE`、`STEEL_WHIRLWIND`

### 6.2 附属（挑最贴合定位的）

| 来源 | 技能 | 为什么适合狂战士 |
|---|---|---|
| `efn` Nightfall | `broadblade`（破锋） | 一整套：前摇霸体、单目标 1.5 倍、群体斩杀、击杀死战续行、**致命伤 15 秒不死** |
| `efn` | `bloodlust`（血癫狂） | 持续掉血换增伤，狂战核心手感 |
| `efn` | `beastclaw`（狂野爪） | 减耐力消耗 + 增伤 |
| `wom` | `TrueBerserkSkill`、`UnbreakableSkill`、`AvatarOfMightSkill` | 名字即定位（真狂化/不屈/力量化身） |
| `wom` | `VampirizeSkill`、`PainAnticipationSkill`、`HeartShieldSkill` | 吸血、痛觉预判、心盾 |
| `epicfight_awaken` | `unyielding_will`、`indestructible` | 致命伤减免、掉血给护盾 |
| `epicfight_awaken` | `vulnerability_strike` | 打敌人前摇增伤（贴合「读招」手感） |
| `cdmoveset` | `Execute`、`fatalfalsh`（一闪） | 处决/低血斩杀 |
| `epicfightx` | `combat_mastery_i/ii` | 攻击中可闪避、闪避接攻击（提升打击流畅度） |
| `epicfight_dd` | `Riposte`、`TremedeousRetaliationSkill` | 反击范式 |

### 6.3 复用时必须查的三件事

1. **它注册在哪个槽**：如果是 `PASSIVE`，会和玩家已有被动抢槽（只有 3 个）。
2. **它是否依赖自己 mod 的武器能力**：例如 `efn` 的武器固有技要求武器带 `AdvanceWeaponCapability`，普通原版剑用不了。
3. **它是否改了 EF 的全局行为**：`guardfix`（格挡）、`epicfight_globalstun`（硬直）、`efperfectblock`（窗口）会改变所有战斗的判定，装/卸都会影响手感。

---

## 7. 坑与风险（按血泪程度排序）

1. **护甲采样**：`getAttributeValue(Attributes.ARMOR)` 在技能生效时恒为 0，必须用 `armorWithoutSelf()` 反算（HANDOFF §④）。
2. **0 甲残留**：修饰器必须 `addTransientModifier` + 8 个生命周期钩子 reconcile；换形态时「先摘后挂」，否则会出现「学了血魔之怒还是 0 甲」。
3. **处决链路有三方抢**：Resurrection 的 `Execute#onRightClickEntity`（**不检查 `isCanceled()`**）、CombatEvolution 的 `tryAssassinate/tryExecute`、EF 自己的 `BLADE_RUSH`。本工程用两个 mixin 拦前两个（`ResurrectionExecuteMixin`、`CombatEvolutionAssassinateMixin`）。**加新处决前先读这两个 mixin**，否则会出现「一次右键播两次动画」。
4. **`GrapplingAttackAnimation#begin` 会把施法者传送到目标上方**——0.3.0 处决飞天就是它，任何抓取类动作都要先看这个方法。
5. **数据包热重载会重建技能实例**（`SkillManager#processServerPacket` → `setSkill(..., true)`），技能状态必须放 `SkillDataKey` 或 `PlayerData`，不能放技能字段。
6. **事件监听必须用固定 UUID，`onRemoved` 必须移除**——否则遗忘技能后效果永久残留（刺客侧出现过同类问题）。
7. **攻速自己 clamp**：本体 `berserker` clamp 到 5.0，别指望引擎兜底；超过会让动作动画撕裂。
8. **两个技能树同时在**：本工程 + `epicskills`。玩家如果同时能看到两套，会问「技能点点哪」。要么不装 `epicskills`，要么在 README 里说明。
9. **`MODIFY_DAMAGE_EVENT` 与 `LivingDamageEvent` 的结算顺序**：EF 的 modifier 在 `EpicFightDamageSource` 结算阶段生效，Forge 的 `LivingDamageEvent` 在其后。若两处同时改伤害，最终值是叠加的——调数值时只看一处会误判。

---

## 8. 下一步建议（可直接执行）

1. **先做「零代码」的三件事**（半天内可验证）：
   - 给测试玩家发本体 `berserker`，实测「血量换攻速」的手感是否够狂战；
   - 在 `epicfight_globalstun` 白名单里加 Boss 实体，让重击能硬直；
   - 覆盖 `data/epicfight/skill_parameters/berserker.json`，把 `speed_bonus`/`damage_bonus` 调到设计值。
2. **再做「两条新天赋」**（按现有 `SkillEffects` 骨架加，不占 EF 槽）：
   - 「血怒」：受伤叠层（`SkillDataKey`），满层进入一段时间增伤 + 护甲效率回升到 60%；
   - 「处决阈值」：目标血量 < X% 时右键触发 Resurrection `Execute`，复用刺客的处决守卫逻辑。
3. **最后才碰武器**：如果狂战士要有专属巨斧，按 `01-core-api.md` §5.1 注册 `CapabilityItem`，动画先用 `AXE_AUTO1/2 + AXE_DASH + AXE_AIRSLASH`（现成，无新资源）。
