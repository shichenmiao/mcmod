# Epic Fight: Perfect Block / Perfect Dodge

Epic Fight 20.14.17 的附属模组。两个判定共享同一套「零 Mixin、纯服务端、旁听官方结果」的架构，并且
**不再限定具体技能/动画**——只要一次动作带防御判定或闪避判定，就会进入完美判定的窗口：

- **完美格挡**：**任何**让这次攻击被成功挡下的动作（默认格挡、招架、完美壁垒、武器被动 Liechtenauer、
  第三方模组的防御技能……），从该动作开始算起 0.4 秒内挡下 → 「叮！」+ 屏幕中央提示。
- **完美闪避**：**任何**让这次攻击变成 MISSED 的动作（翻滚、起身翻滚、第三方闪避动画……），
  从该动作开始算起 0.4 秒内闪开 → 屏幕中央提示（可选音效）。

> **生效范围**：只在 **Epic Fight 战斗模式**（`PlayerMode.EPICFIGHT`）下判定。玩家处于原版模式（`VANILLA`）时
> 姿态追踪会被清空、两个判定都不触发；从战斗模式切回原版时也会立刻清掉已有姿态，不会拿旧起点误判。
> 判定只覆盖史诗战斗及其附属的动作，原版机制（原版盾牌、原版翻滚等）不参与。

> **1.4.0 起：整合包里三套招架窗口已统一为 0.4 s / 8 tick**（WOM「反击」、EFN 招架、本模组），
> 做法见 §2.6。注意整合包里其实有**四个**「招架窗口」：EpicFight 原版 `ParryingSkill` 的
> `parry_window` 本来也是 8 tick，所以它不用改；要统一的只是上面这三套。

并对外提供**公开事件 / API**，其他模组无需 Mixin 即可监听或主动上报完美动作。

- 目标环境：Minecraft **1.20.1** / Forge **47.4.28**（构建用 47.4.20）/ Epic Fight **20.14.17**
- modId `efperfectblock`　版本 **1.5.0**　产物 `build/libs/efperfectblock-1.5.0.jar`
- 判定全在服务端；客户端只多一个 **HUD 覆盖层**（由网络包驱动，不走聊天栏）

---

## 1. 判定口径

| 项 | 完美格挡 | 完美闪避 |
|---|---|---|
| **生效前提** | 玩家处于 **Epic Fight 战斗模式**（原版模式不判定） | 同左 |
| 窗口起点 | **进入防御姿态**的那一 tick：GUARD 槽容器激活 / 任意技能容器激活 / 动作状态把攻击判成 BLOCKED（三者任一，取上升沿） | **进入闪避姿态**的那一 tick：正在播放 `DodgeAnimation` / 动作状态把攻击判成 MISSED |
| 窗口长度 | 0.4 s = 8 tick（`perfect_block.windowSeconds`） | 0.4 s = 8 tick（`perfect_dodge.windowSeconds`） |
| 区间 | **半开区间** `0 <= 受击tick - 起点tick < window`（8 tick 覆盖第 0..7 tick） | 同左 |
| 触发条件 | `TakeDamageEvent.Attack` 最终 `isCanceled() && getResult() == BLOCKED`（**不管是哪个技能/动画挡的**） | 官方 `DODGE_SUCCESS_EVENT`，或「事件未被取消 + 当前处于闪避姿态」（直击路径） |
| 不触发 | 超窗、没挡下（正常受伤）、被其它机制取消但结果不是 BLOCKED、当前没有防御姿态 | 超窗、没在闪避姿态、翻滚动作已结束 |
| 去重 | **同一次姿态窗口只评价一次**（多段攻击/多个怪物不重复响） | 同左 |

判定精度 **1 tick（50 ms）**，闭区间保证窗口内的攻击不漏判。

> ⚠ 重要事实：Epic Fight 自己的闪避无敌窗口只有约 **5 tick**（`DodgeLocationIndicator` 存活 5 tick），
> 所以「成功闪避」这件事最晚只能在翻滚开始后约 6 tick 内被上报。默认 8 tick 的窗口实际上总能覆盖；
> 把 `perfect_dodge.windowSeconds` 调小（例如 0.1 s）才是「窗口外不触发」的可见场景 —— 自测用例就是这么构造的。

## 2. 复用了 Epic Fight 的哪些现成钩子

调研对象：`D:\mc\moddev\epicfight-src`（20.14.x 反编译源）+ `epic-fight-20.14.17-mc1.20.1-forge.jar`。
**零 Mixin、零状态改写**，只旁听官方结果。

### 2.1 完美格挡

