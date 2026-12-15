# 异世界生活（Isekai Life）· 建筑痛点修复与 UI / 凭证重构 AI 任务卡

> **执行基线**：基于现有 `com.example.isekai_life` 代码库（`NetworkHandler.PROTOCOL` 当前为 `"22"`）直接增量修改，禁止推翻现有存档 NBT 字段（如 `walletBalance`、`isekai_ledger` 注册 ID）。每完成一张任务卡，需运行 `.\gradlew.bat --offline build selfCheck` 与 `.\gradlew.bat --offline -PguildChecks runGameTestServer` 回归验证。

---

## 任务卡 CARD-BUILD-01：公会基石位置解耦、升级防吞没与建造边界预览

### 目标类与资源
* `com.example.isekai_life.guild.block.GuildCornerstoneBlock`
* `com.example.isekai_life.guild.builder.GuildBlueprintManager`
* `com.example.isekai_life.guild.builder.GuildBuildScheduler`
* `com.example.isekai_life.guild.builder.HallBuildTask`
* `com.example.isekai_life.guild.builder.GuildChecks`（同步更新测试坐标断言）

### 核心改造点

1. **解决“基石卡在门口当台阶”的原点解耦**
   * **保留蓝图兼容性**：不改动现有 `.nbt` 蓝图结构尺寸与方向，在 `GuildBlueprintManager.center(CompoundTag h, int slot)` 与 `at(CompoundTag h, int x, int y, int z)` 中将“基石实体坐标（`origin`）”与“大厅结构中心点”做固定水平偏移——将 `origin` 锚定在**大门右侧门柱外侧（相对朝向向右偏移 `3` 格、向前偏移 `0` 格）**，使正门口中轴线恢复为正常台阶/通道。
   * **交互入口映射**：更新 `GuildCornerstoneBlock.use(...)` 与 `Management` 校验逻辑，确保右键位于门侧的基石方块仍正常打开公会管理界面（`entity = -2`），非本会成员右键仍触发入会申请。

2. **蓝图升级“基石防吞没”与实体防卡死**
   * **基石白名单锁**：在 `HallBuildTask.plan(...)` 生成 `clear` 与 `add` 步骤列表时，显式跳过 `BlockPos.of(h.getLong("origin"))` 及其上方 `1` 格空气净空，防止 `hall_lv1 → lv2 → lv3` 升级或撤回施工时把基石替换成墙体方块或复制出多余基石。
   * **施工安全传送**：在 `GuildBuildScheduler.start(...)` 启动建造的瞬间，扫描施工包围盒内所有玩家与 `CompanionEntity`，自动将其传送至大门外侧安全点（`at(h, 0, 1, -2)`），防止角色卡入方块窒息。

3. **扩建预留区可视化预览与自动垫地基**
   * **多色边框预览**：改造 `GuildCornerstoneBlock.use(...)` 首次右键的粒子预览逻辑（建议升级为客户端渲染框或双色粒子环）：用**金色粒子**框出当前 1 级大厅与宿舍（`slot 0`、`slot 5`）占地，用**青色虚线粒子**框出未来 `slot 1 ~ slot 4` 的外扩预留边界，并在正门方向绘制朝向箭头，避免玩家贴着山壁或河道放下基石。
   * **自动向下垫基**：在 `HallBuildTask.plan(...)` 中，针对 `y = 0` 层（大厅地基底面）的所有实心方块坐标，向下检测最多 `6` 格；若下方为空气、水或可替换植被，自动在 `add` 队列最前端插入圆石/石砖地基填充步骤，消除野外地形高低差导致的“悬空地基”。
   * **建成后 60 秒撤回容错**：大厅首次完工后记录 `builtTick`，`60` 秒内会长空手潜行左键基石可触发整栋安全回收并返还 `guild_cornerstone` 物品（前提是未存入公用物资且未接取委托）。

4. **NPC 寻路净空规范**
   * 在 `GuildChecks` 中新增自动化断言：校验大厅主走廊及通往 `slot 1 ~ slot 5` 的门洞接口处保持至少 **2 格宽 × 3 格高**的纯空气通行净空，且无地毯叠半砖导致的寻路卡死。

---

## 任务卡 CARD-ITEM-02：「异世界手帐」正式升格为「冒险者凭证」与多功能聚合中枢

### 目标类与资源
* `com.example.isekai_life.item.ItemIsekaiLedger`
* `com.example.isekai_life.client.ClientForgeEvents`（重点修改客户端右键拦截点）
* `com.example.isekai_life.client.BloodOathScreen`、`ProfessionScreen`（重构为统一主面板 `AdventurerCredentialScreen`）
* `assets/isekai_life/textures/item/isekai_ledger.png`（重绘贴图）
* `assets/isekai_life/lang/zh_cn.json` & `en_us.json`

### 核心改造点

