# TachiAddon 交接文档

> 最后更新：2026-11-19 17:10（本会话收尾）
> 写给下一个会话的接手者：先读 §1 与 §7，再按需查 §4/§5。

## 1. 工程位置与构建

| 项 | 值 |
|---|---|
| 工程目录 | `D:\我的世界\做mod\TachiAddon` |
| modId | `tachiaddon` |
| 目标环境 | MC 1.20.1 / Forge 47.4.20（实测包内 47.4.28，兼容） |
| 构建 | `cd D:\我的世界\做mod\TachiAddon && .\gradlew.bat build --offline --console=plain --no-daemon` |
| 产物 | `build\libs\tachiaddon-0.1.0.jar`（61565 字节，MD5 `056A463D0F4710EAC98A525ACFCC40E2`） |
| 部署 | 拷到 `D:\我的世界\史诗战斗\versions\测试\mods\`（旧版自动留 `.bak`） |
| 启测 | `python launch.py`（bundled python；`JAVA_HOME=D:\我的世界\moddev\jdk\jdk-17.0.20+8`） |
| 真机驱动脚本 | `_tools\mcwin.ps1`（截图/按键/鼠标/侧键，见 §8） |
| 证据截图 | `_tools\evidence\01..24`（每轮修复的真机验证图） |

⚠ **构建必须加 `--offline`**：ForgeGradle 的 `downloadMcpConfig` 会去 bmclapi（Cloudflare）重校验，
网络抖动时 Gradle 会十几分钟零 CPU 卡住；加 `--offline` 后 12~20 秒完成。

## 2. 依赖与整合包特性

`libs/`（flatDir + `fg.deobf`）：

- `epic-fight-20.14.17-mc1.20.1-forge.jar`
- `EpicFight-Resurrection-forge1.20.1-0.20.12.2.jar`（cdmoveset：强化太刀、LETHAL_SLICING）
- `epic-fight-invincible-lib-20.14.8.2-mc1.20.1-forge.jar`（连招树 ComboNode/ComboBasicAttack）

**整合包侧必须知道的三件事**（都会改变代码行为）：

1. **Nightfall**（`com.hm.efn`）mixin 覆写了无坚不摧的 `InputManager`：
   长按被改写（`pressedTime > 20 → 1`），侧键发不出连招包 → 本模组所有输入都自己接管。
2. `options.txt` 里 `epicfight.weapon_innate_skill = 鼠标左键`（与攻击同键），所以"长按左键放固有技"是原生习惯。
3. Epic Fight 的 `EntityState.MOVEMENT_LOCKED` 在 20.14.17 **没有任何消费者**（详见 §5.12）。

## 3. 当前架构

```
TachiWeaponCapabilities  复用 cdmoveset S_TACHI，仅把 innate 换成 tachiaddon:tachi_combo
TachiComboSkill          连招树构建 + FMLLoadCompleteEvent 绑动画；isSheathed(player) 按节点 id 判定
TachiComboAttack         连招技能子类：吞空包 + 自家通道禁止子类型回退
TachiInputHandler        客户端输入：侧键 KEY_2_3 通道、左键长按 KEY_3_4 通道
TachiKeyMappings         侧键 KeyMapping（默认 GLFW 3 = MC「鼠标按键4」，可在按键设置改）
SheathLock               纳刀锁操作：客户端换零输入 Input + 服务端锚点兜底
LethalSlicingChain       服务端把 LETHAL_SLICING start→once→twice 串起来（照抄 cdmoveset 判定）
TooltipGuard             ItemTooltipEvent(LOWEST)：tooltip 为空补物品名（防创造栏崩）
AddonAnimations + animations/{SheathAnimation, SheathIdleAnimation, BattoJutsuAnimation}
  BattoJutsuAnimation 现在继承 DashAttackAnimation：位移由动画 Root 轨迹驱动
  （COORD_SET_BEGIN=RAW_COORD），资源 = assets/tachiaddon/.../biped/battojutsu_dash.json
  （从 cdmoveset katana_sheath_dash 精简而来，只留 animation 数组，61KB→14KB）
