# 交接文档 · 异世界生活（Isekai Life）v0.2.0

> **最后更新**：2026-11-21 20:05（Asia/Shanghai）
> **交接给**：下一个会话
> **给谁看**：接手这个工程的 AI 会话或人。假设你对本项目零上下文，本文档自洽。

---

## 0. 一句话现状

Forge 1.20.1 模组「异世界生活」**0.5.24 已开发，构建通过、715 条断言全绿
（25 数学 + 37 职业目录 + 200 技能树 + 453 刺客），职业选择 / 技能树 / 血魔之怒 / 遗忘 /
刺客七天赋 / 死兆 / boss 处决动画都在真机或日志侧验收过，jar 已产出**。

**0.5.24（2026-11-21）**：第七天赋「极限切割」——显形状态下勉强打一次半额处决，
动作开始后 0.7 秒内招架成功升为全额、0.4 秒内完美招架额外进入隐身；学灾兆群袭时动画结束后改投飞刀。
完美招架复用「完美格挡组」的公开事件，处决动作复用 boss 那套「只播玩家侧」的动画（见 §㉒）。
**0.5.25**：补上触发键——「鼠标侧键4 + 右键」组合键（客户端取消这次右键 + 发 `ExtremeSlashPacket`，
服务端在背后 3 格内选目标）；显形普通右键恢复纯交互，协议 9 → 10。
**0.5.26**：极限切割节点移到死兆/灾兆之后（列 5，前置「死兆 或 灾兆」二选一），
并去掉「必须站背后 3 格内」的限制——组合键后直接用准星锥形选目标、播放处决动画再做招架判定。
**0.5.27**：测试实例日志体检（7 次全 HALF）确认 EF 处决动画锁死格挡/闪避，
招架信号改为「窗口内被攻击」（0.4 秒内完美 / 0.7 秒内招架成功）；姿态探针与完美格挡组事件降级为加分信号。
**0.5.23（2026-11-21）**：删掉会误报的「需要影子形态」提示（成功处决破影 + 双派发）。**0.5.22**：右键没反应时给出可解释提示（站位不对）。**0.5.21**：灾兆群袭的投掷动作改用真实存在的 `THROW_SKILL` / `BIPED_JAVELIN_THROW`（上一版候选项在重生里不存在，导致「没有动作」）。
**0.5.20**：**瞬影杀的击杀分支改走 CombatEvolution 的「背刺」入口**
（`tryAssassinate`：背刺专用动画组 + 它自己算站位/朝向 + 命中帧伤害），右键处决仍走
`entityForceExecute`，其余不变。
**0.5.19**：处决动画改走 CombatEvolution 通道；mixin 拦它自己的右键处决/背刺。
**0.5.18**：mixin 拦「史诗战斗：重生」自己的右键处决（它不检查 `isCanceled()`）。
**0.5.17**：灾兆群袭下本流派所有处决都换飞刀（含 boss）；飞刀改成看得见。
**0.5.16**：覆盖排队中的瞬影杀处决；第三方自己触发的处决不动。
**0.5.15**：瞬影杀击杀接飞刀、冷却「目标真死才清零」；宠物 / 队友 / 村民 / 动物不再挨打。
**0.5.14**：刺客第六天赋「灾兆群袭」（与死兆互斥）。
**0.5.13**：侧键4+左键 与 Epic Fight 冲刺攻击键位重合 → 非隐身放行冲刺攻击、隐身才走瞬影杀。
**0.5.12**：死兆增伤确认生效；boss 处决也播玩家侧处决动画（0.5.17 起被灾兆群袭覆盖）。

历史内容：0.5.x 陆续加了影子形态（侧键）、暗影天性、瞬影杀、暗影斗篷、死兆、技能点卷轴；
0.3.0 是刺客开放（护甲 20%、影子形态隐身、背后右键处决、boss 改为攻击力 3 倍伤害）；
0.2.0 是职业选择 + 技能树 + 血魔之怒 + 遗忘。

⚠ 处决的实现在 0.4.3 之后**整段换过**：Epic Fight 本体没有处决系统，现在普通生物的处决交给
附属模组「史诗战斗：重生」（`cdmoveset`）的 `Execute#executeTarget`；任何文档里说
「播 EF 的 `BLADE_RUSH_EXECUTE_BIPED`」都是过时描述（见 ⛔ 段与 §⑲）。

0.2.0 的内容：界面恒中文；五张职业卡 → 各自技能树；狂战士 6 节点两个并列根（无惧痛苦 / 血魔之怒互斥）；
技能遗忘（级联 + 退点 + 两段式确认）。

**唯一没做的**：把它丢进三模组整合包（史诗战斗 / 新生魔艺 / 匠魂）做实机数值验证。见第 6 节。

> **2026-11-21 新增 `docs/ef/`（史诗战斗体系索引）**：做职业内容前先看 `docs/ef/README.md` 的一页速查表；
> 本体 API → `01-core-api.md`，42 技能全表 → `02-builtin-skills.md`，34 个附属 mod 的钩子 → `03-addons.md`，
> 狂战士手册 → `04-berserker.md`。换整合包后重跑 `tools/scan_ef_jars.ps1`，改完文档跑 `tools/verify_ef_docs.ps1` 自检。
>
> **2026-11-21 技能界面可拖动 + 血魔流派第一天赋**：
> - 技能树改成「固定视口 + 平移」：`SkillTreeViewport`（纯数学，22 条 `VIEWPORTCHECK` 断言）+ `SkillTreeScreen` 的鼠标分流。
>   树区拖动 / 滚轮 / Home / 方向键；**只有内容超出视口时才显示边框与提示**（现在两个职业都装得下，拖不动是正常的，
>   拖动时会闪一行「整棵树已全部可见」解释）。
> - **面板 526×228 比默认 GUI 427×240 宽**，左右各被裁约 49px（截图 `run/screenshots/mcdev-1795269565110.png` 可证）：
>   新增「拖标题栏移动整个面板」+ `PANEL_MIN_VISIBLE` clamp。树的视口拖动解决「内容变多」，标题栏拖动解决「面板被裁」。
> - 新增狂战士节点 `blood_compensation`「鲜血代偿」（血魔之怒 → 吸血随已损失生命上浮，满血 ×1.0 / 半血 ×1.5 / 残血 ×2.0）。
>   实测日志：`[blood-demon] effective=5.904 ratio=0.5 compensation=1.375 healed=4.059`（三者相乘精确吻合）。
> - ⚠ 拖拽/滚轮**无法用探针注入**（`mcdev_*` 只有单击），这两项只能真人验证；数值类改动请开 `debugLog=true` 看日志，别用手算血量。
>   另：`mcdev_click` 收的是 **GUI 坐标**（不是截图像素），窗口 854×480 / 缩放 2 时要自己除以 2 —— 0.5.29 踩过一次。
>
> **2026-11-21 0.5.29 血魔流 3 天赋 + 狂战士树重排**：
> - 新增 `crimson_afterimage`「猩红残影」：满血吸血时**溢出治疗量转血盾**，上限 = 最大生命 30%；
>   用原版 `absorption` 承载（受伤先扣盾、客户端自动画金色心、重登不保留）。
>   实测：`healed=2.952 → shieldGain=2.952 → absorption=2.952`；连打三次 `5.904 → +0.096 → 6.0`（正好 30%）。
> - 布局重排（用户要求「两条流派平行不交错」）：血魔流整排下移到 **row 3**
>   （`血魔之怒(0,3) → 鲜血代偿(1,3) → 猩红残影(2,3)`），承伤流仍在 row 0-2。
>   原来 `血魔之怒(0,2) → 鲜血代偿(1,1)` 那条线斜穿血之淬炼/铁皮之间，看着像两棵树缠在一起。
> - 代价：row 3 在视口（下边界 200）之外 → **狂战士树现在必须纵拖**。
>   补了「学了血魔流就初始滚到底」的 `init` 逻辑，否则血魔玩家打开界面看到的是承伤流。
> - 断言：SKILLCHECK 226 → **248**，VIEWPORTCHECK 22 → **25**（新增「狂战士树需要纵拖」的回归哨兵）。
>
> **2026-11-21 0.5.30 血之狂宴（血魔流第四格）**：
> - 新节点 `blood_feast`，坐标 **(3,3)**，前置 `crimson_afterimage`，血魔流整排仍在 row 3（4 列，横向装得下、只需纵拖）。
> - 数值（用户选的 A 档）：**10 秒 / 5 格 / 每秒 2 点魔法伤害 / 回血 = 实际伤害 × 50% × 鲜血代偿倍率 / 冷却 60 秒 / 无消耗**。
>   回血**不自己算**：伤害走 `hurt()` 触发 `LivingDamageEvent`，由既有 `BerserkerHandler.grantRecovery` 统一结算，
>   所以自动吃鲜血代偿与猩红残影的溢出转盾。
> - 触发：V 键（狂战士学狂宴走狂宴、其余走暗影斗篷，客户端按「血誓 + 已学」分流，服务端复合校验）。
>   另加 `/isekai berserker`（状态）与 `/isekai berserker feast`（施放）——**探针注入不了按键，验收只能靠命令**。
> - 特效：脚下旋转法阵（`RenderLevelStageEvent` 画 quad，`ticks × 1.5°`）、上升 `DustParticleOptions` 粒子（20/s）、
>   踏入者到法阵中心的红线（`RenderType.lines`，3 条垂直微偏加粗）。判据全部来自 `ModEffects.BLOOD_FEAST` 效果本身，零同步包。
> - 贴图：**多模态生图**（法阵 1024×1024）→ 黑底转 alpha + 圆形裁切 → `textures/particle/blood_feast_circle.png`（512×512）；
>   技能图标由同一张缩到 32×32。生成脚本 `tools/gen_blood_feast_texture.py`（含预览）。
> - ⚠ 两个必须记住的坑：
>   ① `player.damageSources().magic()` 的 `getEntity()` 是 **null** → `LivingDamageEvent` 里认不出攻击者，
>      血魔之怒吸血与猩红残影**全都不触发**（日志里一条 `[blood-demon]` 都没有）。改成 `indirectMagic(player, player)`。
>   ② 目标 `invulnerableTime` 是 20 tick，与我们 20 tick 的结算间隔正好撞车，`hurt()` 走「只补差额」把 2 点削成 1 点。
>      结算前 `target.invulnerableTime = 0` 才稳定打满。
> - 实测：`cast duration=200t interval=20t radius=5.0 dmg=2.0` → 10 次 `settle damage=2.0` →
>   `[blood-demon] healed=1.0 shieldGain=1.0` → 血盾逐秒 1.0→…→**6.0 封顶**（20 × 30%）。
> - 断言：SKILLCHECK 248 → **273**，VIEWPORTCHECK 25（狂战士树改成 4 列 4 行，仍只纵拖）。
>
> **2026-11-21 0.5.31 血线视觉改造（只改渲染，逻辑与数值零改动）**：
> - 把 `RenderType.lines()`（GL 线宽固定 1px，加粗不了）换成**自绘 billboard 条带**：
>   沿二次贝塞尔采样 28 段，每段用「切线 × 视点方向」算屏幕横向偏移，两侧扩半宽连成四边形，
>   用 `RenderType.lightning()`（POSITION_COLOR + additive，不需要 uv/normal）画。
> - **弧线**：控制点 = 落点沿「法阵中心 → 落点」方向外推 `BULGE=2.8` 格、再上抬 `LIFT=1.7` 格 →
>   末段向外鼓再折回来扎进法阵，不再是直线插进去。
> - **落点**：从「玩家脚下中心」改成「法阵上朝向目标的符文节点」（`半径 5.0 × 0.78 ≈ 3.9` 格），
>   多目标各按自己方向取节点。
> - **血液感**：线宽 0.075 → 0.16 格（越靠近法阵越粗），并沿曲线每秒撒 2×目标数 个 dust 粒子、
>   速度朝落点 → 观感是「血被抽进法阵」。
> - ⚠ 视角局限（实测踩到）：**施法者第一人称俯视时，曲线的外鼓会被透视压扁**，截图里不明显；
>   要看清楚得切第三人称（F5）或用旁观视角。这不是实现问题，调 `BULGE/LIFT` 也只影响幅度。
> - 断言不变（273 / 25 等全绿），`[blood-feast] settle` 日志与改造前逐字一致（targets×2 点/秒、血盾仍封顶 6.0）。
>
> **2026-11-21 0.5.32 血线改粒子流 + 补 buff 图标**：
> - 带状几何整段删除（`renderRibbon` / `quad` / `ribbonWidth` / `RIBBON_*` 常量），血线改由
>   `onClientTick` 里的**纯粒子流**承担：每目标每 tick 20 个 `DustParticleOptions(1.0, 0.12, 0.12, scale 1.0)`，
>   沿贝塞尔随机取点、速度 0.05~0.09 格/tick 朝落点（+0.010 上抬抵消重力）。
>   `BULGE=2.8 / LIFT=1.7 / landingPoint(符文节点)` 三个形状参数保留（决定粒子沿哪条曲线分布）。
> - **补了 buff 图标**：`assets/isekai_life/textures/mob_effect/blood_feast.png`（**18×18**，不是 32×32——
>   1.20.1 的 `textures/mob_effect/*` 由 HUD 按 18×18 绘制）。缺这张图就会画紫黑 missing texture。
>   生成脚本 `tools/gen_blood_feast_effect_icon.py`（暗红圆底 + 双层法阵环 + 中心点）。
> - 验收环境坑：`runClient` 用 `-WindowStyle Hidden` 启动时窗口失焦，MC 会持续弹 `PauseScreen`，
>   截图全是暂停菜单。`/gamerule pauseOnLostFocus false` **不够**（界面仍会弹），必须用 Win32
>   `ShowWindow(SW_RESTORE) + SetForegroundWindow` 把窗口拉到前台。
> - 断言不变（273 / 25 等全绿），`settle` 日志仍是 `targets=2 damage=4.0`。
>
> **2026-11-21 0.5.33 血液沸腾（血魔流第五格）**：
> - 新节点 `blood_boiling`，坐标 **(4,3)**，前置 `blood_feast`；G 键施放（`ClientKeys.BLOOD_BOILING`），
>   `/isekai berserker boil` 同入口。
> - 机制：30 秒内**所有吸血不回血、不加盾**，等量转**真实伤害**打给「该次吸血对应的目标」。
>   转换写在 `BerserkerHandler#grantRecovery`（吸血唯一入口，血之狂宴也走它），所以覆盖全部来源。
> - **口径：按原始吸血量**（未受生命上限钳制的 heal），不是实际回复量——否则满血时技能空转。
> - 真实伤害用 `target.setHealth(health - dmg)` 而不是 `hurt()`：后者会被护甲/抗性/无敌帧逐层削，
>   达不到「不受减免」；setHealth 后 MC 在实体 tick 里正常判定死亡。配 `hurtTime=10` 给红闪。
> - 冷却 60 秒且**从状态结束才开始**：`cast` 里不写冷却戳，改为每 tick 检测「上一 tick 有状态、这一 tick 没有」时启动。
> - 效果图标 `textures/mob_effect/blood_boiling.png`（18×18）+ 技能图标 `textures/gui/skill_blood_boiling.png`（32×32）。
> - **新增断言**：`mob_effect/*` 四个效果图标的存在性与 18×18 尺寸（防「加了效果忘配图标 → 紫黑格」）。
> - 实测：`heal=4.1328 → trueDamage=4.1328 → 僵尸 20.0→15.8672`，玩家血量 **12.0 纹丝不动**；
>   `状态结束 → 冷却开始 now=9353 readyAt=10553 (+1200t)`，7 秒后查询「剩余冷却 53s」。
> - 断言：SKILLCHECK 273 → **301**（10 节点 + 沸腾数值 + 4 个效果图标 ×2）。

### 本会话速查（0.5.12 → 0.5.23，全部细节在 §㉑）

| 问题 | 结论 | 详见 |
|---|---|---|
| 灾兆群袭的处决链路 | `AssassinRules.executionRoute(learned)`：学了 → 本流派**所有**处决（右键 / 瞬影杀击杀 / 排队处决）都投飞刀，**含 boss** | §㉑ 0.5.14–0.5.17 |
| 飞刀外观 | 渲染投掷时复制的那份匕首 `ItemStack`，**不需要映射表** | §㉑ |
| 飞刀看不见 | 速度 0.55 格/tick + 每 tick 尾迹 + 命中特效；日志 `[render] 首次渲染灾兆飞刀` 是诊断点 | §㉑ 0.5.17 |
| 右键「处决动画」是谁播的 | 两个第三方都自己监听右键：重生 `Execute#onRightClickEntity`（不检查 `isCanceled`）、CombatEvolution `tryAssassinate/tryExecute`（走自己的包）。都已 mixin 拦，条件是「学了灾兆群袭」 | §㉑ 0.5.18 / 0.5.19 |
| 处决动画走谁 | 右键 → CombatEvolution `entityForceExecute(a,t,false)`；瞬影杀击杀 → 它自带的背刺 `tryAssassinate`；boss → 只借 `DAGGER_TYPE` 动画 + 我们自己算攻击力 ×3 | §㉑ 0.5.19 / 0.5.20 |
| 瞬影杀冷却 | 「目标真死才清零」（`BLINK_KILL_WATCH` + 20 tick 验证窗口），不再预判刷新 | §㉑ 0.5.15 |
| 友善单位 | 宠物 / 队友 / 村民 / 动物不挨打；三条路径共用 `AssassinHandler#isFriendlyTarget` | §㉑ 0.5.15 |
| 右键没反应 | 处决需要影子形态；「需要影子形态」提示会因「破影 + 双派发」100% 误报，已删除，只留「需要站背后」那条 | §㉑ 0.5.22 / 0.5.23 |
| 投掷动作 | `CorruptAnimations.THROW_SKILL` → `THROW_SKILL2` → `Animations.BIPED_JAVELIN_THROW` → 原版挥臂 | §㉑ 0.5.21 |
| 极限切割 | 显形右键 = 半额处决（10 秒冷却）；0.7 秒内招架 = 全额，0.4 秒内完美 = 全额 + 隐身；完美判定吃 PerfectBlock 事件、0.4–0.7 用 EF 姿态探针；复用 boss 动画入口，不新建动画 | §㉒ 0.5.24 |

**构建依赖（都是 `compileOnly`，换整合包版本要改 `build.gradle` 里这两行路径）**：

- `resurrectionJar` → `D:/mc/史诗战斗/versions/测试/mods/EpicFight-Resurrection-forge1.20.1-0.20.12.2.jar`
- `combatEvolutionJar` → `D:/mc/史诗战斗/versions/测试/mods/CombatEvolution-2.3.6-Forge-1.20.1.jar`

**尚未真机确认的项**（下个会话第一件事）：

1. `THROW_SKILL` 投掷动作的实际观感（是否像「扔飞刀」而不是「投标枪」）；
2. CombatEvolution 处决动画在普通怪上的表现（日志 `[assassin] 处决已交给 CombatEvolution … ok=true`）；
3. 背刺失败（目标已锁定玩家）时的退回路径（日志应出现 `瞬影杀处决已排入下一 tick`）；
4. boss 只播动画、**不掉血**（日志 `[combatevolution] 只播处决动画（不伤害）… played=true` + `boss hit … damage=`）；
5. 两个 mixin 的注入确认（启动日志搜 `Mixing …ResurrectionExecuteMixin` 与 `Mixing …CombatEvolutionAssassinateMixin`）。

---

## 1. 工程在哪里

| 位置 | 说明 | 状态 |
|---|---|---|
| `D:\mc\mod\异世界生活` | **主工程（以后在这里改代码）** | 2026-11-20 13:55 实测：build exit 0、selfCheck 299/299、职业界面 + 技能树 + 血魔之怒 + 遗忘真机验收通过 |
| `C:\Users\黑猫时辰\mcstudio\mod-202611191712` | 工坊原工程 | 保留，**已落后主工程**（缺职业选择界面与技能树）；`build/game-shots/` 是上一批 46 张截图 |
| ~~`D:\我的世界\做mod\异世界生活`~~ | 旧路径 | **已不存在**（整盘迁到 `D:\mc`），文档若再提这个路径请改掉 |

两份源码内容曾一致，现在只有主工程是最新的。**改代码请改 `D:\mc\mod\异世界生活`**；工坊工具（`mcstudio_*`）看的是旧路径，跑之前先确认它指向哪。

---

## 2. 马上能跑的命令

```powershell
cd 'D:\mc\mod\异世界生活'
$env:JAVA_HOME = 'D:\mc\moddev\jdk\jdk-17.0.20+8'   # 必须显式设：gradlew.bat 优先读 JAVA_HOME

.\gradlew.bat build        # 产出 build\libs\isekai_life-0.2.0.jar（~92 KB）
.\gradlew.bat selfCheck    # 三组断言共 159 条，退出码 = 失败条数
```

已验证输出：

```
BUILD SUCCESSFUL in 11s
SELFCHECK OK: 25 条断言全部通过
CLASSCHECK OK: 37 条断言，0 条失败
SKILLCHECK OK: 170 条断言，0 条失败` + `ASSASSINCHECK OK: 67 条断言，0 条失败
```

**不要用 `gradlew test`**——原因见第 5 节 ①。

---

## 3. 已完成什么

用户拍板的设计全部落地，0.2.0 在其上加了「职业选择 + 技能树」：

| 项 | 用户选择 | 实现 |
|---|---|---|
| 触发 | **技能点解锁 → 点后常驻被动永久生效** | 新玩家 1 血誓点；`/isekai oath sign berserker` 或右键「异世界手账」刻印 |
| 换算 | **1 护甲 = 2 点额外血量，无硬上限** | `floor(护甲) × 2`；`generic.armor` 本身封顶 30 → 实际最多 60 池 |
| 形态 | **独立池** | 先扣池、池空才扣心；不碰 `max_health` |
| 回填 | **严格只补池，溢出丢弃** | 等额回填，单次 ≤ 池上限 20% |
| 范围 | **可玩闭环** | 命令树 + 手账物品 + 职业选择 + 技能树 + HUD + 调试命令 |
| 界面语言（0.2） | **恒中文** | `zh_cn.json` 与 `en_us.json` 的文案都写中文，英文客户端也显示中文 |
| 技能树（0.2） | **树状 + 互斥分支 + 有限点数** | 狂战士 6 节点；技能点初始 3；两个并列根（无惧痛苦 / 血魔之怒）互斥，根下两支也互斥 |
| 血魔之怒（0.2） | **护甲效率 40% + 伤害 50% 转生命** | 常量在 `SkillEffects`（`0.40` / `0.50`）；护甲用 `MULTIPLY_TOTAL = -0.60` 落地；吸血走 `LivingDamageEvent` + `heal` |
| 技能遗忘（0.2） | **可忘、退点、级联、忘完可改选** | `SkillTreeRules.forgetPlan` 只沿前置连线递归；`SkillTreeData.forgetNodes` 按实际移除累加退点；`SkillTreeHandler.requestForget` 是唯一入口 |

### 功能清单

- 护甲压制：`generic.armor` 上一条 `MULTIPLY_TOTAL = -1` 的 **transient** 修饰器，装备一件不动
- 承伤：`LivingDamageEvent` 拦最终伤害，池子先吃、剩余交还原版 `setHealth`
- 回填：超杀钳制（按实际掉血）+ 单次上限 + 溢出丢弃
- HUD：快捷栏上方暗红池条 + `当前 / 上限` 数字
- 命令：`/isekai state|oath|points|debug pool`（后两者 OP 2）
- 物品：`isekai_life:isekai_ledger`「异世界手账」，右键开刻印界面
- 配置：`config/isekai_life-common.toml`，8 个可调项

---

## 4. 数值依据（不要重新推导，直接用）

1.20.1 真实护甲公式：`有效护甲 g = clamp(armor - damage/(2+toughness/4), armor*0.2, 20)`，减伤 `g/25`。

20 甲 0 韧性时：

| 来袭伤害 | 有效护甲 g | 20 血等效承伤 |
|---|---|---|
| 6（小怪） | 17 | **62.5** |
| 20 | 10 | 33.3 |
| 45（重击） | 4（被 `armor*0.2` 托底） | **23.8** |

选 1:2（20 甲 → 40 池 → 总血 60）的结果：小怪档 62.5 → 60（≈打平，被围会掉血），重击档 23.8 → 60（+152%）。**这是「拿小怪硬度换 Boss 硬度」的横向交换，是这个职业存在的理由。**

若有人再提「1:4 才保本」——那是把护甲当线性公式算出来的错结论，`selfCheck` 里 `exchangeRateIsHorizontalSwap` 一条就是用来钉死它的。

---

## 5. 六个硬事实（重新试错会浪费几小时）

### ① `gradlew test` 在这个工程跑不了——用 `selfCheck`

工程路径含中文。Gradle 8.8 在 Windows 上启动 Test worker 时抛：

```
ClassNotFoundException: worker.org.gradle.process.internal.worker.GradleWorkerMain
```

已验证是 Gradle 自身缺陷：清空继承的 `JAVA_TOOL_OPTIONS` 后仍复现，而 `compileJava` / `jar` / `reobfJar` 全部正常，`mcstudio_test mode=unit` 也一样失败。

所以断言写成零依赖 main：`src/test/java/.../BerserkerMathChecks.java`（`run()` 返回失败数）+ `SelfCheck.java`（入口），由 `gradlew selfCheck`（`JavaExec`）直跑。**断言一条没少（25 条），只是换了执行器。**

### ② `gradle.properties` 里的中文路径必须 `\u` 转义

.properties 按 ISO-8859-1 解析，裸中文会被解成乱码，构建在 0 编译就失败：

```
Value 'D:/æçä¸ç/...' given for org.gradle.java.home Gradle property is invalid
```

当前写法（正确，别「美化」它）：`org.gradle.java.home=D:/\u6211\u7684\u4e16\u754c/moddev/jdk/jdk-17.0.20+8`

### ③ 1.20.1 伤害事件的确切位置（`javap` 实证，别再猜）

```
actuallyHurt(source, amount):
  amount = ForgeHooks.onLivingHurt(...)            // LivingHurtEvent：护甲减免【之前】
  if (amount <= 0) return;
  amount = getDamageAfterArmorAbsorb(...)          // 护甲减免
  amount = getDamageAfterMagicAbsorb(...)          // 保护附魔减免（EPF）
  ...吸收心（金苹果）结算，得到 remaining...
  amount = ForgeHooks.onLivingDamage(...)          // LivingDamageEvent：全部减免【之后】
  if (amount != 0) { setHealth(getHealth() - amount); }
```

- 池子必须拦 `LivingDamageEvent`（`EventPriority.LOWEST`）。拦在 `LivingHurtEvent` 会拿到护甲/附魔减免前的原始伤害，戴保护 IV 的玩家会觉得「开了技能掉得比不开还快」。
- `LivingDamageEvent` 的入参**已扣过吸收心**，所以实际掉血 = `min(event.getAmount(), target.getHealth())`，不要再加 absorption。