| 需求 | 钩子 | 理由 |
|---|---|---|
| 格挡是否成功 | `TAKE_DAMAGE_EVENT_ATTACK`，**priority = -1** | 官方在 `ServerPlayerPatch#tryHurt` 派发；`GuardSkill`（priority 1）成功格挡时 `setCanceled(true)` + `setResult(BLOCKED)`。`PlayerEventListener#triggerEvents` 按 priority 降序执行且「被取消后只有 -1 还收得到」，0/1 读不到最终结果 |
| 格挡状态 | `getSkill(SkillSlots.GUARD).isActivated()` | 走容器而非 `instanceof GuardSkill`，同时覆盖 `ParryingSkill` / WOM `PerfectBulwark` 等子类 |
| 进入格挡时刻 | **自记**（无官方事件；`SKILL_CAST_EVENT` 在 `canUse` 里触发多次，不能当时刻用） | 每 tick 取上升沿 |
| 音效 | `ServerLevel#playSound(null, …)` | 与 EF 自己播 CLASH 同一条路径 |

### 2.2 完美闪避（本轮新增，源码核对结论）

- `DodgeAnimation` 构造时把 `EntityState.ATTACK_RESULT` 设成「有来源实体、非爆炸/魔法/穿甲/穿无敌、无 `BYPASS_DODGE` 标记 → MISSED」，
  所以**闪避动画期间玩家天然免伤**（不需要我们做任何无敌帧）。
- `DodgeAnimation#begin` 在服务端额外生成 `DodgeLocationIndicator`（覆盖玩家包围盒外扩 1 格，**只活 5 tick**）。
  攻击命中它时 `DodgeLocationIndicator#hurt` 调 `ServerPlayerPatch#onDodgeSuccess` → 触发 **`DODGE_SUCCESS_EVENT`**（`LogicalSide.SERVER`，不可取消）。
- 结论：官方只给「闪避**成功**」事件、**没有**「开始闪避」事件 → 起点仍需自记。
  判定「正在闪避」用**动作动画类型**：`patch.getAnimator().getPlayerFor(null).getAnimation().get() instanceof DodgeAnimation`
  （`EntityState` 没有独立 dodge 位，无敌帧只是一个 lambda，无法可靠识别）。

### 2.3 必须自己实现的部分（4 处）

1. 格挡 / 闪避的**起点 tick**（官方无事件）；
2. 窗口计时与判定 `PerfectBlockWindow.isWithinWindow(...)`（纯函数，可单测）；
3. 统一分发 + **公开事件**（`PerfectActionEvent`）；
4. 屏幕提示：服务端选文案 → 网络包 → 客户端 HUD 覆盖层。

### 2.4 兼容性

只读官方结果，不改任何 EF 字段/动画/伤害/体力；`GuardSkill` 的监听器被附属模组替换时（如 WOM `PerfectBulwarkSkill`），
只要仍走 `GuardSkill#dealEvent`（内部就是 `setCanceled + setResult(BLOCKED)`）本模组照样生效。
`guardfix`、`efm_extended`、`efr_patch` 等改格挡判断的模组不受影响。

### 2.5 通用姿态判定（1.2.0 起）

旧版只认「GUARD 槽激活」和「`DodgeAnimation`」两个起点，因此像武器被动 `LiechtenauerSkill`
（挂在 WEAPON_INNATE 槽，却在事件里 `setCanceled + setResult(BLOCKED)`）这类**不在 GUARD 槽的防御动作**
拿不到起点，永远触发不了完美格挡。现在改由 `PerfectStance` 统一追踪姿态，只看状态不看具体类型：

| 姿态来源 | 判定方式 | 覆盖的动作 |
|---|---|---|
| `GUARD_SLOT` | GUARD 槽容器 `isActivated()` | 默认格挡、招架、WOM 完美壁垒、盾牌格挡 |
| `ANY_SKILL` | 任意技能容器 `isActivated()` | 武器被动、第三方防御技能（容器激活型） |
| `STANCE_BLOCKED` | `EntityState.ATTACK_RESULT` 探针返回 BLOCKED | 任何把动作设成"能挡下"的动画 |
| `DODGE_ANIMATION` | 当前动作动画是 `DodgeAnimation` | 翻滚、起身翻滚、附属模组的闪避动画（继承型） |
| `STANCE_MISSED` | 探针返回 MISSED | 任何把动作设成"能闪开"的动画（不继承 `DodgeAnimation` 也算） |

探针是一次 `level.damageSources().mobAttack(player)`（带来源实体、非爆炸/魔法/穿甲/穿无敌，
正好满足 `DodgeAnimation` 判定器的前提），每 tick 对 `patch.getEntityState().attackResult(probe)` 求一次值。

**倒会不会被误判**：`KnockdownAnimation` 的 `ATTACK_RESULT` 也返回 BLOCKED，但倒地时的攻击根本不会被
`TAKE_DAMAGE_EVENT_ATTACK` 取消，所以「事件取消 + BLOCKED」这个触发条件把它排除在外（已实测验证）。
`InvincibleAnimation` 只在 `BYPASSES_INVULNERABILITY` 伤害时返回 BLOCKED，同样不会误判成格挡。

