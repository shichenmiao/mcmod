# 拔刀斩「瞬移过程有动画」调研

> 结论先说：**有现成动画，不需要从零做姿态动画。** 现在之所以是瞬移，是因为本模组用的是「原地拔刀」那段动画（Root 只前移 0.6 格），然后在 `begin()` 里用 `teleportTo` 一帧跳 5 格。
> Epic Fight 自己就带了**带位移的拔刀斩**（`Animations.BATTOJUTSU_DASH`，Root 沿前向冲 7.82 格），以及 cdmoveset 带了 4 格版的 `katana_sheath_dash`。位移由 EF 的 root-motion 每 tick 推进，天生就是「过程有动画」。

调研时间：2026-11-19 17:4x ｜ 依据：`D:\我的世界\做mod\_efsrc`（epicfight / cdmoveset 反编译全量源码 + 解包资源）

---

## 一、当前实现为什么看起来是瞬移

| 位置 | 事实 |
|---|---|
| `BattoJutsuAnimation.java:70` | `player.teleportTo(target.x, feetY, target.z)` —— 在动画 **begin 的第一帧**把玩家瞬移到 5 格外 |
| `animations/biped/battojutsu.json`（源自 cdmoveset `katana/new/katana_sheath_auto`） | Root 前向分量：`0.001 → 0.201 → 0.501 → 0.601`，整段 0.5833 秒总共只走 **0.6 格**；这是「原地拔刀斩」的姿态 |
| `AddonAnimations.java:46-48` | 类型是 `AttackAnimation`，且相位里没配任何 COORD 属性 |

所以：姿态动画（12 帧，0.58 s）是有的，**缺的是「位移轨迹」**——EF 的位移只认动画 Root 关节的关键帧，不认 Java 里的 `teleportTo`。

---

## 二、Epic Fight 的位移机制（现成，不用自己写）

`ActionAnimation`（`AttackAnimation` 的父类）负责把动画 Root 轨迹变成实体位移：

```java
// ActionAnimation.java:140-155  每 tick 调用
protected void move(LivingEntityPatch<?> entitypatch, AssetAccessor<? extends DynamicAnimation> animation) {
    ...
    Vec3 vec3 = this.getCoordVector(entitypatch, animation);
    livingentity.move(MoverType.SELF, vec3);          // ← 每 tick 一小步，所以是"冲过去"而不是瞬移
    ...
}

// ActionAnimation.java:284-323  位移量 = 动画 Root 在 [prevElapsed, elapsed] 之间的位移差
boolean getRawCoord = this.getProperty(AttackAnimationProperty.FIXED_MOVE_DISTANCE).orElse(!inUpdateTime);
MoveCoordFunctions.MoveCoordSetter setter = getRawCoord ? MoveCoordFunctions.RAW_COORD
        : this.getProperty(ActionAnimationProperty.COORD_SET_TICK).orElse(null);
MoveCoordFunctions.MoveCoordGetter getter = getRawCoord ? MoveCoordFunctions.MODEL_COORD
        : this.getProperty(ActionAnimationProperty.COORD_GET).orElse(MoveCoordFunctions.MODEL_COORD);
```

- `MoveCoordFunctions.RAW_COORD`（`MoveCoordFunctions.java:145`）= `transformSheet.readFrom(self.getCoord().copyAll())`：**直接拿动画文件里 Root 关节的关键帧轨迹**。
- `MoveCoordFunctions.MODEL_COORD`（`:57`）：把 Root 轨迹按实体朝向转成世界方向，再取「本 tick 与上一 tick 的差」交给 `move()`。
- 也就是说：**动画 Root 写多少格，角色就冲多少格，中间是逐 tick 平滑推进的。**

⚠ 两个必须先知道的坑：

1. **玩家位移只在客户端执行**：`PlayerPatch.shouldMoveOnCurrentSide()` 直接返回 `this.isLogicalClient()`（`PlayerPatch.java:567`）。服务端不动，位置靠 `CPSyncPlayerAnimationPosition` 回传。所以**不能再保留服务端 `teleportTo`**，否则会和服务端位置打架。
2. **`AttackAnimation` 默认是"追目标"**：构造函数里 `COORD_SET_BEGIN/COORD_SET_TICK = TRACE_TARGET_DISTANCE`（`AttackAnimation.java:107-111`）。空挥（没有目标）时位移为 0 —— 这就是当初绕开它、改手写 teleport 的原因。要按动画轨迹冲，必须显式改成 `RAW_COORD` + `COORD_SET_TICK = null`，做法可照抄 `Animations.SWORD_DUAL_DASH`（`Animations.java:792`）。

