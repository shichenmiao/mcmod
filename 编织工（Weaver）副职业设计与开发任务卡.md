# 副职业设计方案与开发任务卡：编织工（Weaver）

## 一、 职业定位与模组门控

* **核心定位**：魔源纺织与功能性织物/囊袋/披风制造专家。向上承接**新生魔艺（Ars Nouveau）**的魔花种植与魔源生态，向下为**炼药师**提供药水存储载体、为**全主职业**提供 Curios 披风与箭袋，并为**冒险者大厅**提供后勤医疗补给。
* **环境门控（`ProfessionModGate`）**：
  * **完整模式（已加载 `ars_nouveau`）**：核心原料绑定 `ars_nouveau:magebloom_fiber`（魔花纤维）与 `ars_nouveau:magebloom`（魔花），高阶纺纱与织造需抽取周边魔源罐的**魔源（Source）**。
  * **降级兼容模式（未加载 `ars_nouveau`）**：自动切换为原版线（String）、羊毛、幻翼膜与青金石/紫水晶碎片合成的替代丝线，确保整合包裁剪或单模组测试时无坏配方。
* **经验获取（`WeaverRules`）**：在魔源织机完成纺织、亲手收割成熟魔花、交付冒险者大厅织物类委托均可获得职业经验。

---

## 二、 专属工作台与核心工艺：魔源织机（`SourceLoomBlock`）

通过专属方块替代原版工作台合成高阶织物，建立职业操作壁垒：

1. **魔源抽取机制**：放置后自动检索半径 6 格内的新生魔艺魔源罐（Source Jar），每次纺纱或织布消耗定量魔源（降级模式下消耗青金石作为替代燃料）。
2. **两段式纺织工序**：
   * **初级纺纱**：将散装 `魔花纤维` 纺成高密度的**魔纹丝线（`mage_thread`）**，进一步织成**星辉缎面（`astral_silk`）**与**暗影帷幕布（`shadow_weave`）**。
   * **织匠印记（`WeaverStamp`）**：参考 `BrewerStamp` 机制，编织工亲手制作的成品写入制作者 UUID、印记品质（普通 / 精良 / 大师）与内置魔源缓冲值。非编织工穿戴可享受基础属性，但无法激活印记带来的额外被动。

---

## 三、 核心产品线与跨职业联动

| 产品类别 | 具体物品 | 核心功能与跨职业联动 | 获取与兜底规则 |
| :--- | :--- | :--- | :--- |
| **炼药师载体**<br>*(存储与快捷使用)* | **魔布药水袋**<br>*(6 / 12 / 18 格三级)* | 专门收纳 `brewing` 系统的印记药水；支持快捷键轮盘切换并一键饮用/投掷；12 格以上附带**防碎内衬**（受重击或死亡掉落时药水不破损）。 | **6 格基础款**上架大厅商店兜底；12 格与 18 格仅限编织工制作（可自由交易）。 |
| **主职业披风**<br>*(Curios `back` 槽)* | **暗影潜行斗篷** | 契合**刺客**：缩小移动与潜行时的脚步声侦测范围，进入潜行前 3 秒移速提升，破隐后获得短暂闪避加成。 | 编织工专属制作；穿戴有“织匠印记”时额外提升潜行暴击倍率。 |
| **主职业披风**<br>*(Curios `back` 槽)* | **星界回流披风** | 契合**魔法师 / 牧师**：内置小型魔源缓冲池，施法时按比例返还魔力/魔源，并加快新生魔艺魔力自然恢复。 | 编织工专属制作；印记品质决定缓冲池上限。 |
| **主职业披风**<br>*(Curios `back` 槽)* | **厚重战意披风** | 契合**剑士 / 狂战士**：提升史诗战斗架势条（Stamina）恢复速度，降低来自背后的暴击伤害。 | 编织工专属制作；与锻造师淬火重甲有轻微减重协同。 |
| **游侠箭袋**<br>*(Curios `belt` 槽)* | **疾风魔纹箭袋** | 契合**游侠**：独立存放多组箭矢，射击时有 15%~30% 概率不消耗箭矢；配合 `TrapWheelScreen` 投放陷阱时冷却略微缩短。 | 编织工专属制作；大容积版需解锁对应天赋。 |
| **大厅后勤补给**<br>*(派遣与声望)* | **魔纹医疗绷带包** | 交付公会委托换取货币；在冒险者大厅委派队友执行高危**派遣任务**时携带，可降低队友重伤逃跑时的 10% 医疗费惩罚。 | 大厅商店售卖基础绷带，编织工可低成本批量打包高阶医疗包。 |

---

## 四、 编织工专属天赋树（`WeaverTalent` — 3 分支 9 节点）

沿用 `TalentCatalog` 的三列天赋树结构：

### 分支 A：精纺省料（产能与材料循环）
* **A1 巧手抽丝**：纺制魔纹丝线时，有 25% / 50% 概率不消耗主材料。
* **A2 魔源节流**：魔源织机消耗的 Source 降低 30%，织造进度条速度提升 40%。
* **A3 灵植亲和**：亲手收割魔花（Magebloom）时掉落数量 +1~2，且有概率直接额外掉落已纺好的“魔纹丝线”。

### 分支 B：魔源自愈（续航与保命缓冲）
* **B1 魔力经纬**：穿戴带“织匠印记”的披风或药水袋时，每 5 秒自动从周围魔源罐或魔源戒指抽取微量魔源，缓慢修复织物耐久。
* **B2 溢能导流**：披风内置魔源缓冲池容量翻倍；当玩家触发致命伤害保命机制（如 `九命猫` 或职业保命技）时，自动消耗织物耐久抵消部分后续余波伤害。
* **B3 活性药囊**：精制药水袋内的药水每隔一段时间自动补充 1 次微量“稀释治疗/魔力恢复”充能。