### ④ 护甲采样不能读最终值

技能生效时 `getAttributeValue(ARMOR)` 恒为 0。必须复刻 `AttributeInstance#calculateValue()` 并跳过自己那条修饰器（`BerserkerAttributes#armorWithoutSelf`）。

⚠ `MULTIPLY_BASE` 是**各自基于加法后的值累加**，不是连乘（20 甲两条 +0.1 = 24，不是 24.2）。

### ⑤ 1.20.1 的几张 API 脸（照新版写必编译失败）

| 写法 | 1.20.1 真实情况 |
|---|---|
| `InteractionResult use(...)` | ❌ 应为 `InteractionResultHolder<ItemStack> use(...)` |
| `DeferredRegister.Items` | ❌ 不存在（后续版本才加），用 `DeferredRegister.create(ForgeRegistries.ITEMS, id)` |
| `DeferredItem<T>` | ❌ 不存在，用 `RegistryObject<T>` |
| `RegisterGuiOverlaysEvent#registerAbove(ResourceLocation, String, IGuiOverlay)` | ✅ 第二个参数是 **String** |
| `DistExecutor.unsafeRunWhenOn` | ✅ 在 `fmlcore-*.jar` 里，主 forge jar 里查不到 |

### ⑥ 客户端 Screen 不会自动刷新

服务端状态变了（刻印成功），`BloodOathScreen` 不会重新 `init()`。按钮会一直停在「Sign」，玩家以为没生效又点一次。**必须在 `tick()` 里同步 UI 状态。**

### ⑦ 环境迁移：JDK、assets、探针 jar 全在 `D:\mc` 下（2026-11-20 实测）

盘上目录从 `D:\我的世界\...` 整体搬到了 `D:\mc\...`，三处遗留全部踩过一遍：

| 症状 | 真实原因 | 修法 |
|---|---|---|
| `ERROR: JAVA_HOME is set to an invalid directory` | 系统 `JAVA_HOME` 仍指 `D:\我的世界\moddev\jdk\...`；`gradlew.bat` **先看 JAVA_HOME**，`gradle.properties` 里的 `org.gradle.java.home` 只是第二道 | 每次开新 shell 先 `$env:JAVA_HOME='D:\mc\moddev\jdk\jdk-17.0.20+8'`；`gradle.properties` 已改成同一路径 |
| `downloadAssets FAILED / NoSuchFileException: C:\Users\黑猫时辰\.gradle\caches\forge_gradle\assets` | 那个目录是指向 `D:\我的世界\史诗战斗\assets` 的 **junction（断链）**，目标已搬到 `D:\mc\史诗战斗\assets` | `cmd /c rmdir <link>` 后 `cmd /c mklink /J <link> D:\mc\史诗战斗\assets`（rmdir 只删链接，不会动目标） |
| `mcdev_prepare` 报 probe 未就绪、tail 是 JAVA_HOME 无效 | 工具进程继承的是系统 `JAVA_HOME`，改当前 shell 无效 | 自己 `gradlew runClient` 起客户端（探针 jar 放 `run/mods`），再用 `mcdev_status/screenshot/scenario` 走 39002 端口 |

**探针 jar**：`D:\mc\moddev\forge-1.20.1-47.4.20\run\mods\mcdev_probe-0.1.0-dev.jar`
（复制到本工程 `run/mods/` 即可，`mcdev_install_probe` 一条命令搞定）。

⚠ **别同时开两个客户端**：两个 JVM 抢 `run/` 存档与 39002 端口时，探针连的是旧的那个，
截图和状态全是旧代码——本轮为此白跑了两轮。杀进程要按命令行匹配
`forge.enableGameTest|BootstrapLauncher`，只匹配 `net.minecraft.client.main.Main` 是杀不到的。

### ⑧ 技能树时代的两条硬规矩（0.2.0）

**① 「能不能学」的判定，客户端与服务端必须喂同一份输入。**

真机踩到的原样症状：没刻印狂战士时打开它的技能树，界面显示节点「可学」、按钮亮着，
点下去毫无反应。原因是 `SkillTreeScreen` 用「界面上选中的职业」判定，而服务端用「玩家实际刻印的血誓」判定；
拒绝提示走 actionBar，正好被 400×228 的面板盖住——玩家看到的就是「点了没反应」。

修法：客户端 `stateOf` 也读 `ClientBerserkerData.getOath()`，详情区对 `WRONG_JOB` 明写「需要先刻印「X」」。
**任何「能不能做」的判定，两边必须同一份输入，否则会静默分裂。**

**② 「技能点」有两套，别混。**

| 字段 | 用途 | 初始值 | 命令 |
|---|---|---|---|
| `isekai:points` | **血誓点**：刻印职业 | 1 | `/isekai points set` |
| `isekai:tree_points` | **技能点**：技能树 | 3 | `/isekai skill points set` |

NBT 键分别是 `isekai:points` 与 `isekai:tree_points`；已学节点在 `isekai:skills`（字符串列表），
迁移标记 `isekai:tree_migrated`。技能树字段由 `SkillTreeData` 自己用 `contains` 判断初始化，
不依赖 `PlayerData.SCHEMA_VERSION`——**不要用 `getInt` 的默认值判初始化**，点数花光后是 0，与「没有字段」分不开。

**③ 根节点是效果开关。**

`BerserkerHandler.isSkillActive(player) = 刻印狂战士 && 学过 unbreakable`。
所有「效果是否生效」的判断（吸收、回填、护甲压制、reconcile）都必须走它，不要再单独比对 `BloodOath`。

**④ 形态是三元的，不是布尔（血魔之怒加入后）。**

`BerserkerHandler.modeOf(player)` 返回：

| 形态 | 护甲修饰器（MULTIPLY_TOTAL） | 池子 | 伤害去向 |
|---|---|---|---|
| `NONE` | 无（摘掉） | 0 | 原版 |
| `ARMOR_TO_POOL`（无惧痛苦） | `-1.00`（护甲归零） | 维护池 | 等额回填池 |
| `BLOOD_DEMON`（血魔之怒） | `-0.60`（护甲 ×0.40） | 恒为 0 | 实际掉血的 50% 用 `heal` 回血 |

⚠ 别再用 `isSkillActive` 判「技能是否生效」：它在血魔之怒下是 `false`，那只表示「换血形态生效」。
护甲修饰器挂/摘的唯一依据是 `SkillEffects.armorEfficiency(learned)`，三种形态分别是 `1.0 / 0.0 / 0.40`。

⚠ 两个根在同一个互斥组 `berserker_root`；脏存档（两个都学）由 `SkillTreeRules.normalise` 按枚举顺序
稳定落到换血形态——不能出现「两套效果同时开」。

### ⑩·旧 0.3.0 的处决守卫与半透明尝试（两条路线都已废弃，留作踩坑记录）

> ⚠ 本节是 0.3.0 → 0.3.1 的中间态。**半透明盔甲方案在正式实例无效**（方法映射对不上），
> 已改为「隐身时整层不画」；**位置守卫**还在，但处决默认不再播 EF 动画，它只在
> `AssassinRules.EXECUTION_USE_EF_ANIMATION = true` 时才需要。结论以 §⑩ 与 §⑪ 为准。

**① EF 处决动画会挪人。** `BLADE_RUSH_EXECUTE_BIPED` 是 `GrapplingAttackAnimation`（抓取位移动画），
单独播放时它的 root motion 会直接作用到玩家身上（实测表现是被抬到高空）。修复是「位置守卫」：
处决前记 `Vec3 before`，播放后超 `EXECUTION_POSITION_TOLERANCE=0.05` 就 `teleportTo(before)` + 清速度，
日志写 `before/after/efAnimation/resurrection` 四个字段用于 A/B 对照。伤害照常施加。

**② 隐身盔甲渲染用 mixin，别用 setShaderColor。** 后者会污染同帧所有实体。
mixin 打 `HumanoidArmorLayer#renderModel` 两个点：RenderType 换 `entityTranslucentCull`、
`renderToBuffer` 的顶点色换成染色 + alpha（常量在 `AssassinRenderConstants`：0.35 / 0.62,0.68,0.85 / 20 tick）。

**③ 两个 mixin 的坑（都实测踩过）**

- handler 方法**不能是 static**：`renderModel` 是实例方法，`@Redirect`/`@ModifyArgs` 的处理器会报
  `'static' modifier of handler method does not match target`；
- **不要用 `@ModifyArgs`**：它会生成 `org.spongepowered.asm.synthetic.args.Args$1`，dev 环境的 mixin runtime
  没有这个包，加载渲染器时 `NoClassDefFoundError` 直接把客户端打崩。用 `@Redirect` 包住 `renderToBuffer`
  自己传参，效果一样且没有合成类。
- 另外：ForgeGradle 6 的 `mixin {}` 扩展需要 `org.spongepowered.mixin` 插件（0.7.38），
  并在 `settings.gradle` 加 `repo.spongepowered.org` 仓库；`mods.toml` 里加 `[[mixins]] config="${mod_id}.mixins.json"`。

**④ 本轮未完成**：EF 环境的三组 A/B 与「处决不传送」的真机截图（原因见 README 6.9 ④）。

### ⑨ 遗忘：级联沿前置连线，退点按实际移除（0.2.0+）

- 计划在 `SkillTreeRules.forgetPlan(node, learned)`：从该节点沿 `requiredId` 递归子/孙，**只收已学过的**，
  返回 `nodes` 与 `refund`；
- **不误伤**：并列根「血魔之怒」与任何节点都没有连线关系，永远不进别人的级联；互斥兄弟本来就不可能同时学；
- 退点在 `SkillTreeData.forgetNodes`：只退还「真的从已学集合里 remove 成功」的节点——计划里混进没学过的不会白送点数；
- 忘完必须 `BerserkerHandler.reapplySkills`：形态可能从 `ARMOR_TO_POOL` / `BLOOD_DEMON` 掉回 `NONE`，
  护甲修饰器、池上限、回填系数都要当场还原（`reconcile` 的 `NONE` 分支已处理）；
- 客户端只发节点 id；级联与退点全部服务端重算，界面那行「将遗忘 N 个、退还 M 点」只是预估。

**界面同态（对 ⑧ 的补充）**：互斥冲突与「缺前置」在界面上**完全同态**——
`SkillTreeRules.displayState` 把它们都归到 `LOCKED`，`SkillTreeScreen` 不再给互斥画红框；
理由写在详情区说明行（「与已选分支「X」互斥」）。颜色区分玩家在混战里读不出来，文字能。

### ⑩ 处决把玩家传送到高空：根因在 EF 的 `GrapplingAttackAnimation#begin`（0.3.1）

0.3.0 的处决 = 「播 EF 的 `BLADE_RUSH_EXECUTE_BIPED` + 自己施加致命伤害」。真机症状：
处决瞬间玩家被瞬移到高空/远处，怪物照常死亡。

**根因（`D:\mc\moddev\epicfight-src` 源码实证，不是猜）**：

```java
// GrapplingAttackAnimation#begin（epic-fight-20.14.17）
Keyframe[] grapplingAnimCoord = entitypatch.getAnimator().getVariables()
        .getOrDefaultSharedVariable(ActionAnimation.ACTION_ANIMATION_COORD).getKeyframes();
entitypatch.getOriginal().setPos(grapplingAnimCoord[grapplingAnimCoord.length - 1]
        .transform().translation());        // ← 把「坐标表末帧」当成世界坐标直接 setPos
```

- `ACTION_ANIMATION_COORD` 是 `LivingEntityPatch` 构造时 `putDefaultSharedVariable` 建的空表，
  之后被**上一次动作动画**就地 `readFrom` 改写（`ActionAnimation` 第 94/315 行拿的是同一个对象引用），
  而 key 声明为 `mutable = false` —— 外部只能就地改写、不能 put。
- 于是只要玩家在 EF 里做过一次动作，这张表里就留着那次的坐标末帧；处决时它被当世界坐标 `setPos`，
  人就被扔出去，而伤害是我们自己打的，所以「怪物正常死亡」。
- 这个动画本来是 Blade Rush 技能的第二段（`BLADE_RUSH_TRY → BLADE_RUSH_EXECUTE_BIPED`），
  单独播它时没有任何人给它准备坐标表。

**修法（双层，缺一层都会复发）**：

1. `EpicFightBridge#neutraliseRootMotion`：播之前把同一张共享表 `readFrom` 成
   「两帧都等于玩家当前位置」→ `begin()` 的 `setPos` 退化成原地。
   **清表失败就不播动画**（降级为直接处决）——绝不带着残留坐标去 setPos。
2. `AssassinHandler#guardExecutionAnchor`：`COORD_UPDATE_TIME = (0.0, 0.5)` 一过，
   EF 会切回 `RAW_COORD`，root motion 重新接管位移；所以每 tick 比对锚点，
   偏差 > 0.30 格才 `teleportTo` 回锚点（不做每 tick 无条件 teleport，会橡皮筋），
   `EXECUTION_GUARD_TICKS = 35`（1.75 秒 > 动画 1.5 秒）后自动摘锚点。
3. 顺手修掉「一次右键派发两次 `PlayerInteractEvent.EntityInteract`」（原日志每处处决打印两行、差 1ms，
   动画双播 + 伤害双打）：`AssassinRules.isDuplicateExecution` 吞掉 8 tick 内的重复派发。

验收：`gradlew selfCheck` → `ASSASSINCHECK OK: 100 条断言`；真机步骤见 6.4。

### ⑪ 影子形态：隐身搬到鼠标侧键（0.4.0）

**为什么改**：潜行同时背了「隐身」「移速」「处决触发」三件事，真机上直接变成两个抱怨——
蹲着走位就隐身、蹲着右键几乎必触发处决（潜行是走位常态，右键又是交易/喂食/开箱的通用动作）。
拆开之后，隐身与处决都变成明确的主动动作。

| 项 | 0.3.1 | 0.4.0 |
|---|---|---|
| 隐身触发 | 潜行（Shift） | **鼠标侧键**切换「影子形态」 |
| 处决触发 | 潜行 + 背后右键 | **影子形态开着** + 背后右键 |
| 潜行 | 隐身 + 移速 | 只剩移速 +50%（不再参与隐身判定） |
| 处决表现 | EF 跃起处决动画（无保护） | **EF 跃起动画 + 位移限幅盒子**（0.4.1：用户要求保留观感，见下） |

**数据与链路**：

- 开关存 `PlayerData.NBT_SHADOW`（`isekai:shadow`，schema 2→3，老档补默认 `false`）；
- 客户端键位 `client/ClientKeys.SHADOW_TOGGLE`（`InputConstants.Type.MOUSE` + `GLFW_MOUSE_BUTTON_4`），
  在 `ClientForgeEvents#onClientTick` 里用 `consumeClick()` 取出 → 发 `ToggleShadowPacket`；
- 服务端唯一入口 `AssassinHandler#toggleShadowForm`：校验「刻印刺客 + 学过节点」后取反，
  隐身效果交给下一 tick 的 `onPlayerTick` 统一施加（**开关是意图，隐身是推导值**，
  这样「被发现一次」只解除隐身、不会把开关也关掉）；
- 命令兜底：`/isekai assassin shadow`（取反）/ `shadow on` / `shadow off`，给没侧键或改绑冲突的人用。

**⚠ 为什么用 `consumeClick()` 而不是 `InputEvent.MouseButton`**：前者走原版 `InputHandler`
的按键队列，和「玩家自己改键」是同一条路径；手写鼠标事件要自己判 GUI/焦点，还容易跟原版抢事件。

**✅ dev 实测**（`docs/shots/70-shadow-on-sidekey.png` / `71-shadow-off-sidekey.png`）：
侧键按下 → `影子形态：是 / 隐身：是 / 潜行：否`；再按 → `影子形态：否 / 隐身：否`，人物立刻显形。

**✅ 0.4.1：EF 处决动画回来了，但套了「位移盒子」**

用户要求保留 EF 观感。两层保护同时生效：

1. **播前压坐标表**（`EpicFightBridge#neutraliseRootMotion`）——这才是「传送到高空」的真正根因：
   `GrapplingAttackAnimation#begin` 拿 `ACTION_ANIMATION_COORD` 的末帧当**世界坐标**做绝对 `setPos`，
   那张表会残留「上一次动作动画」的坐标。**与是否潜行无关**，所以「隐身搬到侧键」并不能消除它。
2. **播后每 tick 钳进盒子**（`AssassinRules.clampExecutionOffset`）：
   横向 ≤ `EXECUTION_MAX_HORIZONTAL = 1.6` 格、抬升 ≤ `EXECUTION_MAX_ASCENT = 1.2` 格、
   下沉 ≤ `EXECUTION_MAX_DESCENT = 2.0` 格。盒子内**完全不干预**（让动画自己走），
   越界才 teleport 回边界——这样姿态和位置对得上，不会再现「站在原地做空中动作」。

⚠ 别再退回「锁死原位」：那正是 0.4.0 被真机否掉的做法。要绝对不动就把 `EXECUTION_USE_EF_ANIMATION` 关掉。

**🔁 0.4.3：处决动画回退 + 补齐 EF 缺的那一步**

真机连续两版都看不到玩家侧处决动作（`efAnimation=true`、root motion 也确实推了 1.5 秒，但眼睛看不到）。
翻 `GrapplingTryAnimation#end` 找到原因：EF 的处决是**两段链**，不是「播一个动画」——

```java
entitypatch.reserveAnimation(this.grapplingAttackAnimation);   // 排队播 EXECUTE
entitypatch.setGrapplingTarget(hitEntity);                     // ← 关键：告诉动画「抓的是谁」
hitEntityPatch.playAnimationSynchronized(this.grapplingHitAnimation, 0.0F);   // 目标播被处决动作
```

我们前几版只调了 EXECUTE，**从没设过 `grapplingTarget`**。于是 `begin()` 的 setPos 只能拿残留坐标表，
tick 阶段的 `MoveCoordFunctions.ATTACHED` 也因为没目标而退化回 `MODEL_COORD` —— 姿态和位移都失去参照。

0.4.3 的处理：

- **默认回退**：`EXECUTION_USE_EF_ANIMATION = false`（不播玩家动画，原地挥击 + 暴击音 + 粒子），先保证能玩；
- **链路补上**：`playExecutionAnimation(player, target)` 现在会先 `setGrapplingTarget(target)` 再播，
  并保留「压坐标表」与「位移盒子」两个保护，两者默认已就绪；
- **下次只需改一个 boolean**：把 `EXECUTION_USE_EF_ANIMATION` 改成 `true` 就是「完整链路 + 双层保护」版，
  不用再动代码结构。如果那一版仍然看不到动作，基本可以断定这个动画对「不在 EF 战斗状态的玩家」播不出来，
  应永久关掉，改用「目标播 `BLADE_RUSH_HIT` + 玩家原地挥击」。
**⛔ 已整段废弃：EF 本体动画那三条路线（0.4.1–0.4.3）**

真机上处决动画一直看不到，根因是**方向就错了**：EF 本体没有处决系统。处决是附属模组
「史诗战斗：重生」（`EpicFight-Resurrection-forge1.20.1-0.20.12.2.jar`，modid **`cdmoveset`**）提供的：

```
net/corruptdog/cdm/skill/identity/Execute#executeTarget(Player, Entity)     // public static
```

它内部把整套做完：`setGrapplingTarget(目标)` → `player.teleportTo(目标位置 + 视线方向 × 1.5)`
→ 按手里武器挑 `CorruptAnimations.XXX_EXECUTE` → 给目标播 `*_EXECUTED` → 结算伤害。

所以 0.4.1–0.4.3 里那一整套「压坐标表 / 位移限幅盒子 / 每 tick 锚点守卫」都是给错的东西打补丁，
**代码已全部删除**（`EpicFightBridge.playExecutionAnimation`、`neutraliseRootMotion`、`clampExecutionOffset`、
`needsPositionRestore`、`ANCHORS`/`ExecutionAnchor`/`guardExecutionAnchor` 都不在了）。
现在的处决只有一条路：判定通过 → `EpicFightBridge.execute(player, target)` → 20 tick 兜底补刀。

**教训**：接模组功能之前先扫 `TEST_INSTANCE\mods` 找现成 API（全局规则第 1 条），
不要顺着已有代码去扒别的模组源码——方向错了，后面每一处「修」都是在加深错误。
### ⑫ 第二天赋「暗影天性」：完美招架 → 一次侧键隐身（0.5.0）

> **⚠ 0.5.5 更新（2026-11-20）：本节下面 0.5.0 / 0.5.2 的描述已过时，以这段为准。**
> - **机会来源改成「完美闪避」**（`PerfectActionEvent.PERFECT_DODGE`），不再是完美招架：
>   刺客的可用武器已被限定为单持 / 双持匕首（`compat/AssassinArms`），匕首不能格挡，走不到完美格挡。
> - **接入方式**：订阅公开事件 `com.hm.efperfectblock.PerfectActionEvent`（`compileOnly` 依赖 +
>   运行时 `ModList.isLoaded("efperfectblock")` + 手动注册 `compat/PerfectBlockListener`）；
>   `PerfectBlockBridge` 只剩「状态上报」一个职责，不再反射它的内部字段。
> - 次数仍是 **1 次、不叠加**；隐身是**一次性状态**（出手 / 造成伤害才结束），**不是 8 秒限时**。
> - 侧键优先级由 `AssassinRules.resolveShadowKey` 决定：形态开着 → 只关；有次数 → 用掉一次；
>   没次数 + 战斗中 → 拒绝；否则开常驻形态。
> - 遗忘「暗影天性」后残留的次数会作废（`AssassinRules.effectiveCharges`），selfCheck 三条断言钉住。

**玩法**：完美招架（PerfectBlock 判定）后获得 **1 次**使用机会；战斗中再按一次鼠标侧键就消耗它，
立刻进入 **8 秒**限时隐身。机会同时最多 1 次，不叠加，用完即清。

**接入方式（没有自己重写招架判定）**：PerfectBlock（`D:\mc\mod\PerfectBlock`，modid `efperfectblock`）
**没有任何对外事件/API**——它自己在 `TAKE_DAMAGE_EVENT_ATTACK`（priority -1）里读 EF 的格挡结果，
判定成功后只播音效/粒子。所以 `PerfectBlockBridge` 用反射读它判定成功时写的那个内部标记：

```
com.hm.efperfectblock.PerfectBlockHandler#STATES (private static Map<UUID, GuardState>)
  └ GuardState#lastFeedbackTick (private int)     ← 被设成「招架那一 tick 的 tickCount」
```

**为什么不直接比 `== tickCount`**：两个 `PlayerTickEvent` 订阅者的执行顺序不由我们控制，
如果我们的 tick 排在它前面就会漏一次。所以用「单调递增 + 已处理游标」，延迟最多 1 tick。

**降级**：反射任何一环失败 → `isInstalled()` false、`pollPerfectBlock` 恒 false，主流程不受影响；
`/isekai assassin` 会显示「完美招架信号：不可用（原因）」。

**侧键的两义性**（`AssassinRules.shouldUseInstinct` 四个条件，selfCheck 逐条钉住）：

| 条件 | 走哪条路 |
|---|---|
| 学过暗影天性 且 次数>0 且 没开常驻影子形态 且 没有限时隐身在进行 | **消耗 1 次** → 8 秒限时隐身 |
| 其它任何情况 | 维持原来的常驻影子形态开关（开/关） |

**隐身复用**：两种来源（常驻影子形态 / 暗影天性限时）共用同一套 `applyInvisibility` /
`clearInvisibility` / `AssassinRender`，**没有第二套隐身实现**；区别只在「激活条件」与「到期处理」。

**数据**：`isekai:shadow_charges`（0/1）、`isekai:shadow_instinct_until`（到期游戏刻，0=未激活），
schema 3 → 4，老档补默认值。

**⚠ 两个天赋的分工（0.5.1 修，这是「为什么要第二个天赋」的核心）**

| 场景 | 常驻影子形态 | 暗影天性（限时） |
|---|---|---|
| 没被任何生物锁定 | 隐身 | 隐身 |
| **被生物锁定 / 已在战斗中** | **隐身被打破**（`assassin_revealed`），且进不去 | **仍然隐身**，并清掉锁定 |

第一版实现是错的：`onPlayerTick` 的 `witnessed` 分支对两种隐身一视同仁，
玩家用完美招架换来的机会在 1 tick 内就被清掉，天赋等于没有。
现在由 `AssassinRules.stealthSurvivesWitnessed(instinctActive)` 判定——
常驻形态扛不住锁定（这是它的代价），暗影天性扛得住（这是它存在的理由），selfCheck 两条断言钉住。
### ⑬ 影子状态「从源头不可被锁定」+ 出手即暴露（0.5.2）

**两个现象的原因（都已确认，不是猜）**

1. **影子状态被怪物发现并打破** —— 两层原因：
   - **盔甲那条是真的**：原版 1.20.1 的隐身不是绝对不可见，`LivingEntity#getVisibilityPercent`
     对隐身实体返回 `0.7 × max(armorCoverPercentage, 0.1)`，**穿得越厚可见度越高**，
     这才让「穿着下界合金甲还影子」的玩家被 AI 选中；
   - **但主因是我们自己的代码**：旧实现是「被锁定就破影」（`anyMobTargeting` → `clearInvisibility`），
     而原版隐身不会让**已经锁定你**的怪丢目标，于是每 tick 都判定失败。
2. **按侧键先亮一下再被打断** —— `toggleShadowForm` 先 `applyInvisibility`，下一 tick 的
   `witnessed` 分支读到怪已锁着你，直接 `clearInvisibility`（同一段代码）。

**改法：从锁定判定的源头屏蔽（不调隐身/盔甲参数）**

- `mixin/common/LivingVisibilityMixin`：影子玩家 `getVisibilityPercent` 直接返回 **0**。
  一切依赖可见度的目标选择（原版 AI 与其它模组）同时失效，盔甲覆盖率不再有影响。
  refmap 已确认：`getVisibilityPercent → m_20968_`。
- `AssassinHandler#onChangeTarget`（`LivingChangeTargetEvent`）：新目标若是隐身玩家，`setNewTarget(null)`。
  这是「设置目标」的唯一入口，挡在源头，不靠事后清。
- tick 里的 `witnessed` 分支**不再破影**，只在有模组绕过事件直接 `setTarget` 时做兜底清理。

**新规则：出手即暴露**

- `LivingHurtEvent`：玩家对任何生物造成伤害 → `breakStealth(player, "damage")`；
- 处决入口 `performExecution` 开头也会 `breakStealth(player, "execute")`（双保险）；
- 破除包括：关影子形态、清暗影天性限时、摘隐身、摘移速、提示「影子状态已破除（出手即暴露）」。

