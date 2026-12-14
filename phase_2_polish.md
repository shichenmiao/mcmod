# 《异世界生活 (Isekai Life)》冒险者大厅系统 —— 二期精修与实装任务卡 (Phase 2 Polish)

> **文档用途**：本文件针对一期工程（`v0.8.0`）已搭建的骨架进行**深度体验重制、UI 图形化替代指令、跨模组深层桥接、边界漏洞加固**以及**“AI 木石毛坯 + 人工精装修替换”蓝图管线升级**。
> 请 AI 编程助手严格基于现有 `com.example.isekai_life.guild` 包直接修改与扩写指定类，**禁止推翻重写底层数据结构**。每完成一张任务卡，必须运行 `.\gradlew.bat --offline build selfCheck` 与 `.\gradlew.bat --offline -PguildChecks runGameTestServer` 验证通过。

---

## 0. 一期现状诊断与二期核心目标

* **一期现状（`冒险者大厅.md` 验收总结）**：全套后端流转、存档持久化、命令调试及 GameTest 自动化校验已跑通；但**部分扩建与商户服务仍依赖 `/isekai_guild` 命令**、蓝图为程序生成的极简火柴盒、UI 缺乏立绘差分与槽位交互、同伴技能与外部模组联动处于简化占位状态。
* **二期总目标**：
  1. **彻底摆脱命令行依赖**：实现全流程可视化 GUI 操作。
  2. **深层战斗与跨模组桥接**：实装原著同伴专属实战 AI、Epic Fight 长矛动作、Curios 饰品读取与 Ars Nouveau 铭刻返料。
  3. **实机防卡死与跨区块管理**：加固施工阻挡处理、撤销退料、床位释放与跨未加载区块同伴召回。
  4. **蓝图升级与人工防覆盖锁**：AI 先将火柴盒升级为带坡屋顶与内饰的标准木石公会毛坯，并加入防覆盖锁定机制，供开发者在游戏内精装修后通过 Structurize 扫描替换。

---

## CARD-P2-01：全流程可视化 GUI 重制（彻底告别命令行操作）

* **目标类文件**：
  * `com.example.isekai_life.client.gui.ReceptionistScreen`（重点扩写）
  * `com.example.isekai_life.client.gui.GuildRenderers`
  * 新增 `GuildBoardScreen`（任务板双模式 GUI）、`GuildManagementScreen`（基石/槽位扩建与仓库检索 GUI）
  * `com.example.isekai_life.guild.npc.DeskPacket`（扩展客户端交互网络包）

### 1. 前台接待员双层复合界面（`ReceptionistScreen` 扩写）
* **上半区（立绘与打字机对话框）**：
  * 左侧渲染 `128×128` 2D 表情差分立绘（读取 `textures/gui/portraits/receptionist/<outfit_id>/<emotion>.png`，支持 `normal / smile / surprised / worried / serious` 随对话状态切换，缺高级皮肤自动回退 `outfit_lv1`）。
  * 右侧实现打字机逐字输出对话框，根据当前时段、玩家主副职业及当前血量（`<30%` 触发 `worried` 担忧台词）动态展示问候语与分支对话按钮。
* **下半区五大图形化页签（完全替代 `stamp` / `finish` / `withdraw` / `roster` 等指令）**：
  1. **【委托登记与结算】**：自动列出背包内所有「未登记委托单」与「已激活委托」，提供一键 **「盖章承接」**（触发实体举章盖下动画、音效与金色粒子）与 **「交付结算」** 按钮；大厅 `Lv.3` 解锁底部「一键批量盖章 / 批量交付」。
  2. **【主线与支线】**：树状/列表展示可接取与进行中的主支线，选中后上半区展开剧情分支选项与奖励预览。
  3. **【晋升与钱庄】**：可视化声望进度条、一键接取/交付晋升考核；内置铜/银/金/白金币双向提取与存入按钮组（无需输入 `withdraw` 指令）。
  4. **【闲聊与好感】**：好感度心形进度条、一键打听情报、快捷赠礼槽位与好感专属支线入口。
  5. **【名册与外派追踪】**：展示所有剧情同伴立绘头像、当前位置（同行/大厅/休养/居家）与好感度；同时可视化展示所有外派小队的进度条、成员六维面板、**拖拽格位投喂装备/药水**与勾选**空间回收保险**。

