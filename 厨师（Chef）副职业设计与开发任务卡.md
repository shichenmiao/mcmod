# 副职业设计方案与开发任务卡：厨师（Chef）

## 一、 职业定位与模组门控

* **核心定位**：战前宴席料理与冒险者后勤补给专家。通过**森罗物语（Kaleidoscope Cookery）**的烹饪体系制作带印记的可放置宴席，在战前为单人或小队提供长效 **「盛宴（Feast）」** 增益，同时盘活冒险者大厅派遣与七欲面饰品生态。
* **环境门控（`ProfessionModGate`）**：
  * **完整模式（已加载 `kaleidoscope_cookery`）**：操作森罗物语的炒锅、炖锅、切菜板完成烹饪获取职业经验；所有森罗物语可放置大盘菜、火锅、盆菜均纳入 `#isekai_life:feast_foods` 标签。
  * **降级兼容模式（未加载 `kaleidoscope_cookery`）**：支持原版蛋糕、南瓜派及本模组内置的简易行军炖锅（`field_stew_pot`）作为可放置宴席载体，保证单模组测试环境可正常运行。
* **经验获取（`ChefRules`）**：在专属厨具完成烹饪、玩家食用己方制作的宴席触发「盛宴」、交付冒险者大厅饮食类委托均可获得职业经验。

---

## 二、 核心机制：「厨师印记」与「盛宴（Feast）」结算

### 1. 厨师印记（`ChefStamp`）
* 参照 `BrewerStamp` 机制，厨师在烹饪完成时，成品物品堆栈写入 `isekai:chef` NBT（记录制作者 UUID、厨师等级、菜肴品质与基础盛宴等级）。
* 非厨师玩家制作的同类可放置食物无此印记，食用后仅恢复基础饱食度，不会触发「盛宴」增益。

### 2. 「盛宴（Feast）」触发规则
* **逐口食用与光盘判定**：玩家右键放置在地面/桌面上的带印记食物方块进行逐口食用；当**最后一口被吃完（方块变为空盘或空气）**时，正式触发「盛宴（Feast）」状态效果（基础持续 15～25 分钟）。
* **联机防抢共享机制**：若同一桌宴席有超过 1 名玩家参与食用，在最后一口被吃完的瞬间，**所有参与过本桌进食且在 8 格范围内的队友**均会共享获得「盛宴」Buff；完成“光盘”的玩家额外获得 20% 持续时间延长。
* **防刷漏洞保护**：直接用镐子、斧头或空手挖掘破坏已放置的食物方块，只会清除追踪记录（按正常掉落物结算），**不会**触发「盛宴」Buff。

### 3. 「盛宴」Buff 属性定位（对齐 `ModEffects` 规范）
在 `ModEffects` 中注册为 `BENEFICIAL` 类型的 `MarkerEffect`（HUD 渲染暖金色餐盘图标 `盛宴 I ~ IV`，不与血誓、淬火印记抢直接面板攻击力）：
* **史诗战斗续航**：耐力/架势条（Stamina）自然恢复速度提升 **15%～35%**，脱战状态下生命值缓慢再生。
* **宴席余温（抗饿）**：Buff 持续期间大幅降低奔跑、跳跃与常规战斗动作的饥饿度消耗。
* **负面抗性**：常规中毒、虚弱、缓慢等减益效果的持续时间缩短 **15%～30%**。

---

## 三、 跨系统深度联动

* **联动七欲面饰品**：
  * **无尽饥饿（Gluttony）**：在「盛宴」Buff 生效期间，无尽饥饿的被动高额饥饿消耗与掉血惩罚减半；食用厨师料理产生的溢出饱食度按比例转化为临时伤害吸收护盾。
  * **九命猫（Nine-Lives Cat）**：厨师可制作专属高阶贡品**「秘制炙烤皇冠牛排」**，喂食时除稳定提升保命上限与解锁成就外，额外为玩家恢复生命值与饱和度。
* **联动冒险者大厅派遣（升级 `DispatchService`）**：
  * 将多份料理打包为**「行军宴席补给箱」**（带 `isekai:chef` 印记），放入派遣小队 `gear` 槽位时，由普通食物的 `+3` 成功率提升至 **`+8 ~ +12` 成功率**，且小队遭遇“惨败逃脱”时的赏金扣除减半。

---

## 四、 厨师专属天赋树（`ChefTalent` — 同构 5 节点 / 7 点标准）

沿用 `TalentCatalog` 的 **1 根 + 2 支线（共 5 节点、7 点天赋、Lv.8 点满）** 结构，保持全副职业数值与界面的横向一致：

```text
          [节点2: 慢火熬煮 (2点)] ──▶ [节点3: 丰盛大宴 (2点)]   (上支线：强化「盛宴」Buff倍率与共享光环)
         /
[节点1: 刀工火候 (1点)]
         \
          [节点4: 备餐省料 (1点)] ──▶ [节点5: 行军炊事 (1点)]   (下支线：产能双倍与派遣补给强化)
```