### 2.6 三套招架窗口统一为 0.4 s（1.4.0）

整合包里原本有三套互不相同的「完美格挡/招架」窗口，现在统一到 **8 tick（0.4 s）**：

| 实现 | 原来 | 现在 | 改法 |
|---|---|---|---|
| EpicFight 原版 `epicfight:parrying` | 8 tick | 8 tick | 不改：`data/epicfight/skill_parameters/parrying.json` 里 `parry_window` 本来就是 8，它天然是基准 |
| 本模组 `efperfectblock` | 8 tick | 8 tick | 配置 `perfect_block.windowSeconds`（默认已是 0.4） |
| EFN `efn:efn_parry` / `murasama_parry` | 6 tick（0.3 s） | **8 tick** | 内置数据包 `data/efn/skill_parameters/{efn_parry,murasama_parry}.json` 把 `parry_window` 改成 8（EF 的 `SkillManager` 从 datapack 加载技能参数） |
| WOM `wom:counter_attack`（反击） | 10 tick（0.5 s） | **8 tick** | Mixin `MixinCounterAttack` 改两个常量：arm 倒计时 `20 → 16`、判定阈值 `10 → 8` |

**WOM 的换算公式**（配置驱动，以后改窗口自动同步）：

```
updateContainer():  LAST_ACTIVE = WOM_PARRY_THRESHOLD(8) + window
lambda$onInitiate$9 / guard():  LAST_ACTIVE > 8 才算招架
→ 实际窗口 = (8 + window) - 8 = window
```

所以把 `perfect_block.windowSeconds` 改成 0.5 时，WOM 会自动变成 arm 18 / 窗口 10 tick，三套依旧一致。

**边界语义也统一了（半开区间）**：三套的"窗口 8 tick"都覆盖**第 0..7 tick 共 8 个 tick**：

| 实现 | 判定写法 | 8 tick 时覆盖 |
|---|---|---|
| 本模组 | `0 <= elapsed < window` | 0..7 |
| WOM | `LAST_ACTIVE > 8`，arm = 16 | 16..9（也是 8 个） |
| EFN | `timeSinceLastActive < parry_window` | 0..7 |

> 1.4.0 早期版本本模组用的是闭区间（0..8 共 9 tick），比另外两套多一个 tick；已改成半开区间与它们对齐。

**顺序保证**：`mods.toml` 里对 `wom` / `efn` 都声明了 `ordering="AFTER"`（非强制依赖），
保证本模组的数据包与 Mixin 在它们之后生效（数据包同 key 时后加载的覆盖先加载的）。

**1.4.1 / 1.4.2 / 1.5.0 变更**

- **1.4.1**：判定改成半开区间 `0 <= elapsed < window`，8 tick 只覆盖第 0..7 tick（1.4.0 早期是闭区间，多一个 tick）；
  纯逻辑自测从 38 项扩到 **40 项**，新增「本模组 / WOM 换算 / EFN 参数三套都是 8 tick」三条一致性断言。
- **1.4.2**：删掉启动时那段「读 `ModInfo.getMixins()` 确认 mods.toml 的 `[[mixins]]` 声明」的反射诊断——
  Forge 的 `ModInfo` 没有这个接口（那是 Fabric 的），每次启动都会打一条 `NoSuchMethodException`，
  看起来像 mixin 没生效。判定逻辑一行未动；确认注入看 `logs/debug.log` 里的
  `Mixing MixinCounterAttack from efperfectblock.mixins.json into reascer.wom.skill.guard.CounterAttack`。
- **1.5.0**：完美格挡**内置 WOM 反击**——判出完美格挡时直接播出 WOM 对应武器的 ADVANCED_GUARD 动画，
  不再要求玩家先点出 `wom:counter_attack`；同时把 WOM 技能树里的反击节点删掉（数据包覆盖），
  避免「已经内置了还在技能树里挂着」。详见 §2.7。

## 2.7 完美格挡内置 WOM 反击（1.5.0）

**问题**：WOM 的「反击」（`wom:counter_attack`）本身是 GUARD 槽技能，得先在技能树 / 技能书里拿到并装进 GUARD 槽，
招架成功才会播反击动画。想要「只要完美格挡就反击」，就绕不开「技能必须先有」这一层。

**做法**：`WomCounterIntegration` 在 `PerfectBlockApi.fire()` 里、完美格挡未被取消时，反射借 WOM 的 `CounterAttack`：

1. `Class.forName("reascer.wom.skill.guard.CounterAttack")`；
2. 用 `createCounterAttackBuilder()` + 构造器造一个**不注册**的实例（只用来查动画表）；
3. 反射调 `getGuardMotion(container, patch, itemCapability, BlockType.ADVANCED_GUARD)` 拿动画；
4. `LivingEntityPatch#playAnimationSynchronized(anim, 0.15f)` 播出去。