### 2. 任务板（`GuildBoardScreen`）与基石/仓库图形化面板
* **任务板 GUI**：右键 `guild_board` 直接打开可视化软木板界面，支持在 **【承接每日委托】**（撕下委托单、显示已揭榜印章）与 **【发布玩家悬赏】**（下拉选择已击败 Boss/目标材料、滑块调节 `100%~250%` 赏金倍率）之间切换。
* **基石与槽位建造 GUI（替代 `donate` / `hall` / `dorm` / `slot` 指令）**：右键协会基石或空槽位管理牌，打开可视化扩建面板——显示所需锻钢/建材进度条、一键从背包或直连仓库捐赠建材、点击图标直接选建或改建 9 种功能/商户模块。
* **公会仓库检索终端 GUI（替代 `stock` / `craft` 指令）**：打开后呈现带搜索栏的虚拟大箱子网格与右侧快捷配方合成栏。

---

## CARD-P2-02：原著同伴专属实战 AI、长矛动作桥接与「时辰本体」彩蛋升级

* **目标类文件**：
  * `com.example.isekai_life.guild.companion.CompanionEntity`（重点扩写）
  * `com.example.isekai_life.guild.companion.CompanionManager`
  * `com.example.isekai_life.skill.EpicFightBridge`
  * `com.example.isekai_life.client.gui.GuildRenderers`

### 1. 五位原著同伴专属技能与战斗循环实装（替代通用粒子占位）
在 `CompanionEntity` 的战斗 AI Tick 中为每位剧情同伴实装独立技能冷却与释放逻辑：
* **三笠丘（`mikasaoka` · 牧师/咒符全能辅助）**：实时扫描自身及小队成员状态——任一队友血量 `<60%` 释放「力咒」（群体治疗 + 迅捷/急迫）；检测到中毒/凋灵/虚弱/缓慢等负面效果瞬间释放「心咒」净化；远程投掷「六符咒印」为敌人附加减速与易伤。
* **柒霜（`qishuang` · 独立长矛专精 `lancer`，非游侠）**：
  * 通过 `EpicFightBridge` 绑定 `WeaponCategories.SPEAR` 动作模组与 `3.8` 格中距离突刺攻击范围。
  * 无外部武器时自动手持专属【寒冰长枪】；技能「极霜枪阵」对前方扇形突刺并冻结目标 `2 秒`（附加缓慢 IV 与冰霜粒子）。
* **萨尔·诺亚（`noah` · 深渊血族狂战士）**：
  * 攻击流血目标按比例吸血；支持近战重击眩晕（战锤形态）与范围横扫（镰刀形态）切换。
  * 血量首次跌破 `25%` 触发「胸口魔眼过载」：震退周围 `5` 格敌人并获得 `6 秒` 高额吸血与抗性提升。
* **阑星海（`lan_xinghai` · 特能队星水剑士）**：
  * 释放「星象·天囚」召唤星链禁锢高威胁目标 `2.5 秒` 并削减护甲；叠满 `3` 次普攻后在目标脚下引爆「七星阵」造成多段星水法术伤害。
* **时辰·分身（`shichen_clone` · 黑猫刺客）**：
  * 高闪避触发后瞬移至目标背后发动必暴背刺；每隔 `25 秒` 从「奇怪小挎包」掏出随机奇物——`50%` 概率掷出「时停秒表」使周围敌人完全定身 `1.5 秒`，`50%` 概率掷出「暗影烟雾弹」掩护低血量队友脱离仇恨。