**侧键优先级（三条互斥，`AssassinRules.resolveShadowKey`）**

| 当前状态 | 按侧键 |
|---|---|
| 常驻影子形态开着 | **只关闭**，不消耗次数（= 影子期间侧键禁用隐身） |
| 形态关着 + 有暗影天性次数 | 消耗 1 次 → 8 秒限时隐身 |
| 两者都没有 | 打开常驻影子形态 |

**保留**：暗影天性的次数（`isekai:shadow_charges`）与限时（`isekai:shadow_instinct_until`）逻辑不变；
隐身仍是同一套 `applyInvisibility` / `clearInvisibility` / `AssassinRender`，没有第二套状态机。
处决判定仍走 `canExecute` + 重生 `Execute.executeTarget`，没有新写检测。

**dev 实测证据**：`Mixing common.LivingVisibilityMixin into net.minecraft.world.entity.LivingEntity`（注入成功）；
影子关 + 僵尸贴脸 → `被锁定：是`；影子开 + 僵尸旁边 → `隐身：是 / 被锁定：否`（截图 `docs/shots/83`、`84`）。
**🔧 0.5.3：战斗中不能再现开影子形态 + 暗影天性改成「一次隐身」**

真机反馈两个问题，都修了：

1. **破影后能在战斗中直接按侧键重新进影子状态** —— 这是上一版「源头屏蔽」的副作用：
   既然可见度归零，玩家就永远"没被锁定"，`inCombat` 判据形同虚设。
   现在 `resolveShadowKey(shadowForm, charges, inCombat)` 增加第四条：**没次数 + 被锁定 → `DENY_IN_COMBAT`**，
   只提示不给开。这正是「暗影天性」存在的理由：它是战斗中唯一能隐一次的手段。
2. **暗影天性被做成 8 秒限时** —— 用户口径是「获得一次隐身机会」，不是计时 buff。
   现在 `isekai:shadow_instinct_active` 是**布尔**（schema 4 → 5，旧的到期刻字段作废），
   消耗机会即进入隐身，**出手（造成伤害/处决）、死亡、或主动退出**才结束，没有时长。
   `INSTINCT_DURATION_TICKS` 与到期倒计时的代码全部删除。

**文案**：所有与本功能相关的提示都去掉了括号说明（「（按鼠标侧键使用）」「（出手即暴露）」这类），
`/isekai assassin` 的暗影天性一行也改成「0 次机会　隐身中」这种无括号形式。

**dev 实测**：战斗中无次数按侧键 → 影子形态仍「否」（日志 `侧键被拒：战斗中无法进入影子状态`）；
有次数按侧键 → 「隐身中」（12 秒后仍隐身，证明不是限时）；`/damage ... by @s` 打僵尸 → 立刻回到「待用」。
### ⑭「完美格挡组」1.3.0 接口变动 + 刺客武器限制 + 完美闪避（0.5.4）

**接口变动（详见本节末的对照表）**：那个模组从 1.0.0 重构到 **1.3.0**，
我们原先唯一依赖点（反射 `PerfectBlockHandler.STATES[uuid].lastFeedbackTick`）**已失效**——
字段改名成 `firedStartTick` 且语义变了。同时它新增了公开事件 `PerfectActionEvent`
与 `PerfectActionType.PERFECT_DODGE`，所以接入从「反射内部字段」改成「订阅公开事件」：

- `compat/PerfectBlockListener`（compileOnly 依赖 `../PerfectBlock/build/libs/efperfectblock-*.jar`）
- 注册前必须 `ModList.isLoaded("efperfectblock")`，否则那个类一加载就 `NoClassDefFoundError`
- 不取消事件、不动 `feedbackEnabled` → 那个模组自己的音效/HUD 完全不受影响

**刺客武器限制**：`comp::AssassinArms` + `AssassinHandler#isSkillUsable`（唯一判定入口）

- 主手必须是 `WeaponCategories.DAGGER`，副手必须空或也是匕首；
- ⚠ 坑：`DAGGER` 不在接口 `WeaponCategory` 上，在 `CapabilityItem$WeaponCategories` 枚举里（javap 核对）；
- 三个效果入口（tick / 侧键 / 右键处决）全部改成问 `isSkillUsable`，
  武器不符时会**当场摘掉**护甲修饰器、移速、隐身、影子形态与暗影天性，并节流提示；
- 反射失败（没装 EF）时 `isAllowed` 返回 **true**：宁可限制失效，也不把职业锁死。

**完美闪避替换**：匕首配置下只认 `PERFECT_DODGE`、非匕首只认 `PERFECT_BLOCK`
（`AssassinRules#perfectActionCounts`）。闪避判定完全由那个模组的 `PerfectDodgeHandler` 做
（它监听 EF 的 `DODGE_SUCCESS_EVENT` + 直击路径），我们只筛选事件、复用同一份「机会」状态，
没有新写状态机。

> **⚠ 0.5.5 修正（2026-11-20）**：刺客的武器已限定为单持 / 双持匕首，而匕首不能格挡，
> 所以「非匕首只认完美格挡」这条分支对刺客永远走不到。现已简化成
> `AssassinRules.perfectActionCounts(boolean isDodge)` **只认完美闪避**；
> `compat/PerfectBlockListener` 不再订阅 `PERFECT_BLOCK`，完美格挡的旁听代码整段删除。
> 非刺客 / 非匕首玩家的完美格挡本来就不在我们的处理范围内，行为与之前完全一致。
> 文案（`isekai.skill.shadow_instinct.desc` / `isekai.message.shadow_instinct_ready`）同步改成「完美闪避」。

**验证缺口（必须知道）**：dev 环境没有 Epic Fight，`AssassinArms` 会降级成「放行」，
所以**武器限制无法在 dev 验证**；已用 javap 核对三个反射目标在测试实例的 EF jar 里都存在
（`getHoldingItemCapability` / `getWeaponCategory` / `WeaponCategories.DAGGER`）。真机验收见 6.5。

**稳定的完美招架验收法**（PerfectBlock 自带调试命令，需在 `config/efperfectblock-common.toml`
把 `logPerfectBlock` 与 `debugCommands` 都设 true 后重启）：

```
/efperfectblock debug mode            # 进 EF 战斗模式
/efperfectblock debug hold 40 2       # 按住格挡 40 tick，第 2 tick 吃一次正面攻击 → 稳定完美招架
```

⚠ 别再退回「自己判招架」：那会变成两份口径（窗口/朝向/体力各写一遍），而且违背「现成的先用」。

### ⑮ 第三个天赋「瞬影杀」：瞬移到准星目标背后的一击（0.5.6）

**行为逐条落地**（需求四条一一对应）：

| # | 行为 | 实现 |
|---|---|---|
| 1 | 把玩家瞬移到准星目标的背后 | `AssassinHandler#teleportBehind`：沿目标视线反方向退 1.2 格，`teleportTo` 并把朝向转成面向目标 |
| 2 | 造成一次等同于攻击力的伤害 | `target.hurt(player.damageSources().playerAttack(player), getAttributeValue(ATTACK_DAMAGE))` |
| 3 | 击杀 → 触发处决动画、不破除隐身、刷新可用 | 先用 `AssassinRules.isLethal` 预判；成立则交给 `EpicFightBridge.execute`（重生的 `*_execute` 动画与命中帧伤害），没装重生/反射失败则本地致命伤害 + `playExecutionEffects`；`BLINK_IN_PROGRESS` 保护窗口覆盖 `EXECUTION_FALLBACK_TICKS`，让 `onDealDamage` 在动画期间让路；冷却清零 |
| 4 | 未击杀 → 破除影子状态 | `breakStealth(player, "damage")`，沿用既有路径与 `reason=damage` 日志、动作栏提示 |

**施放参数**：
- 触发：**鼠标侧键4 + 左键**——按住侧键4 期间按左键触发瞬影杀；只按侧键4 会等到**松开**才切换影子形态。
  这样按下侧键的瞬间不会把人踢出影子状态（否则每次施放都等于自破隐身）。
  V 键保留为备用入口；命令 `/isekai assassin blink` 与两者走同一条服务端入口；
- 冷却：`AssassinRules.BLINK_COOLDOWN_TICKS = 160` tick（8 秒）；
- 准星选取：`BLINK_RANGE = 16` 格、±60° 锥形（单位向量点积 ≥ 0.5）、必须有视线、只选非玩家生物。

**击杀分支与处决动画**（0.5.7 定稿，真机已验证「命令 / 侧键4+左键」两条路径都能出动画）：
击杀路径是**四段式**，每一步都是真机踩出来的：

1. 瞬影杀当 tick 只做「瞬移到目标背后 + 判定 lethal + 排入下一 tick」，不直接调处决；
2. 下一 tick 起：先等 `playerPatch.getEntityState().canBasicAttack()`（组合键会先砍一刀，
   挥砍中重生会静默拒绝），不 ready 就保留预约重试（**预约只能在超时/目标死亡时删除**，
   早期版本把 `remove` 写在就绪检查之前，一次不 ready 就把整次处决永久丢掉——命令触发「没反应」就是这么来的）；
3. 就绪后给目标 `setNoAi(true)` + 播 `BIPED_KNEEL`，再等 2 tick 让 `LinkAnimation` 过渡结束
   （EF 播动画会先挂过渡层，同一 tick 读到的当前动画是 LinkAnimation，
   重生的 `isAnimationValid` 会因为 `instanceof StaticAnimation` 为 false 而拒绝。
   **这一步之后绝对不能再重播 kneel**，否则过渡重新开始，永远判 false）；
4. 检查 `isKneeling(target)`：
   - 是 → `ensureBattleMode` + `executeTarget`（重生自己播 `*_EXECUTE` 并结算伤害）；
   - 不是 → 手动播 `CorruptAnimations.DAGGER_EXECUTE` / `DUAL_DAGGER_EXECUTE`（玩家）+
     `*_EXECUTED`（目标），1 秒后由 `PendingFinish(keepStealth=true)` 结算击杀。

真机上重生那条分支始终进不去（目标动画永远停在 LinkAnimation），实际走的是第 4 步的手动分支，
但视觉上是同一套动画资源，玩家看不出区别。两条分支都保持隐身（保护窗口覆盖全程）。
`PendingFinish` 的 `keepStealth=true` 现在还兼作「这是瞬影杀收尾」标记，日志不再打误导性的 WARN。

**组合键的判定用物理状态，不用事件**（0.5.7 修）：`InteractionKeyMappingTriggered` 既用来「取消这次攻击」，
就不能同时依赖它「触发技能」——它收不到或被别的模组先吞掉时，组合键会静默失效（真机表现：
按组合键只砍一刀，松开侧键仍然切换形态，日志里一条瞬影杀都没有）。
现在触发走 `GLFW.glfwGetMouseButton` / `InputConstants.isKeyDown` 每 tick 读物理状态 + 左键按下边沿，
事件只负责 `setCanceled` 取消那一次攻击。`KeyMapping#isDown()` 对鼠标键不可靠，别再回去用它。
另外三个拒绝分支（未学 / 没隐身 / 冷却）都补了 `[assassin] 瞬影杀被拒：…` 日志，真机一眼能看出卡在哪一步。

**前置**：学过节点 + `isSkillUsable`（刺客 + 匕首白名单）+ 处于影子状态（常驻形态或暗影天性那一次）。

**数据**：`isekai:blink_ready`（long，冷却结束的游戏刻；0 = 从未用过），`SCHEMA_VERSION` 5 → 6。

**命令兜底**：`/isekai assassin blink` 与 V 键走同一条服务端入口；`/isekai assassin` 状态行新增
`瞬影杀：未学 / ready / 冷却 Ns`。`/isekai skill learn blink_strike` 可直接学。

**刻意不动的部分**：完美闪避 → 暗影天性的机会链路、侧键四分支、右键处决的判定与去重全部原样；
瞬影杀只复用它们，没有第二套隐身/处决/破影实现。

**验证**：`gradlew selfCheck` → `SKILLCHECK OK: 180 / ASSASSINCHECK OK: 188`，0 失败；
图标 `textures/gui/skill_blink_strike.png` 32×32，翻译链 zh/en 同步（含 `key.isekai_life.blink_strike`）。

### ⑯ 第四个天赋「暗影斗篷」：清负面状态 + 立刻隐身（0.5.8）

**行为**：按 V → 清除身上所有「有害」分类的药水效果，并立刻进入隐身；冷却 120 秒。

- **清状态**：遍历 `player.getActiveEffects()` 收集 `MobEffectCategory.HARMFUL` 的条目再逐个
  `removeEffect`（不能边遍历边删），返回清除个数并写进动作栏文案。
- **隐身复用**：直接 `PlayerData.setShadowForm(true)` + `applyInvisibility`，走既有的隐身 / 出手破影 /
  右键处决 / HUD 链路，**没有第二套隐身状态**。
- **冷却**：`isekai:cloak_ready`（long，结束刻），`AssassinRules.CLOAK_COOLDOWN_TICKS = 2400`，
  schema 6 → 7；`cloakDenial(learned, readyTick, now)` 纯函数，selfCheck 钉住三种拒绝与边界。
- **键位**：V 键从「瞬影杀备用入口」改成暗影斗篷（`ClientKeys.SHADOW_CLOAK`、
  `key.isekai_life.shadow_cloak`）；瞬影杀保留「侧键4 + 左键」与 `/isekai assassin blink`。
  命令侧新增 `/isekai assassin cloak`，`/isekai assassin` 状态行新增 `暗影斗篷：未学 / ready / 冷却 Ns`。
- **布局**：技能树从 3 列变 4 列，`COL_STEP` 78 → 60（否则第 4 列会压到右侧详情面板）。

**验证**：`gradlew selfCheck` → `SKILLCHECK OK: 185 / ASSASSINCHECK OK: 218`，0 失败
（含节点结构 5 条、冷却与三拒绝 5 条、图标 2 条、简介数字 3 条、翻译链新增 7 个 key）。
真机：按 V → 动作栏「暗影斗篷：清除 N 个负面状态，已进入隐身」，日志
`[assassin] 暗影斗篷发动 player=… 清除负面效果=N 已进入影子形态 冷却=2400t`；再按提示冷却剩余秒数。

### ⑰ 技能点卷轴：可发放的「+1 技能树点」物品（0.5.9）

技能点此前只有「新玩家起始 3 点 + OP 命令」，刺客四个节点刚好差 1 点就会卡住。
先给一个实物过渡，等获取途径定稿再往它上面挂规则：

- 物品 `skill_point_scroll`（`ItemSkillPointScroll`）：右键消耗 1 个，技能树点
  `+Config.SKILL_POINT_PER_SCROLL`（默认 1）；**创造模式不消耗**（与原版药水一致，方便服主现场发点）。
- 可堆叠 16、稀有度 RARE，注册在 `ModItems.SKILL_POINT_SCROLL`，并加进本模组的创造页。
- 资源：`textures/item/skill_point_scroll.png`（16×16）、`models/item/skill_point_scroll.json`；
  文案 `item.isekai_life.skill_point_scroll` / `isekai.item.skill_point_scroll.tooltip` /
  `isekai.message.skill_scroll_used`（zh/en 各一份）。
- 数据仍走既有 `SkillTreeData.points/setPoints`（`isekai:tree_points`），没有新字段。
- 为什么不做「升级自动给点」：获取途径（升级 / 击杀 / 任务 / 战利品）还没定，先做可被
  JEI、任务、战利品表引用的实物，后续只加「怎么获得」，不改使用逻辑。

**验证**：`gradlew selfCheck` → `SKILLCHECK OK: 185 / ASSASSINCHECK OK: 218`，0 失败；
jar 内三件资源（纹理 / 模型 / 类）齐全，文案在 zh/en 都存在。

### ⑱ 第五个天赋「死兆」：标记目标 → 处决叠易伤 + 减斗篷冷却（0.5.10）

**行为**：按**鼠标侧键5**标记准星目标（30 秒）；此后每对它完成一次处决，给目标叠一层易伤
（每层受到的伤害 +50%，加算，上限 5 层），并减少暗影斗篷 **5 秒**冷却。**不做主动取消**：
标记期间再按只提示「死兆仍在标记中」，避免误触把刚挂上的标记撤掉。
标记结束（自然过期、或目标被处决死亡）后进入 **60 秒冷却**——冷却从「结束那一刻」开始计时，
不是从施放开始，所以一轮完整周期是 30 秒标记 + 60 秒冷却。

- **状态全部挂在目标身上，不占用玩家屏幕**（0.5.10 最终形态）：
  - 标记时给目标挂 `MobEffects.GLOWING`（白色描边）与**自定义效果** `isekai_life:omen`（死兆），
    时长都等于标记时长、到期自动消失；
  - 每层易伤给目标挂**自定义效果** `isekai_life:omen_vulnerability`（死兆易伤），
    **等级 = 层数 - 1**（1 层无等级、2 层 II、3 层 III……），时长与标记剩余时间同步刷新；
  - 两个效果都在 `ModEffects` 里注册，纯状态占位、不带任何数值副作用——易伤倍率仍由层数逻辑结算。
    ⚠ 1.20.1 的 `MobEffect(MobEffectCategory, int)` 是 `protected`，必须开子类转一手；
    图标放 `assets/isekai_life/textures/mob_effect/<id>.png`；
  - 曾经的右上角「死兆 N 秒」HUD（`OmenHud` + `SyncOmenPacket` + `ClientOmenData`）已整体删除，
    协议版本随之 8 → 9。
  - 为什么不直接用原版失明：失明会顺带关掉怪物 AI 索敌，等于附赠 30 秒强控；自定义效果只做显示。
  - **目标失效即释放**（0.5.11 修）：处决伤害可能是异步结算的（重生命中帧 / 瞬影杀延迟结算），
    所以「调处决那一刻目标已死」这个判断根本不可靠——真机出现过「处决完僵尸，换焰魔时永远提示仍在标记中」。
    现在 `onPlayerTick → releaseDeadOmen` 每 tick 兜一次 `isOmenTargetValid`（同维度 + 存活），
    目标没了就删记录；`markDeathOmen` 开头也先做同样的释放，保证换目标不会被卡住。
  - **处决击杀不进入冷却**：目标被处决打死时直接 `OMEN_MARKS.remove`（旧实现会塞一条 `-1` 的冷却记录，
    等于罚玩家 60 秒不能标下一个）；只有「标记 30 秒自然过期且目标仍活着」才进入 60 秒冷却。
  - **效果改用 `MobEffectCategory.NEUTRAL`**：整合包里不少 BOSS（如 Cataclysm 的焰魔）会拒绝负面效果，
    用 HARMFUL 时效果挂不上去、玩家看不到任何提示；这两个效果本来就只是状态显示，不需要负面语义。

**0.5.11 排错结论（死兆换焰魔失效）**：真机日志（2026-11-21 13:35–13:37）显示
`标记僵尸 → 对焰魔处决(boss hit) → 死兆被拒：冷却剩余 45s…`，根因是「处决伤害异步结算 →
`applyOmenOnExecution` 调用时目标还活着 → 标记不释放 → 卡到 30 秒自然过期 → 再进 60 秒冷却」。
修法：`omenState` 加 `targetValid`；`onPlayerTick → releaseDeadOmen` 每 tick 兜底；
`markDeathOmen` 开头先兜一次；**目标死亡（处决击杀/被别的伤害打死/被移除）一律转入 60 秒冷却**
（按用户口径，从死亡那一刻起算）；效果类别改 NEUTRAL。

**✅ 死兆增伤已真机验证（2026-11-21 13:53）**：用户确认「死兆的增伤确实生效了」。
日志侧证据（`latest.log`）：`死兆易伤放大 target=entity.cataclysm.ignis 层数=2 倍率=2.00 6.0->12.0`、
`层数=3 倍率=2.50 18.0->45.0`、`层数=4 倍率=3.00 6.0->18.0`——普通攻击与 boss 处决伤害都被放大，
`LivingHurtEvent` 的优先级不需要再调。

- **键位**：中键（`GLFW_MOUSE_BUTTON_3`）是原版「选取方块」的默认绑定，抢它会让建造误标记，
  所以用**侧键5**（`ClientKeys.DEATH_OMEN`，原版与 EF 都没占用）。
- **标记**：存在内存 `OMEN_MARKS`（uuid → 目标实体 id + 到期刻），重进世界即失效——它是战斗内状态。
- **易伤层数**：存目标实体 ForgeData（`isekai:omen_stacks`，`DeathOmen` 类），跟着怪走而不是跟着玩家走；
  多个刺客处决同一只怪会叠到同一层数上。
- **易伤实现**：`LivingHurtEvent` 里把 `amount` 乘 `1 + 0.5 × min(stacks, 5)`（加算，不是 1.5^stacks，
  否则 5 层 7.6 倍会变成秒杀）；**不限制伤害来源**，队友的伤害也吃，因为它是挂在目标身上的状态。
- **处决判定点**：右键处决（`performExecution`）、瞬影杀的重生处决分支与手动播动画分支，三处都调
  `applyOmenOnExecution`；BOSS 的「3 倍攻击力伤害」不算处决，不叠层。
- **技能树**：第 5 列，`COL_STEP` 保持 60，但面板加宽到 `PANEL_WIDTH = 470`、`DETAIL_X = 316`
  （否则第 5 列会压到右侧详情面板）；协议版本 6 → 7。
- 命令：`/isekai assassin omen`；`/isekai assassin` 状态行新增 `死兆：未学 / 未标记 / 已标记`。
- 文案：`isekai.skill.death_omen(.desc)`、`key.isekai_life.death_omen`、5 条消息、命令文案各 zh/en 一份。

**验证**：`gradlew selfCheck` → `SKILLCHECK OK: 190 / ASSASSINCHECK OK: 259`，0 失败
（含节点结构 5 条、标记/易伤/匹配 13 条、图标 2 条、简介数字 4 条、翻译链 10 个 key）。
真机：侧键5 标记 → 动作栏「死兆：已标记 僵尸」；对同一只怪右键处决一次 →
动作栏「死兆：僵尸 易伤提升到 1 层」+ 日志 `[assassin] 死兆处决 … 易伤层数=1 斗篷冷却-100t`，
之后打它伤害 ×1.5；斗篷冷却条相应提前。

### ⑲ boss 处决也播动画（0.5.12）

**用户口径**：「死兆的增伤确实生效了，但我发现一个问题，对 boss 使用处决时无法触发动画，
让对 boss 的处决直接播放处决动画就行，其他不用改。」

**问题定位（代码实证，不是猜）**：`AssassinHandler.performExecution` 的 boss 分支（旧代码）
只有 `target.hurt(...)` + 提示 + `return`，**一行动画代码都没有**；
普通生物的动画是交给重生的 `Execute#executeTarget` 播的，而那个方法对 boss 根本走不到
（boss 分支在它之前就 return 了）。所以「对 boss 处决只有数字没有动作」是必然结果。

**改法（最小改动，普通生物路径一行没动）**：

| 项 | 改动 |
|---|---|
| `EpicFightBridge#playPlayerExecutionAnimation(ServerPlayer)` | 新增：只给**玩家**播 `CorruptAnimations.DAGGER_EXECUTE` / `DUAL_DAGGER_EXECUTE`，不碰目标 |
| `AssassinHandler#performExecution` boss 分支 | `ensureBattleMode` → `playPlayerExecutionAnimation` → 照旧 3 倍攻击力伤害，日志加 `animation=true/false` |
| 普通生物分支 | **完全没动**：仍走 `EpicFightBridge.execute(...)` + 20 tick 兜底补刀 |
| `AssassinChecks#checkBossExecutionAnimation` | 新增 3 条断言（见下） |

**为什么只播玩家侧、不给 boss 播 `*_EXECUTED`**：boss 多数不是 EF 的 biped 骨架
（末影龙、凋灵、整合包里 Boss 模组的怪），硬套「被匕首处决」的姿态会穿模；
而且 boss 不会被处决打死，播「被处决」语义也是假的。玩家侧动作已经足够给出反馈。

**为什么动画播不出来不影响玩法**：`playPlayerExecutionAnimation` 返回 false 时
（没装重生 / 反射失败）boss 分支照常结算伤害，只是没有动作——`animation=false` 就是这种情况的日志。

**新增断言（防回归，防「写了方法没人调」的假绿）**：

1. `EpicFightBridge.playPlayerExecutionAnimation(ServerPlayer)` 存在且是 static（签名被改坏会红）；
2. `AssassinHandler.class` 编译产物可读；
3. 读 `AssassinHandler.class` 的**字节码常量池**，必须含 `playPlayerExecutionAnimation`
   —— 只查源码文本会漏掉「方法写了但没人调」，Methodref 名字才是「运行时真的连上了」的证据。

**验证（2026-11-21 14:0x，`gradlew build` + `gradlew selfCheck`）**：

```
SELFCHECK OK: 25 条断言全部通过
CLASSCHECK OK: 37 条断言，0 条失败
SKILLCHECK OK: 190 条断言，0 条失败
  [PASS] EpicFightBridge 暴露「只播玩家侧」的处决动画入口（boss 用）
  [PASS] boss 处决分支真的引用了这个入口（字节码常量池命中）
ASSASSINCHECK OK: 280 条断言，0 条失败
BUILD SUCCESSFUL / exitCode=0
```

字节码顺序（`javap -p -c AssassinHandler`）：`playPlayerExecutionAnimation`（boss 分支）
→ `[assassin] boss hit … animation={}` → `EpicFightBridge.execute`（普通怪分支）
→ `[assassin] executed … handedToResurrection={}`。两条路径互不重叠。

**真机待确认（dev 环境没装 EF，无法自动验证）**：

1. 对焰魔 / 末影龙这类 boss 背后右键 → 玩家应播一记匕首处决动作（约 1.4 秒），
   伤害仍是攻击力 ×3，聊天栏仍是「对 boss 造成 N 点伤害」；
2. 日志 `[resurrection] boss 处决：只播玩家侧动画 player=… dual=false` 出现，
   紧随其后 `[assassin] boss hit … animation=true`；
3. 若日志 `animation=false`：说明 `playPlayerExecutionAnimation` 反射失败
   （重生未装 / 版本变了），此时只剩伤害——把 `[resurrection] boss 处决动画播放失败:` 那行贴出来定位。
4. ⚠ 处决动作期间玩家会被 EF 锁动作约 1.4 秒（boss 战里等于白挨一下），
   这是「要有动作」的代价；若手感太差，下一版可以只播「半段」或加短无敌。

### ⑳ 组合键归属：非隐身让给 EF 冲刺攻击，隐身才走瞬影杀（0.5.13）

**用户口径**：「史诗战斗原版双刀任意侧键加左键会有一个冲刺攻击，瞬影杀和他的键位本身是重合的……
非隐身状态下正常触发冲刺攻击，并且不会显示瞬影杀需要隐身状态的那行小字；隐身状态则触发瞬影杀
而不会触发冲刺攻击。」