为什么用反射而不是编译依赖：WOM 没有 Maven 坐标，做成 `compileOnly` 会把构建环境绑死在某个 WOM 版本上；
而这里只需要 3 个符号，加上 `ModList.isLoaded("wom")` 前置后，没装 WOM 时整条链路惰性跳过。

**边界**：

- 玩家 GUARD 槽已经是 `wom:counter_attack` → 直接返回（它自己会播，避免同一刀播两次反击）。
- `getGuardMotion` 返回 null（武器没有 ADVANCED_GUARD 动作，如弓）→ 不播，保持原版格挡表现。
- **播放的是真攻击动画**：`SWEEPING_EDGE` / `GREATSWORD_DASH` 等都是 `AttackAnimation`，
  播放后会照常结算一记反击伤害与短位移。这是功能本意（「完美招架 → 反击」），但**不扣体力**，
  和 WOM 原版「扣 3 体力换一次招架反击」不同。体力、抗性/眩晕免疫、CLASH 音效都不复制。
- 调用点在内部判定路径 `PerfectBlockHandler#onAttackTaken`，不是 `PerfectBlockApi#fire`：
  第三方 mod 调 `triggerPerfectAction(PERFECT_BLOCK)` 只会拿到音效/HUD，不会凭空播一次攻击动画。
  外部把事件取消或 `setFeedbackEnabled(false)` 时，反击动画同样不播。
- 配置 `perfect_block.womCounterAttack`（默认 true）可把整条关掉。

**技能树节点**：`wom:counter_attack` 在 WOM 的 `data/wom/epicskills/entry/prodigy.json` 里是 4 点节点，
而且同时是 `manipulator` / `vengeful_parry` / `perfect_bulwark` 的父节点。1.5.0 用同路径数据包覆盖：

- 删掉反击节点本身；
- 三个下游改挂到各自的另一个前驱（`manipulator → dopamine`、`vengeful_parry → soul_protection`、
  `perfect_bulwark → buster_parade`），保证技能树其余部分还能正常解锁；
- 覆盖方向由已有的 `wom` `ordering="AFTER"` 保证：Forge 按 mod 加载顺序把 mod 资源包放进
  `PackRepository`，`FallbackResourceManager` 从栈顶（后加载的 mod）往回找，所以本模组的副本优先。
  不需要给 `epicskills` 加依赖（它只是这份 json 的读取者）。

> 技能书这一条本来就不需要动：`epicskills` 装着时，EF 的 `SetSkillFunction#apply` 第一行就是
> `if (ModList.get().isLoaded("epicskills")) return ItemStack.EMPTY;`，所有技能书掉落都被禁用。
> 这是技能树模组的既有行为，不是本模组做的；1.5.0 只是确认了这一点。

**实测**（dev 服 + dev 客户端，2026-11-22 13:28，修复后版本）：

```
[13:28:09.570] [CHAT] [efperfectblock] hold=true activated=true skill=epicfight:guard tick=768
[13:28:09.702] [efperfectblock] wom counter integration ready (skill=wom:counter_attack)
[13:28:09.712] [efperfectblock] wom counter played: player=Dev weapon=SWORD
[13:28:09.712] [efperfectblock] perfect block: player=Dev elapsed=1t stance=GUARD_SLOT
[13:28:09.712] [efperfectblock] tryHurt -> MISSED tick=770
```

`weapon=SWORD` 说明命中的是 WOM builder 里的 `addAdvancedGuardMotion(SWORD → Animations.SWEEPING_EDGE)`。
`wom counter played` 在 `perfect block` 之前，是因为调用点在 `onAttackTaken` 里紧跟 `fireInternal` 之后、
而 `perfect block` 那行日志在它后面才打。

**已知限制**：

1. WOM Mixin 依赖 `CounterAttack` 的 lambda 方法名 `lambda$onInitiate$9`（编译器生成）。
   WOM 换版本后如果这个名字变了，注入会失败——`injectors.defaultRequire = 1` 会让启动直接报错而不是静默失效，便于发现。
2. dev 环境必须把 WOM 放进 runtime classpath（`build.gradle` 已配 `runtimeOnly`），否则目标类不存在、Mixin 会被跳过（记一条 warn）。
3. 只装本模组、没装 EFN 时，服务端启动会有一条 `Skill efn:efn_parry doesn't exist in the registry` 警告——
   那是 EF 在读我们的覆盖文件但找不到对应技能，属于正常现象，不崩。
4. 统一只影响「时间窗口」，不改变各技能自己的动画/体力/惩罚逻辑（WOM 仍扣 3 体力、EFN 仍有抖刀惩罚）。
5. **1.5.0 反击动画的跳过条件偏宽**：玩家 GUARD 槽是 `wom:counter_attack`、但这次还没进入招架姿态
   （`LAST_ACTIVE` 没 arm / 处于不可用状态）时，WOM 自己不播，本模组因为「槽里是同一个技能实例」而跳过
   → 那一次完美格挡只有音效和 HUD。这是"避免同一刀播两次反击"的取舍；要改成精确判断得读 WOM 的
   `wom:parrying` 数据键（需要额外反射）。
