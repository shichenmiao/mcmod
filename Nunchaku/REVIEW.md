# 双截棍 0.1.0 审核记录

## 火柴人工作室增补

双击同目录的「双截棍动作工作室.html」。入口跳转到相邻 TachiAddon/tools/stickman_studio/index.html#nunchaku，独立草稿键 efnunchaku.studio.v1。四个预设共用一个当前草稿，切换前请先导出 JSON。原入口仍默认打开大剑草稿。

工具脚本 tools/studio_presets.py 从三个游戏动作抽取可编辑关键姿势，生成工作室的 nunchaku.js。右手取 Tool_R 原点，swordTip 表示沿局部负 Z 延伸一格的轴向控制点。折角 chainBendDeg 在 ±180 度间插值，链段沿折角的一半，副棍沿完整折角。chainPin、freeGrip、freeTip 分别是连接点、副棍近端和末端。主副棍各 0.5 格，链长 0.24375 格。

Edge 无界面实测四个预设加载、折角修改、单手约束与草稿序列化后的副棍长度和链长，均通过。工作室使用简化模型，连续折角用于动作设计。游戏仍使用五档模型。导出 .stickman.json 后还需重定向和打包，本次未改游戏 jar。

2026-12-31 · 待交叉审核 · MC 1.20.1 / Forge 47.4.20 / Epic Fight 20.14.17 / JDK 17

## 安装与回退

产物为 `build/libs/efnunchaku-0.1.0.jar`，SHA-256 为 `0FCED9FD7811F878D238A2F409E78FC6D38C065660AB18D70A286ACA468E5571`。客户端和服务端需装同版本。没有改动整合包、存档或已有模组。建议在测试副本中使用，回退时先收走测试武器再移除 jar。该版本只提供创造栏战斗页和指令获取，未加生存配方。

```mcfunction
/give @s efnunchaku:iron_nunchaku
```

切入史诗战斗模式，主手持棍。第一击起拍，准星下方亮起进度条，在游标进入绿色区域时再按攻击。金色短线表示层数。空挥可以练习。

## 本版设计假设

- “白板的50”按武器面板的额外 50% 理解。铁双截棍采用原版铁质剑属性基类，含玩家默认值时伤害 6、攻速 1.6。每层额外伤害 0.6、动作播放速率增加 0.1，相当于基础攻速增加 0.16。五层最多额外 3 点和 0.8 等效攻速。附魔、护甲、暴击、其他模组的结算仍会改变最终扣血。物品面板和原版冷却不随层数改写。
- 服务端在 Swing.begin 记实际起手。起手时结算上一拍，合拍立即强化本击。EF 拦截或缓存的点击按实际放招时间计算。连续点击也可能碰巧合拍。未加音乐、命中要求或额外按键。
- 目标间隔为 14 除以播放速率并四舍五入，最低 4 tick。默认白板从零至五层依次为 14、13、12、11、10、9 tick。判定为目标前后各 1 tick，含中心共 3 tick。提前或迟到清零并重新起拍。超出目标 6 tick 后移除状态。换下主手或死亡在玩家 tick 末清理，同种双截棍直换会保留层数。
- 客户端从收到服务端包开始计时，未补偿往返延迟。高延迟环境需单独调窗。层数仅在实体生命周期内保留，无存档字段。

## 文件与动作

| 位置 | 审核重点 |
| --- | --- |
| src/main/java/com/hm/nunchaku/Nunchaku.java | 注册独立类别 NUNCHAKU、预设 efnunchaku:nunchaku、单手样式、钝击音效和碰撞盒。末两槽冲刺复用横扫，空中复用下劈，未加专属位移或固有技 |
| Swing.java | BasicAttackAnimation 子类，0.08 秒过渡，0.17 至 0.32 秒判定，0.39 秒可接招，片长 0.70 秒。只给本类动作加速并给伤害源加固定值 |
| Beat.java / Rhythm.java | 节拍公式、实体弱引用状态、仅服务端向追踪者和本人同步。无客户端报层数接口 |
| Client.java | HUD、五阶段收放模型。链条用离散姿势近似，无独立物理求解，伤害用 Tool_R 扫掠盒 |
| tools/generate.py | 读取本机 EF BIPED 绑定矩阵，以躯干、上臂、前臂和棍轴的关键姿势生成三段原地动作。每段 20 骨、43 帧。模型使用原版材质引用 |
| src/main/resources | 动画 cross、back、drop，物品模型、双语文本和单物品能力绑定 |

## 已执行验证

1. 用 Python 和 NumPy 重建资源，检查首尾姿势、旋转矩阵行列式和接触方向。
2. BeatTest 开启断言通过，覆盖连续 30 拍、边界、失误、超时、上限和外部基础速率变化。
3. Gradle build 和 reobfJar 成功。发布包 ZIP 校验正常，11 个 JSON 可解析，未包含 Smoke 测试类。开发构建有弃用警告，升级 EF 时复查 styleProvider 和 newStyleCombo。
4. Forge GameTest 实跑 1 项通过。测试从物品读取实际类别和 5 个动作槽，检查动作类型与时长，再取 0.25 秒的 Tool_R 局部负 Z 一格处。游戏骨架输出如下，横向接近 0，负 Z 朝前。此处未生成活体目标。

| 动作 | X | 高度 Y | Z |
| --- | ---: | ---: | ---: |
| 横扫 | -0.136 | 1.138 | -1.780 |
| 反抽 | 0.110 | 1.362 | -1.682 |
| 下劈 | -0.004 | 1.503 | -1.738 |

### 本机复现

在 Nunchaku 下用 PowerShell。构建复用相邻 TachiAddon 的 Gradle wrapper 和 libs 中的 EF 发布包，未引用其业务代码。已提交生成后的资源，日常构建无需 Python。

```powershell
python tools/generate.py
../TachiAddon/gradlew.bat --offline build
& "$env:JAVA_HOME/bin/javac" -d build/beat src/main/java/com/hm/nunchaku/Beat.java tools/BeatTest.java
& "$env:JAVA_HOME/bin/java" -ea -cp build/beat com.hm.nunchaku.BeatTest
../TachiAddon/gradlew.bat --offline runGameTestServer -Psmoke -x downloadAssets
```

测试服需见 `All 1 required tests passed`、五行 Nunchaku contact，且无 Mixin apply failed。开发环境的 refmap 重映射已写入 Gradle。发布构建不传 -Psmoke。共享知识草稿 kb-20261231153921-a5f92f 待他方核验。

## 待实机审核

- [ ] 客户端中英文本、创造栏、第一及第三人称握点、收放时穿模和低帧率过渡。
- [ ] 静止及移动各打一轮三连，核对冲刺和跳击。用无甲目标测不同距离的命中、伤害和击退，再测附魔与外部攻速。
- [ ] 对比绿区点按和连续乱按，测中途受击、切武器、离开战斗模式及重生。观察满层时 EF 输入缓存是否使判定过宽。
- [ ] 联机测实际延迟及旁观者同步，检查不同 GUI 比例与整合包 HUD 是否重叠。

## 长棍后续复用

在本机测试包 EpicfightDd-20.14.1.19.2.jar 中确认，data/epicfight_dd/capabilities/weapons/diamond_battlestaff.json 使用 `epicfight_dd:battlestaff`，包内有五段普攻、冲刺和空中动画。下一版可在安装该模组时直接引用预设并实测。此次未引入该依赖，也未复制其中资源。