**根因（两处，都在客户端）**：

1. `ClientForgeEvents#onAttackKey` 对「侧键4 按住 + 左键」**无条件** `setCanceled(true)`，
   Epic Fight 的冲刺攻击拿不到这次攻击事件 → 打不出来；
2. `onClientTick` 的边沿判断**无条件**发 `BlinkStrikePacket`，服务端 `blinkDenial` 回
   `NOT_STEALTH` → 动作栏弹「瞬影杀需要在影子状态中施放」。

**改法（一个纯函数 + 三处接线）**：

| 位置 | 改动 |
|---|---|
| `AssassinRules.BlinkComboAction` + `blinkComboAction(assassin, learned, invisible)` | 新增纯函数：三者同时成立才 `INTERCEPT`，否则 `PASS_THROUGH` |
| `ClientForgeEvents#onAttackKey` | 非 `INTERCEPT` 直接 return，**不再取消攻击** → EF 冲刺攻击正常 |
| `ClientForgeEvents#onClientTick` | 只有 `INTERCEPT` 才发瞬影杀包；但 `comboConsumed` **仍然置位** |
| `AssassinHandler#blinkStrike(player, fromKeybind)` | 键位路径（`true`）在 `NOT_STEALTH` 时**不弹提示**，只写日志；命令路径仍提示 |
| `BlinkStrikePacket` | 调 `blinkStrike(player, true)` |

**行为表（0.5.13）**：

| 状态 | 侧键4 + 左键 | 松开侧键4 |
|---|---|---|
| 刺客 + 学过瞬影杀 + **隐身** | 拦截攻击 → 瞬影杀（不触发冲刺攻击） | 不切换形态 |
| 刺客 + 学过 + **非隐身** | **放行** → EF 冲刺攻击，无任何提示 | 不切换形态 |
| 隐身但没学节点 / 非刺客 | 放行 → 冲刺攻击 | 不切换形态 |
| 只按侧键4（不按左键） | — | 切换影子形态 |

⚠ `comboConsumed` 为什么无条件置位：不置位的话，「非隐身按侧键+左键打冲刺攻击」在松开侧键时
会顺手切换一次影子形态——每次冲刺攻击都开一次隐身，比不生效更难用。

**客户端判据为什么用「隐身效果」**：服务端的 `isStealthActive`（常驻影子形态 / 暗影天性 /
暗影斗篷）最终都走同一个 `applyInvisibility`，所以「身上有 `MobEffects.INVISIBILITY`」就是它的
共同输出，不需要为了这件事新开一条同步通道。

⚠ **已知边界**：别的来源给的隐身（隐身药水）也会让客户端判成「该拦」，服务端随后用真实状态
静默拒绝，表现是那一次左键被吃掉（不弹提示、不造成伤害）。刺客喝隐身药水按组合键才会碰到。

**验证**：`gradlew build` + `gradlew selfCheck` →

```
SELFCHECK OK: 25 / CLASSCHECK OK: 37 / SKILLCHECK OK: 190
  [PASS] 组合键：刺客 + 学过 + 隐身 → 归瞬影杀（拦截攻击）
  [PASS] 组合键：非隐身 → 放行给 EF 冲刺攻击
  [PASS] 组合键：隐身但没学瞬影杀 → 放行（不要吞掉攻击）
  [PASS] 组合键：隐身但不是刺客 → 放行
  [PASS] 客户端按键层可读（用于查组合键接线）
  [PASS] 客户端按键层真的调用了组合键归属判定（字节码常量池命中 blinkComboAction）
ASSASSINCHECK OK: 286 条断言，0 条失败
```

最后两条是**接线钉**：纯函数判对了但客户端没接上（或只改了一处、另一处仍无条件拦截）等于没改，
所以读 `ClientForgeEvents.class` 的常量池确认它真的调用了 `blinkComboAction`
（只读字节不加载类——`Dist.CLIENT` 的类在专用服务端加载会炸）。

**真机验收（dev 没有 EF，冲刺攻击本身不存在，必须在测试实例看）**：

1. 非隐身（影子形态关、无隐身效果）双持匕首 → **侧键4 + 左键**：应打出 EF 冲刺攻击，
   动作栏**没有**「瞬影杀需要在影子状态中施放」，客户端日志
   `[client] 侧键4 + 左键：不是瞬影杀场景，放行给 Epic Fight 的冲刺攻击`；
2. 开影子形态（隐身中）→ 同组合键：应放瞬影杀（瞬移 + 伤害），**不出**冲刺攻击，
   日志 `[client] 侧键4 + 左键：瞬影杀`；
3. 两次都松开侧键后，影子形态**没有被意外切换**（非隐身那次尤其要确认）；
4. `/isekai assassin blink` 命令在非隐身时仍应提示「瞬影杀需要在影子状态中施放」（命令路径保留提示）。

### ㉑ 第六天赋「灾兆群袭」：非 boss 处决改成 5 格飞刀群袭（0.5.14）

**用户口径**：新增刺客分支技能「灾兆群袭」，接入处决流程，与死兆只能二选一；
学会后**对非 boss 生物不再处决**，改为向周围 5 格内所有单位各投一把飞刀、每把攻击力 2 倍；
boss 处决保持现状；未学时行为完全不变。

| 项 | 落地 |
|---|---|
| 节点 | `SkillNode.CALAMITY_SWARM`，id `calamity_swarm`，刺客，cost 1 |
| 位置 | 坐标 (4,2)：与死兆 (4,1) 同列、正下方 |
| 前置 | `shadow_cloak`（与死兆完全相同） |
| 互斥 | 与死兆同组 `assassin_execution`（死兆原来 `exclusiveGroup == null`，本次补上） |
| 效果 | `AssassinRules.executionRoute(learned, isBoss)`（右键处决与瞬影杀击杀共用）：学了 **且** 非 boss 才走飞刀 |
| 范围 | `AssassinRules.CALAMITY_RADIUS = 5.0`（球形距离，边界含等号） |
| 倍率 | `AssassinRules.calamityDamage = attack × 2`，常量 `SkillEffects.ASSASSIN_CALAMITY_DAMAGE_MULTIPLIER = 2.0` |
| 图标 | `textures/gui/skill_calamity_swarm.png`（三把扇形飞刀 + 血点，`tools/gen_calamity_icon.py` 生成） |

**为什么复用 `performExecution` 而不是新写一个技能入口**：处决的判定（隐身 / 背后 120° / 3 格 /
8 tick 去重 / 出手破影）全部沿用现成代码，只在「打完之后发生什么」这一层分叉：

```
performExecution（右键处决）:
  去重 → breakStealth
  → if (executionRoute(hasCalamitySwarm, isBoss) == CALAMITY_SWARM) { 投飞刀群; return; }
  → if (isBoss) { 玩家侧处决动画 + 攻击力×3; return; }      // 顺序保证 boss 永远不走群伤
  → 原本的「交给史诗战斗：重生 + 20 tick 兜底补刀」

blinkStrike（瞬影杀，0.5.15 起）:
  准入判定 → teleportBehind → if (lethal) {
    → if (executionRoute(...) == CALAMITY_SWARM) { 投飞刀群 + 记冷却验证; return; }
    → 原本的「排入下一 tick 交重生处决」
  } → 否则一次攻击力伤害 + 破影
```

**飞刀怎么实现的（新增 3 个文件）**：

| 文件 | 职责 |
|---|---|
| `entity/ThrownDagger.java` | 自定义实体：从玩家眼睛出发，每 tick 推进 1.35 格，抵达目标（≤0.9 格）时结算伤害 + 血粒子后消失；`noPhysics`，最长 20 tick |
| `registry/ModEntities.java` | `DeferredRegister<EntityType<?>>` 注册 `thrown_dagger`（0.35×0.35、updateInterval=1） |
| `client/render/ThrownDaggerRenderer.java` | 把同步过来的匕首 `ItemStack` 用物品模型画出来，朝相机 + 斜转 45° |

**「飞刀外观随手持匕首变化」怎么做的**：不维护映射表。投掷时把玩家**主手匕首的 ItemStack 副本**
带上（`SynchedEntityData.ITEM_STACK` 同步），客户端直接渲染这份 ItemStack ——
拿哪把匕首飞刀就是哪把，别的模组的自定义匕首模型也照样生效。

**伤害为什么由飞刀结算而不是投掷瞬间全打**：用户口径是「每把飞刀造成伤害」，刀到才见血。
5 格内最远 4 tick 到达（人眼无感）；目标中途消失这把刀作废。动画/音效失败都不影响伤害。

**投掷动作**：优先用重生的投掷动画（`EpicFightBridge.playDaggerThrowAnimation`，按
`DAGGER_THROW / DAGGER_THROW_ATTACK / THROW_DAGGER / DUAL_DAGGER_THROW / DAGGER_THROWING /
DAGGER_THROW_SKILL` 依次探测字段，命中即用）；**没有就退回原版挥臂 + 三叉戟投掷音效**。
⚠ 不沿用处决动画：`*_EXECUTE` 是抓取/刺杀姿态，与「扔刀」语义冲突。

**验证**（`gradlew build` + `gradlew selfCheck`，exitCode 0）：

```
SELFCHECK OK: 25 / CLASSCHECK OK: 37 / SKILLCHECK OK: 195
  [PASS] 刺客技能树有 6 个节点（暗杀专家 + 暗影天性 + 瞬影杀 + 暗影斗篷 + 死兆 + 灾兆群袭）
  [PASS] 灾兆群袭的前置与死兆完全相同（暗影斗篷）
  [PASS] 灾兆群袭与死兆同一个互斥组
  [PASS] 灾兆群袭在死兆的同侧（同一列）/ 正下方（行号 +1）
  [PASS] 学了死兆 → 灾兆群袭不可学（EXCLUSIVE_CONFLICT）
  [PASS] 学了灾兆群袭 → 死兆不可学（EXCLUSIVE_CONFLICT）
  [PASS] 学了灾兆群袭 + 非 boss → 走飞刀群袭
  [PASS] 学了灾兆群袭 + boss → 不走飞刀（boss 处决保持原样）
  [PASS] 没学灾兆群袭 → 处决行为不变（不走飞刀）
  [PASS] 飞刀范围常量 = 5 格 / 正好 5 格在范围内 / 5.1 格在范围外
  [PASS] 每把飞刀伤害 = 攻击力 ×2（10 → 20）
  [PASS] SkillEffects：脏存档两个都学 → 死兆优先，灾兆不生效
  [PASS] 灾兆群袭图标存在 / 32x32 / 与死兆不是同一张图
  [PASS] 灾兆群袭简介写明「对非 boss 不再处决」/ 含 5 格 / 含 2 倍 / 写明与死兆互斥
ASSASSINCHECK OK: 330 条断言，0 条失败     // 0.5.14 时；0.5.15 加了 15 条 → 345（见下方 0.5.15 段）
```

`SKILLCHECK` 从 190 → 195 是自动涨的：`SkillTreeChecks` 的「互斥组至少 2 个成员 /
成员不互为前置」等循环断言会把新组 `assassin_execution` 一并纳入，**不用改测试**。

**互斥的既有机制没动**：`SkillTreeRules.canLearn` 的「前置 → 互斥 → 点数」顺序、
`normalise` 的「按枚举顺序保留先学的」都原样复用。脏存档两个都学时死兆优先
（`DEATH_OMEN` 在枚举里排在 `CALAMITY_SWARM` 前面），不会出现「既叠易伤又改飞刀」。

**真机待确认（dev 环境没有 Epic Fight，且需要真实战斗场景）**：

1. 学灾兆群袭 + 开影子形态 → 对非 boss 背后右键：应看到**多把飞刀**从自己身上飞向周围目标
   （每把外观 = 主手匕首），每个目标掉 `攻击力 × 2` 的血，动作栏
   `灾兆群袭：向 N 个单位投出飞刀，每把 X 伤害`；
2. 日志 `[assassin] 灾兆群袭发动 player=… target=… thrown=N damageEach=…`；
3. 对 boss 右键：仍是升级前的「玩家侧处决动作 + 攻击力 ×3」，**不出**飞刀；
4. 只学了死兆的存档：行为与 0.5.13 完全一致（← 这是「其他不变」的判据）。

**已知限制**：

- 飞刀只结算**敌对单位**：宠物 / 队友 / 村民 / 动物 / 水生生物一律跳过（0.5.15 起，
  见下面的「友善单位」段）。飞刀伤害走 `playerAttack` 伤害源，PvP 关闭时也不会伤到其他玩家。
- 飞刀伤害在命中时结算（5 格内最远 4 tick），目标中途消失则这把刀作废。
- 瞬影杀击杀后不再处决、也不再「预判即刷新冷却」：目标要真的被飞刀打死才清零冷却。

**0.5.23：删掉「需要影子形态」提示（它会 100% 误报）**

用户反馈：灾兆群袭触发了，但隐身状态下也弹「灾兆群袭需要影子形态：先按鼠标侧键开启」，要求删掉。

**原因**（Forge 的双派发 + 出手破影叠加）：

1. 一次右键，Forge 派发**两次** `PlayerInteractEvent.EntityInteract`；
2. 第一次派发：`isStealthActive == true` → 处决 → `performExecution` 开头 `breakStealth(player, "execute")`
   ——**影形当场破除**；
3. 第二次派发：`isStealthActive` 已经 false，而 `canExecute`（背后 / 3 格）仍然成立
   → 命中 0.5.22 新加的「没隐身 → 提示」分支 → **玩家明明成功了却看到「需要影子形态」**。

两处修改（都在 `onEntityInteract`）：

- **删掉那条提示**：`!isStealthActive` 分支直接 `return`，文案 `isekai.message.calamity_hint_stealth`
  从 zh/en 一起删除（保留「需要站背后」那条——只有隐身时才可能走到，不会误报）；
- **入口提前去重**：用 `LAST_EXECUTION` + `AssassinRules.isDuplicateExecution` 把同一次右键的
  第二次派发在进入任何分支之前吞掉。以前去重只在 `performExecution` 内部，所以第二次派发
  仍会走完 `isSkillUsable → isStealthActive → …` 这串判断。

**验证**：`gradlew build` + `gradlew selfCheck` → 25 / 37 / 195 / **370**，exitCode 0。断言变化：

```
[PASS] 站位不对时给「需要站背后」提示
[PASS] 不再提示「需要影子形态」（成功处决破影后会被重复派发误报）
[PASS] 重复派发在入口就被吞掉（避免第二次派发走到任何分支）
```

**真机预期**：隐身 → 背后右键 → 只有 `灾兆群袭：向 N 个单位投出飞刀`，**不再**出现「需要影子形态」。

**0.5.22：右键没反应要说清原因（没隐身 / 站位不对）**

用户反馈：「点了灾兆群袭后在非 boss 生物背后右键无法触发丢飞刀，右键后完全没有反应」。

日志（19:51:38 启动 → 19:53:21 学 `calamity_swarm` → 19:53:30 退出）：**整段会话没有任何一次
`[assassin] 侧键：开启影子形态`**，也没有 `灾兆群袭发动`。也就是说右键时**没有处于影子形态**——
而处决的前置就是「影子形态开着（或暗影天性那一次）」，所以 `onEntityInteract` 在
`isStealthActive` 检查处直接 return，玩家看到的就是「右键完全没反应」。

根子在体验：**静默 return 没有任何反馈**。改法是把两种「姿势不对」变成带节流的动作栏提示：

```java
if (!isSkillUsable(player)) return;                 // 非刺客/武器不符：不插话
if (!isStealthActive(player)) {                     // 没隐身
    if (canExecute(player, target)) notifyHint(player, "…hint_stealth");   // 姿势对但没隐身
    return;
}
if (isFriendlyTarget(target, player)) return;       // 友善单位：普通交互
if (!canExecute(player, target)) {                  // 隐身了但站位不对
    notifyHint(player, "…hint_position");
    return;
}
```

`notifyHint` 有两条闸：**只在学了灾兆群袭时提示**（不打扰普通玩家的右键交互）+
`AssassinRules.NOTIFY_INTERVAL_TICKS`（60 tick）节流。

文案（zh/en 各一份）：

| key | 中文 |
|---|---|
| `isekai.message.calamity_hint_stealth` | 灾兆群袭需要影子形态：先按鼠标侧键开启 |
| `isekai.message.calamity_hint_position` | 灾兆群袭需要站在目标背后 3 格内 |

**验证**：`gradlew build` + `gradlew selfCheck` → 25 / 37 / 195 / **371**，exitCode 0。新增：

```
[PASS] 没隐身时给「需要影子形态」提示
[PASS] 站位不对时给「需要站背后」提示
[PASS] 提示只在学了灾兆群袭时出现（notifyHint 里判断 hasCalamitySwarm）
```

**真机用法（也是这次的排查结论）**：

1. 先按**鼠标侧键** → 动作栏「影子形态：开启」，日志 `[assassin] 侧键：开启影子形态`；
2. 站到怪背后 3 格内 → 右键 → 动作栏「灾兆群袭：向 N 个单位投出飞刀，每把 X 伤害」；
3. 如果忘了按侧键就右键 → 现在会提示「灾兆群袭需要影子形态：先按鼠标侧键开启」，
   而不是毫无反应。

**0.5.21：灾兆群袭的投掷动作改用真实存在的动画资源**

用户真机反馈：「点了灾兆群袭后在非 boss 生物背后右键处决是拦住了，但没有触发丢飞刀动作」。

日志（19:46:26）证明逻辑是走的：`[assassin] 灾兆群袭发动 … thrown=1 damageEach=12.0`。
**问题在表现层**：`playDaggerThrowAnimation` 的候选字段名（`DAGGER_THROW` / `DAGGER_THROW_ATTACK` /
`THROW_DAGGER` …）**在重生里根本不存在**——真机日志早已打过
`[resurrection] 没有找到投掷类动画（灾兆群袭将用原版挥臂表现）`，而 `player.swing()` 在
EF 战斗模式下几乎看不到，于是「什么动作都没有」。

`javap` 扫两个 jar 找到真实可用的资源：

| 来源 | 字段 | 类型 |
|---|---|---|
| 重生 | `CorruptAnimations.THROW_SKILL` / `THROW_SKILL2` | `ThrowSkillAnimation`（就是给投掷技能做的动作） |
| EF 本体 | `Animations.BIPED_JAVELIN_THROW` | `ReboundAnimation`（标枪投掷，通用动作） |

现在的探测顺序：`THROW_SKILL` → `THROW_SKILL2` → `BIPED_JAVELIN_THROW` → 退回原版挥臂。
并且 `calamitySwarm` 里先 `ensureBattleMode`：投掷动画是 EF 动作，不切战斗模式时
`playAnimationSynchronized` 可能被静默忽略。

**验证**：`gradlew build` + `gradlew selfCheck` → 25 / 37 / 195 / **364**，exitCode 0。新增：

```
[PASS] 投掷动作候选用重生的 THROW_SKILL（ThrowSkillAnimation）
[PASS] EF 本体的 BIPED_JAVELIN_THROW 作为兜底
[PASS] 不再使用不存在的 DAGGER_THROW 候选（真机日志证明它找不到）
```

**真机确认**：右键/瞬影杀触发灾兆群袭时，启动日志应出现
`[resurrection] 投掷动作已就绪: CorruptAnimations#THROW_SKILL`（或 `Animations#BIPED_JAVELIN_THROW`），
角色应做一个明确的投掷动作，飞刀带着 `CRIT` 尾迹飞向目标。

**0.5.20：瞬影杀击杀改走它的「背刺」入口**

用户口径：「把瞬影杀的击杀代码接入那个背刺的代码，其他保持不变」。

变更只有一处：`blinkStrike` 的 lethal 分支从 `CombatEvolutionBridge.forceExecute`（通用强制处决）
换成 **`CombatEvolutionBridge.tryAssassinate`（它自带的背刺入口）**。

为什么背刺更合适：瞬影杀的语义就是「瞬移到目标背后一击必杀」，而背刺用的是一套专门资源：

```java
// ExecutionHandler.tryAssassinate(ServerPlayer)
getEntityLookedAt(player, 2.0)                        // 准星 2 格内目标
+ isBehindTarget(player, target, 2.0)                  // 背后 60° 扇区
+ playerPatch.isEpicFightMode() && (canUseSkill() || canBasicAttack())
+ canAssassinate(...)                                  // 目标没锁定玩家、非 boss、无 ASSASSINATION_PROTECTION
→ ExecutionTypeManager.getAssassinationType(...)       // ← 背刺专用动画组（不是通用的 getExecutionType）
→ calculateExecutionPosition(...) + 算朝向（atan2 - 90）
→ OnExecutionStartEvent（可取消）
→ player.teleportTo(它算的站位) + ExecutionTask(动画命中帧伤害)
```

接入细节：

- 调用前先 `EpicFightBridge.ensureBattleMode(player)`——它要求玩家在 EF 战斗模式，
  否则 `tryAssassinate` 直接返回 false；
- 成功后：开隐身保护窗口（`max(20, totalTick+10)`）、登记兜底补刀、刷新瞬影杀冷却、动作栏提示，
  然后 **return**（不再走「下一 tick 交重生」那套）；
- **失败**（目标已经锁定玩家 / 不是人形骨架 / 通道缺失 / 配置关了背刺）→ 原样退回旧流程
  （`PENDING_BLINK_EXEC` → 重生 kneel → 手动播动画），行为与 0.5.19 之前一致；
- 成功后**不再打我们自己的伤害**：背刺的命中帧会结算。

**其他保持不变**（用户明确要求）：右键处决仍走 `entityForceExecute`；boss 仍只借动画
（`playExecutionAnimationOnly`）+ 我们结算攻击力 ×3；灾兆群袭下一切照旧走飞刀；
mixin 对 CombatEvolution 的拦截条件不变。

**验证**：`gradlew build` + `gradlew selfCheck` → 25 / 37 / 195 / **361**，exitCode 0。断言变化：

```
[PASS] CombatEvolutionBridge 暴露 tryAssassinate(玩家)（瞬影杀走背刺入口）
[PASS] 右键处决走 forceExecute（恰好 1 处）
[PASS] 瞬影杀击杀走 tryAssassinate（恰好 1 处）
```

**真机待确认**：

1. 未学灾兆时瞬影杀击杀目标 → 日志 `[combatevolution] 瞬影杀走背刺入口 player=… ok=true`
   紧跟 `[assassin] 瞬影杀击杀 → CombatEvolution 背刺 … 保护窗口=…t`；
2. `ok=false` 且目标已锁定你（战斗中）→ 属正常退回，日志随后应出现原来的
   `[assassin] 瞬影杀处决已排入下一 tick`；
3. 学了灾兆群袭 → 瞬影杀击杀仍走飞刀，日志里不应有 `背刺入口`。

**0.5.19：处决动画改走 CombatEvolution 通道 + 拦它的右键处决（方案 A）**

用户口径：「我们的瞬影杀和对 boss 背后处决动画不是弄了很久么，能不能走这个通道」+「方案 A 也做」。

### 为什么这个通道更靠谱（反编译证据）

`net.shelmarow.combat_evolution.execution.ExecutionHandler#entityForceExecute(a, t, force)`：

```java
LivingEntityPatch<?> ap = getEntityPatch(a, LivingEntityPatch.class);
LivingEntityPatch<?> tp = getEntityPatch(t, LivingEntityPatch.class);
if (tp == null || ap == null) return false;
if (force && !isTargetGuardBreak(targetAnim, tp)) return false;   // force=false 跳过破防要求
if (!canExecute(a, ap, t, tp)) return false;                     // 只要求：存活 + 未在重复处决 + 目标人形骨架 + 手持武器
Type type = getExecutionType(ap, tp);
ExecutionTransform transform = calculateExecutionPosition(level, a, t, type.offset());  // ← 站位它自己算
if (transform != null) {
    if (!EVENT_BUS.post(new OnExecutionStartEvent(ap, tp, type))) {
        a.setDeltaMovement(ZERO); t.setDeltaMovement(ZERO);
        a.teleportTo(transform.position());
        TickTaskManager.addTask(t.getUUID(), new ExecutionTask(a, t, type, transform, type.totalTick()));
        return true;
    }
}
```

对比我们试过的三条路：

| 方案 | 硬前置 | 站位 | 结果 |
|---|---|---|---|
| EF 本体 `BLADE_RUSH_EXECUTE_BIPED` | 无，但它是 Blade Rush 第二段 | 不管 | 人被扔上天（已废弃） |
| 重生 `Execute#executeTarget` | 目标动画必须 == `BIPED_KNEEL` | 它算 | 真机目标停在 LinkAnimation → 静默不播 |
| 手动播重生 `*_EXECUTE` | 无 | 靠自己 | 能播，但跨格处决穿模 |
| **CombatEvolution `entityForceExecute`** | 存活 + 人形骨架 + 手持武器 | **它算（`canStandHere`) ** | 本次采用 |

另外：`ExecutionTask.onStart/onTick/onFinish` 里**没有伤害代码**（只加 `FULL_STUN_IMMUNITY` /
`ON_EXECUTION` 效果与 `ASSASSINATION_PROTECTION` 保护），伤害来自它那套处决动画的命中帧。
这意味着「只播动画」和「真处决」必须分开处理。

### 接入方式（新增 `skill/CombatEvolutionBridge`，纯反射）

| 方法 | 用途 |
|---|---|
| `forceExecute(player, target)` | 反射 `entityForceExecute(player, target, false)` —— **真处决**（动画+站位+命中帧伤害） |
| `playExecutionAnimationOnly(player, target)` | 反射 `ExecutionTypeManager.DAGGER_TYPE` 的 `executionAnimation()` / `executedAnimation()`，只用 EF 的 `playAnimationSynchronized` 播，**不结算伤害** |
| `executionTicks()` | 读 `Type.totalTick()`，用于兜底补刀与隐身保护窗口 |

接入点：

1. **右键处决（非 boss，未学灾兆）**：先 `forceExecute`；成功就登记兜底补刀（窗口 = `max(20, totalTick+10)`）并且**不再打自己的伤害**（它会结算）；失败退回重生 `executeTarget`；再失败才走本地表现。
2. **瞬影杀击杀（未学灾兆）**：先 `forceExecute`；成功直接返回（不再排「下一 tick 交重生」）；失败退回原流程。
3. **boss（未学灾兆）**：只调 `playExecutionAnimationOnly` + 自己结算攻击力 ×3 —— **绝不能走 `forceExecute`**，它那套是真处决，会把 boss 秒了。

### 方案 A：拦它自己的右键处决

新增 `mixin/common/CombatEvolutionAssassinateMixin`，对 `ExecutionHandler` 注入两个 HEAD：

- `tryAssassinate(ServerPlayer)` —— 背刺（背后 60°、≤2 格）
- `tryExecute(ServerPlayer)` —— 正面处决（准星 4 格）