6. `data/wom/epicskills/entry/prodigy.json` 是**整文件覆盖**：WOM 升级后如果新增了技能树节点，
   我们的副本里没有它们，需要按 §2.7 的脚本重新生成一次。
7. 老存档里已经点过 `wom:counter_attack` 的玩家：节点头被删后，如果在技能树里「重置」，
   已点技能会被清空且学不回来（功能已内置进完美格挡，影响可接受）。
8. `perfect_bulwark` 改挂 `buster_parade` 后，技能树里的连线会从 `back_and_forth` 的节点圆上穿过——
   纯视觉问题，不影响加载与解锁。

## 3. 客户端 / 服务端分工与提示范围

| 部分 | 位置 |
|---|---|
| 判定、去重、配置读取 | **服务端**（所有 EF 事件本身都是 SERVER 侧） |
| 「叮」音效 | **服务端**广播：`soundScope = "NEARBY"`（16 格内玩家，默认，与 EF 的 CLASH 一致）或 `"SELF"`（仅本人） |
| 屏幕中央提示 | 服务端发 `PerfectFeedbackPacket`（S→C）→ 客户端 `PerfectActionHud` 在 `RenderGuiEvent.Post` 画一行字并淡出 |

- HUD 文案默认走**语言 key**（`efperfectblock.hud.perfect_block` / `efperfectblock.hud.perfect_dodge`），由客户端按当前语言翻译，
  中文环境显示「完美格挡！/完美闪避！」，英文环境显示「PERFECT BLOCK!/PERFECT DODGE!」。
- 也可在配置里填**自定义文本**（留空则用语言 key）。
- 连续触发不叠加：客户端只保留最近一条，后一条覆盖前一条并重置计时，`fadeMilliseconds` 后淡出。

## 4. 配置（`config/efperfectblock-common.toml`）

```toml
# 根级：内置的「外部监听器」示例开关，用于自测事件 API
exampleListenerLog = false

[perfect_block]
    windowSeconds = 0.4      # 完美格挡窗口（秒）；0.4 = 8 tick；范围 0–5，0 关闭
    volume = 1.0             # 「叮」音量
    pitch = 1.7              # 音高，1.6–2.0 像"叮"
    soundScope = "NEARBY"    # NEARBY=附近玩家 / SELF=仅本人
    particles = false        # 额外撒几颗暴击粒子
    logPerfectBlock = false  # 每次完美动作打日志（自测用）
    debugCommands = false    # /efperfectblock debug ...（自测用）
    womCounterAttack = true  # 完美格挡时借 WOM 的反击动画（需要装 WOM，玩家自带该技能时跳过）

[perfect_dodge]
    windowSeconds = 0.4      # 完美闪避窗口（秒）
    playSound = false        # 完美闪避是否也播「叮」（默认只显示文字）
    soundPitch = 2.0         # 开启时的音高
    anyEvasiveAction = true  # true=任何让攻击变 MISSED 的动作都算闪避（默认）
                             # false=严格模式，只认 Epic Fight 自己的 DodgeAnimation

[hud]
    enabled = true               # 屏幕提示总开关
    perfectBlockText = ""        # 留空 = 用语言文件；填了就覆盖
    perfectDodgeText = ""        # 同上
    perfectBlockColor = "FFD54A" # 金色
    perfectDodgeColor = "6FD8FF" # 淡蓝
    fadeMilliseconds = 1600      # 显示总时长（含淡出），0 = 不显示
```

> 改完建议重启游戏/服务器：Forge 对 COMMON 配置的热重载不保证对 `defineInRange` 值即时生效（实测旧值仍在用）。
> 另：Java 17 在 Windows 上 `file.encoding` 仍是平台默认（GBK），**在 toml 里直接写中文会乱码**，所以默认文案放语言文件。

## 5. 公开 API（给其他模组）

### 5.1 监听事件

事件类：`com.hm.efperfectblock.PerfectActionEvent`，发布在 Forge 游戏总线（`MinecraftForge.EVENT_BUS`），**仅逻辑服务端**。

```java
@Mod.EventBusSubscriber(modid = "yourmod")   // 默认 bus = FORGE
public final class YourListener {
    @SubscribeEvent
    public static void onPerfectAction(PerfectActionEvent event) {
        ServerPlayer player = event.getPlayer();              // 触发者（服务端实体）
        PerfectActionType type = event.getType();             // PERFECT_BLOCK / PERFECT_DODGE
        int elapsed = event.getElapsedTicks();                // 从起手到成功经过的 tick
        int window = event.getWindowTicks();                  // 本次判定窗口（tick）
        DamageSource source = event.getDamageSource();        // 可能为 null

        if (type == PerfectActionType.PERFECT_DODGE && elapsed <= 3) {
            // 想换成自己的特效：只关掉默认音效/HUD，事件继续传播给其它监听器
            event.setFeedbackEnabled(false);
        }
        // 或者 event.setCanceled(true) —— 同样会拦掉默认反馈（事件是 @Cancelable）
    }
}
```