SheathLock.exempt(player, ticks)：拔刀斩期间不钉锚点（否则 4 tick 的位移会被吃掉）
SheathChain             纳刀两段衔接：一次性收刀 SHEATH 播完 → reserve 循环待机 SHEATH_IDLE
BattoParry              拔刀斩格挡：普通 1.2× / 完美 1.5×（按动画时间分档）
BattoParryWindow        纯逻辑：时间分档 / 档位合并 / 秒→tick（tools/BattoParrySelfTest 34 条断言）
PerfectBlockBridge      到 efperfectblock 的反射桥：读它的 0.4s 窗口 + 听它的完美格挡事件
```

连招树结构（`TachiComboSkill`）：

```
root ──key1──> key1Gate ──(条件分发)──> auto1 → auto2 → auto3 → auto4 → auto1
                  └──> dash(SprintingCondition) / air(JumpCondition)
所有节点 ──KEY_2_3──> sheathed（纳刀）   sheathed ──KEY_2_3──> standUp（站起）
所有节点 ──KEY_3_4──> lethal（固有技）   sheathed ──KEY_1──> batto（拔刀斩）
```

按键：

| 输入 | 行为 |
|---|---|
| 左键短按 | 普攻四连（冲刺中＝冲刺斩，空中＝空中斩） |
| 左键按住 ≥0.5 秒 | 原版固有技 LETHAL_SLICING |
| 侧键（本模组 KeyMapping） | 纳刀待机 / 再次按下收刀（双向） |
| 纳刀时左键 | 拔刀斩（前冲约 5.4 格） |
| 纳刀时移动/跳跃/下蹲 | **完全无效**（Input 被替换成零输入实例） |

### 3.0 纳刀流程与「收刀 / 待机」的配对

按侧键纳刀不是"瞬间变成站姿"，而是两段：

```
任意动作 ──侧键──> SHEATH（收刀，0.5s，锁移动/转身/行动）
                        │ 播完（isEnd）→ 下一 tick 主动 playAnimationSynchronized
                        ▼
                   SHEATH_IDLE（循环纳刀待机，0.15s 过渡进）
                        │ 再按侧键
                        ▼
                   standUp = Animations.BIPED_IDLE（0.15s 过渡）
