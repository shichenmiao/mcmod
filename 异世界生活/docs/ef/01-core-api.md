# 01 · Epic Fight 本体架构与扩展点（20.14.17 / Forge 1.20.1）

> 源码依据：`D:\mc\moddev\epicfight-src\yesman\epicfight\`（反编译），签名抽取结果在 `tools/ef-extract/api-signatures.txt`。
> 标「实测」的是本工程已跑通；标「按源码」的是读代码确认；标「未验证」的是只看了类名/描述。

---

## 1. 包结构与入口

```
yesman/epicfight/
├── main/            EpicFightMod（@Mod 入口，DeferredRegister 集中地）、EpicFightSharedConstants
├── api/             ← 对外 API，写附属 mod 只应该碰这里（少数情况碰 world/ 与 skill/）
│   ├── animation/          AnimationManager / Animator / AnimationPlayer / AnimationProperty / types/*
│   ├── asset/              AssetAccessor / JsonAssetLoader / SelfAccessor
│   ├── data/reloader/      SkillManager / ItemCapabilityReloadListener / MobPatchReloadListener
│   ├── event/              EpicFightHooks（空壳，见 §4.1）/ Event / EventHook
│   ├── forgeevent/         8 个 ModBus 注册事件（§3–§5）
│   ├── ex_cap/             Extended Capability（新版武器能力系统，见 §5.3）
│   ├── collider/           OBB/Line/Multi 碰撞体
│   ├── client/             客户端专用（输入、相机、模型、渲染事件）
│   ├── physics/            IK、布料、贝塞尔
│   └── utils/              AttackResult、ValueModifier、ExtendableEnum、PacketBufferCodec…
├── skill/           Skill 基类 + 41 个本体技能实现 + SkillContainer/Slot/DataKey/Category
├── world/
│   ├── capabilities/
│   │   ├── item/           CapabilityItem（武器能力）、WeaponCategory、Style
│   │   ├── entitypatch/    EntityPatch → LivingEntityPatch → PlayerPatch → ServerPlayerPatch / LocalPlayerPatch
│   │   └── skill/          CapabilitySkill（技能栏）
│   ├── entity/eventlistener/  ← 26 个 PlayerEventListener.EventType（§4.2，最常用）
│   └── damagesource/       EpicFightDamageSource、StunType、EpicFightDamageTypeTags、ExtraDamageInstance
├── gameasset/       Animations(2608 行常量) / Armatures / ColliderPreset / EpicFightSkills / MobCombatBehaviors / EpicFightSounds
├── client/ , network/ , particle/ , compat/ , mixin/ , config/
```

**两条经验法则**

1. 只要 `api/` 里有同名能力，就不要碰 `mixin/`。本体系中只有「第三方不检查 `isCanceled()`」这类硬缺口才需要 mixin（本工程例子：`ResurrectionExecuteMixin`、`CombatEvolutionAssassinateMixin`）。
2. `gameasset/Animations` 是**动画常量的唯一权威来源**，2608 行里每个字段都是可复用的现成动作（见 `02-builtin-skills.md` §3）。

---

## 2. 技能（Skill）体系

### 2.1 注册：ModBus 的 `SkillBuildEvent`（按源码）

```java
// 本体做法（gameasset/EpicFightSkills#buildSkillEvent），附属 mod 完全照抄这个形状
@Mod.EventBusSubscriber(modid = "mymod", bus = EventBusSubscriber.Bus.MOD)
public final class MySkills {
    public static Skill MY_PASSIVE;

    @SubscribeEvent
    public static void build(SkillBuildEvent event) {
        // 第一个参数是你技能的注册名（会被拼成 <modid>:<name>）
        ModRegistryWorker worker = event.createRegistryWorker("mymod");

        MY_PASSIVE = worker.build(
            "blood_frenzy",                       // → mymod:blood_frenzy
            BloodFrenzySkill::new,                // 构造器引用（参数是 SkillBuilder）
            PassiveSkill.createPassiveBuilder()    // 预设：类别 PASSIVE + 资源 NONE
                .setActivateType(Skill.ActivateType.DURATION)
                .setResource(Skill.Resource.COOLDOWN)
        );
    }
}
```

`SkillBuildEvent` 是 `IModBusEvent`，因此必须在 **MOD 总线**（`bus = Bus.MOD`）订阅，不能在 FORGE 总线。

### 2.2 `SkillBuilder` 可配置项（全部字段）

| setter | 取值 | 默认 | 说明 |
|---|---|---|---|
| `setRegistryName` | `ResourceLocation` | — | 由 `worker.build()` 自动填，不要自己调 |
| `setCreativeTab` | `CreativeModeTab` | null | 留 null 时由 EF 的扩展表决定 |
| `setCategory` | `SkillCategory` | null | 见 2.4；决定槽位归属与技能书分组 |
| `setActivateType` | `ActivateType` | `ONE_SHOT` | 见 2.3 |
| `setResource` | `Resource` | `NONE` | 见 2.3 |

`Skill` 的数值参数**不在这里**，而是从数据包 `skill_parameters/<id>.json` 注入 `Skill#setParams(CompoundTag)`（§6.1）。这是「改数值不动 Java」的关键。

### 2.3 `ActivateType` 与 `Resource`（按源码 Skill.java）

```java
enum ActivateType { ONE_SHOT, DURATION, DURATION_INFINITE, TOGGLE, HELD }
enum Resource     { NONE, WEAPON_CHARGE, COOLDOWN, STAMINA, HEALTH }
```

| Resource | 判定 | 扣除 | 备注 |
|---|---|---|---|
| `NONE` | 恒 true | 无 | 纯被动 |
| `STAMINA` | `playerpatch.hasStamina(amount)` | `setStamina(-amount)`，并 `resetActionTick()` | 受 `getModifiedStaminaConsume()` 影响（护甲/重量） |
| `COOLDOWN` | `stack >= amount` | 扣 1 层 stack | 攒得慢、按秒回（`getCooldownRegenPerSecond`，默认 1.0/s） |
| `WEAPON_CHARGE` | 同上 | 扣 1 层 stack | 靠命中/击杀充能 |
| `HEALTH` | 血量 > amount | 直接扣血 | 「以血换技能」 |

| ActivateType | 持续时间行为 |
|---|---|
| `ONE_SHOT` | 立即结束（靠 `maxDuration` 做动作时长） |
| `DURATION` | `container.duration--` 到 0 自动取消 |
| `DURATION_INFINITE` | 不自动结束，需手动 cancel |
| `TOGGLE` | 靠 stack 归零结束；`stack<=0` 且非创造模式即停 |
| `HELD` | 必须实现 `HoldableSkill`，每 tick 调 `holdTick()`；可配合 `ChargeableSkill` 蓄力 |

### 2.4 类别与槽位（决定「装到哪」）

```java
// SkillCategories（本体 9 个，learnable 决定能否在技能书里被学）
BASIC_ATTACK(false,false,false)  DODGE(true,true,true)  PASSIVE(true,true,true)
WEAPON_PASSIVE(false,false,false) WEAPON_INNATE(false,true,false)
GUARD(true,true,true)  KNOCKDOWN_WAKEUP(false,false,false)  MOVER(true,true,true)  IDENTITY(true,true,true)

// SkillSlots（本体 11 个槽）
BASIC_ATTACK, DODGE, PASSIVE1, PASSIVE2, PASSIVE3, WEAPON_PASSIVE,
WEAPON_INNATE, GUARD, KNOCKDOWN_WAKEUP, MOVER, IDENTITY
```

> **重要限制**：`PASSIVE` 只有 3 个槽，`IDENTITY`/`MOVER` 各 1 个。所以「职业天赋」如果每个都注册成 EF 技能，玩家最多带 3 个被动——这正是本工程走**自有技能树 + 效果层**（不占 EF 槽）的原因。详见 `04-berserker.md` §5。

### 2.5 `Skill` 生命周期钩子（写技能时按需覆写）

| 方法 | 侧 | 何时被调 |
|---|---|---|
| `setParams(CompoundTag)` | 双 | 数据包加载/同步时，注入数值；**必须调 `super.setParams`** 才能拿到 `consumption`/`max_duration`/`max_stacks`/`attribute_modifiers` |
| `isExecutableState(PlayerPatch)` | 双 | 默认要求：非旁观、不滞空、`EntityState.canUseSkill()` |
| `canExecute(SkillContainer)` → `checkExecuteCondition` | 双 | 图标变白的判据 |
| `validationFeedback(SkillContainer)` | 客户端 | 条件不满足时给玩家提示（做「为什么按不出来」就靠它） |
| `getExecutionPacket` / `gatherArguments` | 客户端 | 自定义发包内容（本工程 `ExtremeSlashPacket` 就是自建包，不走这里） |
| `executeOnServer(SkillContainer, FriendlyByteBuf)` | 服务端 | 施放入口；默认实现只负责 `container.activate()` + 反馈包 |
| `executeOnClient` / `cancelOnClient` | 客户端 | 即时表现 |
| `cancelOnServer` | 服务端 | 持续时间结束/手动取消 |
| `onInitiate(SkillContainer)` | 双 | **学到的瞬间**——挂事件监听、加属性修饰符都放这里 |
| `onInitiateClient` / `onRemoveClient` | 客户端 | 客户端专属初始化（粒子、覆盖层）；`onRemove` 要清干净 |
| `onRemoved(SkillContainer)` | 双 | 移除技能——**必须**在这里 `removeListener` 并移除属性修饰符，否则永久残留 |
| `onReset(SkillContainer)` | 双 | stack 归零 |
| `updateContainer(SkillContainer)` | 双 | 每 tick；默认处理冷却回充、DURATION 递减、HELD 的 `holdTick` |
| `onTracked(container, payloadBuilder)` | 服务端 | 新玩家开始追踪该实体时补发自定义数据 |
| `registerPropertiesToAnimation()` | 双 | 数据包重载后把技能属性绑到动画上 |

同步工具（静态）：`Skill.setSkillConsumptionSynchronize` / `setSkillDurationSynchronize` / `setSkillStackSynchronize` / `setSkillMaxResourceSynchronize`——服务端改值后必须走这些，否则客户端图标不更新。

### 2.6 自定义状态：`SkillDataKey` + `SkillDataManager`

技能需要「每个玩家各自的计数器」时用它，不要自己开 capability：

```java
// 1) 创建一个 key（必须挂在 skill_data_keys 注册表下）
public static final RegistryObject<SkillDataKey<Integer>> MY_COUNTER =
    SkillDataKeys.DATA_KEYS.register("my_counter",
        () -> SkillDataKey.createSkillDataKey(PacketBufferCodec.INTEGER, 0, MySkill.class));
//                                                    ↑默认值      ↑需同步给追踪者？ ↑绑定到哪些技能类

// 2) 技能里读写（带 Sync 的版本会发包）
container.getDataManager().setDataSync(SkillDataKeys.STACKS.get(), 3);
int v = container.getDataManager().getDataValue(SkillDataKeys.STACKS.get());
```

本体预置的数据键（可直接复用，别重复建）：`COMBO_COUNTER`、`SHEATH`、`PENALTY`、`PENALTY_RESTORE_COUNTER`、`LAST_ACTIVE`、`PARRY_MOTION_COUNTER`、`FALL_DISTANCE`、`PROTECT_NEXT_FALL`、`STACKS`、`JUMP_KEY_PRESSED_LAST_TICK`、`JUMP_COUNT`、`THROWN_TRIDENT_ENTITY_ID`、`LAST_HIT_COUNT`、`RESISTING_DAMAGE_TYPE`、`TICK_RECORD`、`ENTITY_ID`。
注意：注册时会校验「key 只能绑到声明过的技能类」，一个 key 可以绑多个类，但**同一个容器里重复注册会抛 `IllegalStateException`**。

---

## 3. 动画（Animation）体系

### 3.1 注册：`AnimationManager.AnimationRegistryEvent`（ModBus）

```java
@SubscribeEvent
public static void registerAnimations(AnimationManager.AnimationRegistryEvent event) {
    event.newBuilder("mymod", builder -> {
        MY_SLASH = builder.nextAccessor("biped/my_slash",
            accessor -> new AttackAnimation(0.1F, 0.1F, 0.2F, 0.25F, accessor, Armatures.BIPED, ...));
    });
}
```

- `nextAccessor(id, onLoad)` 返回 `AnimationAccessor<T>`，`id` 是**动画 JSON 的路径**（`assets/mymod/animmodels/animations/<id>.json`）。
- 运行期取用：`AnimationManager.byKey("mymod:biped/my_slash")` 或 `byId(int)`；`checkNull(accessor)` 防呆。
- 数据包重载会重建注册表，**不要缓存 AnimationAccessor 的实例**（用 accessor 本身，它内部才持有实例）。

### 3.2 动画类型（`api/animation/types/`）

| 类型 | 用途 |
|---|---|
| `StaticAnimation` | 静止姿态（待机、持械） |
| `MovementAnimation` | 移动（走/跑/潜行） |
| `AttackAnimation` / `BasicAttackAnimation` / `DashAttackAnimation` / `AirSlashAnimation` | 攻击四类（普攻/冲刺/空中） |
| `GuardAnimation` | 格挡受击 |
| `HitAnimation` / `LongHitAnimation` | 受击短/长 |
| `KnockdownAnimation` | 击倒 |
| `DodgeAnimation` | 闪避 |
| `ActionAnimation` | 通用动作（位移、位移+伤害） |
| `InvincibleAnimation` | 无敌动作 |
| `RangedAttackAnimation` | 远程投掷 |
| `GrapplingAttackAnimation` / `GrapplingTryAnimation` | 抓取处决（**注意本体 `#begin` 会把玩家传送到目标上方，踩过坑**） |
| `MirrorAnimation` / `SelectiveAnimation` / `OffAnimation` / `LayerOffAnimation` | 左右镜像 / 条件选择 / 关闭 |
| `datapack/*` | 数据包版（可由 JSON 定义，配合 `Datapack*`） |
| `procedural/EnderDragon*` | 末影龙专用 |

### 3.3 动画属性（决定「伤害怎么算」）

```java
// AttackPhaseProperty：每个 attack phase（多段攻击就是多个 property）
MAX_STRIKES_MODIFIER, DAMAGE_MODIFIER, ARMOR_NEGATION_MODIFIER, IMPACT_MODIFIER,
EXTRA_DAMAGE, STUN_TYPE, SWING_SOUND, HIT_SOUND, PARTICLE, HIT_PRIORITY,
SOURCE_TAG, SOURCE_LOCATION_PROVIDER

// AttackAnimationProperty（动作整体）
FIXED_MOVE_DISTANCE, ATTACK_SPEED_FACTOR, BASIS_ATTACK_SPEED, EXTRA_COLLIDERS, REACH

// ActionAnimationProperty（位移与可打断）
STOP_MOVEMENT, REMOVE_DELTA_MOVEMENT, MOVE_VERTICAL, NO_GRAVITY_TIME, COORD, MOVE_ON_LINK,
MOVE_TIME, COORD_SET_BEGIN/TICK/GET, AFFECT_SPEED, CANCELABLE_MOVE, IS_DEATH_ANIMATION,
COORD_UPDATE_TIME, RESET_PLAYER_COMBO_COUNTER, DEST_LOCATION_PROVIDER, ENTITY_YROT_PROVIDER,
COORD_START_KEYFRAME_INDEX, COORD_DEST_KEYFRAME_INDEX, SYNC_CAMERA

// StaticAnimationProperty（所有动画通用）
TICK_EVENTS, ON_BEGIN_EVENTS, ON_END_EVENTS, ON_ITEM_CHANGE_EVENT, PLAY_SPEED_MODIFIER,
ELAPSED_TIME_MODIFIER, POSE_MODIFIER, FIXED_HEAD_ROTATION, TRANSITION_ANIMATIONS_FROM/TO,
NO_PHYSICS, IK_DEFINITION, BAKED_IK_DEFINITION, RESET_LIVING_MOTION
```

`ValueModifier` 三种：`ValueModifier.adder(x)`、`.multiplier(x)`、`.setter(x)`；多个 modifier 按 attach 顺序结算（见 §7.2）。

`AnimationParameters`：`AnimationParameters.of(a, b, c…)`（最多 10 个），给自定义动画类型带参数用。

---

## 4. 事件（两套，别混）

### 4.1 `EpicFightHooks` 是空壳（按源码）

`api/event/EpicFightHooks.java` 只有注释，注释明说「未来才会把事件挂到这里」。**现在不要找它**——实际扩展点是下面两套：

- **ModBus 事件**（§3、§5，注册类内容用）
- **`PlayerEventListener.EventType`**（§4.3，运行时行为用）

### 4.2 ModBus 事件（`api/forgeevent/`，共 8 个）

| 事件 | 时机 | ModBus？ | 能做什么 |
|---|---|---|---|
| `SkillBuildEvent` | 技能注册 | ✅ | 建技能（§2.1） |
| `WeaponCapabilityPresetRegistryEvent` | 武器能力注册 | ✅ | `getTypeEntry().put(rl, item -> CapabilityItem.builder()…)` |
| `EntityPatchRegistryEvent` | 实体补丁注册 | ✅ | `getTypeEntry().put(EntityType, e -> () -> new MyEntityPatch())` |
| `SkillLootTableRegistryEvent` | 技能书战利品 | ✅ | 往箱子/怪物掉落里加技能书 |
| `InitAnimatorEvent` | 动画器初始化 | ❌ Forge 总线 | 给实体换/扩动画器 |
| `InnateSkillChangeEvent` | 换武器导致固有技能变更 | ❌ | 拦/改 |
| `ChangePlayerModeEvent` | 切换原版/EF 模式 | ❌ | 拦/改 |
| `BattleModeSustainableEvent` | 战斗模式维持判定 | ❌ | 抢先手（PVP 相关） |
| `EntityStunEvent` | 实体被硬直 | ❌ | 读 `getStunType()` / 拦截 |

> 前 4 个是 `IModBusEvent`（必须在 `Bus.MOD` 订阅），后 5 个是普通 Forge 事件。判断方法：看类声明有没有 `implements IModBusEvent`。

### 4.3 `PlayerEventListener.EventType` 全表（26 个，最常用）

用法固定三步：

```java
private static final UUID EVENT_UUID = UUID.fromString("……");   // 每个技能一个固定 UUID

@Override public void onInitiate(SkillContainer c) {
    PlayerEventListener l = c.getExecutor().getEventListener();
    l.addEventListener(EventType.MODIFY_DAMAGE_EVENT, EVENT_UUID, (event) -> {
        event.attachValueModifier(ValueModifier.multiplier(1.1F));
    });
}
@Override public void onRemoved(SkillContainer c) {
    c.getExecutor().getEventListener().removeListener(EventType.MODIFY_DAMAGE_EVENT, EVENT_UUID);
}
```

| EventType | 侧 | 关键方法 | 典型用途 |
|---|---|---|---|
| `ACTION_EVENT_CLIENT` / `ACTION_EVENT_SERVER` | C/S | `ActionEvent.resetActionTick(boolean)` | 动作后摇、连击窗口 |
| `MODIFY_ATTACK_SPEED_EVENT` | 双 | `getAttackSpeed()` / `setAttackSpeed()` | 攻速加成（上限建议 ≤5.0） |
| `MODIFY_DAMAGE_EVENT` | 双 | `attachValueModifier(ValueModifier)` | 伤害加成（**狂战士用这个**） |
| `DEAL_DAMAGE_EVENT_ATTACK/HURT/DAMAGE` | S | `getTarget()` / `getAttackDamage()` / `getDamageSource()` | 我打别人（吸血、叠层、触发） |
| `TAKE_DAMAGE_EVENT_ATTACK/HURT/DAMAGE` | S | `getDamageSource()` / `getDamage()`；Hurt 可 `attachValueModifier`；Attack 有 `setParried()` / `getResult()` | 我被打（减伤、反击、怒气） |
| `ANIMATION_BEGIN_EVENT` / `ANIMATION_END_EVENT` | 双 | 读动画 | 动作开始/结束触发 |
| `ATTACK_ANIMATION_END_EVENT` | S | — | 一次攻击动作结束 |
| `ATTACK_PHASE_END_EVENT` | S | 读 phase | 命中帧结束（做「命中后」逻辑最准） |
| `BASIC_ATTACK_EVENT` | S | — | 普攻按下 |
| `MOVEMENT_INPUT_EVENT` | C | `getMovementInput()` / `getInputState()` / `sneakingTick(...)` | 改移动输入（冲刺、限制） |
| `CLIENT_ITEM_USE_EVENT` / `SERVER_ITEM_USE_EVENT` | C/S | — | 右键物品（可拦截） |
| `SERVER_ITEM_STOP_EVENT` | S | — | 停止使用物品 |
| `PROJECTILE_HIT_EVENT` | S | — | 弹射物命中 |
| `SKILL_CAST_EVENT` | 双 | `isExecutable()` / `setSkillExecutable` / `setStateExecutable` / `shouldReserveKey()` | 拦技能施放 |
| `SKILL_CANCEL_EVENT` | 双 | — | 技能取消 |
| `SKILL_CONSUME_EVENT` | 双 | — | 资源消耗 |
| `STAMINA_CONSUME_EVENT` | S | — | 耐力消耗（改消耗量） |
| `COMBO_COUNTER_HANDLE_EVENT` | S | `getCausal()` / `getNextValue()` / `setNextValue()` | 连击计数器 |
| `TARGET_INDICATOR_ALERT_CHECK_EVENT` | C | — | 目标指示器 |
| `FALL_EVENT` | 双 | — | 落地 |
| `SET_TARGET_EVENT` | S | — | 设目标（仇恨） |
| `DODGE_SUCCESS_EVENT` | S | — | 闪避成功（完美闪避类被动） |
| `PLAYER_KILLED_EVENT` | S | — | 玩家击杀（击杀触发类） |
| `UPDATE_BASE_LIVING_MOTION_EVENT` / `UPDATE_COMPOSITE_LIVING_MOTION_EVENT` | C | — | 改待机/移动动画（持械姿态） |

`EventType` 的构造器是 **public**（源码注释明说是给附属 mod 加自定义事件用的），可以自己 `new EventType<>(LogicalSide.SERVER)` 并 `triggerEvents`。

优先级：`addEventListener(type, uuid, fn, priority)`，priority 越大越先跑；`-1` 是「即使被取消也照跑」，`>=0` 会被更高优先级的取消挡掉。

---

## 5. 能力（Capability）层

### 5.1 武器：`CapabilityItem`（老系统，仍在用）

```java
// 注册（ModBus）
@SubscribeEvent
public static void registerWeaponCaps(WeaponCapabilityPresetRegistryEvent event) {
    event.getTypeEntry().put(
        new ResourceLocation("mymod", "greataxe"),
        item -> CapabilityItem.builder()
            .category(CapabilityItem.WeaponCategories.AXE)    // 决定基础连招动画组
            .collider(ColliderPreset.GREATSWORD)              // 命中盒
            .addStyleAttibutes(CapabilityItem.Styles.COMMON, Pair.of(Attributes.ATTACK_DAMAGE, mod))  // 注意：源码就叫 Attibutes（少个 r）
            .constructor(MyWeaponCapability::new)             // 自定义子类（可选）
            .addStyleAttibutes(...)
            .build());
}
```

`CapabilityItem` 可覆写/读的关键点：

| 方法 | 作用 |
|---|---|
| `getAutoAttackMotion(PlayerPatch)` | 普攻连招动画列表（决定手感） |
| `getInnateSkill(PlayerPatch, ItemStack)` | 固有技能（右键技能） |
| `getPassiveSkill(...)` | 武器被动 |
| `getWeaponCollider()` / `getReach()` | 命中盒/攻击距离 |
| `getStyle(LivingEntityPatch)` | 返回 `Styles`（单手/双手/鞘/OCHS…） |
| `getGuardMotion(GuardSkill, BlockType, PlayerPatch)` | 格挡时的动作 |
| `getLivingMotionModifier(...)` / `getLivingMotion(...)` | 持械待机/移动姿态 |
| `handleComboCounter(ComboCounterHandleEvent.Causal, ...)` | 连击计数 |
| `shouldCancelCombo(...)` / `onStrike(...)` | 连招打断/命中回调 |
| `getSmashingSound()` / `getHitSound()` / `getHitParticle()` | 音效粒子 |

`WeaponCategories`（16 个）：`NOT_WEAPON, AXE, FIST, GREATSWORD, HOE, PICKAXE, SHOVEL, SWORD, UCHIGATANA, SPEAR, TACHI, TRIDENT, LONGSWORD, DAGGER, SHIELD, RANGED`
`Styles`（7 个）：`COMMON, ONE_HAND, TWO_HAND, MOUNT, RANGED, SHEATH, OCHS`

### 5.2 实体：`EntityPatch` 家族

```
EntityPatch<T> → LivingEntityPatch<T> → PlayerPatch<Player> → ServerPlayerPatch / LocalPlayerPatch
                                      → MobPatch<T> 等
```

注册：`EntityPatchRegistryEvent#getTypeEntry().put(EntityType, e -> () -> new MyPatch())`（ModBus）。
原版生物多数已有补丁；给自定义生物加动作才需要。

### 5.3 新版：`api/ex_cap/**`（Extended Capability）

EF 正在把武器能力迁到「数据驱动 + provider/conditional」的 ExCap 系统：`ExCapManager`、`BuilderManager`、`MovesetManager`、`DatasetManager`、`ExCapDataRegistrationEvent`、`ConditionalRegistryEvent`、`ExCapMovesetRegistryEvent`。
**判断**：20.14.17 里 `ex_cap` 已可用但本体技能仍走老 `CapabilityItem`。本工程做狂战士建议继续用老系统（资料多、附属 mod 全都在用），除非要做「同一把武器按条件切换整套 moveset」。

---

## 6. 数据包格式（改数值不动 Java 的地方）

### 6.1 技能参数 `data/<ns>/skill_parameters/<id>.json`

本体 41 个技能各有一份，字段由各技能的 `setParams` 决定。公共字段（`Skill#setParams` 解析）：

| 字段 | 类型 | 含义 |
|---|---|---|
| `consumption` | float | 资源消耗量（耐力/血量/层数） |
| `max_duration` | int | 持续时间（tick，20=1 秒） |
| `max_stacks` | int | 最大堆叠（默认 1） |
| `attribute_modifiers` | 数组 | 学到技能时加的属性修饰符 |

`attribute_modifiers` 元素：

```json
{ "attribute": "epicfight:staminar", "name": "berserker_skill_stat",
  "uuid": "fdc09ee8-fcfc-11eb-9a03-0242ac130003",
  "operation": "addition", "amount": 6.0 }
```

`operation` 取 Forge 三档：`addition` / `multiply_base` / `multiply_total`。

实例（本体狂战士，`data/epicfight/skill_parameters/berserker.json`）：

```json
{ "speed_bonus": 0.5, "damage_bonus": 0.3,
  "attribute_modifiers": [ { "attribute": "epicfight:staminar", "name": "berserker_skill_stat",
      "uuid": "fdc09ee8-fcfc-11eb-9a03-0242ac130003", "operation": "addition", "amount": 6.0 } ] }
```

**注意**：`speed_bonus` / `damage_bonus` 是 `BerserkerSkill` 自己读的字段（不是通用字段），每个技能的自定义字段必须去它的 `setParams` 里查。

### 6.2 武器能力 `data/<ns>/capabilities/weapons/**.json`、防具 `capabilities/armors/**`

本体自带 100+ 份（`tools/ef-extract/ef-data/` 里有 `data_epicfight_capabilities_*` 样本），用于给**已有物品**补 EF 能力，不必写 Java。

### 6.3 动画 `assets/<ns>/animmodels/animations/**.json`

动画本体（骨骼关键帧）+ 可选的 `properties`（对上面 §3.3 的属性做 JSON 化）。本体的 `Datapack*Animation` 类型支持纯数据定义。

### 6.4 技能树（附属能力，非本体）

`epicfight-skilltree-forge-20.2.9` 与 Nightfall/awaken 都注册了 `skill_tree.*` 语言键——技能树是**附属 mod 提供**的，本体没有。本工程用的是自己的 `SkillTreeScreen`。

---

## 7. 关键类方法速查（照抄用）

### 7.1 `PlayerPatch`（`world/capabilities/entitypatch/player/PlayerPatch.java`）

```java
// 耐力
float getStamina(); void setStamina(float); float getMaxStamina();
boolean hasStamina(float); float getModifiedStaminaConsume(float);
void setStaminaRegenAwaitTicks(int); int getStaminaRegenAwaitTicks();
// 技能
SkillContainer getSkill(Skill); SkillContainer getSkill(SkillSlot); Optional<SkillContainer> getSkillContainerFor(Skill);
CapabilitySkill getSkillCapability(); PlayerEventListener getEventListener();
// 攻击/伤害
float getAttackSpeed(InteractionHand); float getModifiedAttackSpeed(CapabilityItem, float);
float getModifiedBaseDamage(float); AttackResult attack(EpicFightDamageSource, Entity, InteractionHand);
EpicFightDamageSource getDamageSource(AnimationAccessor<? extends StaticAnimation>, InteractionHand);
// 施法状态
boolean startSkillHolding(HoldableSkill); void resetHolding(); boolean isHoldingAny();
boolean isHoldingSkill(Skill); int getSkillChargingTicks(); int getAccumulatedChargeAmount();
HoldableSkill getHoldingSkill();
// 模式
void toEpicFightMode(boolean sync); void toVanillaMode(boolean sync); boolean isEpicFightMode();
PlayerMode getPlayerMode();   // enum PlayerMode
// 其它
void resetActionTick(); int getTickSinceLastAction(); boolean isInAir();
boolean consumeForSkill(Skill, Skill.Resource);
boolean consumeForSkill(Skill, Skill.Resource, float);
boolean consumeForSkill(Skill, Skill.Resource, FriendlyByteBuf);
```

### 7.2 `ValueModifier` 结算顺序（按源码）

```java
ValueModifier.ResultCalculator c = ValueModifier.calculator();
c.attach(adder(20));       // base + 20
c.attach(multiplier(1.5)); // × 1.5
c.attach(setter(100));     // 直接置 100（此后 adder/multiplier 再作用）
float result = c.getResult(baseDamage);
```

### 7.3 `SkillContainer`

```java
Skill getSkill(); SkillSlot getSlot(); int getSlotId();
boolean isActivated(); void activate(); void deactivate();
float getResource(); void setResource(float); float getMaxResource(); void setMaxResource(float);
int getStack(); void setStack(int); int getRemainDuration();
void setDuration(int); void setMaxDuration(int);
boolean canUse(PlayerPatch, SkillCastEvent); void update();
SkillDataManager getDataManager();
void sendCastRequest(LocalPlayerPatch, ControlEngine);   // 客户端主动施放
boolean requestCasting(ServerPlayerPatch, FriendlyByteBuf);
```

### 7.4 `CapabilitySkill`（技能栏）

```java
SkillContainer getSkillContainerFor(SkillSlot); SkillContainer getSkillContainerFor(int);
Set<SkillContainer> getSkillContainersFor(SkillCategory);
void addLearnedSkill(Skill); boolean removeLearnedSkill(Skill);
boolean hasLearned(Skill); boolean isEquipping(Skill);
void setSkillToContainer(Skill, SkillContainer); void removeSkillFromContainer(Skill);
Stream<SkillContainer> listSkillContainers(); Stream<Skill> listAcquiredSkills();
CompoundTag serialize(); void deserialize(CompoundTag);
```

### 7.5 伤害相关

- `EpicFightDamageSource`：EF 专用伤害源，带 `getAnimation()`、`getStunType()`、`setImpact/ setArmorNegation`。
- `StunType`：`NONE / HOLD / LONG / KNOCKDOWN / NEUTRALIZE`（决定命中后的硬直动画）。
- `ExtraDamageInstance`：给某个攻击相位附加「额外伤害计算器」，本体内置 `SWEEPING_EDGE_ENCHANTMENT`、`EVISCERATE_LOST_HEALTH`；`new ExtraDamageInstance(function, params…)` 可自定义。
- `EpicFightDamageTypeTags`：`WEAPON_INNATE`、`EXECUTION`、`GUARD_PUNCTURE` 等，配合 `AttackPhaseProperty.SOURCE_TAG` 用于「无视防御 / 计为处决」。

### 7.6 调试命令（本体自带）

```
/epicfight skill add <targets> <skill>
/epicfight skill remove <targets> <skill>
/epicfight skill clear <targets>
```
用于真机验证技能是否注册成功（本工程刺客验收就是靠它 + 日志）。

---

## 8. 版本差异与已知坑（本工程踩过的）

1. **`GrapplingAttackAnimation#begin` 会把施法者传送到目标上方**——0.3.0 的处决飞天就是它。做抓取类动作前先读这个方法。
2. **`SkillDataKey` 的服务端/客户端同步必须用 `setDataSync`**，用 `setData` 只在本地生效，客户端图标会错。
3. **`onRemoved` 必须清监听器和属性修饰符**，否则技能遗忘后效果仍在（本工程 `SkillEffects` 专门做了「遗忘即关效果」）。
4. **一个 `EventType` 可以被多个技能挂监听**，但同一个 UUID 重复 `addEventListener` 会先移除旧的（源码里 `removeListener` 在 `add` 内先调）——所以**每技能一个固定 UUID**，不要共用。
5. **`MODIFY_ATTACK_SPEED_EVENT` 的攻击速度上限**：本体 `BerserkerSkill` 自己 clamp 到 5.0，别指望引擎兜底。
6. **数据包热重载会重建技能实例**（`SkillManager#processServerPacket` 会 `setSkill(..., true)`），技能里缓存的实例状态会丢——状态放 `SkillDataKey`，不要放技能实例字段。