`getElapsedTicks()` / `getWindowTicks()` 可以用来做手感分级（例如 ≤3 tick 算「极限」）。

### 5.2 主动上报（调用）

```java
// 自己的武器/技能系统判定出一次完美动作后，交给本模组走同一套事件 + 反馈
PerfectBlockApi.triggerPerfectAction(serverPlayer, PerfectActionType.PERFECT_DODGE, 4, damageSource);
```

### 5.3 稳定性

`PerfectActionEvent` / `PerfectActionType` / `PerfectBlockApi` 在 1.x 内类名、包名、方法名不变；新增能力只以新方法追加。
本模组**不依赖**调用方，调用方可以用 `compileOnly` 依赖。

## 6. 构建

```powershell
$env:JAVA_HOME='D:\mc\moddev\jdk\jdk-17.0.20+8'   # 必须 JDK 17（Gradle 8.8 不认 PATH 上的 Java 24）
cd D:\mc\mod\PerfectBlock
.\gradlew.bat build
# 产物：build\libs\efperfectblock-1.4.2.jar
```

- Epic Fight 无 Maven 坐标：`libs/epic-fight-20.14.17-mc1.20.1-forge.jar` + `flatDir` + `fg.deobf` 就地 remap。
- `build.gradle` 的 run 配置必须保留（dev 环境专用）：
  ```groovy
  property 'mixin.env.remapRefMap', 'true'
  property 'mixin.env.refMapRemappingFile', "${projectDir}/build/createSrgToMcp/output.srg"
  ```

## 7. 安装 / 卸载

```powershell
Copy-Item 'D:\mc\mod\PerfectBlock\build\libs\efperfectblock-1.4.2.jar' `
          'D:\mc\史诗战斗\versions\测试\mods\' -Force
```

- 依赖：Epic Fight ≥ 20.14.0（`mods.toml` 已声明 `mandatory=true, ordering=AFTER`），无第三方库。
- 卸载：删掉该 jar 即可；模组不写存档数据，删除后世界不受影响。
- 客户端与服务端都装（单人游戏只装客户端）；只装服务端时判定照常，但没有 HUD 提示。

## 8. 自测步骤

### 8.1 纯逻辑（不开游戏）

```powershell
cd D:\mc\mod\PerfectBlock
& 'D:\mc\moddev\jdk\jdk-17.0.20+8\bin\javac.exe' -encoding UTF-8 -d out tools\WindowSelfTest.java src\main\java\com\hm\efperfectblock\PerfectBlockWindow.java
& 'D:\mc\moddev\jdk\jdk-17.0.20+8\bin\java.exe' '-Dfile.encoding=UTF-8' -cp out WindowSelfTest
# 期望：通过 38 项，失败 0 项
```

覆盖：格挡/闪避窗口两端边界、`window=0`、1 秒窗口、负值、闪避短窗口（0.1s 时第 3/4 tick 应落空）、
WOM arm 换算（窗口 8 → arm 16，且 arm-阈值 恒等于窗口）。

### 8.2 游戏内（精确复现窗口）

配置里把 `logPerfectBlock`、`debugCommands`、`exampleListenerLog` 设为 `true`，重启游戏。
进世界（**生存模式**，创造模式 `tryHurt` 会直接返回 MISSED）后：

```mcfunction
# 完美格挡（窗口 8 tick）
/gamemode survival
/item replace entity @s weapon.mainhand with minecraft:iron_sword
/efperfectblock debug mode
/efperfectblock debug hold 40 2        # 按住格挡 40 tick，并在第 2 tick 挨一次正面攻击
→ 期望：屏幕中央金色「PERFECT BLOCK!」；日志 perfect block elapsed=1t + [example listener] perfect_block

# 完美闪避（窗口 8 tick，默认配置）
/efperfectblock debug release
/efperfectblock debug dodge 2          # 播放官方闪避动画，并在第 2 tick 注入一次"闪避成功"
→ 期望：屏幕中央淡蓝「PERFECT DODGE!」；日志 [example listener] perfect_dodge elapsed<=2t

# 窗口外（把 perfect_dodge.windowSeconds 改成 0.1 = 2 tick 后重启再测）
/efperfectblock debug dodge 5          # 动画还在，但 elapsed=3 > 2
→ 期望：只有 dodge false->true 与 dodgeSuccess injected，没有 perfect dodge

# 未翻滚
/efperfectblock debug dodgestrike 2    # 不播动画，只注入"闪避成功"
→ 期望：没有 perfect dodge

