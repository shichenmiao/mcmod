# 3D 火柴人动作工作室（Stickman Studio）

零外部依赖的本地 3D 火柴人动作摆姿与参考工具：你只需要用火柴人把动作的关键剪影、快慢节奏和挥剑弧线摆出来，导出 `.stickman.json` 后交给我（AGY）和 GPT，即可高精度重定向到 Epic Fight 20 关节骨架并自动同步游戏代码。

## 1. 快速上手（方案 A：零门槛本地 3D 摆姿）
1. 直接双击打开 `tools/stickman_studio/index.html`（完全离线，无需联网或安装环境）。
2. **鼠标与快捷键**：
   - **左键拖动彩色控制球**：沿当前视角平面自由移动该关节点（骨盆、胸口、右手/剑柄、左手、剑尖、左脚、右脚）。
   - **按住 `Shift` + 左键拖动**：锁定只沿竖直方向（上下高度）移动，调腾空高度和踩地极其精准。
   - **空白处左键拖动**：360° 旋转视角；**右键拖动**：平移镜头；**滚轮**：缩放。
   - **数字键 `1 / 2 / 3 / 4`**：一键切换「背后 / 侧面 / 斜前 45° / 正面」视角。
   - **`Space` 空格键**：60fps 实时播放 / 暂停，支持 `0.25x` 慢放审帧。
3. **高效技巧**：
   - 勾选 **「拖骨盆带动全身」**：拖动紫色骨盆球时，全身一起前冲/腾空，做飞身斩超省力。
   - 勾选 **「双手握剑」**：左手自动贴合大剑剑柄，只需拖右手和金色剑尖球。
   - 调整每帧的 **「到下帧缓动」**：飞行滞空段选 `easeOut`，爆发下砸段选 `easeIn`，砸地定格选 `hold`。
   - 在砸地关键帧勾选 **「本帧砸地开裂」**，在挥斩段勾选 **「本段刀光」**。

## 2. 参考视频辅助（方案 C：两种用法）
- **零依赖描帧（推荐，无需安装任何包）**：
  - 在网页右侧 **「参考视频叠底」** 选择任意本地 2~4 秒 `.mp4 / .webm` 参考视频，调节透明度后直接垫在 3D 火柴人后面，拖动时间轴视频自动同步播放，照着把关键帧摆出来即可。
- **自动提取 3D 骨架（可选）**：
  - 安装 `pip install opencv-python mediapipe` 后运行：
    ```powershell
    python tools/stickman_studio/video_to_stickman.py reference.mp4 out.stickman.json --start 0.0 --duration 2.0
    ```
  - 然后在网页点 **「导入 JSON」** 加载 `out.stickman.json`，删掉多余帧、拉夸张关键帧即可。

## 3. 把现有游戏动画导入网页微调
无需额外依赖，直接运行：
```powershell
python tools/stickman_studio/ef_to_stickman.py src/main/resources/assets/tachiaddon/animmodels/animations/biped/greatsword_charge_slash.json tools/stickman_studio/demo_greatsword_slash.stickman.json --step 8
```
随后在网页点 **「导入 JSON」** 即可直观预览并拖拽修改现有大剑飞身斜劈！

## 4. 导出并交给 AGY + GPT 生成正式游戏动画
摆完满意的火柴人动作后，点击顶栏 **「导出 JSON」** 保存 `.stickman.json`（也可点 **「复制转动画指令」**），直接发给我，我会指挥 GPT-6.3 严格按你的火柴人关键帧、缓动节奏和砸地标记，重定向到 `IKBipedCombatAnimations-V1.1.blend` 并一键打包进模组。