1. **物品更名与存档无损兼容**
   * **保留底层注册 ID**：`ModItems.ISEKAI_LEDGER` 的注册名保持 `isekai_life:isekai_ledger` 不变，确保旧存档背包、FTB Quests 任务检测及 JEI 检索无缝继承。
   * **全量文本替换**：更新 `zh_cn.json` 与 `en_us.json`，将 `item.isekai_life.isekai_ledger` 正式更名为 **「冒险者凭证」**（英文 `Adventurer's Credential`），同步修改创造模式物品栏提示、命令提示及所有关联 GUI 标题中的“异世界手账”字样。
   * **动态 Tooltip 信息**：在 `ItemIsekaiLedger.appendHoverText(...)` 中展示当前持有者的核心摘要（冒险者等阶 `F~S`、当前血誓职业、副职业及账户存款余额），使凭证具备“随身身份铭牌”质感。

2. **物品贴图重绘规范（`16×16` 像素风）**
   * 替换 `assets/isekai_life/textures/item/isekai_ledger.png`：废除原版棕皮书本造型，重绘为**镶金边深蓝/秘银纹章金属铭牌卡（Adventurer's Guild Plaque）**——主体为带倒角边框的秘银卡身，左上角点缀协会徽记，右下角嵌有一颗青蓝色魔力结晶，与模组内 `appraisal_voucher`、`guild_charm` 保持统一奇幻美术风格。

3. **凭证界面升级为“可横向扩展的多功能聚合中枢”**
   * **修复双端开屏入口**：同时修改 `ItemIsekaiLedger.use / useOn` 与 `ClientForgeEvents.java`（约第 694 行客户端右键拦截处），统一打开新的**「冒险者凭证」顶部页签化主界面**（保留 `潜行 + 右键` 直达副职业/常用快捷页的肌肉记忆）。
   * **模块化页签架构（为后续功能预留槽位）**：在凭证界面顶部设计可扩展导航栏（支持图标 + 文字标签，超宽自动分页/滚动），本期接入首批 3 个核心页签，并预留标准 `CredentialTab` 接口供后续直接挂载新系统：
     1. **【血誓与技能】**：内嵌原职业选择与技能树入口。
     2. **【副职业与天赋】**：内嵌炼药师/锻造师面板与天赋树入口。
     3. **【远程金库】**：接入电子存款查询与高等级公会远程存取款功能（详见 `CARD-ECON-04`）。
     * *预留扩展接口*：定义 `ICredentialTab` 注册表，后续可直接将**游侠兽栏、随身委托手记、公会紧急召回**作为独立页签零侵入挂载进去。

---

## 任务卡 CARD-UI-03：公会前端组件化重构（钱庄自由存取款与动态委托面板）

### 目标类
* `com.example.isekai_life.client.gui.GuildRenderers`
* `com.example.isekai_life.client.gui.ReceptionistScreen`
* `com.example.isekai_life.client.gui.GuildBoardScreen`
* `com.example.isekai_life.client.gui.GuildManagementScreen`
* `com.example.isekai_life.client.gui.CompanionScreen`
* `com.example.isekai_life.guild.npc.DeskPacket`

### 核心改造点

1. **沉淀通用 UI 控件（`GuildRenderers.java`）告别纯按钮墙**
   * 新增 4 类标准绘制与交互组件，供所有公会界面复用：
     * **可滚动卡片容器（`ScrollCardList`）**：使用 `GuiGraphics.enableScissor(...)` 裁剪边界并绑定 `mouseScrolled`，点击卡片仅切换选中高亮态，右侧面板实时刷新详情，避免列表项直接绑定高危扣费动作。
     * **分段进度条与等阶徽章（`SegmentedBar` & `RankBadge`）**：用于渲染同伴好感度刻度（标出留守阈值与离队警戒线）、外派成功率色条（红/黄/绿动态渐变）及 `F ~ S` 级金属质感角标。
     * **带步进器的数字输入框（`CoinAmountInput`）**：封装 `EditBox`（限制纯数字输入）、币种切换器（铜/银/金/白金）、`- / +` 微调按钮及 `MAX` 按钮。
     * **前置条件清单（`RequirementChecklist`）**：在升级、晋升按钮上方逐行渲染需求（已满足项显示绿色 `✔`，缺口项显示红色 `✘` 与差额），条件未齐时主按钮自动置灰并展示 Tooltip 原因。

2. **钱庄界面重构（`ReceptionistScreen` 考核钱庄页签）**
   * **常驻双资产状态栏**：在钱庄页签顶部绘制双栏资产铭牌——左侧显示 **【公会账户存款：XX 金 XX 银 XX 铜】**（悬停 Tooltip 显示折合总铜币），右侧实时统计玩家背包内 **【实体硬币：白金×N / 金×N / 银×N / 铜×N】**。
   * **自由输入存取款交互**：移除原 `bank(int y)` 中写死的 `1 / 10 / 64` 固定面额按钮墙，替换为 `CoinAmountInput` 输入框 + 币种选择，输入框下方实时显示换算提示（例如输入 `250` 铜提示 `= 2银 50铜`）。
   * **高频快捷按钮**：保留 **【存入背包全部硬币】**、**【取出一半】**、**【最大可取】**、**【零钱整兑】**（自动将背包内满 100 枚的低阶硬币合并为高阶硬币）以及 **【确认存入】** / **【确认取出】** 两个主执行按钮。
   * **服务端协议扩展**：扩展 `DeskPacket.Action` 支持 `deposit <coin> <count>` 与 `withdraw <coin> <count>` 任意正整数数量校验（取消原 `IsekaiCurrency.withdraw` 中单次上限 `64` 枚的限制，按组自动拆分发放至背包或邮箱）。