# 闪避·直击路径（攻击直接结算到玩家，不经过 DodgeLocationIndicator）
/efperfectblock debug dodgehit 2
→ 期望：perfect dodge ... path=direct（姿态来源 STANCE_MISSED）

# 非 GUARD 槽的防御动作（第三方防御技能 + 姿态 BLOCKED）
/efperfectblock debug fakedefense      # 注册一个与 EF 武器被动 Liechtenauer 同款的防御监听器
/efperfectblock debug knockdown        # 倒地动画把动作状态设成 BLOCKED（姿态起点来源，不是 GUARD 槽）
/efperfectblock debug strike 2         # 窗口内挨一下
→ 期望：perfect block: player=... stance=STANCE_BLOCKED

# 倒地本身不会误判（不注册 fakedefense 时）
/efperfectblock debug knockdown
/efperfectblock debug strike 4
→ 期望：tryHurt -> BLOCKED，但**没有** perfect block（倒地只是动作状态，不是防御）

# 原版模式不参与判定
/efperfectblock debug vanilla       # 切到原版模式
/efperfectblock debug knockdown
/efperfectblock debug strike 2      # fakedefense 仍然会取消事件（说明防御判定还在），但没有姿态起点
→ 期望：没有 perfect block；日志也不再有 stance 变化
/efperfectblock debug mode          # 切回战斗模式后同样操作又能触发
```

> 命令速查：`mode` 切战斗模式；`hold <holdTicks> <strikeAfter>` 模拟按住格挡并定时攻击；
> `dodge <strikeAfter>` 播放官方闪避动画并定时注入闪避成功（indicator 路径）；
> `dodgehit <strikeAfter>` 播放闪避动画并把攻击直接结算到玩家身上（直击路径）；
> `dodgestrike [delay]` 只注入成功；`knockdown` 播放倒地动画；`fakedefense` 模拟第三方防御技能；
> `release` 松开；`strike [delay]` 直接调 `tryHurt`；`hit [delay]` 走原版 `hurt`。
> `hold` 会自动给 GUARD 槽装上官方 `epicfight:guard` 技能（原版默认只给 BASIC_ATTACK / KNOCKDOWN_WAKEUP）。

## 9. 实测记录（1.20.1 / Forge 47.4.20 dev server + client，2026-11-20，v1.3.0）

**模式对照（同一套操作，只改玩家模式）**

```
# Epic Fight 战斗模式
[23:02:47] stance defensive false->true [STANCE_BLOCKED] tick=200
[23:02:47] perfect block: player=Dev elapsed=1t stance=STANCE_BLOCKED   ← 触发
[23:02:47] tryHurt -> MISSED tick=201

# 原版模式（fakedefense 仍在，事件照样被取消）
[23:02:51] tryHurt -> MISSED tick=274                                   ← 防御判定还在
（没有 stance 变化、没有 perfect block）                                  ← 但不判定