```

**资源配对是这次的关键结论**（按关节矩阵逐帧量化过）：

| 收刀 | 待机 | 末帧→首帧 平均差 / 最大差 | 结论 |
|---|---|---|---|
| `epicfight:uchigatana_scrap` | `epicfight:hold_uchigatana_sheath` | **0.0078 / 0.0740** | ✅ 同源，肉眼无跳变 |
| `epicfight:uchigatana_scrap` | `cdmoveset:hold_katana_sheath`（旧） | 0.5560 / 1.982 | ❌ 切换会跳 |
| `wom:katana_sheathe`(1.15s) | `wom:katana_sheathed_idle` | 0.1409 / 0.673 | 可用但收刀 1.15s 太长 |
| `efn:hf_murasama_sheath_in`(1.25s) | `efn:hf_murasama_idle_sheath` | 0.0000 / 0.0000 | 严格配对，但 1.25s 太长 |

所以 `SHEATH_IDLE` 的资源从 cdmoveset 换成了 EF 的 `biped/living/hold_uchigatana_sheath`
（2.667s 循环、带呼吸；data 里 priority=MIDDLE / masks arms），与收刀同为 EF 原厂。

**为什么纳刀待机必须留在「复合层」**（这条踩过两次，正反都试过）：
`sheath_idle` 的 data 写的是 `COMPOSITE_LAYER / MIDDLE` + `masks: ALL→arms`，只覆盖双臂，
腿交给 living motion —— EF 原厂 `hold_uchigatana_sheath` 就是这么设计的（边走边纳刀时上身保持）。
**不要为了"整身都由它决定"去删这份 data**：删掉后 `getLayerType()` 回落 `BASE_LAYER`，
而基座层每 tick 由 living motion 接管（`ClientAnimator.tick` 在基座动画结束后会
`playAnimation(livingMotion, 0)`），常驻姿态会被立刻顶掉 —— 实测就是"纳刀动作播完又回弹"。
结论：**常驻姿态 → 复合层；一次性动作 → 哪层都行**。

**不要用「读基座层」去判断复合层动画有没有生效**：`getAnimator().getPlayerFor(null)` 拿到的是基座层，
对 `COMPOSITE_LAYER` 的动画永远显示 `living/idle`。我为此加过的 `SheathClientProbe` 是假警报，已删除；
真要验就比画面（第三人称）或读 `getPlayer(accessor)`。

**为什么是「下一 tick 主动播」而不是 `reserveAnimation`**（第一版踩的坑）：
`reserveAnimation` 会按动画自己的 `layer/priority` 决定落到哪一层，并把动画压进那一层的
`nextAnimation`，**等那一层自己的动画播完**才消费。`sheath_idle` 的 data 声明的是
`COMPOSITE_LAYER / MIDDLE`（上半身遮罩层），而在收刀结束的同一 tick，**基座层**已经回落到
living motion —— 结果是服务端日志说"接上了"，客户端看到的却是持刀站姿（`BIPED_IDLE`）。
现在改成：结束回调只记任务，下一 tick 用 `playAnimationSynchronized(SHEATH_IDLE, 1.0)` 主动播，
和"技能切动画"走同一条路（立即播放 + 同步包），不依赖任何图层的 `nextAnimation` 消费时机。
配套加了客户端探针 `client/SheathClientProbe`：只在"逻辑纳刀但本地动画不是纳刀待机"时打一行 WARN。

过渡时间统一到 **0.15s**（= `StaticAnimation` 3 参构造器的默认值，也是 EF 自己的口径）；
`BATTOJUTSU` 仍是 0.05s —— 拔刀斩要"瞬间冲出"的速度感，不跟着放大。

### 3.1 拔刀斩格挡：两档判定（绑定动画时间，不看右键）

纳刀完成 → 按左键开始播拔刀斩，判定计时从**动画起手那一刻**开始：

```
0t ────────────── 8t（0.4s）──────────────── 动画结束（约 11~12t）
│      完美格挡 ×1.5        │         普通格挡 ×1.2          │
└──── 挡下即完美 ───────────┴──── 挡下只是普通 ─────────────┘
```

| 时间段 | 被正面、可挡的伤害命中时 | 倍率 | 反馈 |
|---|---|---|---|
| `0 <= elapsed < 8t` | 本模组取消伤害 → 报给 PerfectBlock 判完美 | **×1.5** | PB 的「叮」+「完美格挡！」HUD |
| `8t <= elapsed < 动画结束` | 本模组取消伤害 | **×1.2** | Epic Fight 的 CLASH 音效 |
| 动画已结束 / 背面 / 穿甲·穿无敌·爆炸·EF 不可格挡 | 不挡 | 不变 | 只打一行 `ignored` 日志 |

- **计时起点**：`BattoJutsuAnimation.begin()`（按左键 → 动画开始那一 tick）同时 `BattoParry.resetSession()` 清掉上一刀残留；
  elapsed 取自动画播放器的 `getElapsedTime()`，`< 0` 表示不在拔刀斩里（此时整段判定完全静默，普通挨打不受影响）。
- **完美窗口不写死**：`PerfectBlockBridge.windowTicks()` 反射读 efperfectblock 的 `perfect_block.windowSeconds`
  （实例 0.4 → 8 tick）；没装则回退 8。启动日志：`bridge ready, triggerPerfectAction + window = 8 ticks (source=config:8)`。
- **反馈为什么复用而不是自己画**：完美档调 `PerfectBlockApi.triggerPerfectAction(player, PERFECT_BLOCK, elapsed, source)` ——
  它内部发 `PerfectActionEvent`、播「叮」、发 HUD，和它自己判出来的完美格挡完全同一条链路（异世界生活的
  `PerfectBlockListener` 也照常能收到）。
- **为什么不会重复触发**：本模组在 `LivingAttackEvent`(HIGHEST) 就 `setCanceled(true)`，EF 的 `tryHurt` 不会跑，
  PerfectBlock 自己永远收不到这一击，所以「叮」与 HUD 只会出一次。完美档上报成功后**不再**播 CLASH。
- **没装 PerfectBlock 时**：完美档照时间判、倍率照给，但没有「叮」和 HUD —— 用 CLASH 高音（pitch 1.15）兜底，不静默。
- **只影响这一刀**：倍率在 `LivingHurtEvent`(LOWEST) 消费，要求攻击者是玩家本人且此刻仍在播 `BATTOJUTSU`，
  消费一次即清除，40 tick 过期兜底。普攻/固有技/冲刺斩不吃。
- **不再看右键**：上一版靠「玩家有原生格挡姿态就放手给 EF」触发完美档，实际手感变成必须举盾；
  现在两档只看时间点。Epic Fight 的原生格挡逻辑一行未改（它照旧处理其它动作）。

运行期日志（验收看这四行）：

```
[tachiaddon] batto PERFECT block at 3t (perfect window 8t) -> x1.5
[tachiaddon] batto NORMAL block at 9t (perfect window 8t) -> x1.2
[tachiaddon] batto parry PERFECT bonus applied: 6.00 -> 9.00 (x1.5)
[tachiaddon] batto parry ignored: elapsed=3t reason=unblockable source=mob     ← 或 reason=behind
```

> **为什么有的挨打什么都不打印**：`elapsed < 0` 表示玩家此刻不在播拔刀斩（普通挨打），这一支刻意静默。
> 只要看到 `batto X block` / `ignored` / `bonus applied` 三种行之一，就说明判定确实进了。

## 4. 修复历史（都已在真实整合包验证）

| # | 问题 | 根因 | 修法 |
|---|---|---|---|
| 1 | 创造栏按 Shift 崩溃 `IndexOutOfBounds Index:1 Size:0` | Shift = EF「查看武器固有技」，它清空 tooltip 再塞技能说明；连招技能无 translationKeys → 空列表 → 原版 `getTooltipFromContainerItem` 往 index 1 插页签名越界 | `addToolTipOnItem(...)` + `TooltipGuard` 兜底 |
| 2 | 史诗战斗模式左键无动画 | 树 root 没有 KEY_1，而 `ComboBasicAttack.onSkillCastEvent` 会取消 BASIC_ATTACK 施放 | `root.key1` → 分发节点（普攻/冲刺/空中） |
| 3 | 拔刀斩放不出来 | `updateContainer` 闲置超 `resetTime` 就把 currentNode 重置回 root | `.setResetTime(Integer.MAX_VALUE)` |
| 4 | 侧键纳刀发不出包 | Nightfall 覆写了 Invincible 输入层 | 自注册 KeyMapping + 自己发 `CPSkillRequest` |
| 5 | 侧键完全没反应 | `consumeClick()` 写在「左键状态」早退检查之后，不按左键时整 tick 提前 return | 轮询提到最前；不可用时也把点击吃掉 |
| 6 | 侧键只能进不能出 | `addChildToSubtree` 不进目标节点子树，`standUp` 无出口 | 显式补双向边 |
| 7 | 按一次侧键先打一刀 | ① `addChildToSubtree` 漏掉 `batto`/`lethal` 的纳刀边；② `executeOnServer` 在精确边为空时**回退到子类型**，`KEY_1_2` 的子类型 `KEY_1` 在 `batto` 上有边。实测：`press type=KEY_1_2 last=77 direct=null fallbackKEY1=68` | 显式节点数组补边 + 通道换 `KEY_2_3` + 覆写 `executeOnServer` 禁回退 |
| 8 | 纳刀时一移动就解除 | `MOVEMENT_LOCKED` 无消费者 | 锚点法（后被 #9 取代为主、降级为服务端兜底） |
| 9 | 纳刀时移动仍打断姿态（人不动、动画切走路） | EF 按**速度/输入**选走路动画（`commonAggressiveMobUpdateMotion`：速度²>0.08 → WALK），而 `aiStep` 里 `input.tick()` 每 tick 重算，清 `zza/xxa` 无效 | 纳刀时把 `LocalPlayer.input` 换成恒零 `Input` 实例，解除时换回 |
| 10 | 客户端锁时灵时不灵 | `isSheathed` 用 `==` 比较节点；客户端节点是从 feedback NBT 反序列化的另一实例 | 改比 `getId()` |
| 11 | 拔刀斩是"人一闪就没了"（瞬移） | 动画用的是 cdmoveset `katana_sheath_auto`（Root 只前移 0.6 格），位移靠 `begin()` 里 `teleportTo` 一帧跳 5 格 | 换 `katana_sheath_dash`（Root 前冲 4 格 / 0.19 秒）→ `DashAttackAnimation` + `COORD_SET_BEGIN=RAW_COORD` + `COORD_SET_TICK=null`，删 teleport；`begin()` 里给 `SheathLock` 打 12 tick 豁免（否则纳刀锚点会把位移钉回去）。真机实测两次：-137.900→-141.746、-141.746→-145.592，每次正好 4.0 格，且中途截图拍到 1.05 格处的中间位置 → 确属逐 tick 推进 |
| 12 | 拔刀斩的完美档要靠举右键（EF 原生格挡）才可能触发，实测手感变成「必须举盾」，且 0.4s 之后完全死区 | 完美档的判据挂在「玩家有原生防御姿态 → 本模组让路给 EF → 由 PerfectBlock 判」上，与「拔刀瞬间自带格挡」的定位冲突；窗口又只到 0.4s，动画剩下的 0.18s 不挡 | 两档改为纯时间分档：`0<=elapsed<8t` 完美 ×1.5、`8t~动画结束` 普通 ×1.2；完美档主动调 `PerfectBlockApi.triggerPerfectAction` 复用「叮 + HUD」，不再等右键 |

## 5. 已知坑（别再踩）

1. **动画绑定时序竞态**：`SkillBuildEvent` 时动画 accessor 可能为 null，必须等 `FMLLoadCompleteEvent` 再 `setAnimationProvider`。
2. **Nightfall 把长按改写成短按**：任何 `PressedTimeCondition` 在整合包里都不成立，长按必须自己计时。
3. **EF 原生固有技通道发空包**：`Skill.gatherArguments` 默认 null，父类直接 `args.readInt()` → BufferUnderflow；子类先校验 `readableBytes() >= 16`。
4. **合成鼠标事件收不到"松开"**（只来按下）；要按住/松开语义就用 `GLFW.glfwGetMouseButton` 读物理状态。
5. **开发客户端不能测 Epic Fight**：EF 的 mixin 在 dev 全 `InvalidInjectionException`，进世界就 `getStamina` NPE。只能开真实整合包。
6. **PowerShell 5.1 `Set-Content -Encoding UTF8` 写 BOM**，javac 报 `非法字符 '\ufeff'`；用 write 工具或 `UTF8Encoding($false)`。
7. **`gradlew build` 不加 `--offline` 会卡**（见 §1）。
8. **截图前必须 `SetForegroundWindow`**；点 GUI 用窗口客户区坐标。
9. **`KeyMapping.consumeClick()` 必须在所有早退之前轮询**；否则点击白丢（症状："按键完全没反应"），而长期不轮询又会攒点击一次性连放。
10. **`ComboNode.addChildToSubtree` 不进目标节点子树**（`this == child` 直接 return）。本工程已改成显式节点数组（`everyNode`），别改回去。
11. **`ComboBasicAttack.executeOnServer(container,type,...)` 会回退到子类型**：占位通道必须挑子类型不落任何边的（`KEY_2_3`/`KEY_3_4`），并覆写该方法只认精确边。
12. **`EntityState.MOVEMENT_LOCKED` 不锁位移也不锁动画选择**（全源码搜 `canMove()` 零命中）。
13. **"每 tick 清 `Input`"无效**：`LocalPlayer.aiStep()` 内部 `input.tick()` 每 tick 重算。
14. **锁操作 ≠ 锁位移**：只 `setPos` 钉住坐标会得到"人不动但姿态被打断"的诡异观感；动画/状态机看的是速度与输入。
15. **客户端 `ComboNode` 必须比 `getId()`**，不能用 `==`（feedback 包 NBT 反序列化出的是另一个实例）。
16. **验收姿态类改动**：纳刀站姿 vs 普通站姿在第三人称静帧里几乎一样，用「玩家区域像素差」+「F3 坐标」+「行为差异（纳刀时左键是前冲拔刀）」三重判定。
17. 整合包自带 EF 计算着色器的 `IllegalStateException: Already building!` 崩溃（`ItemInHandRenderer` 路径，11-18 的旧日志就有），与本模组无关；复现可关 `epicfight-client.toml` 的 `use_compute_shader`。
18. **`assets/**/animmodels/animations/**` 下残留的不用的动画 json 也会被 EF 的 datapack loader 扫到**：
    旧版 `biped/battojutsu.json`（含 armature/vertices 的完整结构）留在包里时日志会报
    `Datapack animation reading failed: No constructor information has provided: tachiaddon:biped/battojutsu`。
    换动画后要把旧资源一起删掉，否则每次启动都有这条 ERROR。
19. **拔刀斩的位移会被纳刀锚点吃掉**：`SheathLock` 每 tick 把坐标钉回锚点，而 `katana_sheath_dash`
    的位移集中在动画开头 4 个 tick。必须靠 `BattoJutsuAnimation.begin()` 里 `SheathLock.exempt(player, 12)`
    把锁让开，否则"冲不出去"或只冲 1 格。
20. **预览动画别指望 Blender 直接开 EF 的 json**：格式是私有的，用 `tools/efanim_lib.py` 还原；
    详见 `preview/README.md` 与 `docs/BATTO_DASH_ANIMATION.md`。
21. **不能等 PerfectBlock 的事件，必须主动上报**：本模组在 `LivingAttackEvent`(HIGHEST) 就取消了伤害，
    EF 的 `tryHurt` 不会跑，PerfectBlock 永远收不到这一击。完美档只能调
    `PerfectBlockApi.triggerPerfectAction(player, PERFECT_BLOCK, elapsed, source)` —— 它内部才发事件、播「叮」、发 HUD。
22. **上报成功就不要再播自己的音**：否则一次完美格挡响两声（PB 的「叮」+ CLASH），看起来像重复触发。
    只有对方没装/调用失败时才用 CLASH 高音兜底。
23. **完美窗口不要写死**：读 `PerfectBlockConfig.windowTicks()`（反射），实例里 0.4s → 8 tick；
    写死 8 会在对方改配置（例如 0.5s）后与它的判定错开。
24. **收刀动作与待机姿势必须同源配对**：跨模组混搭（EF 收刀 → cdmoveset 待机）末帧关节差 0.556，
    切换会肉眼可见地跳；判断办法是逐关节比末帧/首帧的 16 元素矩阵，同源那对只有 0.008。
25. **`layer` 决定"谁最终定型"，而且基座层归 living motion 管**：`getLayerType()` 找不到 data 里的
    `layer` 就回落 `BASE_LAYER`，而基座层每 tick 会被 living motion 重新播放 —— 把常驻姿态放基座层
    必被顶掉（实测"纳刀播完回弹"）。常驻姿态一律放 `COMPOSITE_LAYER` + `masks`，把腿留给 living motion。
    另外：`getPlayerFor(null)` 读的是基座层，别拿它判断复合层动画是否生效（会得到假警报）。
26. **`reserveAnimation` 不是"立刻播下一支"**：它按动画自己的 `layer/priority` 落层，并把动画压进该层的
    `nextAnimation`，要等**那一层**的动画结束才消费。收刀结束的同一 tick 基座层已经回落到 living motion，
    于是"服务端接上了、客户端看不见纳刀姿态"。要立刻播就用 `playAnimationSynchronized`（自带同步包）。
27. **连招节点只挂得下一支动画**：`sheathed` 节点从"直接挂待机"改成"挂收刀 + 结束后接待机"，
    否则收刀动作永远播不到 —— 这支 `SHEATH` 在改之前注册了两周，一次都没被播过。

## 6. 文件清单

```
src/main/java/com/hm/tachiaddon/
  Tachiaddon.java                  入口（注册 ITEMS / TABS）
  item/TachiItem.java, TachiItems.java        6 把强化太刀
  gameasset/AddonTabs.java         创造栏「太刀附属」
  gameasset/AddonAnimations.java   SHEATH / SHEATH_IDLE / BATTOJUTSU 注册
  gameasset/TachiComboSkill.java   连招树 + 动画绑定 + isSheathed / 节点 id 查询
  gameasset/TachiComboAttack.java  连招技能子类（空包防护 + 自家通道不回退）
  compat/TachiWeaponCapabilities.java         S_TACHI 复用 + innate 替换
  compat/TachiInputHandler.java    客户端输入（侧键 KEY_2_3、长按 KEY_3_4）
  compat/TachiKeyMappings.java     侧键 KeyMapping（RegisterKeyMappingsEvent）
  compat/SheathLock.java           纳刀锁操作（换 Input + 服务端锚点）
  compat/LethalSlicingChain.java   固有技三段串接（PlayerEventListener）
  compat/TooltipGuard.java         创造栏 tooltip 兜底
  animations/SheathAnimation.java, SheathIdleAnimation.java, BattoJutsuAnimation.java
```

运行期会出现的日志（正常，不是报错）：

```
[tachiaddon] combo skill built: ...
[tachiaddon] combo animations bound: auto1=true, lethal=true, sheathIdle=true, batto=true
[tachiaddon] combo input sent: KEY_2_3 / KEY_3_4     ← 每次侧键/长按一条，量很小，排障用
[tachiaddon] client input locked for sheath (was KeyboardInput)
[tachiaddon] sheath lock engaged at x / z (client=true|false)
[tachiaddon] combo channel ... has no edge from node N, ignored   ← ⚠ 出现这条＝连招树漏边，需要补边
```

## 7. 当前交付状态

- 源码与 jar 已同步：`build\libs` 与 `mods` 目录里的 `tachiaddon-0.1.0.jar` **hash 一致**（72839 字节 / md5 `bf4ff1a3…`，2026-11-24 重建）。
  上一版（61565 字节，只有一档 0.20s 招架）留在 `mods\tachiaddon-0.1.0.jar.bak-20261124`。
- `mods\tachiaddon-0.1.0.jar.bak` 是上一版（73815 字节，拔刀斩还是 teleport 版）。
- 反编译研究目录：`D:\我的世界\做mod\_efsrc\`（epicfight / cdmoveset / invincible / nightfall 全量源码）。
- 动画预览工具链：`tools/{efanim_lib,render_efanim,export_blend,make_preview,extract_anim}.py`，
  产物在 `preview/`（对比图 / 逐帧 / GIF / 可打开的 .blend）。
- 知识库条目（待审核）：`kb-20261119084142-0b3888`「纳刀三连坑…」、
  `kb-20261119093318-8147b4`「EF root motion 位移」、`kb-20261119165411-c72133`「EF 动画还原到 Blender」。

## 8. 真机验收怎么做

```powershell
# 1) 构建 + 部署
cd D:\我的世界\做mod\TachiAddon
$env:JAVA_HOME='D:\我的世界\moddev\jdk\jdk-17.0.20+8'
.\gradlew.bat build --offline --console=plain --no-daemon
Copy-Item "D:\我的世界\做mod\TachiAddon\build\libs\tachiaddon-0.1.0.jar" `
          "D:\我的世界\史诗战斗\versions\测试\mods\tachiaddon-0.1.0.jar.bak" -Force
Copy-Item "...\build\libs\tachiaddon-0.1.0.jar" "...\mods\tachiaddon-0.1.0.jar" -Force

# 2) 启动（约 100~115 秒到主菜单）
$py='D:\dsh-data\harness\dsh-runtimes\dsh-primary-runtime\dependencies\python\python.exe'
cd D:\我的世界\做mod; & $py launch.py

# 3) 驱动（脚本在工程 _tools，必须用 IEX 加载：执行策略禁止 dot-source）
$code = Get-Content "D:\我的世界\做mod\TachiAddon\_tools\mcwin.ps1" -Raw; Invoke-Expression $code
Click-Mc -X 427 -Y 235          # 单人游戏
Click-Mc -X 427 -Y 148; Click-Mc -X 427 -Y 148   # 双击世界
Click-Mc -X 267 -Y 396          # 进入选中的世界
Send-McKey "R"                  # 战斗模式（务必在世界加载完之后按，否则不生效）
Send-McKey "F5"; Send-McKey "F5" # 第三人称正面
Send-McKey "F3"                 # 坐标显示，验收关键
Press-McSide -Which 1           # 侧键（XBUTTON1 = MC「鼠标按键4」）
```

判据（缺一不可）：

- 侧键后日志出现 `combo input sent: KEY_2_3` + `client input locked for sheath`；
- 纳刀中按 W 1.5 秒：F3 坐标前后**完全一致**、姿态像素差 < 3；
- 站起后再按 W：坐标明显变化（Input 已还原）；
- 纳刀时左键：坐标前冲 **4 格**（不是 5 格），且**中途能拍到中间位置**（例：起点 -141.746 → 中途 -142.756 → 终点 -145.592）；
  日志出现 `sheath lock exempted for 12 ticks (battojutsu)`；长按左键：日志 `KEY_3_4` 且播放固有技；
- 创造栏搜索「强化铁太刀」+ Shift 悬停：显示说明且不崩。
- **完美格挡档（×1.5）**：纳刀 → 左键拔刀 → 让怪在起手 **8 tick 内**打到你（不按右键）→
  日志 `batto PERFECT block at Nt (perfect window 8t) -> x1.5`，屏幕中央出现「完美格挡！」并听到「叮」，
  这一刀结算 `batto parry PERFECT bonus applied ... (x1.5)`。
- **普通格挡档（×1.2）**：窗后在动画仍未结束时挨打（约第 8~11 tick）→
  日志 `batto NORMAL block at Nt ... -> x1.2`，只有 CLASH 音效、无 HUD，伤害 `(x1.2)`。
- **负例**：动画播完之后才挨打 → 没有 `batto * block` 行、伤害读数不变（该掉血就掉血）。
- **纳刀流程**：按侧键 → 先看到约 0.5 秒的收刀动作（不是瞬间变站姿）→ **平滑停在纳刀待机、不回弹**；
  日志依次出现 `sheath finished, sheath idle queued` → `sheath idle requested` →
  `sheath idle verify: animation=tachiaddon:biped/sheath_idle, end=false`；
  若出现 `client probe: sheathed but playing ...` 就是客户端没播上（把那一行的动画名发我）；收刀过程中按 W 应走不动（MOVEMENT_LOCKED），
  收完进入待机后同样走不动；再按侧键站起、左键拔刀斩、左键长按固有技都要照常。

## 9. 未验证 / 下一步

1. **固有技 once/twice 两段**（`LethalSlicingChain`）没有对着 ≥2 个敌群的场景实测，只验证了第一段+位移。
2. **纳刀只锁了"移动类输入"**：`Input` 替换让前进/跳跃/下蹲失效，但 E 背包、数字键、K 技能界面、Q 丢弃仍可用。
   Forge 1.20.1 的 `InputEvent.Key/MouseButton` **不可取消**，要连这些一起锁需要另做设计（如 `KeyMapping.releaseAll` 白名单方案），风险较高。
3. **锚点兜底会钉住击退/活塞/水流**（服务端行为）；若要放行击退，改成"只拦玩家自身输入造成的位移"。
4. 纳刀时被 `/tp` 到 8 格以外会重置锚点（刻意行为）。
5. 侧键默认绑 GLFW 3；若用户鼠标驱动把侧键发成 XBUTTON2/GLFW 4，需要到「按键设置 → 太刀附属」改绑。
6. **拔刀斩换成 `katana_sheath_dash` 后只验证了位移**（两次各 4.0 格、有中间帧），
   判定有没有真的打中实体**没测**：`defaultPhases` 用的是 `ColliderPreset.BATTOJUTSU`
   （3.0×0.4×1.5 OBB，挂在 `Tool_R` 上），下次进游戏对着怪或盔甲架测一次。
7. 刀光 `data/battojutsu_dash.json` 的时间窗（0.05~0.42 s）是估的，没对着画面核过；
   若刀光偏早/偏晚，改这个文件的两个数值即可，不用动代码。
8. **拔刀斩格挡两档的实机数值未测**（2026-11-24）：目前只验证到「构建通过 + `BattoParrySelfTest` 34 条断言全绿 +
   启动日志 `bridge ready, triggerPerfectAction + window = 8 ticks (source=config:8)`」。
   `x1.2` / `x1.5` 的实际读数、以及「完美档的叮 + HUD 只出一次」需要人工进世界按 §8 的判据跑一遍。
9. **完美档的反馈依赖 efperfectblock**：不装对方时按时间照样判完美、倍率照给，但没有「叮」和 HUD，
   只有 CLASH 高音兜底（`PerfectBlockBridge.install()` 会打一条 INFO 说明）。