---

## 三、现成动画清单（都是本整合包内已有资源）

| 动画 | 资源文件 | 时长 | Root 前冲 | 类型 / 属性 | 备注 |
|---|---|---|---|---|---|
| **EF `BATTOJUTSU_DASH`** | `epicfight:biped/skill/battojutsu_dash` | 1.5 s | **7.82 格**（0.70→0.80 s 之间完成） | `AttackAnimation` + `COORD_SET_BEGIN=RAW_COORD` + `COORD_SET_TICK=null`，`Animations.java:1265` | 0.65 s 处发 `WHITE_AFTERIMAGE` 残影 + 火花；自带 `data/battojutsu_dash.json` 刀光（`katana_trail.png`，0.7166~0.8166 s）；判定用 `ColliderPreset.BATTOJUTSU_DASH`（5 段 OBB，`ColliderPreset.java:46`） |
| **cdmoveset `KATANA_SHEATHING_DASH`** | `cdmoveset:biped/new/katana/katana_sheath_dash` | 0.5833 s | **4.00 格**（0→0.1833 s） | `DashAttackAnimation`（`CorruptAnimations.java:570`） | 与本模组现在这段动画同源同手感的"冲刺版" |
| cdmoveset `FATAL_DRAW_DASH` | `biped/new/katana/skill/fatal_draw_dash` | 1.4 s | **8.00 格**（0.90→0.95 s） | `AttackAnimation` + `FIXED_MOVE_DISTANCE=true`（`CorruptAnimations.java:576`） | 更重的"致命拔刀"，有击倒 |
| （现有）`katana_sheath_auto` | `assets/tachiaddon/.../battojutsu.json` | 0.5833 s | 0.60 格 | `AttackAnimation`（无位移属性） | 原地斩，配合 `teleportTo` 才是现在的"瞬移" |

EF 原生带位移的动画不止这些（`combat/uchigatana_sheath_dash` 2.66 格、`combat/sword_dash` 1.48、`skill/roll_forward` 3.52、`skill/tsunami_reinforced` 17.21 等），但**跟"拔刀斩"姿态对得上的只有 `battojutsu_dash`**。

---

## 四、三条可行路线（都要删掉 `teleportTo`）

### A. 直接换 EF 原版 `Animations.BATTOJUTSU_DASH`（最省事，0 行动画改动）

```java
// TachiComboSkill#bindAnimations
batto.setAnimationProvider(yesman.epicfight.gameasset.Animations.BATTOJUTSU_DASH);
```

- 代价：冲刺 **7.8 格**、动画 **1.5 s**（现在是 0.58 s / 5 格）——手感更重、距离更远，且残影只在 0.65 s 出现一次。
- 收益：判定（5 段 OBB）、残影、刀光、起手音效全部由 EF 原版提供，本模组可以整个删掉 `BattoJutsuAnimation`。
- 适合：不执着于 5 格/0.58 s 这两个数值。

### B. 换 cdmoveset `KATANA_SHEATHING_DASH`（4 格，0.58 s，手感最接近现在）

```java
batto.setAnimationProvider(net.corruptdog.cdm.gameasset.CorruptAnimations.KATANA_SHEATHING_DASH);
```

- 代价：4 格（比现在少 1 格）、判定用 `toolR` + `null` collider（需要在相位里补 collider 才有伤害）。
- 收益：时长/节奏与现在一致，只是把"瞬移"换成"冲过去"；动画资源不用改。

### C. 保留现有 0.58 s 姿态，把位移补上（能做到精确 5 格）

两种改法，任选其一：

**C1 改动画（改 3 个数值，不重做姿态）** —— 把 `battojutsu.json` 里 Root 的前向分量（每个关键帧 `transform[7]`）从 `0.001/0.201/0.501/0.601` 改成 `0.0/0.2/4.6/5.0`，即 0.1~0.15 s 之间冲完 5 格。改完把类型换成 `DashAttackAnimation` 并加 `COORD_SET_BEGIN=RAW_COORD / COORD_SET_TICK=null`。