**两个都要拦**：发包处理是「先 `tryAssassinate`，失败再 `tryExecute`」，而 `tryExecute` 的
`canExecute` 很宽松（存活 + 人形骨架 + 手持武器），只拦背刺的话正面/侧面右键仍会被它处决。

条件与飞刀路由同一份口径：`SkillEffects.hasCalamitySwarm(learned)` → 返回 false。
没学灾兆的玩家、其他角色、招架/耐力条处决全部不受影响。

**验证**：`gradlew build` + `gradlew selfCheck` → 25 / 37 / 195 / **359**，exitCode 0。新增 7 条：

```
[PASS] mixin 配置登记了「拦截 CombatEvolution 右键处决」的注入
[PASS] 拦截同时覆盖背刺与正面处决两个入口（只拦一个仍会被它处决）
[PASS] 拦截条件用「学了灾兆群袭」（源码含 hasCalamitySwarm）
[PASS] CombatEvolutionBridge 暴露 forceExecute(玩家, 目标)
[PASS] CombatEvolutionBridge 暴露 playExecutionAnimationOnly(玩家, 目标)
[PASS] 本流派有两处调用它的处决通道（右键 / 瞬影杀）
[PASS] boss 只播它的动画、不进它的处决任务（否则 boss 会被真处决）
```

⚠ **构建前提**：`build.gradle` 新增 `combatEvolutionJar` 变量（compileOnly），路径
`D:/mc/史诗战斗/versions/测试/mods/CombatEvolution-2.3.6-Forge-1.20.1.jar`，换版本时改这一行。

**真机待确认**：

1. 启动日志应出现 `[combatevolution] 处决通道已就绪: …#entityForceExecute` 与
   `Mixing common.CombatEvolutionAssassinateMixin into net.shelmarow.combat_evolution.execution.ExecutionHandler`；
2. 未学灾兆时对普通怪右键 → 日志 `[assassin] 处决已交给 CombatEvolution …`，目标应被它那套动画处决；
3. 未学灾兆时对 boss 右键 → 日志 `[combatevolution] 只播处决动画（不伤害）… played=true`，
   boss 只掉攻击力 ×3、**不会死**；
4. 学了灾兆群袭 → 右键只投飞刀，**没有** CombatEvolution 的处决（日志里不应有
   `[combatevolution] 强制处决`）。

**0.5.18：右键的处决动画来自第三方 —— 用 mixin 关掉重生的右键入口**

用户真机复查：「在非 boss 生物正背后右键还是会触发处决动画」。新 jar 的日志（18:44）显示
**本模组确实走的是飞刀**，而且飞刀已经在渲染：

```
18:44:14.824 [assassin] 灾兆群袭发动 … target=entity.minecraft.zombie thrown=1 damageEach=12.0
18:44:14.834 [render] 首次渲染灾兆飞刀 entityId=581 item=netherite_dagger
```

没有 `boss 处决`、没有 `处决已交给重生`、没有 `executed`。那动画是谁播的？**反编译重生的 jar 得到答案**：

```java
// net.corruptdog.cdm.skill.identity.Execute（重生 0.20.12.2）
public static void onRightClickEntity(PlayerInteractEvent.EntityInteract event) {
    PlayerPatch patch = EpicFightCapabilities.getEntityPatch(event.getEntity(), PlayerPatch.class);
    if (patch == null || !CDConfig.CAN_EXECUTE.get()) return;
    executeTarget(event.getEntity(), event.getTarget());   // ← 完全不看 event.isCanceled()
}
```

它**自己就是 `EntityInteract` 的监听器**，而且**不检查事件是否已被取消**。
所以本模组在 `onEntityInteract` 里 `setCanceled(true)` 对它完全无效——只要目标此刻满足它内部的
`isAnimationValid`（目标停在 `BIPED_KNEEL` 或某个 LongHit 动画）与 `canBasicAttack()`，
右键就会演一次它的处决。

**改法**：新增 common mixin `mixin/common/ResurrectionExecuteMixin`，在它这个方法 HEAD 处判断
「玩家学过灾兆群袭」→ `cancel()`。

```java
@Mixin(targets = "net.corruptdog.cdm.skill.identity.Execute", remap = false)
public abstract class ResurrectionExecuteMixin {
    @Inject(method = "onRightClickEntity", at = @At("HEAD"), cancellable = true, remap = false)
    private static void isekaiLife$skipRightClickExecution(
            PlayerInteractEvent.EntityInteract event, CallbackInfo callback) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.level().isClientSide) return;
        if (SkillEffects.hasCalamitySwarm(SkillTreeData.learned(player))) callback.cancel();
    }
}
```

**只切右键，不动招架/耐力条**：重生那两条路径不经过 `onRightClickEntity`，
用户口径「第三方自己触发的处决不改」保持不变。

⚠ **构建前提**：mixin 注解处理器要校验 target 存在，所以 `build.gradle` 用 `compileOnly`
引入了目标实例里的重生 jar（`resurrectionJar` 变量，路径不存在时跳过；但那样 mixin 会编译失败）。
换整合包版本时改这一行路径即可。

⚠ `remap = false` 必须写：目标类与方法是第三方自己的名字，不参与 MCP/SRG 重映射。
`isekai_life.mixins.json` 的 `required:false` + `injectors.defaultRequire:0` 保证
「没装重生 / 重生改版」时只是这条拦截静默失效，不会崩游戏。

**验证**：`gradlew build` + `gradlew selfCheck` → 25 / 37 / 195 / **352**，exitCode 0。新增 3 条：

```
[PASS] mixin 配置登记了「拦截重生右键处决」的注入
[PASS] 注入体按「学了灾兆群袭」取消第三方右键处决（源码含 hasCalamitySwarm）
[PASS] 注入体只切 onRightClickEntity（不碰招架/耐力条路径）
```

**真机确认**：启动日志里应出现
`Mixing common.ResurrectionExecuteMixin into net.corruptdog.cdm.skill.identity.Execute`；
之后对任何非 boss 背后右键，动作栏只有「灾兆群袭：向 N 个单位投出飞刀」，**不再有处决动作**。

**0.5.17：boss 也走飞刀 + 飞刀必须看得见**

用户真机反馈三条：「右键非 boss 还是触发了处决动画」「瞬影杀击杀没有触发动画」
「灾兆群袭下右键 boss 也应为丢飞刀」。日志（`D:\mc\史诗战斗\versions\测试\logs\latest.log`）确认了事实：

```
18:33:51.504 [assassin] 灾兆群袭发动 player=… target=entity.minecraft.zombie thrown=1 damageEach=12.0
18:34:17.251 [assassin] 瞬影杀击杀 → 灾兆群袭 … thrown=1 冷却待目标真死
18:34:35.179 [resurrection] boss 处决：只播玩家侧动画 player=… dual=true     ← 就是用户看到的 boss 处决
```

→ 右键逻辑**确实走了飞刀**（不是处决）；真正的问题是**飞刀看不见**，以及 boss 仍走处决分支。

**改法一：路由不再看 boss。** `executionRoute(boolean learnedCalamity, boolean isBoss)` →
`executionRoute(boolean learnedCalamity)`：学过灾兆群袭 → 本流派所有处决（右键 / 瞬影杀击杀 /
排队处决）都投飞刀，boss 不再播处决、不再吃「攻击力 ×3」。没学 → 完全旧行为。

> 加了一条**签名钉**：反射断言 `executionRoute` 只有 `(boolean)` 一个版本、不存在 `(boolean, boolean)`
> 重载——防止以后有人把 boss 开关加回来，「boss 又走处决」静默复发。

**改法二：飞刀慢下来 + 有余韵。** 原来 1.35 格/tick，5 格内 2–4 tick 就命中；服务端实体追踪器
往往来不及把 spawn 包发出去就 destroy，客户端几乎看不到刀（这就是「没有动画」的根因）。

| 项 | 0.5.16 | 0.5.17 |
|---|---|---|
| 速度 | 1.35 格/tick | **0.55 格/tick**（5 格 ≈ 9 tick / 0.45 秒） |
| 尾迹 | 无 | 每 tick 2 个 `CRIT` 粒子（即使实体没画出来也能看到刀光） |
| 命中 | 6 个粒子 | 14 个粒子 + `PLAYER_ATTACK_CRIT` 音效 |
| 诊断 | 无 | 渲染器**首次渲染**打一行 `[render] 首次渲染灾兆飞刀 entityId=… item=…` |

那行渲染日志是给真机排查用的：只看到服务端 `灾兆群袭发动`、看不到 `[render]`，说明是同步/注册
问题而不是「太快看不见」。断言侧也钉了 `SPEED_PER_TICK <= 0.8` 与 `MAX_LIFE_TICKS >= 15`。

**为什么「右键非 boss 像处决」**：服务端确实走的是飞刀（日志为证），玩家看到的动作是
`player.swing()`（EF 战斗模式下角色会做一次挥击/突刺），而飞刀又快到看不见——两件事叠起来
就像「播了个处决但没效果」。飞刀可见之后，这个误判会消失。

⚠ 如果下次仍然「右键看到处决动画」，先看日志有没有 `灾兆群袭发动`：
- 有 → 动画来自 EF 的客户端挥击预测或第三方（重生）自己的处决，不是本模组；
- 没有 → 技能没学到（`/isekai skill learn calamity_swarm`）或被死兆互斥。

**验证**：`gradlew build` + `gradlew selfCheck` → 25 / 37 / 195 / **349**，exitCode 0。新增：

```
[PASS] 处决路由只有「学没学」一个入参（boss 不再单独处理）
[PASS] 飞刀速度 <= 0.8 格/tick（5 格至少 6 tick，客户端才收得到 spawn 包）
[PASS] 飞刀最长寿命 >= 15 tick
[PASS] 路由：学过 → 飞刀群袭（右键 / 瞬影杀 / 排队三处共用）
[PASS] 路由：没学 → 原处决（含 boss 的攻击力×3 分支）
[PASS] 灾兆群袭简介写明对 boss 同样生效 / 不再宣称「对 boss 保持 3 倍」
```

**0.5.16：灾兆群袭覆盖「本流派全部处决入口」，第三方处决不动**

用户口径：「把对非 boss 生物丢掷飞刀改为灾兆群袭下本流派的所有处决替换成丢飞刀；如果是招架等
导致怪物耐力条清空触发的史诗战斗重生自己的处决则不改，只改本流派技能的处决。」

本模组**自己发起**的处决入口一共三个，全部受 `AssassinRules.executionRoute` 保护：

| # | 入口 | 保护点 |
|---|---|---|
| 1 | 右键处决 `performExecution` | 在 boss 分支之前判断，灾兆时 `calamitySwarm` 后 return |
| 2 | 瞬影杀击杀 `blinkStrike`（lethal 分支） | 同一个路由；灾兆时不排 `PENDING_BLINK_EXEC`，直接投刀 |
| 3 | **排队中的瞬影杀处决** `tickPendingBlinkExecute` | 0.5.16 新加：执行那一刻再判一次路由（排队期间学会技能 / 目标变 boss 都能正确切换） |

第 3 条是这次补的漏洞：以前只在 `blinkStrike` 那一刻判路由，排队后学会灾兆群袭，2 tick 后
仍会照常播处决。现在 `tickPendingBlinkExecute` 在目标校验之后、EF 就绪检查之前再判一次。

**第三方（重生）自己的处决不改**：招架成功 / 打空耐力条等由「史诗战斗：重生」内部监听 EF 事件
后自己调 `Execute#executeTarget`，**不经过本模组的任何方法**。我们没有订阅、也没有拦截它的处决
事件；本模组唯一的反射调用点是 `EpicFightBridge.execute(...)`，只在上面 1 / 3 两个入口出现
（源码里恰好 2 处，自检会钉住这个数量）。

**验证**：`gradlew build` + `gradlew selfCheck` → 25 / 37 / 195 / **348**，exitCode 0。新增 3 条：

```
[PASS] 源码可读（selfCheck 需在工程根目录运行）
[PASS] 排队中的瞬影杀处决也走灾兆路由（tickPendingBlinkExecute 内引用 executionRoute）
[PASS] 本流派调用重生处决的入口恰好 2 处（右键 / 瞬影杀排队）
```

第 2 条是**按方法名切源码方法体**做的：字节码常量池只能证明「类里引用了 executionRoute」，
分不清是哪个方法引用的；要钉「这条入口也接了」只能读源码。第 3 条是**数量钉**：以后谁再新开
一个处决入口却忘了接灾兆路由，这条会先红。

⚠ 这两条要求 selfCheck 在工程根目录运行（`gradlew selfCheck` 默认如此）。用 IDE 直接跑
`SelfCheck` 时工作目录可能不同 → 会红，按提示切到工程根即可。

**0.5.15 补充：瞬影杀击杀分支也接灾兆群袭**

用户口径：「瞬影杀也要改」。做法与右键处决**共用同一份路由**，不是复制一份 if：

```java
// AssassinRules
public enum ExecutionRoute { EXECUTE, CALAMITY_SWARM }
public static ExecutionRoute executionRoute(boolean learnedCalamity, boolean isBoss) {
    return learnedCalamity && !isBoss ? ExecutionRoute.CALAMITY_SWARM : ExecutionRoute.EXECUTE;
}
// 兼容旧方法名
public static boolean calamityBranchActive(boolean learned, boolean isBoss) {
    return executionRoute(learned, isBoss) == ExecutionRoute.CALAMITY_SWARM;
}
```

- `performExecution`（右键处决）与 `blinkStrike`（瞬影杀击杀分支）**都**问 `executionRoute`，
  字节码核对过：两个方法里各出现一次 `hasCalamitySwarm → executionRoute → CALAMITY_SWARM → calamitySwarm`；
- 瞬影杀击杀分支改成：**不处决**、直接向周围投飞刀（目标本身也在 5 格内，会吃一把刀）；
- **冷却不再预判刷新**：原来 `isLethal` 成立就 `setBlinkReady(now)`，现在改成
  「投刀后记 `BLINK_KILL_WATCH`（目标 id + 20 tick 截止），`tickBlinkKillWatch` 在目标真死时清零冷却」。
  理由：`isLethal` 只是下界估算，飞刀还要再走一次 `hurt`；预判成功但没打死时刷新冷却等于白送一次瞬影杀。
- 保护窗口 `protectStealth` 覆盖 `CALAMITY_WATCH_TICKS=20`（飞刀最长寿命），击杀期间不破影。

**0.5.15 补充：友善单位不造成伤害**

用户口径：「宠物，队友这种友善单位不造成伤害」。判定收敛到 `AssassinRules.isCalamityVictim`
（纯函数，selfCheck 五行钉住），再由 `AssassinHandler#isFriendlyTarget` 读三个事实：

| 判据 | 读法 |
|---|---|
| 队友 | `candidate instanceof Player` |
| 宠物 / 被驯服 | `candidate instanceof OwnableEntity && getOwnerUUID() != null` |
| 非敌对（动物 / 村民 / 水生 / 环境生物） | 不是 `monster.Enemy` 且 `getType().getCategory() != MobCategory.MONSTER` |

三条路径全部复用同一个 `isFriendlyTarget`：

1. **右键处决**：`onEntityInteract` 在 `canExecute` 之前判断，友善目标直接 return（不取消事件）→
   村民交易、给宠物喂食等默认交互照常；
2. **瞬影杀选目标**：`selectBlinkTarget` 过滤友善目标 → 准星对着村民/宠物时提示「没有可选取的目标」；
3. **飞刀范围**：`calamitySwarm` 的 predicate 过滤 → 5 格内的宠物/队友/村民不吃刀。

**验证（0.5.15）**：`gradlew build` + `gradlew selfCheck` → 25 / 37 / 195 / **345**，exitCode 0。新增 15 条：

```
[PASS] 路由：学过 + 非 boss → 飞刀群袭（右键与瞬影杀共用）
[PASS] 路由：学过 + boss → 原处决（boss 不受影响）／没学 + 非 boss／没学 + boss
[PASS] 友善判定：自己 / 队友 / 宠物 / 非敌对 → 不挨打；敌对生物 → 挨打
[PASS] 瞬影杀击杀验证窗口 = 20 tick／不短于飞刀最长寿命
[PASS] 处决 / 瞬影杀真的调用了统一路由（字节码常量池命中 executionRoute）
[PASS] 友善过滤真的接进了目标选择（字节码常量池命中 isFriendlyTarget）
[PASS] 瞬影杀击杀验证真的接进了 tick（字节码常量池命中 tickBlinkKillWatch）
```

⚠ 注意：右键处决**以前能对村民用**（隐身 + 背后就处决），0.5.15 起友善目标直接放行。
这是「友善单位不造成伤害」的直接结果，不是回归。

**真机待确认（0.5.15 增量）**：

1. 学灾兆群袭 + 瞬影杀击杀一只僵尸 → 不应出现处决动画，而是飞刀飞出；日志
   `[assassin] 瞬影杀击杀 → 灾兆群袭 player=… thrown=… 冷却待目标真死`，
   飞刀命中后紧跟 `[assassin] 瞬影杀击杀验证通过（目标已死）→ 冷却清零`；
2. 若目标有护甲没打死 → 日志 `瞬影杀击杀验证：目标仍存活，冷却按普通规则走`，冷却不刷新；
3. 站在一只驯服的狼 / 队友 / 村民旁边开飞刀群袭 → 它们**不掉血**，日志 `thrown=` 的数字里不含它们；
4. 右键自己的宠物 / 村民 → 不处决、不弹提示，村民交易正常打开。



**⛔ 半透明盔甲为什么改成「隐藏」**：正式实例上「下界合金甲仍然显形」——`HumanoidArmorLayer#renderModel`
在 official 与 SRG 两套映射下签名不同（SRG：`m_289609_(…, HumanoidModel, ZFFFL, String)`），
写死的 `@Redirect` 目标对不上就静默失效（`defaultRequire: 0` 不崩，只是没效果）。
现在只打一个点：`RenderLayer#render`（SRG `m_6494_`，无重载、参数恒定）的 HEAD，隐身时 `ci.cancel()` 整层跳过。

---

### ㉒ 第七天赋「极限切割」：显形半额处决 + 0.7 秒招架窗口（0.5.24，0.5.25 补触发键，0.5.26 移到死兆/灾兆之后并去掉站位限制，0.5.27 招架改为「窗口内被攻击」）

**用户口径**（原话）：「在显形状态下，玩家勉强可以打出一次处决；该处决造成正常处决一半的伤害，
若为灾兆群袭也为一半伤害。本次处决还要做招架判定：判定窗口是动作开始后的 0.7 秒内，
其中 0.4 秒内属于完美招架。招架成功（0.7 秒内）时，这次处决打出正常处决的伤害。
完美招架（0.4 秒内）时，打出正常处决的伤害，并进入隐身状态。超过 0.7 秒仍未招架，
则只结算半额处决伤害。该技能选择死兆和选择灾兆群袭均可学习；若学习灾兆群袭则处决动画不做伤害，
动画结束后会沿用灾兆群袭的投掷飞刀造成伤害。」

**逐条落地**

| # | 规则 | 落地位置 |
|---|---|---|
| 1 | 触发：**鼠标侧键4 + 右键**；显形 + 勉强一次 + 半额 | `ClientForgeEvents#onInteractionKey`（取消这次右键）+ `onClientTick`（右键按下边沿发 `ExtremeSlashPacket`）→ `AssassinHandler#extremeSlashByKey`（服务端用准星锥形选目标，**不要求背后/贴身**）+ `SkillEffects.ASSASSIN_EXTREME_SLASH_HALF_DAMAGE_MULTIPLIER = 1.5` |
| 2 | 0.7 秒窗口 / 0.4 秒完美 | `AssassinRules.EXTREME_SLASH_PARRY_WINDOW_TICKS = 14` / `EXTREME_SLASH_PERFECT_WINDOW_TICKS = 8`（两端都含，与 `PerfectBlockWindow` 同口径） |
| 3 | 0.7 秒内招架 → 正常处决伤害 | `AssassinRules.extremeSlashOutcome(≤14) → PARRY`；`extremeSlashDamage(PARRY) = 攻击力 × 3`（与 boss 处决同一个 `ASSASSIN_EXECUTION_DAMAGE_MULTIPLIER`） |
| 4 | 0.4 秒内完美 → 正常伤害 + 隐身 | `outcome = PERFECT`；`settleExtremeSlash` 结算后 `PlayerData.setShadowForm(true)` + `applyInvisibility(player)`（复用常驻影子形态那一套） |
| 5 | 超过 0.7 秒 → 半额 | `extremeSlashOutcome(>14) → HALF` |
| 6 | 死兆 / 灾兆群袭都能学 | `SkillNode.EXTREME_SLASH` 放在 **(5,1)**（死兆右侧、死兆/灾兆之后），前置 **「死兆 或 灾兆群袭」二选一**（`requiredId = death_omen` + `alternateRequiredId = calamity_swarm`）、**不进互斥组**；界面画两条前置连线，面板加宽到 526 / DETAIL_X 372 给第 5 列留位置 |
| 7 | 学灾兆：动画不做伤害，动画结束后投飞刀 | `startExtremeSlash` 只调 `playExecutionAnimationOnly || playPlayerExecutionAnimation`（两者都不结算伤害、不调 `forceExecute`）；`settleExtremeSlash` 在 `SkillEffects.hasCalamitySwarm` 时调 `calamitySwarm(player, each)`，每把 `1.5 倍 / 2 倍` 换算见 `extremeSlashCalamityDamage` |
| 8 | 不新建动画、复用 boss 那套 | 与 `performExecution` 的 boss 分支同一段两行调用顺序（CombatEvolution 匕首处决资源 → 重生 `DAGGER_EXECUTE`） |
| 9 | 完美招架判定复用 PerfectBlock | `compat/PerfectBlockListener` 把 `PERFECT_BLOCK` 与 `PERFECT_DODGE` 都转发给 `AssassinHandler#onPerfectParry`；本模组不判定「什么算完美」，只把事件时刻映射回 `now - startTick`。**0.5.27 起主信号改为「窗口内被攻击」**（`onExtremeSlashHurt`）：真机日志证明 EF 的处决动画锁死格挡/闪避，姿态探针恒 false、完美事件也不可能落在窗口里；被攻击时 0.4 秒内 = 完美、0.7 秒内 = 招架成功 |

**几个实现细节（踩过/想过的地方）**

- **窗口必须在显形 branch 之前 tick**：`onPlayerTick` 的 `if (!shadowForm && !instinctActive) { … return; }`
  会让显形玩家提前退出，所以 `tickExtremeSlash(player)` 放在 `applyArmorEfficiency` 之后、该 return 之前。
- **触发是组合键，不是普通右键**（0.5.25）：客户端在 `InteractionKeyMappingTriggered` 里把这次右键取消，
  同时在 `onClientTick` 按「侧键4 按住 + 右键按下边沿」发一次 `ExtremeSlashPacket`；服务端 `extremeSlashByKey`
  用准星锥形选目标（`selectBlinkTarget`：16 格、±60°、有视线、非友善，**不要求背后/贴身**）。
  **显形状态下的普通右键恢复纯交互**（开箱 / 喂食 / 交易），否则右键又会变成显形刺客的处决键，
  和 0.4.0 修掉的问题同形。组合键与瞬影杀「侧键4 + 左键」共用 `shadowHeld / comboConsumed`：
  一次按住侧键只消费一次，松开时不再切换形态。
- **节点位置与「二选一」前置**（0.5.26）：`EXTREME_SLASH` 从 (4,0) 移到 **(5,1)**（死兆 / 灾兆之后）；
  前置是「死兆 或 灾兆群袭」二选一（`requiredId = death_omen` + `alternateRequiredId = calamity_swarm`，
  见 `SkillNode.alternateRequired()`）。`SkillTreeRules.canLearn` 认「任一已学」，`childrenOf` 把备选也算一条子边，
  所以遗忘死兆/灾兆时会正确级联到极限切割；界面 `PANEL_WIDTH 470→526`、`DETAIL_X 316→372`
  （第 5 列最右 364 < 372 不压详情面板），`renderTree` 对 required 与 alternate 各画一条连线。
  缺前置的提示改成「「极限切割」需要先学「死兆」或「灾兆群袭」」（`isekai.message.skill_missing_any`）。
- **组合键归属纯函数**：`AssassinRules.extremeSlashComboAction(assassin, learned, invisible)`，只有
  「刺客 + 学过 + 显形」才拦；隐身时放行给既有的右键处决。协议版本 9 → 10（新包）。
- **只升不降**：`ExtremeSlashOutcome` 枚举顺序 `HALF < PARRY < PERFECT`，`AssassinRules.betterOf` 只会往上盖；
  先到的招架不会压掉后到的完美。
- **招架信号（0.5.27 修正）**：EF 的 `AttackAnimation` 状态写死 `CAN_SKILL_EXECUTION=false` /
  `CAN_BASIC_ATTACK=false` / `INACTION=true`（`epicfight-src/AttackAnimation.java`），而 CombatEvolution 的
  处决动画就是 AttackAnimation → 处决那 0.7 秒里玩家无法格挡/闪避（测试实例 7 次全 HALF 的根因）。
  现在招架改为 `onExtremeSlashHurt`：**窗口内被别的生物攻击一次** → 0.4 秒内 = PERFECT、
  0.4–0.7 秒 = PARRY、超过 = 保持 HALF；`onPerfectParry`（完美格挡组事件）保留为加分信号。
  `tickExtremeSlash` 只负责到点结算，不再读姿态探针。
- **结算顺序**：非灾兆先 `target.hurt` 再进入隐身（避免「刚隐身就被自己这一刀破掉」）；
  灾兆的飞刀是异步伤害，进入隐身前先 `protectStealth(now + CALAMITY_WATCH_TICKS)`，否则飞刀命中会触发「出手即暴露」。
- **去重**：与右键处决共用 `LAST_EXECUTION`（8 tick），`startExtremeSlash` 也写这一条，Forge 的双派发在入口就被吞掉。
- **「勉强一次」= 10 秒冷却**（`EXTREME_SLASH_COOLDOWN_TICKS = 200`，绝对游戏刻存 `isekai:extreme_slash_ready`）：
  用绝对刻而不是「每次进显形重置」，否则快速开关影子形态可以刷出无限处决。

**假设（用户要求列出）**

1. **「勉强一次」= 每次使用后 10 秒冷却**；冷却期间再按组合键只给一条「冷却 N 秒」提示，普通右键不受影响。
   完美招架进入隐身之后，后续处决走既有隐身链路，不受这条冷却影响。
2. **0.4–0.7 秒区间判「招架成功」（全额、不隐身）**；**完美 = 0.4 秒内被攻击**。
   PerfectBlock 的完美事件仍转发进来作为加分信号，但处决动画期间通常不可达（见实现细节）。
