# -*- coding: utf-8 -*-
"""最小启动器：按 PCL 版本 json 拼出真实的 java 命令行并启动客户端。
   用途：改完 mods 后自己验证「能不能加载到主菜单」，不靠启动器点击。
   用法：
     python launch.py --dry        只打印命令，不启动
     python launch.py              启动，stdout/stderr 写 run_client.log
"""
import json, os, subprocess, sys, uuid, time

VER_DIR = r"D:\mc\史诗战斗\versions\测试"
GAME_ROOT = r"D:\mc\史诗战斗"
LIB_DIR = os.path.join(GAME_ROOT, "libraries")
ASSETS = os.path.join(GAME_ROOT, "assets")
JAVA = os.path.join(JAVA_HOME, "bin", "java.exe") if (JAVA_HOME := os.environ.get("JAVA_HOME")) else "java"
VERSION_ID = "测试"
VERSION_JAR = os.path.join(VER_DIR, VERSION_ID + ".jar")
NATIVES = os.path.join(VER_DIR, "natives")
LOG = r"D:\mc\mod\run_client.log"

with open(os.path.join(VER_DIR, VERSION_ID + ".json"), "r", encoding="utf-8") as f:
    meta = json.load(f)

OS_NAME = "windows" if os.name == "nt" else "linux"
ARCH = "64" if sys.maxsize > 2**32 else "32"
FEATURES = {}  # demo / custom_resolution / quick_play 都不开


def rule_ok(rules):
    """Mojang 规则判定：从 deny 起步，命中哪条就用哪条；没有 rules 视为允许"""
    if not rules:
        return True
    allow = False
    for r in rules or []:
        match = True
        cond = r.get("os") or {}
        if "name" in cond and cond["name"] != OS_NAME:
            match = False
        if "arch" in cond and cond["arch"] != ARCH:
            match = False
        if "version" in cond:
            match = False
        feat = r.get("features") or {}
        for k, v in feat.items():
            if bool(FEATURES.get(k)) != bool(v):
                match = False
        if match:
            allow = (r["action"] == "allow")
    return allow


def collect(arglist, out):
    for a in arglist or []:
        if isinstance(a, str):
            out.append(a)
        elif isinstance(a, dict):
            if rule_ok(a.get("rules")):
                v = a.get("value")
                if isinstance(v, list):
                    out.extend(x for x in v if isinstance(x, str))
                elif isinstance(v, str):
                    out.append(v)


# ---------- classpath ----------
cp = []
missing = []
for lib in meta["libraries"]:
    if not rule_ok(lib.get("rules")):
        continue
    art = (lib.get("downloads") or {}).get("artifact") or {}
    rel = art.get("path")
    if not rel:
        # 退化为按 name 拼 maven 路径
        parts = lib["name"].split(":")
        if len(parts) >= 3:
            g, a, v = parts[0], parts[1], parts[2]
            rel = g.replace(".", "/") + f"/{a}/{v}/{a}-{v}.jar"
    if not rel:
        continue
    # natives jar 不进 classpath：它们带 module-info（org.lwjgl.natives），
    # 放进 module path 会造成 "Module org.lwjgl not found"；dll 由 java.library.path 提供
    if "natives-" in rel:
        continue
    p = os.path.join(LIB_DIR, rel.replace("/", os.sep))
    if os.path.exists(p):
        cp.append(p)
    else:
        missing.append(rel)
cp.append(VERSION_JAR)

# PCL 的 json 只含基础库；PCL 在启动时自己把 Forge 的 universal jar 补进 classpath，
# 这里也必须补，否则 BootstrapLauncher 找不到 forge 的 launch target（No value present）
FORGE_VER = "1.20.1-47.4.28"
FORGE_UNIVERSAL = os.path.join(LIB_DIR, "net", "minecraftforge", "forge", FORGE_VER,
                               f"forge-{FORGE_VER}-universal.jar")
if os.path.exists(FORGE_UNIVERSAL):
    cp.insert(len(cp) - 1, FORGE_UNIVERSAL)
    print(f"[补] forge universal: {os.path.basename(FORGE_UNIVERSAL)}")
else:
    print("[警告] 找不到 forge universal jar:", FORGE_UNIVERSAL)

if missing:
    print(f"[警告] 缺 {len(missing)} 个库文件，例如: {missing[:3]}")

# ---------- 参数 ----------
jvm_args, game_args = [], []
collect(meta["arguments"]["jvm"], jvm_args)
collect(meta["arguments"]["game"], game_args)

var = {
    "natives_directory": NATIVES,
    "classpath": ";".join(cp),
    "classpath_separator": ";",
    "library_directory": LIB_DIR,
    "launcher_name": "dsh-test",
    "launcher_version": "1.0",
    "version_name": VERSION_ID,
    "auth_player_name": "ModTester",
    "auth_uuid": str(uuid.UUID(int=0)).replace("-", ""),
    "auth_access_token": "0",
    "clientid": "",
    "auth_xuid": "",
    "user_type": "legacy",
    "version_type": "release",
    "assets_root": ASSETS,
    "game_assets": ASSETS,
    "assets_index_name": meta["assetIndex"]["id"],
    "game_directory": VER_DIR,
}

def subst(s):
    for k, v in var.items():
        s = s.replace("${" + k + "}", v)
    return s

jvm_final = []
skip_next = False
for a in jvm_args:
    if skip_next:
        skip_next = False
        continue
    if a == "-cp":
        jvm_final.append(a)
        jvm_final.append(var["classpath"])
        skip_next = True
        continue
    jvm_final.append(subst(a))

# 去掉会干扰的 heapdump 参数，补内存
jvm_final = [a for a in jvm_final if not a.startswith("-XX:HeapDumpPath")]
jvm_final = ["-Xms2G", "-Xmx8G"] + jvm_final
if os.environ.get("BSL_DEBUG"):
    jvm_final.insert(0, "-Dbsl.debug=true")

cmd = [JAVA] + jvm_final + [meta["mainClass"]] + [subst(a) for a in game_args]

if "--dry" in sys.argv:
    print("JAVA:", JAVA)
    print("参数数:", len(cmd))
    print("\n".join(cmd[:40]))
    print("...")
    print("\n".join(cmd[-25:]))
    sys.exit(0)

print(f"[启动] {JAVA}")
print(f"[日志] {LOG}")
with open(LOG, "w", encoding="utf-8", errors="replace") as lf:
    p = subprocess.Popen(cmd, cwd=VER_DIR, stdout=lf, stderr=subprocess.STDOUT,
                         creationflags=subprocess.CREATE_NEW_PROCESS_GROUP if os.name == "nt" else 0)
    print(f"[PID] {p.pid}")
    try:
        rc = p.wait(timeout=float(os.environ.get("LAUNCH_TIMEOUT", "260")))
        print(f"[退出] 进程结束，退出码 {rc}")
    except subprocess.TimeoutExpired:
        print("[超时] 客户端仍在运行（可能已进主菜单），保留进程供检查，pid =", p.pid)