**C2 不改动画、只改 Java（推荐，可精确控距）** —— 自己写一个 `MoveCoordSetter`，把动画 Root 轨迹按比例放大到 5 格：

```java
// 放在 BattoJutsuAnimation 里；替换构造函数中的 COORD_SET_BEGIN
private static final float DIST_SCALE = 5.0f / 0.6f;   // 原轨迹 0.6 格 → 目标 5 格
this.addProperty(AnimationProperty.ActionAnimationProperty.COORD_SET_BEGIN,
    (self, entitypatch, sheet) -> {
        TransformSheet raw = self.getCoord().copyAll();
        for (Keyframe kf : raw.getKeyframes()) {      // 只缩放"前向"分量（Root 空间 index 7）
            kf.transform().translation().y *= DIST_SCALE;
        }
        sheet.readFrom(raw);
    });
this.addProperty(AnimationProperty.ActionAnimationProperty.COORD_SET_TICK, null);
```

- 代价：动画里姿态是"原地斩"，5 格滑行全靠位移撑，观感偏"滑步"；想更自然就把 0.58 s 拆成"0→0.15 s 蓄力、0.15→0.30 s 冲完、之后收招"三段节奏（需要改动画）。
- 收益：距离精确 5 格、时长不变、不改动画文件。

---

## 五、残影 / 刀光（不用自己做）

- **残影**：EF 自带粒子 `EpicFightParticles.WHITE_AFTERIMAGE`，用法照抄 `Animations.java:1266`：
  ```java
  entity.level().addParticle(EpicFightParticles.WHITE_AFTERIMAGE.get(),
      entity.getX(), entity.getY(), entity.getZ(),
      Double.longBitsToDouble(entity.getId()), 0.0, 0.0);
  ```
  挂在 `AnimationEvent.InTimeEvent.create(0.15f, ..., Side.CLIENT)` 上，冲刺途中多打几个时间点（0.12 / 0.15 / 0.18）就是拖尾残影。
- **刀光**：现有 `data/battojutsu.json` 已经挂了 `Tool_R` 的 `trail_effects`（0~0.3 s）；若换动画，记得同时换/补 data 文件，否则刀光会消失。

---

## 六、实施检查清单（真要动手时照这个走）

1. `BattoJutsuAnimation`：删掉 `begin()` 里的 `teleportTo` 与射线保护（位移交给 root motion；撞墙由 EF 的 `move()` 自然处理）。
2. 构造函数补 `COORD_SET_BEGIN` / `COORD_SET_TICK=null`（或直接继承 `DashAttackAnimation`，它已带 `ATTACK_SPEED_FACTOR=0.5`、伤害×1.1、削韧×1.4）。
3. **不要**在服务端再 `setPos`；服务端只做判定与状态，位置由 `CPSyncPlayerAnimationPosition` 同步。
4. 连招树里 `batto.setAnimationProvider(...)` 换成目标动画；若换 EF 原版动画，`BattoJutsuAnimation` 与 `AddonAnimations.BATTOJUTSU` 可以整块删掉（少一个维护点）。
5. 验收判据（真机）：按左键后**客户端每 tick 的 F3 坐标连续变化**（而不是一帧跳 5 格）、服务端坐标在 10 tick 内追上、无回弹、无穿墙；日志无 `combo channel ... has no edge`。
6. 已知副作用：`AttackAnimation` 系列会锁移动（`MOVEMENT_LOCKED`）与转向（`TURNING_LOCKED`），与本模组"纳刀锁操作"叠加时注意顺序（`SheathLock` 在动画期间仍生效）。

---

## 七、补充实测（2026-11-20，Blender 还原后发现的第二个问题）

把五个候选动画用 `tools/efanim_lib.py` 还原成 Blender 可看的姿态后，量出**位移发生的时间窗**，
这比「有没有位移」更关键——**EF 的位移虽然逐 tick 推进，但压缩在极短窗口里，观感仍然是瞬移**：