3. **「正常处决伤害」= 攻击力 × 3**（与 boss 处决同一个常量）；半额 = 1.5 倍。
   灾兆群袭时「正常」= 每把 ×2（既有灾兆口径），半额 = 每把 ×1。
4. **不额外联动死兆**：极限切割算一次处决，但不调 `applyOmenOnExecution`（需求里没有提易伤，
   按「不要自行添加机制」处理）；若以后要让死兆吃极限切割，只需在 `settleExtremeSlash` 末尾加一行。
5. **对 boss 与普通生物一视同仁**：需求没有区分 boss，所以极限切割对 boss 也走「半额 / 全额」自己的结算，
   不走第三方真处决、也不会把 boss 秒掉。
6. **不要求站位 / 朝向**（0.5.26，用户口径「不应有必须在身后等其他限制」）：组合键触发后用准星选目标
   （16 格、±60°、有视线、非友善），直接播放处决动画再做招架判定；不再检查背后 120° 或 3 格。
7. **节点「在死兆和灾兆之后」= 第 5 列 + 二选一前置**：极限切割不挂在某一条分支下面（那会要求先学死兆），
   而是「死兆 或 灾兆」都能解锁它；两条前置线在技能树界面上都画出来。

**验证**

- `gradlew build` + `gradlew selfCheck` → `SELFCHECK 25 / CLASSCHECK 37 / SKILLCHECK 200 / ASSASSINCHECK 471`，0 失败，exitCode 0。
- 断言覆盖：节点结构 + 与死兆/灾兆双向可学性、14/8 tick 窗口、0/8/9/14/15 tick 的判定归属、
  `betterOf` 只升不降、半额/全额/灾兆倍率、冷却四态、组合键归属四条（刺客+学过+显形才拦）、
  `PerfectActionEvent → onPerfectParry` 接线、`isGuarding` 签名、`startExtremeSlash` 复用两个既有动画入口
  且不调 `forceExecute`、`calamitySwarm(player, each)` 接线、客户端发包 + 取消右键 + `NetworkHandler`
  注册 + 协议版本 10 + 包处理器引用 `extremeSlashByKey`、
  准星选目标（`selectBlinkTarget`）且入口不调 `canExecute`、
  图标 32×32 与「不与死兆/灾兆同图」、12 个 lang key。
- **dev 真机（无 Epic Fight / PerfectBlock），组合键路径**：
  - 生成世界 + `/isekai oath sign assassin` + 学 6 个节点（死兆 → 极限切割）+ 钻石剑（攻击力 7）；
  - 技能树界面：极限切割在**第 5 列、死兆右侧**，死兆与灾兆群袭各有一条前置线连过去（截图 96）；
  - **按住侧键4 + 右键**（0.5.26 起不要求背后：僵尸**正面朝玩家**也能触发）→ 动作栏
    `极限切割：处决中，0.7 秒内招架可打出全额`，日志
    `[assassin] 极限切割发动（显形）… animation=false parryWindow=14t settle=30t`，
    1.5 秒后 `[assassin] 极限切割结算 attack=7.0 damage=10.5 outcome=HALF`（截图 97/98）；
  - 1 秒后再按一次组合键 → 日志 `[assassin] 极限切割键位被拒：冷却剩余 9s`；
  - 准星没有目标时 → 动作栏 `极限切割：准星没有可选取的目标` + 日志 `准星没有可选取的目标`；
  - **单按侧键4（不按右键）** → 状态行 `影子形态：是 / 隐身：是`，既有的形态切换语义没被组合键破坏。
  - **0.5.27 招架（窗口内被攻击）**：`/gamemode survival` + 僵尸（戴皮革帽防烧、NoAI）在面前，
    触发极切后立刻用 `/damage @s 1 minecraft:mob_attack by @e[type=zombie]` 制造一次受击：
    - `since=5t`（0.25 秒）→ 日志 `判定 PERFECT` + 结算 `damage=21.0 outcome=PERFECT` + `完美招架 → 进入隐身`；
    - `since=11t`（0.55 秒）→ 日志 `判定 PARRY` + 结算 `damage=21.0 outcome=PARRY`（不隐身）；
    - 没受击 / 窗口外受击 → `damage=10.5 outcome=HALF`。
  - 截图归档：`docs/shots/90~98`（ready / 半额 10.5 / 冷却 8s / 组合键触发 / 半额结算 /
    单按侧键切形态 / 技能树新位置 / 正面目标 / 正面半额）。

**测试实例日志体检（2026-11-21 20:53–20:56，`D:\mc\史诗战斗\versions\测试`）**

- 23 条极限切割记录：**7 发动 / 7 结算 / 7 冷却拒绝 / 2 准星无目标 / 0 招架**；
- 动画：`animation=true` + `[combatevolution] 只播处决动画（不伤害）… played=true`（与 boss 分支同一条通道）；
- 伤害：zombie/skeleton `damage=9.0`（攻击力 6 × 1.5）；creeper 走灾兆 `thrown=1 each=6.0`（6 × 1）；
- 无任何 `com.example.isekai_life` 异常堆栈；PerfectBlock 已加载（`perfect block window = 8t`）；
- **7 次全是 HALF** 的根因：EF 的 `AttackAnimation` 锁死 `CAN_SKILL_EXECUTION/CAN_BASIC_ATTACK`，
  处决期间玩家无法格挡/闪避 → 0.4/0.7 判定没有输入来源。0.5.27 已改为「窗口内被攻击」（见 §㉒ 假设 2 与已知限制 40）。

**待真机确认（需要 `TEST_INSTANCE` 的 EF + PerfectBlock）**

1. 处决动画是否真的播出来（`animation=true` + `[resurrection] boss 处决：只播玩家侧动画` / `[combatevolution] 只播处决动画`）；
2. 处决动画期间按格挡/闪避能否让 `isGuarding` 变 true——EF 的动作锁可能让它永远 false，
   若如此，0.4–0.7 的「招架成功」只能靠 PerfectBlock 的事件，需要再看要不要放宽；
3. 完美招架（0.4 s 内）是否给出 `outcome=PERFECT` + 结算后隐身（动作栏「已进入隐身」）；
4. 学灾兆群袭时，动画结束后是否投出飞刀、每把伤害是 1 倍（HALF）或 2 倍（PARRY/PERFECT）。

**已知限制**

- 「招架」= 处决窗口内进入 EF 的防御/闪避姿态，或收到 PerfectBlock 的完美事件；不另做按键、朝向、体力判定。
- 动画期间玩家被 EF 锁动作，若真机上做不出防御动作，极限切割会退化成「显形半额处决」（数值仍然正确）。
- 死兆的易伤不作用在极限切割上（见假设 4）。

---

## 6. 下一步（唯一未完成的事）

### 6.4 刺客「暗杀专家」在测试实例的验收步骤（0.4.0）

**0.4.0 相对 0.3.1 改了三件事，全部由真机反馈驱动**：

1. **隐身改到鼠标侧键**：默认 GLFW 鼠标 4（拇指侧键）切换「影子形态」。蹲着走位不再自动隐身，
   蹲着右键也不会再把村民/动物当处决目标（这两条正是「潜行处决大概率触发」的来源）。
2. **处决播 EF 动画，但不许飞**（0.4.1）：`BLADE_RUSH_EXECUTE_BIPED` 是 Blade Rush 第二段「跃起抓取」。
   现在两层保护同时生效——播前把坐标表压成玩家当前位置（防 `setPos` 到垃圾坐标），
   播后每 tick 把玩家钳进「横 1.6 / 上 1.2 / 下 2.0 格」的盒子（允许扑出去，扑不进天上）。
3. **隐身时盔甲整层不画**：半透明方案在 dev 有效、正式实例无效（方法映射对不上，见 §⑩），
   改成在 `HumanoidArmorLayer#render` 的 HEAD 直接 cancel，观感是「连甲一起消失」。

**步骤**：

1. jar 已在 `D:\mc\史诗战斗\versions\测试\mods\isekai_life-0.3.0.jar`（改完记得替换）；
2. PCL 启动「测试」，进世界，`/isekai oath sign assassin` → `/isekai skill learn assassination_expert`；
3. `/isekai assassin` 应显示：`暗杀专家：是`、`护甲效率：20.00%`、`影子形态：否`、处决入口可用；
4. **按鼠标侧键** → 聊天栏「影子形态：开启」，状态里 `影子形态：是`、`隐身：是`、`潜行：否`
   （三条同时成立，才说明「隐身已经和潜行解耦」）；
5. 第三人称（F5）看自己：应是「淡影 + 盔甲完全看不见」。再按一次侧键 → 立刻恢复显形；
6. 站到僵尸**背后** 3 格内 → 右键 → **应播放重生的处决动画**（人会被挪到目标身前，按手里武器不同动作不同），目标死亡；
   日志：`[assassin] executed ... handedToResurrection=true`。
   **必须手持武器**（重生内部要求 `playerPatch.getEntityState().canBasicAttack()`）；空手或硬直中会走兜底，
   日志出现 `重生处决未生效（多半是玩家不在 EF 战斗状态），已补刀`。
7. 同一次右键只应打印**一行** executed（双派发去重）；
8. boss（末影龙 / 凋灵 / 200 血僵尸）→ 右键 → 掉 `攻击力 × 3`，不处决；
9. **关掉影子形态**再对僵尸右键 → 应回到普通交互（不处决），这是「不再误触」的判据。

**没有侧键 / 侧键被占**：去「选项 → 控制 → 按键绑定 → 异世界生活」改绑；或直接用命令
`/isekai assassin shadow`（取反）/ `shadow on` / `shadow off`。

**注**：状态里 `潜行：否` 而 `隐身：是` 是**正确状态**，不是 bug。
### 6.1 三模组实机验证（优先级最高）

1. 把 `D:\mc\mod\异世界生活\build\libs\isekai_life-0.2.0.jar` 复制到
   `D:\mc\史诗战斗\versions\测试\mods\`
2. 启动那个实例，进世界，`/isekai oath sign berserker`，**再进技能树学会「无惧痛苦」**（0.2 起必须先学根节点），穿一套甲
3. 按 `/isekai state` 看三档比值，同时用下面四条逐一验：

| # | 操作 | 通过标准 |
|---|---|---|
| 1 | 原版剑打一下 | 池上涨，涨幅 = 目标实际掉血 |
| 2 | 史诗战斗重武器打一下 | 同上（EF 多段连击时每段独立结算） |
| 3 | 新生魔艺直接伤害法术 | 同上（范围法术逐目标分别结算） |
| 4 | 匠魂武器打一下 | 同上 |

**不通过的就写进「已知限制」，不要为它写适配代码。**

### 6.2 可能需要的数值微调

`config/isekai_life-common.toml` 里三个旋钮（改完 `/reload` 即生效）：

- `poolPerArmor`（默认 2.0）：觉得太脆就往上，太肉就往下
- `recoveryRatio`（默认 1.0）：回填系数
- `perHitPoolCapRatio`（默认 0.20）：单次回填上限

### 6.3 明确推到 1.1 的（不要在 1.0 里做）

第二条血誓 · 血条右侧暗红心渲染 · 刻印/取消的粒子与音效 · 池低于 20% 的屏幕边缘警示 · 痛苦计量条 / 护甲碎片 / 血怒层数 · 与 Epic Fight 技能树共用进度（已否决：两条曲线没法写验收表）

**0.2.0 之后新攒的**：玩家侧洗点界面 · 技能点成长来源（等级 / 任务 / 首杀） · 其余四职业的技能树与机制 · 狂战士技能树扩充（当前 5 节点、每支只有一个终端）

---

## 7. 环境事实

| 项 | 值 |
|---|---|
| 游戏版本 | 1.20.1 |
| 编译用 Forge | 47.3.0（`mods.toml` 写 `[47,)`） |
| 目标实例 Forge | **47.4.28**（`fmlloader-1.20.1-47.4.28`） |
| JDK | `D:\mc\moddev\jdk\jdk-17.0.20+8`（另有 `D:\mc\moddev\jdk21`） |
| 目标实例 | `D:\mc\史诗战斗\versions\测试`（旧路径 `D:\我的世界\史诗战斗\...` 已不存在） |
| 史诗战斗 | `epic-fight-20.14.17-mc1.20.1-forge.jar`（+20 余个 EF 附属） |
| 新生魔艺 | `ars_nouveau-1.20.1-4.12.7-all.jar` |
| 匠魂 | `TConstruct-1.20.1-3.11.2.166.jar`（+`Mantle-1.20.1-1.11.128.jar`） |

加载器确认为**标准 Forge**，不是 NeoForge + Sinytra。

---

## 8. 文件地图（`src/main/java/com/example/isekai_life/`）

```
IsekaiLife.java                  主入口：注册物品/创造页、Config、网络通道
Config.java                      8 个可调项（ForgeConfigSpec）
oath/BloodOath.java              血誓枚举（存档用字符串 id，不用 ordinal）
data/PlayerData.java             玩家 NBT：oath / points / pool / cap / schema
berserker/
  BerserkerMath.java             ★ 纯数学层，零 MC 依赖，可单测
  BerserkerAttributes.java       ★ 护甲压制 + 「跳过自己」的属性采样
  BerserkerHandler.java          ★ 全部运行时逻辑：伤害拦截/回填/生命周期/同步
command/IsekaiCommands.java      /isekai state|oath|skill|points|debug pool
item/ItemIsekaiLedger.java       手账物品（use + useOn 都要接，否则对着方块右键打不开）
entity/ThrownDagger.java         ★ 灾兆群袭的飞刀（自定义实体：飞行 → 命中结算 → 消失）
registry/ModItems.java           物品注册
registry/ModEntities.java        实体注册（thrown_dagger）
registry/ModCreativeTabs.java    创造页
network/                         7 个包 + SimpleChannel（PROTOCOL = "4"；v4 加了影子形态切换包）
client/
  ClientBerserkerData.java       客户端缓存：血誓 / 点数 / 池（只显示服务端给的值）
  ClientSkillTreeData.java       客户端缓存：已学节点 / 技能点
  BerserkerHud.java              HUD 池条
  BloodOathScreen.java           ★ 职业选择界面：五张卡（图标 + 名称 + 状态）+ 详情 + 刻印/技能树/关闭
  SkillTreeScreen.java           ★ 技能树界面：树状节点 + 连线 + 详情 + 学习/返回
  ClientModEvents/ClientForgeEvents/ClientScreens
  render/ThrownDaggerRenderer.java ★ 飞刀渲染：直接画同步过来的匕首 ItemStack（无自制模型/贴图）
  AssassinRender.java            ★ 隐身判断 + 是否跳过盔甲层（0.4.0：隐藏而不是半透明）
  AssassinRenderConstants.java   旧半透明方案的常量（现仅备用，不参与渲染）
  ClientKeys.java                ★ 影子形态键位（鼠标侧键 / GLFW_MOUSE_BUTTON_4）
mixin/client/
  HumanoidArmorLayerMixin.java   ★ 隐身时在 HumanoidArmorLayer#render 的 HEAD 直接跳过整层（0.4.0）
  EntityInvisibilityMixin.java   ★ 让「本地玩家自己」在隐身时仍被渲染（否则第三人称看不见自己）
skill/
  SkillNode.java                 ★ 节点目录（13 个节点：狂战士 6 + 刺客 7）
  SkillTreeRules.java            ★ 判定规则：能不能学/为什么不能 + DisplayState + forgetPlan
  SkillEffects.java              ★ 形态与数值：狂战士（40%/50%/血量池）+ 刺客（20%/50%/3 倍/2 倍）常量
  SkillTreeData.java             持久化：已学 id + 技能点 + 1.0 老档迁移 + forgetNodes
  SkillTreeHandler.java          服务端入口：学习/遗忘 → reapplyEffects（狂战士 + 刺客）→ 同步
  AssassinRules.java             ★ 刺客纯逻辑：身后 120°、3 格、boss 100 血阈值、飞刀 5 格/2 倍
  AssassinAttributes.java        ★ 刺客护甲效率修饰器（独立 UUID）+ 潜行移速修饰器
  AssassinHandler.java           ★ 刺客运行时：护甲/隐身/目标抑制/移速/右键处决/飞刀群袭
  EpicFightBridge.java           ★ EF/重生的动作反射桥（处决动画 + 投掷动画，失败降级 + 原因上报）

src/test/java/.../berserker/
  BerserkerMathChecks.java       25 条断言本体
  SelfCheck.java                 入口（main），现在跑四组断言
src/test/java/.../oath/
  ClassCatalogChecks.java        37 条：职业顺序 / id 唯一 / key 结构 / 五张图标存在且 32×32 / 五图互不相同
src/test/java/.../skill/
  SkillTreeChecks.java           195 条：结构 / 互斥 / 学习规则 / 效果换算 / 点数预算 / 图标与翻译

tools/
  gen_class_icons.py             生成 5 张职业图标 + 5 张技能图标（Pillow，32×32 像素画）+ tools/icon-preview.png
  gen_extreme_slash_icon.ps1     只生成「极限切割」图标（0.5.24；本机无 Python，用 System.Drawing 逐像素画）
  gen_calamity_icon.py           只生成「灾兆群袭」图标（三把扇形飞刀 + 血点），不重写别人的资源
docs/shots/
  00~03*.png                     0.1/1.0 轮：职业选择界面（悬停、筹备中、刻印、服务端拦截）
  10-class-list-signed.png       0.2 轮：职业列表（全中文）
  11-skill-tree-root-available.png  技能树初始：5 节点、技能点 3、根可学
  12-root-learned.png            学会根：点数 3→2、两支变可学
  13-exclusive-branch.png        学铁皮后血之淬炼被互斥（「已选另一分支」）
  14-not-enough-points.png       技能点 0 时二次呼吸「点数不足」
  15-locked-job-tree.png         剑士技能树：筹备中空状态
  16-state-suppressed.png        /isekai state：压制「已压制」（根节点生效）
  20-two-roots.png               血魔之怒：与无惧痛苦同列并列，两个根都是「可学」
  21-blood-demon-learned.png     学会血魔之怒：无惧痛苦转红框「已选另一分支」
  22-root-exclusive.png          点无惧痛苦：详情「已选另一分支」+ 分支全部未解锁
  23-state-armor-40.png          /isekai state：计入 20 / 实际生效 8 / 护甲效率 40.00% / 伤害转生命 50.00%
  24-lifesteal-50.png            自然回血关闭后：Health 7.5 → 9.5（4 点伤害回 2 点）
  25-server-exclusive.png        命令绕过界面学无惧痛苦 → 服务端回「互斥，只能选一个」
  30-exclusive-looks-locked.png  互斥后「无惧痛苦」与缺前置同态：灰框 + 「未解锁」，说明行写互斥
  31-forget-confirm.png          点一次遗忘：按钮变「确认遗忘」+ 底部「将遗忘 1 个，退还 1 点」
  32-forget-done.png             确认后：技能点回 3，两个根都恢复「可学」（互斥组解锁）
  33-cascade-confirm.png         级联确认：学根+分支后点遗忘根 → 「将遗忘 2 个技能，退还 2 点」
  34-cascade-done.png            级联执行：两个节点同时失效，点数回 3
  35-forgotten-effect-off.png    忘完 /isekai state：形态未激活、护甲效率 100%、实际生效 20
```

打 ★ 的是核心，改之前先读文件顶部注释——那里写了「为什么这么写」和「踩过的坑」。

---

## 9. 已知限制（已写进 README，不要让玩家自己发现）

1. 护甲归零期间，**史诗战斗的装备重量与移速会变化**——这是可预期副作用，不是 bug。
2. 只拦 `LivingDamageEvent`：若有模组绕过 `LivingEntity#hurt` 直接 `setHealth`（极少数处决类效果），那次伤害池子不吸收。
3. **保护附魔照常生效**（乘在护甲之后，与护甲值无关）；护甲韧性在护甲为 0 时不参与计算。
4. **基础 20 心不吃伤害回填**——严格按用户原话的直接后果，靠食物和药水。
5. 不区分近战与法术：只要 `source.getEntity()` 是玩家本人就回填；召唤物/宠物打死的怪不算。
6. PvP 默认回填（`pvpRecovery=true`），1.0 不做 PvP 数值分表。
7. HUD 是独立细条，**不是**血条旁的暗红心（原版 `renderHearts` 的抖动/吸收心/中毒心偏移无法稳定对齐）。
8. 职业列表里只有狂战士能刻印；其余四个是目录项（`BloodOath.available=false`）。
9. **刻印 ≠ 效果生效**：还要在技能树里学会根节点「无惧痛苦」。
10. 换分支只能 `/isekai skill reset`（OP 2），没有玩家侧洗点界面。
11. 筹备中职业的技能树是空状态页，没有节点。
12. 技能点没有成长来源，只有初始 3 点 + OP 命令。
13. **血魔之怒花不满技能点**：它只有 1 个节点（cost 1），学完剩 2 点无处可花（后续节点排到 0.3）。
14. **血魔之怒没有额外血量池**：HUD 池条在该形态下不显示（池上限恒 0），这是设计而不是 bug。
15. **吸血受最大生命限制**：`heal` 会 clamp 到 20；满血打怪不溢出、不转池。
16. **验收吸血必须先 `gamerule naturalRegeneration false`**：否则自然恢复会盖住吸血量，读数差永远算不成 50%。
17. **遗忘不可撤销**：退了点就是退了；要重建就重新学。
18. **忘光技能后职业还在**：只忘技能时护甲/吸血全部失效，但血誓保留（`/isekai oath clear` 才退职业）。
19. **`/isekai skill reset` 与「遗忘」并存**：前者一次清空并把技能点补回默认值（调试/验收用），
    两者都走「重算效果 + 同步」同一条路径。
20. **遗忘确认提示画在面板底部**：右侧详情区只有 120px 宽、纵向被描述和按钮挤满，长文案塞进去会被按钮压住半行。
21. **普通生物处决 = 交给「史诗战斗：重生」**（`Execute#executeTarget` 自己播 `*_EXECUTE` / `*_EXECUTED` 并结算伤害）；它静默失败时 20 tick 后本模组补刀；没装重生时退回「原地挥击 + 暴击音 + 血粒子」。旧的 `EXECUTION_USE_EF_ANIMATION` / `clampExecutionOffset` / 锚点守卫**已全部删除**（见 §⑩·旧 与 ⛔ 段），别再照着旧文档去找它们。
22. **dev 环境装不了 EF**（SRG vs official mappings 的 `NoSuchMethodError`），EF 只能在测试实例验；测试实例没有探针。
23. **「被发现」只认 `mob.getTarget() == 玩家`**：不做嗅觉/听觉建模，也不处理「玩家先攻击但生物尚未选目标」的窗口。
24. **boss 判定 = 末影龙 / 凋灵 / 最大生命 ≥100**：血量刚好 100 的普通精英也会走 3 倍伤害而不是处决。**boss 处决自 0.5.12 起会播玩家侧处决动作**（`playPlayerExecutionAnimation`），不播 `*_EXECUTED`、也不会被处决致死（见 §⑲）。
25. **boss 处决动作期间玩家被 EF 锁动作约 1.4 秒**：这是「对 boss 也要有处决动作」的代价；动画播不出来时（没装重生）只剩伤害，日志 `animation=false`。
26. **隐身时盔甲整层不画**（0.4.0）：`HumanoidArmorLayer#render` 的 HEAD 直接 cancel；自己看自己是「淡影 + 没有盔甲」。半透明版本在 dev 能跑、正式实例无效，已放弃（见 §⑩·旧 / §⑪）。
    于是原版用 0.15 alpha 渲染自己。别的玩家/怪物看到的行为一点没变（服务端不加载这些 mixin）。
27. **mixin 注入失败不会崩**（`isekai_life.mixins.json` 里 `required:false` + `defaultRequire:0`）：
    代价是万一某个注入点对不上，盔甲半透明会静默失效、退化成原版不透明盔甲，但处决与隐身淡影不受影响。
28. **构建必须带 `annotationProcessor 'org.spongepowered:mixin:0.8.5:processor'`**：删掉它 jar 里就没有 refmap，
    正式实例（SRG 方法名）下 mixin 找不到目标。dev 环境看不出这个问题。
