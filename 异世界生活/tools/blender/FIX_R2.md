# fix_r2

EF 20.14.17 JsonAssetLoader 字节码确认：BLENDER_TO_MINECRAFT_COORD = X(-90°)，即 (x,y,z) → (x,z,-y)。
旧模型正面为 Blender -Y。现在整套网格与根绑定矩阵统一旋转 Z(180°)，正面改为 +Y / EF 模型空间 -Z。
六套动画从同一旋转后的 Blender 骨架重新采样。注册独立 HumanoidArmature，保留原 BIPED 的 20 根骨名、顺序、父子关系；
模型、动画、运行时 inverse bind 使用相同资源，避免只旋转网格或只旋转动画导致二次旋转/炸模。

剑握点读取 Tool_R 全局绑定矩阵 translation。剑身使用独立正交基，避免把 Tool_R 的骨轴误当剑轴；
待机预览已核对为右手竖向斜握。剑、配重、护手、刃齿与双面熔岩槽一起刚性蒙皮到 Tool_R。

新增鼻环、獠牙、前弯分段牛角、胸肌、斜挎皮带、肩甲护沿/铆钉、护腕绑带、靴部叠甲和分层围裙。
512px 图集增加钢材亮边、铜色颗粒、皮革褶皱及熔岩对比度；小铆钉采用低分段几何。
最终 6390 顶点、12160 三角面；20 根骨骼、6 套动画。源文件和正面三分之四预览已重新生成。

陷阱：新 64px ranger_trap.png（build_trap_texture.py 可复现）。金属底座/弹簧/立体三角齿使用
entityCutoutNoCull；核心、范围环、旋转菱形使用 entityTranslucent，完整 UV/法线/overlay/lightmap。
核心与标记 FULL_BRIGHT（不依赖实际场景光照，不承诺光影 Bloom）。仅 friendly 玩家显示范围环和指针。
范围直接读取 TRAP_TRIGGER_RADIUS。实体可见范围扩展至包含环及高位指针，避免只因小底盘离开视锥而消失。
机械几何高度 .035–.32 格，指针约 .755–1.085 格；保留深度测试，不穿墙透视。

检查：Blender 实际导出、查看更新预览；6 个动画的时间/矩阵、模型权重索引与 180° 根变换断言通过。
已有 BlenderMCP 退出卸载警告和缩略图缓存警告不影响资源导出。
未触碰导演指定的六个并行修改文件，未启动 Minecraft/Oculus；游戏内最终光影效果仍需回归。
