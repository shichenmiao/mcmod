"""把 cdmoveset / EF 的动画 json 精简成「只含 animation 数组」的版本，拷进本工程。

为什么：cdmoveset 的动画文件把 armature + vertices 一起打包（61KB），
而 EF 加载动画只需要 `animation` 关键帧（骨架与网格来自 entity/biped.json）。
只留关键帧后 61KB → 14KB，jar 体积和加载时间都省。

用法：python extract_anim.py <源 json> <目标 json>
"""

import json
import sys
from pathlib import Path


def extract(src, dst):
    with open(src, "r", encoding="utf-8") as f:
        data = json.load(f)
    if "animation" not in data:
        raise SystemExit(f"{src} 里没有 animation 数组")
    out_path = Path(dst)
    out_path.parent.mkdir(parents=True, exist_ok=True)
    payload = {"animation": data["animation"]}
    text = json.dumps(payload, separators=(",", ":"), ensure_ascii=False)
    # 用 Python 写是为了避免 PowerShell Set-Content 的 BOM（Blender / Gson 都会炸）
    out_path.write_text(text, encoding="utf-8")
    print(f"{src} -> {dst}  ({len(text)} bytes, {len(payload['animation'])} tracks)")


if __name__ == "__main__":
    if len(sys.argv) != 3:
        raise SystemExit(__doc__)
    extract(sys.argv[1], sys.argv[2])
