# 《异世界生活 (isekai_life)》下一版迭代开发任务卡
**版本代号**：`Guild & Companion Refactor v2`  
**核心目标**：解决当前版本测出的交互割裂、界面层级混乱、友军误伤、大厅空间过小以及核心功能方块缺少独立模型贴图的问题。

---

## P0：核心战斗与交互体验修复（最高优先级）

### 1. 彻底修复友军误击（Friendly Fire）问题
* **现状问题**：玩家使用普通攻击、史诗战斗（Epic Fight）武器横扫或职业技能时，会对已招募/同行的公会同伴造成伤害。
* **涉及类目**：
  * `com.example.isekai_life.skill.TeamRules`
  * `com.example.isekai_life.guild.companion.CompanionEntity`
  * `com.example.isekai_life.guild.party.GuildPartyService`
  * `com.example.isekai_life.skill.EpicFightBridge`
* **改造要求**：
  1. 在 `TeamRules` 中建立统一的友军判定方法 `isAlliedCompanion(Entity attacker, Entity target)`：只要 `target` 为 `CompanionEntity` 且其记录的契约主人（Owner UUID）为 `attacker`（或同属一个公会小队 `GuildPartyService`），即判定为不可伤害的友军。
  2. 在 `LivingAttackEvent` 与 `LivingHurtEvent` 双重阶段拦截（优先处理 Epic Fight 的 `EpicFightDamageSource` 及各职业 Handler 造成的自定义技能伤害），直接取消事件并将伤害置零。
  3. 同步确保同伴的 AI（`CompanionEntity`）不会反击误触的玩家，且原版扫荡之刃、范围法术同样遵循此免伤规则。

### 2. 重构同伴交互：新增“右键 NPC 独立角色面板”与装备界面
* **现状问题**：目前查看同伴属性（攻击/护甲/生命/好感）以及更换主手装备，必须跑到接待员莉雅处的【名册外派】分页里操作，极其反直觉。
* **涉及类目**：
  * `com.example.isekai_life.guild.companion.CompanionEntity`
  * `com.example.isekai_life.guild.companion.Gear`
  * 新增客户端界面：`com.example.isekai_life.client.gui.CompanionScreen`（及对应的 `AbstractContainerMenu` 与同步数据包）
  * `com.example.isekai_life.client.gui.ReceptionistScreen`
* **改造要求**：
  1. **右键交互触发**：玩家直接右键点击已招募的 `CompanionEntity` 时，弹出独立的**同伴角色面板（`CompanionScreen`）**。
  2. **面板功能布局**：
     * **左侧/顶部状态区**：显示同伴立绘/3D实体预览、姓名、职业定位、好感度进度条、当前生命值、攻击力、护甲值。
     * **装备槽位区（支持拖拽/点击穿脱）**：将原本藏在接待员菜单里的“主手替换/取回”迁移至此，提供标准的物品栏交互槽位（主手武器槽、副手槽及基础护甲槽），支持玩家直接从下方背包点击或拖入装备给同伴穿戴（联动 `Gear.java` 刷新实体手持模型与属性加成）。
     * **快捷指令按钮**：提供 `同行 / 驻守` 状态切换按钮、紧急治疗/喂食按钮。
  3. **接待员界面精简**：接待员【名册外派】分页仅保留宏观编队、离线外派派遣及“紧急集结（召回）”功能，移除具体的单人装备替换按钮。

---

## P1：UI 逻辑与任务系统整理

### 3. 拆分“大厅基建升级”与“主线/支线任务”界面层级
* **现状问题**：在接待员【主线支线】分页中（见截图 `image_c06d69.png`），“升级大厅”、“升级宿舍”、“捐赠手中锻钢”与“支线 A/S/D/E/B”全部混杂在同一个翻页列表里，分类极不清晰。
* **涉及类目**：
  * `com.example.isekai_life.client.gui.ReceptionistScreen`
  * `com.example.isekai_life.guild.npc.Management` / `DeskPacket`
* **改造要求**：
  1. 将【主线支线】分页拆分为两个独立板块，或将所有建筑/设施相关操作统一归入独立的**【公会基建 / 大厅管理】**入口（也可绑定至公会基石右键直接打开 `GuildManagementScreen`）。
  2. **基建管理界面**专门负责：大厅升级（Lv.1 → Lv.4）、宿舍升级、建材捐赠（锻钢等）及设施解锁。
  3. **任务分页**仅纯粹展示当前可接取/可交付的主线与支线委托。

### 4. 修复支线任务等级刷新的越级 Bug
* **现状问题**：玩家当前冒险者评级仅为 `F`（见截图 `image_c06d29.png`），但列表里直接刷新出了 `支线 A（交付绿宝石 ×5）` 和 `支线 S（交付绿宝石 ×6）` 等高等级委托。
* **涉及类目**：
  * `com.example.isekai_life.guild.quest.GuildQuestManager`
  * `com.example.isekai_life.guild.quest.CommissionTemplateManager`