3. **“发布委托”双栏动态面板重构（`GuildBoardScreen` & `ReceptionistScreen`）**
   * **接通后端动态模板池**：废除前端写死的 3 个固定发布选项，改由 `DeskPacket` 下发 `CommissionTemplateManager` 中已解锁的**讨伐类 / 采集类**动态委托模板列表（随玩家击败 Boss 与公会等级实时扩展）。
   * **左右双栏交互布局**：
     * **左侧（动态模板列表）**：按讨伐/采集分类展示委托卡片（含目标图标、推荐等级、基础耗时）。
     * **右侧（赏金与风险配置台）**：提供自定义赏金输入框/滑块（显示保底赏金与推荐赏金）、可派遣同伴勾选列表、装备投喂格位、**`10% 医疗 / 20% 抚恤` 空间回收保险开关**，底部实时计算并显示 **【预估成功率进度条】** 与 **【发布并扣款】** 主按钮。

---

## 任务卡 CARD-ECON-04：随身存款角标 HUD、收支飘字与 Lv.3 公会「远程金库」

### 目标类与网络包
* `com.example.isekai_life.client.ClientForgeEvents`（背包界面渲染钩子与主界面收支飘字）
* `com.example.isekai_life.network.NetworkHandler`（`PROTOCOL` 递增至 `"23"`）
* 新增 `SyncWalletPacket`（S2C 同步账户余额、变动差额及远程银行解锁状态）
* 新增 `RemoteBankActionPacket`（C2S 处理凭证内远程存取款与自动入账开关）
* `com.example.isekai_life.guild.currency.IsekaiCurrency`、`GuildQuestManager`

### 核心改造点

1. **背包角落存款铭牌（零战斗视野遮挡）**
   * **数据同步**：玩家登录（`PlayerLoggedInEvent`）、切换维度（`PlayerChangedDimensionEvent`）及每次调用 `IsekaiCurrency.change(...)` 变动余额时，服务端自动向该玩家发送 `SyncWalletPacket(long balance, long delta, int guildLevel, boolean autoDeposit)`。
   * **背包 UI 挂载**：在 `ClientForgeEvents` 中监听 `ScreenEvent.Render.Post`，仅当 `event.getScreen() instanceof InventoryScreen inv` 时，在原版背包面板右上角外沿（`inv.getGuiLeft() + inv.getXSize() + 4`）绘制紧凑的**金库铭牌卡片**，清晰展示当前电子存款（`XX 金 XX 银 XX 铜`）及背包实体硬币折算总额，鼠标悬停显示完整明细。

2. **账户收支变动轻量飘字**
   * 当客户端收到 `SyncWalletPacket` 且 `delta != 0` 时，在快捷栏正上方触发一条持续 `50 tick`（`2.5 秒`）的淡入淡出提示条：入账显示绿色 `+XX 银 XX 铜`，扣款（如外派保险/发布委托）显示金色 `-XX 银 XX 铜`，避免刷屏聊天栏。

3. **高等级公会特权：冒险者凭证「远程金库」页签**
   * **解锁门槛**：当玩家所属公会大厅达到 **`Lv.3`**（或在公会管理中建成并升级钱庄设施）时，自动解锁「远程金库」权限；未达标时，凭证内的【远程金库】页签显示锁定遮罩并提示 `需要所属公会大厅达到 Lv.3 解锁`。
   * **远程存取款与“赏金直入账户”开关**：
     * 解锁后，玩家身处任意维度（如暮色森林副本）打开**冒险者凭证 → 远程金库**，即可直接复用 `CARD-UI-03` 的 `CoinAmountInput` 组件进行远程存币、取币与零钱整兑。
     * 页签右上角提供 **【委托赏金直入账户】** 切换开关（持久化至 `PlayerData.guild(p)`）：开启后，野外结算委托或触发远程奖励时，金币直接划入 `walletBalance` 电子存款，防止低阶铜币占满背包格位。

---

## 推荐执行顺序

| 阶段 | 任务卡编号 | 核心目标 | 验收标准 |
| :--- | :--- | :--- | :--- |
| **第一阶段** | `CARD-BUILD-01` | 修复公会基石门口挡路、升级吞基石、野外悬空地基及预览范围 | 基石移至门侧、升至 Lv.3 基石完好、`runGameTestServer` 寻路净空通过 |
| **第二阶段** | `CARD-ITEM-02` + `CARD-ECON-04` | 完成「冒险者凭证」更名与新贴图、页签中枢、背包存款角标及远程金库 | 凭证打开顶部页签主界面、背包右上角实时显示存款、Lv.3 解锁远程存取款 |
| **第三阶段** | `CARD-UI-03` | 完成 `GuildRenderers` 控件沉淀、钱庄自由输入框及双栏动态委托面板 | 告别纯按钮墙、钱庄支持任意金额存取、委托面板接通动态 JSON 模板池 |