| 动画 | 时长 | 总位移 | 位移时间窗 | 20 TPS 下的实际帧数 |
|---|---|---|---|---|
| EF `BATTOJUTSU`（原地） | 1.50 s | 0.26 格 | 全程 | — |
| cdmoveset `katana_sheath_auto`（**当前使用**） | 0.58 s | 0.60 格 | 0 → 0.15 s | ≈3 tick |
| cdmoveset `KATANA_SHEATHING_DASH` | 0.58 s | 4.00 格 | 0 → 0.19 s | ≈4 tick |
| EF `BATTOJUTSU_DASH` | 1.50 s | 7.82 格 | **0.70 → 0.80 s** | **2 tick** |
| cdmoveset `FATAL_DRAW_DASH` | 1.40 s | 8.00 格 | **0.90 → 0.95 s** | **1 tick** |

结论：

1. 换成 EF 原版 `BATTOJUTSU_DASH` 解决的是「有没有位移」，**不解决「看不看得见过程」**——
   7.8 格在 2 tick 内跳完，游戏里依然是「唰一下就过去了」，只是多了残影和刀光。
2. 真正能看见过程的只有 `KATANA_SHEATHING_DASH`（4 格 / 4 tick），代价是距离短。
3. 想要「5 格 + 看得见」，必须**自己改位移的时间分布**：把 5 格摊到 0.2~0.25 秒（4~5 tick），
   做法是在动画 Root 关键帧里加中间点（0 → 1.5 → 3.2 → 4.5 → 5.0），而不是 0 → 5 一跳到底。

预览产物在 `preview/`：`compare.png`（对比图）、`sheet_<动画>.png`（逐帧）、
`blend/<动画>.blend`（可直接用 Blender 打开逐帧播放）、`README.md`（口径与局限）。

## 九、已实施（2026-11-20，选定方案 B：cdmoveset `katana_sheath_dash`）

| 改动 | 文件 |
|---|---|
| 动画资源：从 cdmoveset 的 `katana_sheath_dash` 精简出只含关键帧的副本（61 KB → 14 KB） | `assets/tachiaddon/animmodels/animations/biped/battojutsu_dash.json` |
| 刀光：0.05~0.42 s 挂在 `Tool_R` | `.../biped/data/battojutsu_dash.json` |
| `BattoJutsuAnimation` 改为继承 `DashAttackAnimation`，加 `COORD_SET_BEGIN=RAW_COORD` + `COORD_SET_TICK=null`，**删掉 `teleportTo`**；`begin()` 里给 `SheathLock` 打 12 tick 豁免；相位时间点照抄 cdmoveset（antic 0.05 / preDelay 0.05 / contact 0.11 / recovery 0.45），判定体用 `ColliderPreset.BATTOJUTSU` | `src/main/java/com/hm/tachiaddon/animations/BattoJutsuAnimation.java` |
| 注册路径改到 `biped/battojutsu_dash` | `gameasset/AddonAnimations.java` |
| 新增 `exempt(Player, int ticks)`：豁免期内既不钉锚点也不重建，客户端/服务端都生效 | `compat/SheathLock.java` |
| 删除旧资源 `biped/battojutsu.json` 与 `data/battojutsu.json`（不删会被 EF 的 datapack loader 扫到并报 `No constructor information`） | 资源目录 |

真机实测（真实整合包 `versions\测试`，F3 坐标）：

| 次数 | 起点 (X,Z) | 终点 (X,Z) | 位移 |
|---|---|---|---|
| 1 | -137.900 / -143.896 | -141.746 / -142.797 | **4.00 格** |
| 2 | -141.746 / -142.797 | -145.592 / -141.697 | **4.00 格** |

第二次连拍还抓到中途位置 `-142.756 / -142.511`（距起点 1.05 格），**证明是逐 tick 推进而不是瞬移**。
日志：`sheath lock exempted for 12 ticks (battojutsu)`（服务端 + 客户端各一条）。

未测：判定是否真的打中实体（见 HANDOFF §9.6）。

## 十、一句话回答



- **有现成动画**：EF `battojutsu_dash`（7.8 格，自带残影+刀光）、cdmoveset `katana_sheath_dash`（4 格），都是现成的、带位移的拔刀斩。
- **只有"精确 5 格"这一个数值需要动动画/代码**：改 3 个 Root 数值（C1）或写 10 行缩放代码（C2），**不需要重新 K 姿态动画**。
- **残影、刀光都不用自己做**，EF 粒子与 trail 文本直接能用。