# 切回 Epic Fight 战斗模式
[23:02:54] stance defensive false->true [STANCE_BLOCKED] tick=346
[23:02:54] perfect block: player=Dev elapsed=1t stance=STANCE_BLOCKED   ← 又触发
[23:02:54] tryHurt -> MISSED tick=347
```

**姿态来源与判定（通用姿态改造后）**

```
[22:52:18] scheduled task at tick=159 (now=157, delay=2)
[22:52:18] stance defensive false->true [GUARD_SLOT] evasive false->false [NONE] tick=158
[22:52:18] running scheduled task at tick=159 (scheduled 159)
[22:52:18] perfect block: player=Dev elapsed=1t stance=GUARD_SLOT          ← 默认格挡：触发
[22:52:18] tryHurt -> MISSED tick=159
[22:52:21] stance defensive false->false [NONE] evasive false->true [STANCE_MISSED] tick=221
[22:52:21] perfect dodge: player=Dev elapsed=1t source=STANCE_MISSED path=direct   ← 直击路径
[22:52:21] dodgeDirectHit -> MISSED tick=222
[22:52:24] stance defensive false->true [STANCE_BLOCKED] evasive false->false [NONE] tick=271
[22:52:25] tryHurt -> BLOCKED tick=298                                    ← 倒地：动作状态挡下，但无 perfect block
[22:57:56] stance defensive false->true [STANCE_BLOCKED] evasive false->false [NONE] tick=169
[22:57:56] perfect block: player=Dev elapsed=1t stance=STANCE_BLOCKED     ← 非 GUARD 槽的防御：触发
[22:57:56] tryHurt -> MISSED tick=170
```

**外部监听器（其他模组的视角）**
```
[example listener] perfect_block from Dev elapsed=1t window=8t source=mob
[example listener] perfect_dodge from Dev elapsed=1t window=8t source=mob
```

**客户端（HUD 包到达并按语言解析）**

```
[efperfectblock] hud shown: text='PERFECT BLOCK!' translatable=true color=#FFD54A duration=4000ms
[efperfectblock] hud shown: text='PERFECT DODGE!' translatable=true color=#6FD8FF duration=4000ms
```

画面证据：

- `run/screenshots/hud-perfect-block.png` —— 屏幕中央金色 `PERFECT BLOCK!`（同时聊天栏只有命令回执，证明不在聊天栏）
- `run/screenshots/hud-perfect-dodge.png` —— 屏幕中央淡蓝 `PERFECT DODGE!`（处于淡出中，半透明）

## 10. 已知限制

1. **只在 Epic Fight 战斗模式判定**：原版模式下姿态追踪被清空，两个判定都不触发，也不覆盖原版机制
   （原版盾牌、原版翻滚等）。这是需求边界，不是缺陷。
2. 判定精度 1 tick（起点取姿态上升沿）；闭区间保证窗口内不漏，但边界 ±1 tick。
2. **破防（GUARD_BREAK）也计入完美格挡**（`dealEvent` 同样 `setCanceled + BLOCKED`，伤害确实被挡下）。要排除需另读体力。
3. **同一次防御/闪避动作只评价一次**：多段攻击、被多个怪物围打、或者两条闪避路径同时命中，都只响一次。
   想做"每段伤害都判定"的话需要把去重键从「姿态起点」改成「受击 tick」。
4. `ANY_SKILL`（任意技能容器激活）只是兜底信号：某些被动技能的容器激活会被 EF 自己在下一 tick 重置，
   拿不到稳定窗口；这类动作主要靠 `STANCE_BLOCKED` / `DODGE_ANIMATION` 两条姿态信号兜住。
5. EF 的闪避无敌帧只有一个 indicator 的 5 tick，所以「成功闪避」天然只能发生在很短的窗口里；默认 8 tick 窗口几乎总能覆盖，
   想看到"超窗不触发"需要把 `perfect_dodge.windowSeconds` 调小。
6. HUD 文案默认走语言文件；**不要在 toml 里直接写中文**（服务端按平台编码读，会乱码）。
7. `fadeMilliseconds` 上限 60000（默认 1600），调大只是为了截图取证。
8. 开发环境（runClient/runServer）必须开 `mixin.env.remapRefMap`，否则 Epic Fight 的 mixin 全部注入失败、服务器崩在 `Getting synched entity data`；
   只影响 dev，装进整合包无此问题。
9. 探针自带的客户端截图在本机 dev 客户端上返回 0 字节，HUD 取证改用「窗口坐标 + GDI 截屏」。

## 11. 源码结构

```
src/main/java/com/hm/efperfectblock/
  PerfectBlockMod.java            入口：音效、配置、Forge 事件、网络通道注册
  PerfectBlockHandler.java        完美格挡：旁听 TAKE_DAMAGE_EVENT_ATTACK（priority=-1）+ 挂载全部监听器
  PerfectDodgeHandler.java        完美闪避：DODGE_SUCCESS_EVENT（indicator 路径）+ 事件旁听（直击路径）
  PerfectStance.java              通用姿态追踪：GUARD_SLOT / ANY_SKILL / STANCE_BLOCKED / DODGE_ANIMATION / STANCE_MISSED
  PerfectBlockWindow.java         纯逻辑：窗口判定 / 秒转 tick（可单测）
  PerfectBlockApi.java            公开 API：fire / triggerPerfectAction（先发事件，后做默认反馈）
  PerfectActionEvent.java         公开事件（@Cancelable，带 player/type/elapsed/window/damageSource）
  PerfectActionType.java          公开枚举 PERFECT_BLOCK / PERFECT_DODGE
  PerfectBlockFeedback.java       音效（附近/仅本人）+ 粒子
  PerfectBlockConfig.java         三组配置 + hudText/hudColor 解析
  PerfectBlockExampleListener.java 给外部模组的示例监听器（exampleListenerLog 控制）
  PerfectBlockDebugCommand.java   自测命令（默认关闭）
  mixin/MixinCounterAttack.java   把 WOM「反击」的 arm 20→16 / 阈值 10→8（窗口跟随本模组配置）
  WomCounterIntegration.java      完美格挡时反射借 WOM 的反击动画（不装 WOM 时惰性跳过）
  network/PerfectBlockNetwork.java SimpleChannel + S→C 发送
  network/PerfectFeedbackPacket.java 提示包（文本/key + 颜色 + 时长）
  client/PerfectActionHud.java    客户端 HUD 覆盖层（居中、淡出、不叠加）
src/main/resources/
  efperfectblock.mixins.json      只含 MixinCounterAttack；required=false（WOM 没装时跳过）
  data/efn/skill_parameters/{efn_parry,murasama_parry}.json  把 EFN 招架窗口改成 8
  data/wom/epicskills/entry/prodigy.json  删掉 WOM 技能树里的反击节点（技能已内置进完美格挡）
  assets/efperfectblock/lang/{zh_cn,en_us}.json   HUD 文案
tools/WindowSelfTest.java         38 项边界自测
```