### 2. 「时辰（本体）」前期彩蛋外观与交互深化
* 在主线前中期大厅刷出神秘访客 `???` 时，客户端渲染器自动从当前在线玩家或已注册同伴/商户皮肤池中**动态随机借用一套完整外观皮肤**（叠加下意识轻触右眼的待机动作与微弱暗影粒子）。
* 点击查看面板显示全 `???` 锁定状态；手持熟牛排右键触发隐藏台词并写入 `shichen_egg_steak_gifted = true`（后期招募时辰分身时触发专属彩蛋对话与初始好感 `+15`）；手持任意鱼类右键则伴随黑雾粒子瞬间消失。

### 3. 完整装备、饰品与同伴专属外观支持
* 为每位剧情同伴配置独立贴图路径 `textures/entity/companions/<id>.png`（缺省自动回退默认模型防白模）。
* 扩展同伴装备界面为完整 `4 防具 + 主副手 + 2~3 饰品槽`：若服务端安装了 **Curios**，通过软兼容接口读取饰品属性修饰符并同步生效至 `CompanionEntity` 属性面板（未装 Curios 时使用模组内置饰品加成兜底）。

---

## CARD-P2-03：商户/设施高阶功能补全与实机安全边界加固

* **目标类文件**：
  * `com.example.isekai_life.guild.facility.Facilities`、`StoreTerminal`、`TrainingDojo`
  * `com.example.isekai_life.guild.merchant.GuildMerchant`、`GuildServices`
  * `com.example.isekai_life.guild.builder.GuildBuildScheduler`、`HallBuildTask`
  * `com.example.isekai_life.guild.dormitory.DormitoryService`

### 1. 商户与设施高阶遗留功能实装
* **公会仓库（`guild_warehouse` Lv.3）**：实装常备补给配额（Auto-Resupply Quota）配置——玩家可设置药水/箭矢/食物保留配额，外派小队出发备战时自动从仓库扣除对应补给；实装同居同伴自动按物品类别（武器/矿石/草药/杂物）归档整理箱子。
* **战技演武场（`training_dojo`）**：
  * 在演武场区域内接入 `PerfectBlock` 与 `TachiAddon` 事件监听——玩家练习定时木桩挥砍时，头顶实时显示「精准格挡 / 完美闪避 / 居合弹反」判定帧偏差提示（如 `提前 2 ticks` / `完美命中!`）。
  * 在演武场管理牌新增**免费无损职业技能洗点按钮**（无需消耗洗点道具）。
* **魔导书库（`arcane_library`）与新生魔艺深度联动**：通过软接口监听 **Ars Nouveau** 魔符铭刻台（Scribes Table）与魔源消耗事件，处于书库周围 `16` 格内铭刻魔符时直接返还部分材料与经验。
* **秘宝鉴定行（`appraisal`）**：加入「未知战利品匣（`unidentified_relic`）」掉落物与鉴定池（可鉴定出随机附魔锻钢武器或过渡饰品），并实装多件重复饰品置换「鉴定凭证」功能。
* **生态温室（`eco_greenhouse` Lv.2~3）**：补全自动挤奶/剪羊毛/收集鸡蛋的牧场闭环，以及投入怪物核心培养稀有炼金触媒的进度槽。

### 2. 实机施工防卡死、床位释放与跨区块同伴召回
* **施工安全与撤销机制**：
  * 施工期间若玩家误放方块阻挡，`GuildBuildScheduler` 在聊天栏/基石 UI 明确播报阻挡坐标，并允许会长点击 **【强制清理施工区杂物】** 或 **【撤销当前未完成施工并退还 100% 建材】**。
* **宿舍床位自由管理**：新增「释放个人床位绑定」按钮，支持联机成员更换床位或离队后自动释放床位占用。
* **跨未加载区块同伴召回**：在 `GuildHallSavedData` 中同步记录所有已招募同伴的最后坐标与维度；当玩家在前台名册点击【紧急集结召回】时，即使同伴处于未加载区块，也通过强制加载目标区块 1 tick 卸载实体并在大厅正门重新生成，彻底解决同伴走丢无法召回的问题。

---

## CARD-P2-04：木石毛坯蓝图升级与「人工精装修替换」管线