* **改造要求**：
  1. 在生成或刷新支线任务池时，严格校验玩家当前的冒险者评级（`F / E / D / C / B / A / S`）。
  2. 限制刷新规则：**仅允许刷新出 $\le$ 当前玩家评级（或至多高 1 级作为挑战委托，且明确标注推荐评级）的支线任务**。`F` 级玩家任务池中严禁出现 `A` 级和 `S` 级委托。

### 5. 简化钱庄存取硬币交互设计
* **现状问题**：当前【考核钱庄】界面（见截图 `image_c06645.png`）存在“取出一枚铜币”、“存入背包全部铜币”、“取出一枚银币”等大量零散按钮，操作繁琐且占满屏幕。
* **涉及类目**：
  * `com.example.isekai_life.client.gui.ReceptionistScreen`
  * `com.example.isekai_life.guild.currency.IsekaiCurrency`
  * `com.example.isekai_life.guild.npc.DeskPacket`
* **改造要求**：
  1. **一键全存**：合并为单个 `存入全部硬币` 按钮，自动扫描背包内所有面额硬币（铜/银/金）并按汇率折算存入账户余额。
  2. **便捷取出**：移除逐枚点击的繁琐按钮，改为**按面额选择 + 数量快捷取款**（例如提供 `铜币 / 银币 / 金币` 切换按钮，搭配 `取出 1 枚`、`取出 10 枚`、`取出 1 组(64)` 或直接输入数字提取，自动按最高面额智能找零/兑换）。

---

## P2：建筑空间扩展与独立方块建模贴图

### 6. 扩大公会大厅与宿舍蓝图空间
* **现状问题**：当前 1 级大厅及宿舍蓝图内部空间过于狭小，建筑放完后几乎没有余地摆放工作台、箱子、熔炉、炼药锅等玩家日常功能方块。
* **涉及类目**：
  * `assets/isekai_life/blueprints/guild/...`（蓝图文件）
  * `com.example.isekai_life.guild.builder.GuildBlueprintManager`
  * `com.example.isekai_life.guild.builder.GuildBuildScheduler`
* **改造要求**：
  1. 重新设计并扩建大厅蓝图尺寸：大幅扩充**一楼大厅公共区**的纵深与层高，预留出充足的墙面与地面空位，方便玩家自由放置储物箱、功能方块及展示架。
  2. 同步扩大配套宿舍（`dorm_lv1` ~ `dorm_lv4`）的室内面积，确保每张床位周边有合理的通行与装饰空间，避免实体拥挤卡墙。

### 7. 为“协会基石”与“任务板”制作独立模型与贴图
* **现状问题**：`guild_cornerstone`（协会基石）与 `guild_board`（任务板）目前复用原版方块占位，缺乏辨识度与世界观沉浸感。
* **涉及资源与类目**：
  * `assets/isekai_life/blockstates/guild_cornerstone.json` & `guild_board.json`
  * `assets/isekai_life/models/block/...` & `models/item/...`
  * `assets/isekai_life/textures/block/...`
  * `com.example.isekai_life.guild.block.GuildCornerstoneBlock`（及任务板方块类）
* **改造要求**：
  1. **协会基石 (`guild_cornerstone`)**：
     * 设计独立的自定义 3D 方块模型与高辨识度贴图（例如：刻有公会徽记的石质/鎏金基座，中心嵌有发光魔导水晶或微缩沙盘结构，支持微弱发光特效）。
  2. **任务板 (`guild_board`)**：
     * **改为壁挂式大型公告板模型**：支持根据玩家放置朝向贴合墙面悬挂（`HorizontalDirectionalBlock`，朝向 `NORTH/SOUTH/EAST/WEST`），视觉尺寸扩充为横跨 **2×2 或 3×2 格**的木质边框大型公告牌（搭配自定义碰撞箱 `VoxelShape`）。
     * **贴图细节**：木质边框 + 软木/深色背板，板面上绘制多张不同颜色的羊皮纸委托单、红色图钉与公会徽章。

---

## 验收检查清单（Checklist）
- [ ] 使用史诗战斗武器满蓄力横扫及职业 AOE 技能攻击同伴，同伴不受任何伤害且不触发受击硬直。
- [ ] 直接右键招募的同伴弹出独立角色面板，可在面板内直接穿脱主手武器并实时刷新三维属性。
- [ ] 接待员界面中“大厅升级/捐赠”已与“主线支线”完全分离；F 级状态下不会刷出 A/S 级支线。
- [ ] 钱庄支持一键存入背包全部硬币，且可批量取出指定面额硬币。
- [ ] 新建 1 级大厅后，室内拥有充足的自由摆放空间；协会基石与壁挂式大型任务板均已加载独立 3D 模型与贴图。