* **节点 1 · 刀工火候（根节点，1 点）**：烹饪职业经验获取提升 20%；亲手制作的料理额外附加微幅饱和度。
* **节点 2 · 慢火熬煮（上支线，2 点）**：「盛宴」Buff 基础持续时间延长 25% / 50%，耐力恢复速率提升一个档位。
* **节点 3 · 丰盛大宴（上终端，2 点）**：吃完可放置食物触发的「盛宴」等级 +1；光盘瞬间即使队友未参与进食，也会为 6 格内所有队友附加基础版「盛宴 I」。
* **节点 4 · 备餐省料（下支线，1 点）**：切配与烹饪时有 25% 概率额外产出 1 份成品（不额外消耗主食材）。
* **节点 5 · 行军炊事（下终端，1 点）**：解锁「行军宴席补给箱」配方（可堆叠携带，长按右键 3 秒即可在野外快速支起简易宴席）；放入冒险者大厅派遣小队时，若任务失败有 50% 概率保住补给箱不损耗。

---

## 五、 零侵入技术实现方案（NBT + 维度坐标追踪）

为避免强改森罗物语方块类引发版本兼容冲突，采用“放置拦截 + 交互状态比对”方案：
1. **放置记录**：监听 `BlockEvent.EntityPlaceEvent`，当放置物属于 `#isekai_life:feast_foods` 且物品带有 `isekai:chef` NBT 时，将其世界坐标与 `ChefStamp` 快照存入 `ChefFeastSavedData`。
2. **进食与光盘检测**：监听 `PlayerInteractEvent.RightClickBlock`（优先级 `LOWEST`），记录参与进食的玩家 UUID；当交互后目标坐标方块变为空盘状态或空气时，触发「盛宴」群体/单体结算并清除该坐标记录。
3. **破坏清理**：监听 `BlockEvent.BreakEvent`，若坐标存在于 `ChefFeastSavedData` 中，直接移除记录而不触发任何 Buff。

---

## 六、 分阶段开发任务卡（Implementation Tasks）

### Task C1：职业枚举、门控标签与 5 节点天赋树
* **目标**：注册 `CHEF` 副职业、森罗物语门控检测及同构 5 节点天赋树。
* **涉及文件**：
  * `src/main/java/com/example/isekai_life/profession/Profession.java`
  * `src/main/java/com/example/isekai_life/profession/ProfessionModGate.java`
  * `src/main/java/com/example/isekai_life/profession/ChefRules.java`（新建）
  * `src/main/java/com/example/isekai_life/profession/ChefTalent.java`（新建）
  * `src/main/java/com/example/isekai_life/profession/TalentCatalog.java`
  * `src/main/resources/data/isekai_life/tags/blocks/feast_foods.json`（新建）
* **验收标准**：
  1. 副职业面板正确显示 `CHEF` 职业信息与 1 根 2 支线（5 节点/7 点）天赋树。
  2. `ProfessionModGate.hasKaleidoscopeCookery()` 正确识别环境并切换可用食谱与经验规则。
  3. `#isekai_life:feast_foods` 标签兼容森罗物语可放置宴席方块与原版蛋糕。

### Task C2：厨师印记（`ChefStamp`）与维度宴席追踪器（`ChefFeastSavedData`）
* **目标**：实现烹饪产物写入 `isekai:chef` NBT，以及可放置宴席的生命周期追踪。
* **涉及文件**：
  * `src/main/java/com/example/isekai_life/cooking/ChefStamp.java`（新建）
  * `src/main/java/com/example/isekai_life/cooking/ChefFeastSavedData.java`（新建）
  * `src/main/java/com/example/isekai_life/cooking/ChefFeastHandler.java`（新建）
* **验收标准**：
  1. 厨师在支持厨具取出成品时自动写入 `ChefStamp`，Tooltip 显示厨师署名与预估「盛宴」等级。
  2. 放置食物方块时正确记录坐标与参与进食玩家列表；工具破坏方块时清理记录且不发 Buff。

### Task C3：「盛宴（Feast）」状态效果与联机共享结算
* **目标**：注册 `ModEffects.FEAST` 并接入史诗战斗耐力恢复、抗饿与负面抗性逻辑。
* **涉及文件**：
  * `src/main/java/com/example/isekai_life/registry/ModEffects.java`
  * `src/main/java/com/example/isekai_life/cooking/FeastEffectHandler.java`（新建）
* **验收标准**：
  1. 吃完最后一口可放置食物时，单人及参与进食的 8 格内队友正确获得 `盛宴 I ~ IV`，光盘者时长 +20%。
  2. Buff 生效期间耐力恢复加速、常规饥饿消耗降低、负面状态时长缩短均准确生效。
  3. 天赋 `节点 2（慢火熬煮）` 与 `节点 3（丰盛大宴）` 正确放大持续时间、等级与光环范围。

### Task C4：行军宴席补给箱与冒险者大厅 / 饰品联动
* **目标**：实装行军宴席补给箱道具，打通大厅派遣高额加成与七欲面饰品联动。
* **涉及文件**：
  * `src/main/java/com/example/isekai_life/cooking/ItemFieldFeastCrate.java`（新建）
  * `src/main/java/com/example/isekai_life/guild/dispatch/DispatchService.java`
  * `src/main/java/com/example/isekai_life/guild/quest/CommissionTemplateManager.java`
* **验收标准**：
  1. 解锁 `节点 5（行军炊事）` 后可制作行军宴席补给箱，野外长按 3 秒可快速展开简易宴席。
  2. 派遣小队携带行军宴席补给箱时，成功率加成提升至 `+8 ~ +12`，惨败赏金扣除减半，失败时有 50% 概率保留补给箱。
  3. 大厅委托板刷新宴席料理交付任务，交付后正常结算公会币与厨师职业经验。