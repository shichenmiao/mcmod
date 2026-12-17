# wrath_ef_r1 验收记录

## 实际版本与 Schema

指定的 `EpicfightDd-20.14.1.19.2.jar` 是 `epicfight_dd` 扩展包，不包含
`assets/epicfight/animmodels/entity/biped.json` 或 `yesman.epicfight` 核心 API。
同一 mods 目录实际本体为 `epic-fight-20.14.17-mc1.20.1-forge.jar`。
本实现以该本体为编译与导出基准，不声称已验证另一个 20.14.1 本体版本。
`reference/` 保存实际 Jar 提取的样本及 javap 签名/字节码核对记录。

模型顶层为 `vertices`、`armature`。顶点数组对象均为
`{"stride":整数,"count":元素数,"array":[数字...]}`：

- `positions`/`normals` stride=3，`uvs` stride=2。
- `vcounts` 为每顶点权重个数，`weights` 为权重查找表。
- `vindices` 为按顶点依次排列的 `[jointIndex,weightIndex,...]`，stride=1。
- `parts.noGroups` 为三角面每角的 `[positionIndex,uvIndex,normalIndex]`，stride=3。
- `armature.joints` 决定 jointIndex；`hierarchy` 为含 name、transform、children 的树。
- transform 为行优先 4×4 父骨局部矩阵；源坐标为 Blender Z 向上，单位为方块，
  EF JsonAssetLoader 负责 Blender→Minecraft 坐标转换。UV 导出翻转 V。
- 动画顶层 `animation` 数组，每轨含 `name`、秒单位的 `time`、等长 `transform` 数组。
  从 Blender 实际求值后的 pose matrix 导出；父骨逆矩阵左乘得到局部矩阵。

API（完整签名见 reference）：

- `yesman.epicfight.api.forgeevent.EntityPatchRegistryEvent#getTypeEntry()`。
- `yesman.epicfight.api.client.forgeevent.PatchedRenderersEvent.Add#addPatchedEntityRenderer(EntityType, Function)`。
- `yesman.epicfight.api.animation.AnimationManager.AnimationRegistryEvent#newBuilder(String, Consumer)`，
  builder 的 `nextAccessor(String, Function)` 返回 `AnimationAccessor`。
- `yesman.epicfight.world.capabilities.entitypatch.MobPatch<T extends Mob>`；
  `HumanoidMobPatch<T extends PathfinderMob>` 在同包，本实现使用 MobPatch 保留原 AI。
- `yesman.epicfight.gameasset.Armatures#registerEntityTypeArmature(EntityType, AssetAccessor)`。
- `yesman.epicfight.api.client.model.Meshes#getOrCreate(ResourceLocation, Function)`。
- `JsonAssetLoader#loadSkinnedMesh` 与 `SkinnedMesh` 是该版本真实模型入口。

## 产物与联动

构建脚本：`build_wrath_boss.py`；源文件：`wrath_blacksmith.blend`。
20 根 BIPED 骨骼，2667 顶点，5102 三角面，512×512 UV 图集。
纹理为 `wrath_blacksmith_ef.png`，保留旧 `wrath_blacksmith.png` 供原版渲染回退。
巨剑是独立几何，权重挂在 Tool_R，EF 渲染不重复绘制原版手持物层。
所有六个 Blender Action 和 JSON 均已生成；`export_report.json` 记录时长。
`render_wrath_preview.py` 可生成静态预览 `wrath_preview.png`。

新增 Java：SinBossEpicFightCompat、SinBossAnimations、WrathBossPatch、SinBossEpicFightClient。
修改 Java：IsekaiLife 构造器只在 epicfight 存在时注册。客户端代码另类隔离。
修改 build.gradle：Dd 和实际本体均为 compileOnly，与 curios/jei 的 fileTree 写法一致。
实体状态机、炉心升温、不闻、预警和掉落代码未修改。
Patch 服务端观察 TELEGRAPH_WINDUP / STAGGERED 转换，用 playAnimationSynchronized 播放一次。
待机与走路注册为 LivingMotions；攻击使用无伤害判定的 StaticAnimation，伤害仍由 M1 结算。
横扫、插剑、纵劈落点分别按 1.2、1.5、1.9 秒编排；失衡动作总长 4.5 秒。

## 实测

已运行 `D:/blender.exe --background --python tools/blender/build_wrath_boss.py`。
模型、六个动画 JSON、PNG、blend 全部非空，结构检查通过；已查看渲染预览。
本机 Blender 中文节点名导致的首次脚本错误已改为按节点类型查找。
本机已有 BlenderMCP 插件在退出时产生 unregister 警告；导出文件与渲染不受影响。

已运行 compileJava selfCheck：BUILD SUCCESSFUL，0 编译错误、0 自检失败，已有弃用警告 24 条。
环境需要设置 `GRADLE_USER_HOME=C:/Users/黑猫时辰/.gradle`。
Forge Maven 证书预检失败后使用本机缓存执行：
`./gradlew.bat -Dnet.minecraftforge.gradle.check.certs=false --offline compileJava selfCheck`。
未运行 gradlew test。

## 实机验收边界

尚未启动 Minecraft；静态预览和编译不能证明游戏内完全兼容或所有动作无穿模。
进游戏检查：

1. 安装实际 20.14.17 本体时召唤 Boss，确认独立 Mesh、纹理、脚底高度、巨剑方向与动作无炸模。
2. 三招预警结束帧与挥剑/插剑落点对齐；检查双手握持、剑刃落地与拔剑轨迹，按需在 blend 微调。
3. 架势清空后单膝跪地持续 90 tick、停止攻击并正常恢复；核对不闻、炉心层数与掉落。
4. 双客户端观察动作同步，尤其战斗中途进入追踪范围的客户端；当前适配未另加中途动画进度补发。
5. 专用服务器验证客户端类隔离；移除 Epic Fight 及其依赖扩展后启动，确认旧 WrathBossRenderer 回退。
6. F3+T 资源重载后再次召唤，确认 Mesh accessor 正常重载。
