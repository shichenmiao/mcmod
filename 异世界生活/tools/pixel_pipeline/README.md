# MC 模组 32×32 锐利像素贴图生产线（DSH Agnes + V2 众数投票管线）

严禁再让 AI 写 Python PIL 代码手画 16×16 几何占位图。批量制作或重构 2D 物品贴图统一走本流水线：

## 1. DSH 调用多模态生图插件出高清原画表
派单给 DSH 使用内置 **Agnes AI 生图插件（`generate_image` / `agnes-image-2.1-flash`）** 按 `2x2` 或 `3x2` 网格出图（存入 `raw/`）：
- **背景选色铁律**：
  - 常规深色/彩色物品：纯平纯白背景 `#FFFFFF`（对应 `--bg white`）；
  - 含白色主体的物品（羽毛、白纸、急救包、雪球等）：**必须用纯品红 `#FF00FF`**（`--bg magenta`）或纯中灰 `#808080`（`--bg gray`），防止去白背误抠主体。
- **画面纪律**：无文字、无网格线、无边框、无地面阴影；强调独特剪影、饱和配色、左上暖光、右下冷阴影、深色同类色描边。

## 2. 宿主运行 V2 锐利像素化脚本（零均值发糊）
算法流程：`Flood-Fill 去背 + Defringe → 高分辨率先限 15 纯色去抗锯齿糊边 → 格子中心众数投票（Majority Vote）降采样到 32×32 → 自动整理 1px 深色同类色外轮廓`。

```powershell
& "$env:USERPROFILE\.local\bin\uv.exe" run --with pillow python `
  "d:\mc\mod\异世界生活\tools\pixel_pipeline\pixelize_v2.py" `
  --sheet "d:\mc\mod\异世界生活\tools\pixel_pipeline\raw\plugins_sheet.png" `
  --grid 3x2 `
  --names "plugin_magnet,plugin_filter,plugin_refill,plugin_stack,plugin_void,_" `
  --out-dir "d:\mc\mod\异世界生活\tools\pixel_pipeline\out" `
  --bg white `
  --size 32 `
  --colors 15 `
  --compare-old-dir "d:\mc\mod\异世界生活\src\main\resources\assets\isekai_life\textures\item" `
  --preview-out "d:\mc\mod\异世界生活\tools\pixel_pipeline\preview.png"
```
> 空白占位格在 `--names` 中填 `_` 即可跳过。

## 3. AGY 看图盲测验收 → 覆盖实装
1. 用 `read_file` 查看 `--preview-out` 生成的 MC 物品栏 4 倍对比预览图；
2. 逐个核查：轮廓清晰度、是否被误抠、风格是否统一、盲看能否一眼认出是什么；
3. 瑕疵项换背景/调 Prompt 单出重跑，全部通过后再覆盖到 `src/main/resources/assets/<modid>/textures/item/`。