### 分支 C：精密扩容（格子上限与暗袋槽位）
* **C1 双层缝合**：解锁 **18 格大师扩容炼金囊**与 **27 格大师魔纹箭袋**配方（放入炼金囊的药水冷却时间缩减 10%）。
* **C2 暗袋藏锋**：允许在自己制作的披风上额外缝制 1 个“微型暗袋”（可塞入 1 瓶急救药水或 1 枚小型符文，按快捷键快速触发）。
* **C3 织梦大师**：制作的所有功能披风与药水袋附加“大师织匠印记”，主属性加成提升 25%，且允许通过高阶星辉织物微调额外拓展 1 个 `curios` 装饰/护符槽位（受全局槽位上限约束）。

---

## 五、 分阶段开发任务卡（Implementation Tasks）

### Task W1：职业注册、门控适配与天赋树底层
* **目标**：完成编织工职业身份注册、双模式材料映射与 9 节点天赋树配置。
* **涉及文件**：
  * `src/main/java/com/example/isekai_life/profession/Profession.java`
  * `src/main/java/com/example/isekai_life/profession/ProfessionModGate.java`
  * `src/main/java/com/example/isekai_life/profession/WeaverRules.java`（新建）
  * `src/main/java/com/example/isekai_life/profession/WeaverTalent.java`（新建）
  * `src/main/java/com/example/isekai_life/profession/TalentCatalog.java`
* **验收标准**：
  1. 转职界面正常显示 `WEAVER` 图标、描述及三列天赋树节点。
  2. `ProfessionModGate` 能准确判断 `ars_nouveau` 是否存在，并切换对应配方食材/原料表。
  3. 收割成熟魔花及完成织造时，正确结算职业经验并支持天赋加点生效。

### Task W2：魔源织机方块（`SourceLoomBlock`）与印记系统（`WeaverStamp`）
* **目标**：实现专属工作台的周边魔源消耗逻辑、配方门控及成品印记写入。
* **涉及文件**：
  * `src/main/java/com/example/isekai_life/weaving/SourceLoomBlock.java`（新建）
  * `src/main/java/com/example/isekai_life/weaving/SourceLoomBlockEntity.java`（新建）
  * `src/main/java/com/example/isekai_life/weaving/WeaverStamp.java`（新建）
  * `src/main/java/com/example/isekai_life/registry/ModBlocks.java` & `ModBlockEntities.java`
* **验收标准**：
  1. 织机在半径 6 格内有魔源罐时正常抽取 Source；无新生魔艺环境下自动回退消耗青金石。
  2. 非编织工玩家无法在织机启动高阶魔布与专属披风配方。
  3. 成品织物 NBT 正确记录制作者 UUID、`WeaverStamp` 品质及魔源缓冲容量，Tooltip 正常渲染。

### Task W3：三级药水袋与快捷键轮盘联动
* **目标**：制作 6/12/18 格药水袋容器，打通炼药师自定义药水收纳与快速使用。
* **涉及文件**：
  * `src/main/java/com/example/isekai_life/weaving/ItemPotionPouch.java`（新建）
  * `src/main/java/com/example/isekai_life/weaving/PotionPouchMenu.java`（新建）
  * `src/main/java/com/example/isekai_life/client/ClientKeys.java`
  * `src/main/java/com/example/isekai_life/brewing/BrewingEvents.java`
* **验收标准**：
  1. 药水袋仅允许存入原版药水及 `brewing` 包下的自定义药水，支持滚轮/快捷键切换槽位并一键饮用或投掷。
  2. 12 格及 18 格药水袋在玩家死亡掉落或遭受爆炸伤害时触发防碎保护，内部药水完好无损。
  3. 天赋 `B3 活性药囊` 与 `C1 双层缝合` 冷却缩减生效。

### Task W4：四款职业向 Curios 饰品与战斗事件钩子
* **目标**：实装三款职业披风与疾风魔纹箭袋，接入各主职业战斗逻辑。
* **涉及文件**：
  * `src/main/java/com/example/isekai_life/registry/ModItems.java`
  * `src/main/java/com/example/isekai_life/skill/AssassinHandler.java`
  * `src/main/java/com/example/isekai_life/skill/MagicianHandler.java`
  * `src/main/java/com/example/isekai_life/skill/SwordsmanHandler.java`
  * `src/main/java/com/example/isekai_life/skill/RangerHandler.java`
* **验收标准**：
  1. 装备对应 Curios 槽位后，刺客潜行降噪、法师/牧师施法返魔、剑士/狂战架势恢复、游侠概率不耗箭均正常触发。
  2. 穿戴者与制作者一致（或满足印记激活条件）时，额外印记加成生效。
  3. 天赋 `B1` 魔源自动修补耐久与 `C2` 披风微型暗袋功能正常运行。

### Task W5：冒险者大厅商店兜底与派遣系统联动
* **目标**：确保非编织工单人玩家有基础袋子可用，打通编织工与大厅经济的闭环。
* **涉及文件**：
  * `src/main/java/com/example/isekai_life/guild/merchant/GuildMerchant.java`
  * `src/main/java/com/example/isekai_life/guild/quest/CommissionTemplateManager.java`
  * `src/main/java/com/example/isekai_life/guild/dispatch/DispatchService.java`
* **验收标准**：
  1. F/E 级大厅商店可购买 6 格基础药水袋与普通绷带。
  2. 委托公告板刷新魔布与医疗绷带包交付任务，交付后正常发放公会币与编织工职业经验。
  3. 派遣队员携带“魔纹医疗绷带包”时，失败重伤逃跑扣除的医疗费降低 10%。