* **目标文件与工具**：
  * `tools/guild-assets.cjs` & `tools/guild-portraits.cjs`
  * `com.example.isekai_life.guild.builder.GuildBlueprintManager` & `GuildBuildScheduler`
  * `src/guildTest/java/com/example/isekai_life/guild/builder/GuildChecks.java`
  * `src/main/resources/assets/isekai_life/blueprints/guild/**`

### 1. 告别火柴盒：升级脚本生成「异世界木石公会」毛坯底稿
* 修改 `tools/guild-assets.cjs`，保留现有 Structurize v1 调色板编码与全部锚点相对坐标，将主厅（`hall_lv1~5`）、宿舍（`dorm_lv1~4`）及 9 种商户/设施（`lv1~3`）重写为**「石砖地基 + 原木立柱梁架 + 云杉木楼梯人字斜屋顶 + 主题内饰」**：
  * **主厅（`11×20` 基准）**：带挑檐的坡屋顶、玻璃板窗户、门口门廊与挂墙灯笼；室内铺设地毯，用云杉活板门与台阶围出前台接待柜台，任务板旁放置木桶与书架；Lv.3~Lv.5 增加二层挑空回廊与吊灯。
  * **宿舍（`11×20` 基准）**：Lv.1~Lv.4 逐步扩充至 4 张床位、壁炉烟囱、书架角与盔甲架。
  * **商户与设施**：放入各自标志性方块（铁匠铺放铁砧/高炉、炼金放酿造台/炼药锅、酒馆放吧台/酒桶/餐桌、仓库放双层木箱阵列、演武场放栅栏擂台与干草靶）。

### 2. 方块状态与四朝向旋转校验
* 引入楼梯（`facing`, `half`）、门（`facing`, `half`, `hinge`）、床（`facing`, `part`）和灯笼（`hanging`）后，完善 `GuildBlueprintManager` 与 `GuildBuildScheduler` 对调色板 BlockState 属性的完整还原。
* 在 `GuildChecks.java` 中增加 `NORTH / SOUTH / EAST / WEST` 四朝向放置单元测试，确保玩家潜行旋转基石朝向时所有楼梯、门、床与柜台均同步正确旋转。

### 3. 人工精装修蓝图防覆盖保护锁（关键安全机制）
* 在 `tools/guild-assets.cjs` 写入任何 `.blueprint` 前增加保护检查：若所在目录存在 `custom.lock` 标记文件（或目标 `.blueprint` 文件体积大于 `4 KB`），脚本默认**跳过覆盖**并打印提示（仅在显式传入 `--force` 参数时强制重写），防止后续重跑脚本意外洗掉开发者在游戏内精装修扫描的建筑。

---

## 附录：开发者游戏内精修与 Structurize 替换 SOP（供人工操作参考）

当 AI 完成 `CARD-P2-04` 后，开发者可随时按以下步骤在游戏内精修建筑：
1. **生成毛坯**：新建平坦创造存档，运行 `/isekai_guild create` 生成木石公会毛坯，配合 `/isekai_guild money` 与 `/isekai_guild donate` 升至目标等级并建出各子模块。
2. **精装修三条铁律**：
   * **不动功能锚点**：`receptionist_anchor`、`guild_module_anchor`、`guild_cornerstone` 与 `guild_board` 的相对坐标严禁移动或拆除。
   * **不超占地边界**：单栋主厅与宿舍保持在 `11 × 20` 格内，子模块房间保持在各自槽位格子边界内，防止扩建穿模。
   * **常规装饰优先**：木梁、瓦片、阶梯屋顶、活板门、栅栏、灯笼、画作、木箱、书架等均可完美导出；避免塞入带复杂 NBT 的第三方机器。
3. **扫描替换与加锁**：手持 Structurize **扫描工具（Scan Tool）** 框选建筑导出 `.blueprint`，覆盖至 `src/main/resources/assets/isekai_life/blueprints/guild/` 对应目录，并在同级目录放置一个空文件 `custom.lock` 即可永久锁定成果。