29. **影子形态是侧键开关**（默认 GLFW 鼠标 4 = 拇指侧键）：没有侧键、或与别的模组抢键时，去「选项 → 控制」改绑，或用 `/isekai assassin shadow`（取反）/ `on` / `off`。
30. **影子形态「开着」≠「一定隐身」**：被生物锁定时隐身会被临时解除并提示，但开关保持——这是刻意设计，避免被发现一次就掉形态。
31. **处决只在影子形态下可用**：关着的时候右键就是普通交互（村民交易、给动物喂食照常）。
32. **侧键4+左键 的归属按「刺客 + 学过瞬影杀 + 隐身」判定**（0.5.13）：非隐身时放行给 Epic Fight 的冲刺攻击，隐身时才拦攻击走瞬影杀；非隐身不再弹「需要在影子状态」。客户端的隐身判据是「身上有隐身效果」，所以**别的来源的隐身（隐身药水）会被误判成该拦**，服务端随后静默拒绝——表现是那一次左键被吃掉（不弹提示、不造成伤害，见 §⑳）。
33. **灾兆群袭的飞刀只打敌对单位**（0.5.15 起）：宠物 / 队友 / 村民 / 动物 / 水生生物一律跳过，判定在 `AssassinHandler#isFriendlyTarget`（三条路径共用）。飞刀伤害走 `playerAttack` 伤害源，PvP 关闭时不伤其他玩家。
34. **灾兆群袭与死兆只能二选一**，影响**本流派全部处决入口**：右键处决（`performExecution`）、瞬影杀击杀（`blinkStrike`）、以及排队中的瞬影杀处决（`tickPendingBlinkExecute`，执行那一刻再判一次路由）。**0.5.17 起不分 boss** —— 学了灾兆群袭后 boss 也吃飞刀（不再播处决、不再吃攻击力×3）。**第三方自己的处决不受影响** —— 招架/耐力条清空触发的「史诗战斗：重生」处决由它内部自己发起，不经过本模组任何方法（见 §㉑ 的 0.5.16 段）。瞬影杀改飞刀后冷却不再预判刷新，改成「目标在 20 tick 内真死才清零」（`tickBlinkKillWatch`）。飞刀伤害在命中时结算（速度 0.55 格/tick，5 格约 9 tick），目标中途消失则这把刀作废。
35. **右键处决不再作用于友善目标**（0.5.15）：隐身站在村民/宠物背后右键等于普通交互（不取消事件），村民交易、喂食照常。这不是回归，是「友善单位不造成伤害」的直接结果。
36. **「史诗战斗：重生」自己也监听右键实体处决**（0.5.18 实测）：`Execute#onRightClickEntity` 不检查 `event.isCanceled()`，所以本模组取消事件挡不住它。现在用 common mixin 在它 HEAD 处按「学了灾兆群袭」取消——**只关右键**，招架/耐力条触发的处决不受影响。没装重生 / 重生改版时该 mixin 静默失效（`required:false`），表现是右键又会出现第三方处决动画。
37. **构建需要目标实例里的重生 jar**（0.5.18 起）：`build.gradle` 的 `resurrectionJar` 指向 `D:/mc/史诗战斗/versions/测试/mods/EpicFight-Resurrection-forge1.20.1-0.20.12.2.jar`，只 `compileOnly` 给 mixin 注解处理器校验 target。换整合包版本时改这一行。
38. **处决动画走 CombatEvolution 通道**（0.5.19）：`ExecutionHandler#entityForceExecute(a, t, false)` 会真处决（动画命中帧致死），所以**只用于非 boss**；boss 只调 `playExecutionAnimationOnly`（借它的 `DAGGER_TYPE` 两段动画，伤害仍由我们结算）。**瞬影杀击杀走它的背刺入口 `tryAssassinate`**（0.5.20，背刺专用动画组 + 它算站位），失败自动退回重生 kneel 流程。通道不可用（没装/改版）时自动退回重生 `executeTarget`，再退回本地表现。构建同理：`build.gradle` 的 `combatEvolutionJar` 指向 `CombatEvolution-2.3.6-Forge-1.20.1.jar`。
39. **CombatEvolution 自己的右键处决/背刺在 0.5.19 起被 mixin 拦**：`tryAssassinate`（背后 60°、≤2 格）与 `tryExecute`（准星 4 格）两个入口都拦，条件是「玩家学了灾兆群袭」。它不读 Forge 交互事件（走自己的网络包），所以取消 `EntityInteract` 对它无效。
40. **极限切割的「招架」= 处决窗口内被攻击**（0.5.27 定稿）：0.4 秒内被打 = 完美（全额 + 隐身），0.7 秒内被打 = 招架成功（全额），超过 = 半额。环境伤害（摔落/岩浆/窒息）与自伤不算。原「防御姿态 / 完美格挡组事件」路线在真机不可达（EF 处决动画锁死技能与格挡），仅保留为加分信号。
41. **极限切割不叠死兆易伤**：它算一次处决，但需求没提易伤，按「不要自行添加机制」处理（§㉒ 假设 4）。
42. **极限切割对 boss 与普通生物一视同仁**：不走第三方真处决、不把 boss 秒掉，伤害是「半额 / 全额」自己结算的（§㉒ 假设 5）。
43. **极限切割的触发是「鼠标侧键4 + 右键」组合键**（0.5.25，0.5.26 去掉站位限制）：显形状态下普通右键恢复纯交互（开箱/喂食/交易照常）；客户端在按键阶段取消这次右键并只发一个空包，服务端用准星锥形选目标（16 格、±60°、有视线、非友善），**不要求背后/贴身**，选中后直接播放处决动画再做招架判定。冷却期间再按组合键只给「极限切割冷却中，还需 N 秒」提示。

---

## 10. 如果下一个会话要动手，先读这几处

1. **`README.md`** —— 设计裁决、机制说明、完整验收记录（含 6.5 技能树实测）。
2. **`BerserkerHandler.java` 顶部注释** —— 伤害链路图 + 为什么所有事件都要判 `isClientSide` + `isSkillActive` 是唯一效果开关。
3. **`BerserkerMathChecks.java`** —— 25 条断言就是「什么算对」的硬定义，改数值前先看它们还绿不绿。
4. **`BloodOathScreen.java` + `ClassCatalogChecks.java`** —— 职业选择界面与它的 37 条数据断言。
   加职业 / 改图标之前先读 `BloodOath` 顶部那三条约定（存档用 id、新常量只能追加在末尾、id 等于贴图文件名后缀）。
5. **`SkillNode.java` + `SkillTreeRules.java` + `SkillTreeChecks.java`** —— 加技能节点只需要改前两个（目录 + 规则自动生效），
   第三个会替你核对结构、互斥、预算、图标与翻译；界面完全不用动。

改完代码的固定动作：`gradlew build` → `gradlew selfCheck` → 真机跑一遍第 6 节四条断言。

---

## 11. 本次会话的验收证据（存档位置）

46 张截图在 `C:\Users\黑猫时辰\mcstudio\mod-202611191712\build\game-shots\`，关键几张：

| 文件 | 内容 |
|---|---|
| `09-signed.png` | 刻印后：`counted 20.00 / effective 0.00 / suppressed: on`、池 `0.00 / 40.00` |
| `10-hud-zoom.png` | HUD 池条 + `0.0 / 40` + 血条上方无护甲图标 |
| `17-after-10-damage.png` | 池 `40.0 → 30.0`，血条满血未动 |
| `21-overkill.png` | 池 `39.00 / 40.00`（4 血鸡回 4 + 1 血鸡回 1） |
| `23-pool-empty-heart.png` | 池空后扣心：血 20 → 9（4.5 颗心） |
| `30-gui-fixed.png` | 刻印界面（Signed + Revoke + 完整 4 行描述） |
| `35-after-respawn.png` / `36-respawn-armor-suppressed.png` | 死亡重生后 reconcile 正常 |

**注意**：那批截图是在工坊原工程用 `gradlew runClient` 跑出来的（纯净环境 + 本模组，无三模组）。当时工坊的探针 jar 不存在（没有 `probe-mod` 工程），`mcstudio_game` / `mcdev_*` 全部不可用，是用 Win32 鼠标/键盘注入 + 窗口截屏驱动的客户端。

**本轮（2026-11-20）职业选择界面的 4 张截图**在 `docs/shots/`，是主工程 `D:\mc\mod\异世界生活` 跑出来的，
走 mcdev 探针（`mcdev_status` / `mcdev_screenshot` / `mcdev_scenario`），不再用 Win32 注入。

---

## 12. 炼药系统 + 副职业（本轮新增，2026-11-25）

一句话：**炼药锅（方块 + BlockEntity）+ 魔药勺 + 成装魔药 + 手帐的「副职业」页（首期炼药师）**。
配方不手写，全部从原版 `PotionBrewing` 反查；投料顺序与容量是硬规则，判定抽在纯类里供自检。

### 12.1 交互流程（玩家视角）

| 步骤 | 操作 | 结果 |
|---|---|---|
| 1 | 用水桶右键炼药锅 | 加水（水面出现在模型里），返还空桶 |
| 2 | 锅下方放火 / 营火 / 岩浆 / 岩浆块 / 点着的熔炉 | 水面开始冒泡（客户端粒子，等于「可以投料」的可视信号） |
| 3 | 依次右键投入 **药力剂**（下界疣）→ **药效剂**（金胡萝卜…）→ **增强剂**（红石 / 萤石粉） | 每投一剂聊天栏报「已投入 X：Y（容量 已用/总）」 |
| 4 | 手持 **魔药勺** 右键 | 起锅：一次出 3 瓶（Lv3 起 4 瓶、Lv6 起 5 瓶），水与材料一起消耗，勺子掉 1 耐久 |
| 5 | 潜行 + 空手右键 | 倒掉：材料全部退回背包、水倒掉（投错了的出口，不用砸锅） |

- **容量** = 药力剂**种类数** × `capacityPerPowerAgent`（默认 4）+ 炼药师天赋加成；**占用** = 药效剂数 + 增强剂数，两者共用一个池子。
- 阶段不回退：投了药效剂之后不能再补药力剂——容量必须在投料前定好，否则「容量」就成了事后可追平的资源。
- 同一种材料只能投一次（**药力剂也适用**）：同种疣投第二次不会再加容量，容量因此变成「配方发现」资源而不是「带多少颗疣」。
- 起锅门槛：有水 + 有热源 + ≥1 药力剂 + ≥1 药效剂。

### 12.2 三道投料角色是怎么「接进原版配方」的

`BrewingCatalog` 把原版酿造台当成可查询函数 `PotionBrewing.mix(药水, 材料)`，首次投料时扫一遍物品注册表并缓存：

```
水 + X 有变化、结果没有效果、且不是「浑浊/浓稠」    → 药力剂（原版只有下界疣）
粗制的药水 + X 有变化且产出效果                    → 药效剂（原版 11 种），结果药水就是它的基准药水
迅捷药水 + X 有变化、效果集合不变、只变等级/时长    → 增强剂（原版 2 种：红石 EXTEND / 萤石 AMPLIFY）
```

> 第三行不能用「水 + X 有配方」代替：原版「水 + 西瓜片 → 浑浊」「水 + 萤石 → 浓稠」也算有配方，
> 按那条判会把一堆药效剂认成药力剂。浑浊/浓稠必须显式排除。

- 增强剂的「×2 时长」「+1 等级」这类数字也来自原版数据，不是我们编的；多个增强剂叠加时，原版查得到就照抄（例如 glowstone → 等级 II），查不到就按反推出的语义自己算并封顶（等级 ≤ III、时长 ≤ 20 分钟）。
- 扫描失败（模组改了整个炼药系统）有兜底：下界疣 / 红石 / 萤石粉硬注册，炼药锅至少按原版语义可用。
- 与多效果的关系：**先按药效剂取基准药水，再对这一瓶逐个应用增强剂**。反过来（先把增强剂合成一条规则套到所有效果）会让夜视的 9600 刻与剧毒的 1800 刻都被统一成同一个倍数——数字全对、口径全错。

### 12.3 药水与「炼药人」

- 产物是 `isekai_life:brewed_potion`（`ItemBrewedPotion extends PotionItem`），效果写在标准的 `CustomPotionEffects` 上，颜色写 `CustomPotionColor`（客户端 `ItemColors` 只染 layer0 液体层）。
  不用「注册一堆 Potion」是因为多效果组合会爆炸：8 效果 × 3 等级就已经上百个注册项。
- NBT `isekai:brewer` 存 `BrewerStamp` 快照：`brewer_id / brewer_name / profession / profession_level / brewed_at / batch`。
- **快照不是引用**：存炼制当时的等级，而不是「现在去查这个 UUID」。否则同一瓶药的说明会随炼药师升级而变化，删号后还会变成乱码。
- 预留接口：`BrewerStamp.read(ItemStack) → Optional<BrewerStamp>`，将来做「本人喝有加成 / 交易验证 / 任务上交」都从这里读，不用再改一次 NBT 结构。

### 12.4 副职业（手帐第二页）

- 入口：手帐右上角「副职业 ›」按钮，或 **潜行 + 右键手账**（服务端发 `OpenProfessionScreenPacket`，顺手推一次状态）。
- `Profession`（枚举，目前 `NONE` + `ALCHEMIST`）、`ProfessionData`（ForgeData：`isekai:profession` / `isekai:profession_xp` / 自己的初始化哨兵）、`ProfessionHandler`（修习 / 取消 / 登录·重生·换维度同步）。
- 熟练度：每次炼制 `8 + 4×药效数 + 3×增强数`；等级曲线在 `AlchemistRules`（9 级，0/120/320/640/1100/1750/2600/3600/4800）。
- 等级的唯一作用是产量（Lv3 起 4 瓶、Lv6 起 5 瓶），不改单瓶强度——不会做出「别人做不出来的药」。
- 换副职业会清空熟练度（幂等：重复修习同一个不清），一人只能有一条。

### 12.5 新增/改动文件

```
brewing/  BrewingRules(纯) BrewingStage(纯) BrewingCatalog CauldronHeat
          BrewingCauldronBlock BrewingCauldronBlockEntity BrewingService
          ItemPotionLadle ItemBrewedPotion BrewerStamp
profession/ Profession ProfessionData AlchemistRules(纯) ProfessionHandler
registry/ ModBlocks ModBlockEntities（+ ModItems 三件、ModCreativeTabs 三格）
network/  OpenProfessionScreenPacket SyncProfessionPacket RequestProfessionPacket（PROTOCOL 13 → 14）
client/   ProfessionScreen ClientProfessionData（+ ClientScreens / ClientModEvents 染色 / 两个旧界面的右上角导航）
resources blockstates + models/block ×2 + models/item ×3 + textures（block ×5, item ×3, gui ×1）
          data: loot_tables / tags(热源) / recipes ×2 / minecraft:mineable/pickaxe
          lang zh_cn + en_us（同步 313 键）
tools/    gen_brewing_assets.py（贴图生成；与 gen_class_icons.py 同一套像素画规则）
test/     brewing/BrewingRulesChecks.java（63 条，已挂到 gradlew selfCheck）
```

### 12.6 本轮踩到的坑（接 §9 的编号）

44. **`Block` 的 `getDrops(BlockState, LootParams.Builder)` 拿不到 BlockPos**，也没法读到 BlockEntity 内容。锅里的材料要在 `playerWillDestroy` 里用 `Block.popResource` 逐个吐出来；爆炸不会走这个方法（有意：容器被炸掉里面的东西一起没）。
45. **`BaseEntityBlock.getRenderShape` 默认是 INVISIBLE**（给箱子那种自己画的方块准备的）。不覆写成 `MODEL` 会得到一个「能站上去但看不见」的方块，而且和「模型写错了」在表现上几乎无法区分。
46. **方块物品的模型要指向方块模型并让它继承 `block/block` 的 display 变换**。自己写 `elements` 又不给 `display`，背包里会是一个角度诡异的立体块。
47. **药水两层贴图的顺序不能反**：`layer0` 必须是液体（被 `ItemColors` 染色的那层），`layer1` 是玻璃瓶。反了会把瓶身染成一块纯色玻璃。另外给中空精灵描边不能用「图像 alpha 膨胀差」——瓶内液体区只有 4px 宽，会被描边色整个填满（`gen_brewing_assets.py` 里改成了按实心轮廓遮罩描边）。
48. **扣物品数量之前先取 `getHoverName()`**：`held.shrink(1)` 把只有 1 个的栈变成空栈后，再取名字会得到「空气」，提示会写成「已投入药力剂：空气」。
49. **`AlchemistRules.levelCeilXp` 曾经写成 `LEVEL_XP[level - 1]`**：上限等于下限，进度条永远满格、`xpToNextLevel` 却还是对的——两个数分别看都正常，只有并排显示才露馅。这是 `BREWCHECK` 第 63 条断言存在的理由。
50. **`PotionBrewing.mix` 的第二个参数是 `ItemStack` 而不是 `Item`**（1.20.1 的签名，`javap` 实证过），并且它对没有配方的组合会把输入原样返回——所以判断「有没有配方」要比较**结果药水**，不能比较 ItemStack 引用。
51. **`PotionBrewing.mix` 的参数顺序是「材料, 药水」，与同一个类的 `hasMix(药水, 材料)` 相反**（CFR 反编译实证）。照 `hasMix` 的习惯写不会编译报错、不会崩，只会永远返回「没有配方」——投料表全空、炼药锅静默失效。本工程的 `BrewingCatalog.mix()` 把顺序固定在一处。
52. **水面染色不要走 `BlockColors`**：方块染色在区块网格烘焙时求值，那一刻给的是 `RenderChunkRegion`，**拿不到 BlockEntity**，颜色永远回落到默认水蓝；而且 `ServerLevel#sendBlockUpdated(pos, state, state, flags)` 根本不下发 `ClientboundBlockEntityDataPacket`。正解是 `BrewingCauldronRenderer`（BER）每帧现画水面 + 自己把 `getUpdatePacket()` 发给 64 格内玩家（§14）。
53. **方块模型继承原版模板时不要再抄一遍 elements**：`minecraft:block/cauldron` 与 `minecraft:block/water_cauldron_full` 已经包含几何与原版贴图引用，继承比复制更稳（原版改模型时自动跟随）。代价是物品图标必须自己画：原版 `item/cauldron` 是平面贴图，不能当 3D 模型用。
54. **`getUpdateTag` 的字段不要和 `saveAdditional` 的字段同名不同型**：`effects` 在存档里是列表、在同步包里是数量，客户端 `load` 会按列表读，拿到空表就把自己的内容清了。同步包要么换键名，要么覆写 `onDataPacket` 只认需要的字段（本工程两者都做了）。

### 12.7 验收怎么做（不需要开客户端也能做一半）

```bash
./gradlew build --offline --console=plain --no-daemon     # 产出 build/libs/isekai_life-0.4.0.jar
./gradlew selfCheck --offline --console=plain --no-daemon # 8 组断言，BREWCHECK 63 条
```

进游戏（测试实例）后：

```
/isekai profession sign alchemist     # 修习炼药师
/isekai profession                    # 看等级/熟练度/当前产量
/isekai brewing catalog               # 看扫描到的药力/药效/增强剂数量（原版应为 1 / 11 / 2）
/isekai brewing                       # 准星对准炼药锅：水/热源/容量/已投材料/起锅预览
```

手动四条：① 空锅右键 → 提示无水；② 加水但不点火 → 提示无热源；③ 先投金胡萝卜 → 提示先投药力剂；
④ 1 颗下界疣 + 金胡萝卜 + 红石 → 起锅得 3 瓶「夜视 + 延长」，tooltip 里有炼药人 / 炼药师 Lv.1 / 批次。

⚠ **真机验证没做**：本机的 dev 环境装不了 EF 生产 jar，而整合包启动要 EF，所以模型朝向、水面高度、染色效果、
以及「原版扫描实际认出多少药效剂」都还需要在 `D:\mc\史诗战斗\versions\测试` 里跑一次。


---

## 13. 炼药与副职业：外观、染色、去重、天赋（2026-11-25 第二轮）

### 13.1 能不能直接用原版炼药锅？——不能，但外观可以完全复用

原版 `LayeredCauldronBlock` **没有 BlockEntity**，状态只有 `level=1..3`，语义被写死成「水位 / 粉雪 / 岩浆」。
我们要存的是「哪几种药力剂、药效剂、增强剂 + 这一锅是谁的」，三档 blockstate 装不下；
给它挂 BlockEntity 需要 Mixin 抢方块，还会和原版 `CauldronInteraction` 的右键分发打架。

所以结论是：**方块仍是独立注册的 `isekai_life:brewing_cauldron`，但模型与贴图 100% 继承原版**：

```json
// models/block/brewing_cauldron.json
{ "parent": "minecraft:block/cauldron" }
// models/block/brewing_cauldron_water.json
{ "parent": "minecraft:block/water_cauldron_full" }
```

- 锅壁/锅沿/内壁/锅底全部用原版贴图，连 `cullface`、`ambientocclusion: false` 都是原版行为；
- 水面不在模型里：`water=true` 与 `water=false` 共用同一份原版 cauldron 模型，
  水面由 BER 用原版 `water_still`（16×512 动画、alpha 180）现画在 y=15/16、内壁 2..14 的范围内；
- 碰撞箱改成原版炼药锅的 16³（旧版是 12×14，换模型后玩家脚会陷进锅沿）；
- 物品图标自绘 16×16（原版 `item/cauldron` 调色板 + 绿色药液），因为原版物品图标是平面贴图，继承 3D 模型会得到一个角度诡异的方块。

### 13.2 水面颜色 = 药水颜色

- `BrewingCauldronBlockEntity.brewColor`：服务端按已投药效剂的**基准药水颜色求平均**（多效果 = 混色），
  写进 NBT（`brew_color`），再**主动把 `getUpdatePacket()` 发给 64 格内的同维度玩家**。
- 水面由 `client/render/BrewingCauldronRenderer`（BlockEntityRenderer）每帧现画：
  `water_still` 贴图 + BE 里的颜色，`entityTranslucent`（半透明、无背面剔除），
  没投药效剂时用原版水色 `0x3F76E4`。模型里**不再**有水面元素（只有原版 cauldron）。
- 颜色不在客户端算：那要扫 `BrewingCatalog`（服务端首次投料时建的表），客户端再扫一遍会卡主线程。

> ⚠ 2026-11-25 第一版这里走的是 `BlockColors` + `setBlocksDirty`，**完全不生效**，原因有两条：
> ① 方块染色在**区块网格烘焙**时求值，那一刻给的是 `RenderChunkRegion`，**拿不到 BlockEntity**，
>    颜色永远回落到默认水蓝；② `ServerLevel#sendBlockUpdated(pos, state, state, flags)` **不会**
>    下发 `ClientboundBlockEntityDataPacket`（它只调 `chunkSource.blockChanged`，标记存档脏），
>    客户端连颜色都收不到。现在的做法绕开了烘焙与那条更新路径：BER 每帧读 BE，同步自己发包。

### 13.3 药力剂按种类去重

- `BrewingRules.capacity(种类数, 每剂容量, 天赋加成)`；`BrewingCauldronBlockEntity.canInsert` 只对
  **药力剂与药效剂**做同类去重，**增强剂允许重复投**（红石叠时长、萤石叠等级，唯一限制是容量）。
  重复投药力剂/药效剂时**不弹任何提示**（按需求：屏幕中央不要出现文字），静默忽略。
- 旧档 `load` 时对三个清单做一次去重，避免「上一版投了 4 颗疣」的锅凭空多出容量。
- 默认 `capacityPerPowerAgent` 从 2 调到 **4**：原版只有下界疣一种药力剂，4 容量才够「双效果 + 双增强」；
  整合包引入第二种药力剂后每种再 +4。测试实例的 `config/isekai_life-common.toml` 已同步改成 4。

### 13.4 副职业：经验升级 → 天赋点 → 天赋树

- 经验来源：起锅时 `8 + 4×药效数 + 3×增强数`（炉火纯青 ×1.25）。等级曲线 `AlchemistRules`（9 级）。
- **每级 1 点天赋点**（累计 = 等级 - 1），可用 = 累计 - 已学费用。点数不存，由等级与已学现算。
- 天赋树 `AlchemistTalent`（5 节点 / 总花费 7 点 / Lv8 可点满）：

```
              [1,0] 文火慢熬 ── [2,0] 炉火纯青
   [0,1] 本草初识（根）
              [1,2] 精准配比 ── [2,2] 一锅双成
```

| 节点 | 费用 | 效果 |
|---|---|---|
| 本草初识 | 1 | 容量 +2 |
| 文火慢熬 | 1 | 药水时长 +20% |
| 炉火纯青 | 2 | 时长再 +20%，炼制经验 +25% |
| 精准配比 | 1 | 药效条数上限 +1 |
| 一锅双成 | 2 | 每次起锅 +1 瓶 |

- 交互与主职业技能树一致：单击选中、按钮学习、遗忘两段确认、级联退款、绿/金/灰/橙四态；
  界面 `ProfessionTalentScreen`（400×224）复用职业树的 44px 节点与配色。
- 换副职业时天赋与熟练度一起清零（否则「练满再转职」会白拿永久加成）。
- 网络：`SyncProfessionPacket` 扩成「职业 + 经验 + 等级 + 区间 + 可用点 + 已学天赋」，
  新增 `RequestTalentPacket`（学/忘），协议 14 → **15**。

### 13.5 本轮验证

```bash
./gradlew build selfCheck --offline --console=plain --no-daemon
# SELFCHECK/CLASSCHECK/... 全绿；BREWCHECK 66 条；TALENTCHECK 106 条
```

- `TALENTCHECK` 覆盖：结构（单根、格子不重叠、费用合计 7）、点数、四种学习态、级联遗忘、
  加成汇总（1.4 倍时长是加法不是叠乘）、5 张图标存在且 32×32 且互不相同、中英翻译齐全。
- 测试实例：`config/isekai_life-common.toml` 的 `capacityPerPowerAgent` 已改为 4；
  `mods/isekai_life-0.4.0.jar` 已替换为新构建（旧 jar 备份为 `.bak-20261125-1010`）。
- **仍需真机看三件事**：① 水面颜色是否随药效剂变化、② 原版模型的比例/朝向是否自然、
  ③ 天赋界面 400×224 在 GUI 缩放 2 下是否被裁（主技能树 526 宽会被裁，这个宽度应该不会）。


---

## 14. 炼药系统修复（2026-11-25 第三轮）

| 反馈 | 根因 | 修法 |
|---|---|---|
| 水面颜色不变 | ① `BlockColors` 在区块烘焙时拿不到 BlockEntity；② `sendBlockUpdated` 不下发 BE 包 | 改 BlockEntityRenderer 每帧画水面 + 自己把 `getUpdatePacket()` 发给 64 格内玩家 |
| 萤石粉投不进（力量升不了 II） | 原版强效药水**等级 +1 的同时时长减半**（力量 3:00 I → 1:30 II），旧判定要求「只变等级」，于是萤石被扫描成「不是增强剂」 | 判定改为「等级变高即强化」（`BrewingRules.classifyEnhance`，纯整数，已被 `BREWCHECK` 的 7 条回归断言覆盖） |
| 增强剂不该限重复 | 沿用「同种一次」的统一去重 | `canInsert` 只对 POWER/EFFECT 去重，ENHANCE 直接放行（容量仍然限总量） |
| 重复投入的屏幕中央提示要去掉 | 用 `displayClientMessage(..., true)`（actionbar = 屏幕中央） | 重复投药力剂/药效剂时静默 return，不发任何文字 |

- 兼容性：`BrewingRules.EnhanceKind` 从 `BrewingCatalog` 移到纯规则类，`BrewingCatalog` 只保留「查表」职责；
  协议号不变（15），老存档的锅在 `load` 时仍会做一次同类去重。
- 验证：`gradlew build selfCheck` 9 组全绿，`BREWCHECK` 73 条（新增 7 条增强剂语义回归）、`TALENTCHECK` 106 条。
- 真机待确认：① 投药效剂后水面立刻变色、投第二种时混色；② 力量 + 萤石 → 力量 II（tooltip 显示 II、时长 1:30）；
  ③ 连续投两颗萤石 → 力量 III（原版没有 III，按语义封顶）；④ 重复投同一颗下界疣不再有任何文字。

---

## 15. 龙息/火药/发酵蛛眼 + 空瓶装瓶（2026-11-25 第四轮）

> 本轮有两份并行改动（另一个会话先建好了数据层：`BrewedPotionType` / `ItemBrewedSplashPotion` /
> `ItemBrewedLingeringPotion` / `BrewingCatalog.Kind.MODIFIER` / BE 的成锅字段；本会话收口交互层与渲染）。
> 合并时删掉了一份重复的 `BrewingRules.ContainerKind`（与 `ModifierKind` 同义）。

### 15.1 修饰剂：火药 / 龙息 / 发酵蜘蛛眼

旧扫描只认「粗制+材料」与「效果集合不变的增强剂」，于是三类材料全部被判成「不能投入」：

| 材料 | 原版配方 | 旧判定 | 现判定（`BrewingCatalog.detectContainer/detectCorrupt`） |
|---|---|---|---|
| 火药 | 普通 → 喷溅（容器配方） | NONE | `Kind.MODIFIER` + `ModifierKind.SPLASH` |
| 龙息 | 喷溅 → 滞留（**只对喷溅有配方**，所以探测要用两个探针：普通+喷溅） | NONE | `Kind.MODIFIER` + `LINGERING` |
| 发酵蛛眼 | 迅捷→缓慢、夜视→隐身（效果集合变化） | NONE | `Kind.MODIFIER` + `CORRUPT` |

