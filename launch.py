# -*- coding: utf-8 -*-
"""最小启动器：按 PCL 版本 json 拼出真实的 java 命令行并启动客户端。
   用途：改完 mods 后自行拉起「测试」客户端，配合 Blockpilot 自动进档验收，不靠启动器点击。
   用法：
     python launch.py --dry               只打印命令，不启动
     python launch.py --wait-ready        后台启动并等待 Blockpilot 就绪后立刻返回（推荐）
     python launch.py --restart --wait-ready  若已有客户端则先优雅 quit，再拉起并等就绪
     python launch.py --player <name>     指定离线玩家名（默认 heimaoshichen）
     python launch.py                     前台等待（stdout/stderr 写 run_client.log）
"""
import argparse, json, os, subprocess, sys, uuid, time

VER_DIR = r"D:\mc\史诗战斗\versions\测试"
GAME_ROOT = r"D:\mc\史诗战斗"
LIB_DIR = os.path.join(GAME_ROOT, "libraries")
ASSETS = os.path.join(GAME_ROOT, "assets")
DEFAULT_JDK17 = r"D:\mc\moddev\jdk\jdk-17.0.20+8\bin\java.exe"
if os.path.exists(DEFAULT_JDK17):
    JAVA = DEFAULT_JDK17
elif os.environ.get("JAVA_HOME"):
    JAVA = os.path.join(os.environ["JAVA_HOME"], "bin", "java.exe")
else:
    JAVA = "java"
VERSION_ID = "测试"
VERSION_JAR = os.path.join(VER_DIR, VERSION_ID + ".jar")
NATIVES = os.path.join(VER_DIR, "natives")
LOG = r"D:\mc\mod\run_client.log"
BLOCKPILOT_CMD = os.path.join(VER_DIR, "blockpilot", "blockpilot.cmd")
BLOCKPILOT_ENDPOINT = os.path.join(VER_DIR, "blockpilot", "endpoint.json")

parser = argparse.ArgumentParser(add_help=True)
parser.add_argument("--dry", action="store_true", help="只打印启动命令，不启动")
parser.add_argument("--wait-ready", action="store_true", help="后台拉起并等待 Blockpilot 就绪后立刻返回")
parser.add_argument("--restart", action="store_true", help="若客户端正在运行，先通过 Blockpilot 优雅退出")
parser.add_argument("--player", default="heimaoshichen", help="离线玩家名（默认 heimaoshichen）")
parser.add_argument("--ready-timeout", type=float, default=120.0, help="--wait-ready 最长等待秒数（默认 120）")
args = parser.parse_args()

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
    "auth_player_name": args.player,
    "auth_uuid": str(uuid.uuid3(uuid.NAMESPACE_DNS, f"OfflinePlayer:{args.player}")).replace("-", ""),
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

if args.dry:
    print("JAVA:", JAVA)
    print("PLAYER:", args.player)
    print("参数数:", len(cmd))
    print("\n".join(cmd[:40]))
    print("...")
    print("\n".join(cmd[-25:]))
    sys.exit(0)


def blockpilot_status():
    if not os.path.exists(BLOCKPILOT_CMD) or not os.path.exists(BLOCKPILOT_ENDPOINT):
        return None
    try:
        r = subprocess.run([BLOCKPILOT_CMD, "status"], capture_output=True, text=True, timeout=5)
        out = (r.stdout or "").strip()
        # 跳过启动加载页（ok menu none），等到主菜单（ok menu title）或已在游戏内才算就绪
        if r.returncode == 0 and out.startswith("ok") and not out.startswith("ok menu none"):
            return out
        return None
    except Exception:
        return None


if args.restart and os.path.exists(BLOCKPILOT_ENDPOINT) and os.path.exists(BLOCKPILOT_CMD):
    print("[重启] 检测到正在运行的客户端，发送 Blockpilot quit 优雅退出...")
    subprocess.run([BLOCKPILOT_CMD, "quit"], capture_output=True, text=True, timeout=15)
    deadline = time.time() + 30.0
    while time.time() < deadline and os.path.exists(BLOCKPILOT_ENDPOINT):
        time.sleep(0.5)
    time.sleep(1.5)

print(f"[启动] {JAVA} (player={args.player})")
print(f"[日志] {LOG}")
creation_flags = 0
if os.name == "nt":
    creation_flags = subprocess.CREATE_NEW_PROCESS_GROUP
    if args.wait_ready:
        creation_flags |= subprocess.DETACHED_PROCESS

lf = open(LOG, "w", encoding="utf-8", errors="replace")
p = subprocess.Popen(cmd, cwd=VER_DIR, stdout=lf, stderr=subprocess.STDOUT,
                     close_fds=(os.name != "nt"), creationflags=creation_flags)
print(f"[PID] {p.pid}", flush=True)

if args.wait_ready:
    start = time.time()
    deadline = start + args.ready_timeout
    while time.time() < deadline:
        if p.poll() is not None:
            lf.close()
            print(f"[失败] 客户端提前退出，退出码 {p.returncode}，请检查 {LOG}", file=sys.stderr)
            sys.exit(p.returncode or 1)
        st = blockpilot_status()
        if st:
            elapsed = time.time() - start
            print(f"[就绪] Blockpilot 已连通（{elapsed:.1f}s）: {st}")
            lf.close()
            sys.exit(0)
        time.sleep(1.5)
    lf.close()
    print(f"[超时] 等待 {args.ready_timeout:.0f}s 仍未等到 Blockpilot 就绪（进程仍在运行 pid={p.pid}）", file=sys.stderr)
    sys.exit(2)

try:
    rc = p.wait(timeout=float(os.environ.get("LAUNCH_TIMEOUT", "260")))
    print(f"[退出] 进程结束，退出码 {rc}")
except subprocess.TimeoutExpired:
    print("[超时] 客户端仍在运行（可能已进主菜单），保留进程供检查，pid =", p.pid)
finally:
    lf.close()