- 三者都是「第三阶段」：需要先有药效、各占一格容量；**龙息额外要求先投火药**（`BrewingRules.canApplyModifier`，
  原版只允许「喷溅 + 龙息」，提前拦住比投进去装出来还是普通瓶友好）。
- 产出容器由修饰剂折叠（`BrewingService.potionTypeOf`）：火药→喷溅、龙息→滞留，以最后一次为准。
- 转化（CORRUPT）在效果结算时应用：每个药效剂的基准药水先过转化链（迅捷→缓慢），再应用增强剂；
  水色也按转化后的药水取（`BrewingCauldronBlockEntity.refreshColor`）。
- 产物是两种新物品 `brewed_splash_potion` / `brewed_lingering_potion`（继承原版 `SplashPotionItem` /
  `LingeringPotionItem`，模型引用原版贴图两层结构，染色注册与普通瓶共用），效果与炼药人 NBT 不变。

### 15.2 装瓶模型：空玻璃瓶逐瓶舀、水面等量降低

- **第一次空瓶右键 = 起锅（锁定）**：结算效果/容器/总瓶数/炼药人快照并冻结进 BE（`beginBrew`），
  材料清单同时清空（`clearIngredients`）。之后每瓶只是复制冻结数据——同一锅不会因为装瓶人天赋不同而不同。
- **之后每次空瓶右键 = 装一瓶**：消耗 1 空瓶，`takeOneServing`，装完最后一瓶自动清锅（水、颜色）。
- **水面高度 = 剩余瓶数折算的原版三档（9/12/15）**，由 `BrewingRules.displayLevel(batch, served)` 算：
  3 瓶锅每瓶正好一档；6 瓶锅（等级+天赋产量）每瓶半档——每瓶等量降低；只要还有剩就至少 1 档。
  渲染器从 BE（`batch`/`servings` 随数据包同步）读，不占 blockstate。
- **魔药勺 = 批量装瓶**：把整锅一次装完，需要背包里有等量空玻璃瓶（创造模式免）。
- 产量（等级 3/4/5 + 天赋「一锅双成」）语义不变：同一桶水（原版一桶=3 瓶的量）熬出更多瓶。
- 熟练度在锁定时结算一次；热源只在投料与锁定时要求，逐瓶装不需要。

### 15.3 本轮验证

```bash
./gradlew build selfCheck --offline --console=plain --no-daemon
# BREWCHECK 95 条（新增修饰剂 11 条 + 水位 11 条）；TALENTCHECK 106 条；9 组全绿
```

- `/isekai brewing catalog` 现在会报修饰剂数量（原版应识别 3：火药/龙息/发酵蛛眼）；
  `/isekai brewing` 对准成锅会显示「形态 / 共几瓶 / 剩几瓶」。
- 实例 jar 已同步（备份 `.bak-20261125-1107`）。
- 真机待确认：① 龙息投入并装出滞留瓶（丢出去留药水云）；② 发酵蛛眼把夜视锅变成隐身锅（水色同步变）；
  ③ 空瓶逐瓶装时水面按三档下降；④ 勺子批量装瓶时对空瓶数量的校验。


---

## 16. 药水配方识别全面核对（2026-11-26）

起因：龙息/火药/发酵蛛眼修好之后，要求「再查查其他药水配方有没有同样的原料识别问题」。
结论是**有，而且是结构性的**：不是某几条配方漏了，是整类模组配方从来没被查过。

### 16.1 根因：查的不是同一个注册表

| API | 装的是谁 | 我们之前 |
|---|---|---|
| `PotionBrewing.mix` / `hasMix` | **只有原版**那 60 条 `addMix` | ✅ 一直在用 |
| `BrewingRecipeRegistry.getOutput` | 原版（内部转发 `PotionBrewing`，第一项是 `VanillaBrewingRecipe`）**+ 所有模组** `IBrewingRecipe` | ❌ 没查 |

模组加配方走的是后者，两者互不相通。所以「酿造台里好好的、炼药锅里不能投」是必然结果。

本整合包实测（扫 jar 里是否有 `BrewingRecipeRegistry.addRecipe` 调用）：

| 模组 | 注册了什么 | 旧扫描的结果 |
|---|---|---|
| EpicfightDd | ~50 条 `BrewingRecipe`：粗制+橄榄石→耐力回复、耐力+红石→长效、浓稠+金属板→崩解… | 只有「粗制起手」的那几个能认出来 |
| TConstruct | 药水瓶↔黏液瓶（换成自己的物品） | 认不出（也不该认，产物做不出来） |
| WeaponsOfMiracles | `WomBrewingRecipe`：长效隐身+貂皮→更长隐身、跳跃+爪→更强跳跃 | 全部认不出（只对特定药水有配方） |

**改法**：`BrewingCatalog.mix()` 统一走 `BrewingRecipeRegistry.getOutput(potion, ingredient)`。
它是原版的**超集**，所以原版语义一条不少，模组配方自动进来。

### 16.2 固定探针 → 遍历所有注册药水

旧扫描只有四个探针（水 / 粗制 / 迅捷 / 喷溅迅捷），隐含假设「所有药效剂都从粗制起手」。
模组经常不这么写——`浓稠 + 金属板 → 崩解`、`力量 + 翡翠 → 横扫`、`长效隐身 + 貂皮 → 更长隐身`，
基底要么是浓稠、要么是另一瓶带效果的药水，探针永远碰不到。

现在：物品先用 `BrewingRecipeRegistry.isValidIngredient` 过滤（这一条就把 5000 多个物品筛到几十个），
再对**每个注册药水 × 三种容器**问一次「这瓶加这个材料变成什么」，从结果反推角色：

```
物品换了、药水没变                 → 容器修饰剂（火药→喷溅、龙息→滞留）
同物品、药水变了、效果集合也变了    → 转化剂（发酵蛛眼）
水 + 材料 → 一瓶没效果的药水        → 药力剂（下界疣）
无效果药水 + 材料 → 有效果的药水    → 药效剂（原版 11 种；模组靠这条进来）
效果集合不变、等级或时长变了        → 增强剂（红石 / 萤石）
```

优先级 **容器 > 转化 > 药力 > 药效 > 增强**。转化必须排在药效前：发酵蛛眼对「水」也有配方
（水+蛛眼→虚弱），按药效判就会变成「蛛眼 = 虚弱药水材料」，主用法（夜视→隐身）反而没了。

建表挪到 `ServerStartedEvent`（`BrewingEvents`），日志里打耗时和「酿造台认、炼药锅不认」的材料清单
（后者是换物品的配方，例如 TConstruct 的黏液瓶，属于预期内）。

### 16.3 结果侧：没有配方就不动

旧实现遇到「这瓶 + 这剂」没配方时，按语义硬外推（延长 ×2 / 强化 +1 级），于是：

- 抗火 + 萤石 → 「抗火 II」——等级写了，效果一点没变，纯假信息；
- 夜视 + 萤石 → 「夜视 II」；缓降 + 萤石 → 「缓降 II」；水肺同理；
- 治疗（瞬间） + 红石 → 时长从 1 tick 变 2 tick。

现在 `applyEnhancer` 只有两条路：**有配方照抄原版成品**（并把「当前药水」推进成结果瓶，
下一剂从新那瓶继续问，就是酿造台的链式行为）；**没配方什么都不做**。
「先萤石再红石」这种原版没有的组合，才退回「用原始基准的倍率外推」。

配套的投料门禁：`hasAnyTarget` 沿用药效剂的基准药水（先过转化链）逐条问配方，
一条都不成立就拒绝投入并说明原因（`enhance_no_target` / `corrupt_no_target`），
不再出现「材料扣了、锅里什么都没变」。

**转化之后 origin 也要跟着换**：剧毒 →（蛛眼）→ 伤害 →（红石）→ 如果还拿「剧毒」当基准去查，
会借到 `剧毒+红石→长效剧毒` 的倍率，做出一个 2 tick 的瞬伤。原版是「伤害 + 红石 = 无配方」。

### 16.4 顺带修的两处

- **龙息不再要求先投火药**：原版酿造台里龙息只对喷溅药水有配方，但炼药锅是一锅多效果的容器，
  玩家投龙息的意思就是「我要滞留型」，产物也没有歧义（滞留 = 喷溅 + 龙息，两步合一步）。
- **容器形态只升不降**：滞留型再投火药仍是滞留型（`BrewedPotionType.with`），避免白丢材料。

### 16.5 验证

没有开客户端，而是把原版 `PotionBrewing` + Forge `BrewingRecipeRegistry` 拉进一个裸 JVM
（`Bootstrap.bootStrap()` 末尾的 `NetworkHooks.init()` 会炸，吞掉即可，配方表在那之前就建好了），
用同一套判定跑了两轮对照：

| 对照 | 结果 |
|---|---|
| 原版 17 种酿造材料 → 角色分类 | 与旧版**逐条一致**：药力 1 / 药效 11 / 增强 2 / 修饰 3；建表 27 ms |
| 11 种药效剂 × {裸, 蛛眼, 红石, 萤石, 蛛眼+红石} = 49 组成品 | 修复前 **10 组不一致**（假等级 / 瞬间效果被延长），修复后 **0 组不一致** |

```bash
./gradlew build selfCheck --offline --console=plain --no-daemon
# BREWCHECK 95 / TALENTCHECK 106 / 9 组全绿
```

### 16.6 本轮新坑（接 §12.6 编号）

55. **`BrewingRecipeRegistry.getOutput` 没配方时返回空栈**，而 `PotionBrewing.mix` 返回**输入本身**。
   直接拿结果去 `PotionUtils.getPotion` 会得到 `Potions.EMPTY`（无效果）——于是「水 + 任何物品」
   都像是变成了「一瓶没效果的药水」，整个分类会反向崩掉（所有物品都成药力剂）。包装层必须统一成
   「没配方返回输入」。
56. **别用固定几个药水当探针**：模组的基底可能是浓稠、也可能是另一瓶带效果的药水（`长效隐身 + 貂皮`），
   探「粗制/迅捷」永远查不到。要么遍历所有药水，要么别声称「自动支持模组」。
57. **增强剂没有配方时不要外推**：`抗火 + 萤石` 在原版里是不反应的，按「+1 级」外推会产出
   「抗火 II」这种有等级、无效果的假药水。多效果药水应该逐条判：能强化的强化，不能的原样保留。
58. **转化之后「原始基准」要跟着换**：`剧毒 →（蛛眼）→ 伤害` 之后再问红石，如果仍以剧毒为基准，
   会借到 `剧毒+红石→长效剧毒` 的倍率，做出 2 tick 的瞬伤（原版 `伤害 + 红石` 无配方）。

### 16.7 进游戏怎么复核

```
/isekai brewing catalog     # 药力/药效/增强/修饰 的数量；整合包里应该明显大于 1/11/2/3
```
- 投橄榄石（DawnDay）→ 应提示「已投入药效剂：耐力回复」；
- 力量 + 萤石 → 力量 II；抗火 + 萤石 → 提示「对锅里的药效没有作用」，材料不被扣；
- 夜视 + 蛛眼 → 隐身（水色同步变暗），再投红石 → 隐身延长；
- 龙息直接扔进 力量锅 → 起锅得到滞留型。

---

## 17. 魔法师职业 + 第一个自有魔符「定位魔符」（2026-11-27，0.6.0）

一句话：**新增第六条血誓「魔法师」，并把本模组自有的第一个魔符注册进「新生魔艺」的魔符体系**。
魔符的注册、效果、联动、本地化都照原生 {@code ars_nouveau:glyph_*} 那一套做，天赋解锁挂在技能树上。

### 17.1 设计裁决（为什么这么做）

| 问题 | 结论 | 理由 |
|---|---|---|
| 魔符注册到哪 | 新生魔艺的 `GlyphRegistry.registerSpell` | 原生魔符全是 `AbstractEffect` 实例，这是唯一入口；走它之后法术书可选、`SpellResolver` 可解析，本地化键也由父类用注册名拼 |
| 要不要自建平行体系 | 核心逻辑自持（`glyph` 包），只把「注册」桥出去 | 没装新生魔艺时职业、天赋、坐标记录仍然完整（`/isekai glyph locate` 可用），与工程既有 `PerfectBlockBridge` / `EpicFightBridge` 同一个流派 |
| 「脚下」是哪一格 | `player.blockPosition()`（脚所在格），**不是** `below()` | 后续消费方（传送/造物）要的是「把这个点当玩家位置」；记地板层会让每个魔符自己 +1 纠错 |
| 坐标点存什么 | 维度 id + x/y/z + gameTime，整块 CompoundTag | 不带维度会出现「下界记的点回主世界变成半空石头」；带时间戳给以后「限时回溯」留接口 |
| 天赋怎么解锁魔符 | 一个魔符 = 一个技能节点，节点的 `unlockNodeId` 写在魔符目录里 | `GlyphRules.canCast` 只查「职业 + 节点」，加第二个魔符就是加一行枚举 + 一个节点 |
| 根节点给什么数值 | 法术伤害 +10% | 只做门禁的根节点在玩家眼里等于「什么都没给」；+10% 可测、有日志、不改击杀阈值 |

魔符两件套：`AbstractEffect`（行为）+ `Glyph` 物品（可携带 / 法术书列表画它）。
只注册前者能结算，但法术书读 `part.getGlyph()` 会拿到 `null`，所以两件一起注册。

### 17.2 新增 / 修改的文件

**新增（Java）**

| 文件 | 作用 |
|---|---|
| `glyph/GlyphAnchor.java` | 坐标点 record（维度 + x/y/z + gameTime）+ 有效性/同点/距离/维度键。零 MC 依赖 |
| `glyph/IsekaiGlyph.java` | 魔符目录枚举。`registryPath = glyph_locate`，`nameKey = isekai_life.glyph_name.glyph_locate`（与新生魔艺的 `getLocalizationKey()` 同构） |
| `glyph/GlyphRules.java` | 准入规则：先职业 → 再天赋。纯逻辑，可断言 |
| `glyph/GlyphHandler.java` | 服务端运行时：`cast`（唯一入口）/`recordAnchor`/`anchor`/`clearAnchor`/NBT 编解码 |
| `skill/MagicianEffects.java` | 魔法师数值：魔符铭刻 → 法术伤害 ×1.10 |
| `compat/ArsGlyphCompat.java` | 把 `LocateGlyph extends AbstractEffect` 注册进 `GlyphRegistry`，并注册 `isekai_life:glyph_locate` 物品；创建物品时回填 `part.glyphItem` |
| `tests/glyph/GlyphChecks.java` | 73 条断言：目录命名 / 坐标点 / 准入 / 与技能树联动 / 物品模型与贴图 / 翻译 |

**修改**

| 文件 | 改动 |
|---|---|
| `oath/BloodOath.java` | 末尾追加 `MAGICIAN("magician", 1, true, ...)`（不能插中间：网络包用 byte 序号） |
| `skill/SkillNode.java` | 追加 `MAGICIAN_GLYPH_INSCRIPTION (0,1)` 根 + `MAGICIAN_GLYPH_LOCATE (1,1)` |
| `skill/MagicianEffects.java` | 见上 |
| `skill/SkillTreeHandler.java` | `reapplyEffects` 里加 `GlyphHandler.reapplySkills`（目前是空钩子，对称用） |
| `data/PlayerData.java` | `SCHEMA_VERSION` 8 → 9；迁移里说明 `isekai:glyph_anchor` 是可选字段（不写默认值） |
| `compat/ArsNouveauListener.java` | `onSpellDamage` 开头加魔法师分支（×1.10），与牧师的 −80%/转治疗互不干扰 |
| `IsekaiLife.java` | `if (isLoaded("ars_nouveau"))` 里加 `ArsGlyphCompat.register(modBus)` |
| `command/IsekaiCommands.java` | `/isekai glyph`（状态）/`locate`/`anchor`/`clear` |
| `client/BloodOathScreen.java` | 卡片 60/6 → **52/4**（6 张：6×52+5×4=332 ≤ 340；原来的 6×60 会到 390 顶出面板） |
| `mods.toml` | 加 `ars_nouveau` 非强制依赖，**`ordering="AFTER"`**（保证它的 `SpellSchools` 先初始化） |
| `lang/zh_cn.json` + `en_us.json` | 职业 3 条 / 技能 4 条 / 魔符 2 条 / 维度 3 条 / 消息 3 条（共 +15，397 → 412） |
| `tests/oath/ClassCatalogChecks.java` | 5 → 6 条职业、顺序加 `magician` |
| `tests/skill/SchoolChecks.java` | 「可刻印职业共 5 条」→ 6，并加魔法师可刻印 |
| `tests/skill/SkillTreeChecks.java` | 魔法师树结构 5 条 + 法术伤害倍率 6 条 |
| `tests/berserker/SelfCheck.java` | 挂上 `GlyphChecks` |

**新增（资源 / 工具）**

- `textures/gui/class_magician.png`、`skill_magician_glyph_inscription.png`、`skill_magician_glyph_locate.png`（32×32）
- `textures/item/glyph_locate.png`（16×16，照原生 `glyph_*.png` 的青绿框+羊皮纸+墨色符号取样）
- `models/item/glyph_locate.json`（`item/generated` + `isekai_life:item/glyph_locate`）
- `tools/gen_magician_icons.py`（三张 32×32 + 一张 16×16 一次生成，含预览图）

### 17.3 本轮踩到的坑（接 §16.6 编号）

59. **`getCastingCost()` 在 mod 构造期会抛** —— 它内部是 `COST.get()`，而 SERVER config 还没加载：
   `IllegalStateException("Cannot get config value before config is loaded")`。注册日志里要打
   `IsekaiGlyph.manaCost()`，别打 `part.getCastingCost()`。
60. **`Glyph` 的构造器不回填 `spellPart.glyphItem`**（反编译确认只赋值 `this.spellPart`），
   官方是在 `ItemsRegistry` 里另外挂的。我们没那个入口，所以在物品 supplier 里手动
   `part.glyphItem = item`，否则法术书列表拿到 `null`。
61. **`AbstractSpellPart` 的构造器会调用 `getSchools()` / `getCompatibleAugments()`**（虚方法在构造期）：
   子类里只能返回常量，不能读实例字段；`SpellSchools.MANIPULATION` 还要判空（加载顺序不保证）。
62. **职业卡片是 340 宽面板**：5 张时 60/6 刚好，第 6 张必须收到 52/4（6×60+5×6=390 会顶出去）。
   加职业前先算这道乘法。
63. **`glyphItemMap` 只被 datagen 和 `ItemsRegistry` 用**（grep 全 jar 确认），法术书读的是
   `part.getGlyph()` —— 别以为「注册了部件就够了」。

### 17.4 怎么验收

```
/isekai oath sign magician        # 刻印魔法师（卡片也行）
/isekai skill learn magician_glyph_inscription
/isekai skill learn magician_glyph_locate
/isekai glyph                     # 应显示：魔符铭刻已学、倍率 1.10、已解锁 [LOCATE]
/isekai glyph locate              # 记录脚下坐标；聊天栏「定位点已记录：主世界（x, y, z）」
/isekai glyph anchor              # 只读回显：维度 + 坐标 + 记录游戏刻
```

法术书侧：新生魔艺的魔符列表里应出现「定位」；把它拖进法术、对空放一次同样会记录。
服务端日志关键字：

```
[isekai_life/ars-glyph] 已注册魔符 isekai_life:glyph_locate（10 魔力）
[isekai_life/ars-glyph] 已注册魔符物品 isekai_life:glyph_locate
[isekai_life/glyph] locate recorded player=... dim=minecraft:overworld pos=x, y, z
[magician] 法术伤害 x1.1 caster=... 10.0 -> 11.0
```

⚠ **本轮没有做真机验证**：dev 环境能编译但没启动过客户端（Ars 的 all jar 在 dev 也能加载，
`gradlew runClient` 时把它放进 `run/mods` 即可复现）。上面四条命令就是验收脚本。

断言：`SELFCHECK 25 / CLASSCHECK 44 / SKILLCHECK 387 / VIEWPORTCHECK 26 / ASSASSINCHECK 486 /
WEAPONCHECK 39 / SCHOOLCHECK 87 / BREWCHECK 95 / TALENTCHECK 106 / FORGECHECK 166 / GLYPHCHECK 73`，
11 组全绿（共 1534 条）。

---

## 18. 定位魔符：目标重定向（2026-11-27 定稿，0.8.0）

一句话：**定位魔符把「自己之后」的效果目标改到施法者脚下的方块，然后立刻把控制权交回法术链**。
它本身**不延迟**——延迟交给法术书里原生的延时魔符。

### 18.1 三次形态（别再绕回去）

| 版本 | 形态 | 为什么被淘汰 |
|---|---|---|
| 0.6.0 | 只往 NBT 写坐标 | 没有任何读取方。玩家施放后屏幕上什么都不会发生，白扣魔力 |
| 0.7.0 | 自建待触发：扣下后续链 + 存档 + 每 tick 计时 + 过期/取消 | 与原生延时魔符是两套并列调度。用户口径：「定位本身改成不会延迟，法术书中有延迟魔符了」 |
| 0.8.0 | 改 `resolver.hitResult`，瞬时生效 | ← 当前，代码量与风险都最小 |

0.7.0 那套（`GlyphTrigger` / `GlyphTriggerRunner` / tick / NBT / 宽限期）已整段删除，
`PlayerData` schema 10 → 11 时顺手把存档里的 `isekai:glyph_trigger` 也删了。
`GLYPHCHECK` 从 117 条降到 60 条——断言跟着实现走，不跟着历史走。

### 18.2 实现要点

- 法术链里**只有一个目标寄存器**：`SpellResolver.hitResult`（public 字段）。`SpellContext` 里没有目标字段。
- `resume` 每派发一个部件都读 `this.hitResult` 字段，所以在 `onResolve` 里赋值对**后续部件立即生效**。
- **不** `setCanceled`：这跟 0.7.0 的「截断点」正好相反，链条要继续跑（包括后面的延时魔符）。
- 准入失败（不是魔法师 / 没学节点）也只提示、**不**取消：退化成「没有这个魔符」，
  不吞掉整条法术——0.7.0 无条件取消时，非魔法师把定位塞进连招会让整条法术凭空消失。

### 18.3 命中结果怎么填（错一次就白忙）

```java
BlockPos target = player.blockPosition();   // 脚所在的格
BlockPos support = target.below();          // 支撑面
spellResolver.hitResult = new BlockHitResult(Vec3.atCenterOf(target), Direction.UP, support, false);
```

三个参数被不同效果分别消费（反编译实证）：
`blockPos` + `direction` → `EffectPlaceBlock` / `EffectIgnite` 算 `blockPos.relative(direction)`；
`location` → `EffectFangs` / `EffectExplosion` 只读 `getLocation()`。
填成 `blockPos = 脚格 + UP` 会让方块和火焰出现在**头顶**、尖牙嵌进地板半格。

### 18.4 和延时魔符的组合

| 链 | 实际结果 |
|---|---|
| `[定位] → [延时] → [尖牙]` | 定位先把命中改到脚格，延时把它锁进 `DelayedSpellEvent`，到点 resume → 脚下放尖牙 |
| `[延时] → [定位] → [尖牙]` | 延时先锁准星，到点 resume 时定位才改目标 → 仍在脚下（只是提示晚 3 秒） |
| `[定位] → [放置方块]` | 立即在脚下那一格补方块 |
| `[定位]` 单独 | 什么都不发生，但有 actionbar 提示目标被挪到哪（否则玩家以为魔符坏了） |
| `[定位] → [定位] → [尖牙]` | 两次都指向同一格，无害（不再需要 0.7.0 那道自引用检查） |

### 18.5 与原生「足下」（MethodUnderfoot）的差别

| | 原版足下 | 定位魔符 |
|---|---|---|
| 类型 | 施法方式（`recipe[0]`） | 效果（链中间） |
| 时机 | 立即 | 立即（延迟交给延时魔符） |
| 影响范围 | 整条法术 | 只有它**之后**的部件 |
| 命中结果 | `location = caster.position()`、`blockPos = below()`、`direction = DOWN` | `location = 脚格中心`、`blockPos = below()`、`direction = UP` |
| 解锁 | 原生，直接可用 | 魔法师血誓 + 定位魔符节点 |

方向不同是故意的：足下配「以方块为目标」的效果；我们要支持放置类，必须 UP。

### 18.6 文件

**新增（0.7.0 起保留）**：`glyph/GlyphTrigger.java`、`glyph/GlyphTriggerRunner.java` —— **已在 0.8.0 删除**。
**当前实际文件**：`glyph/IsekaiGlyph.java`（目录）、`glyph/GlyphRules.java`（准入）、
`glyph/GlyphHandler.java`（准入提示 + actionbar + 状态行）、`compat/ArsGlyphCompat.java`（注册 + 重定向）。
`Config` 的 `magician.*` 两个配置项随 0.7.0 的调度一起删除。

### 18.7 验收

```
/isekai oath sign magician
/isekai skill learn magician_glyph_inscription
/isekai skill learn magician_glyph_locate
# 法术书：[投射物] → [定位] → [延时] → [尖牙]，对空放
```

预期：施放瞬间屏幕上出现「定位魔符：后续效果已指向脚下的方块（x, y, z）」，
约 3 秒后尖牙长在**你当时站的那一格**（不是准星处）。
日志：`[isekai_life/glyph] locate retarget player=... dim=... pos=...`

⚠ 仍未真机验证：`resolver.hitResult` 被改之后，同一 tick 内后续部件读到的确实是新值
（`resume` 每次迭代都 `getfield hitResult`，反编译已确认），以及延时魔符锁的是改后的值
（`EffectDelay` 构造 `DelayedSpellEvent(duration, hitResult, ...)`）。这两条要进游戏才算数。

### 18.8 本轮新坑（接 §17.3 编号）

64. **`Spell.getCastMethod()` 只看 `recipe[0]`** —— 只影响"要不要把 cast method 塞回链首"，
    0.8.0 不再重建链，这条只作为知识保留。
65. **`Spell.isValid()` 只判 `!isEmpty()`**，不要求链首是施法方式——所以"只有效果的链"能过
    `hasNextPart()`，不会被静默跳过。
66. **`context.setCanceled(true)` 真的能停链**：`hasNextPart()` =
    `spell.isValid() && !isCanceled() && !isDelayed() && index < size`。
67. **`SpellContext.fromEntity` 之后 `resolver.hitResult` 是 null**：构造器不设它，必须手动赋值
    （0.8.0 直接改现成 resolver 的字段，这条只在将来重建 resolver 时会用到）。
68. **`BlockHitResult` 的三个参数被不同效果分别消费**（见 18.3），填错方向会让方块出现在头顶。
