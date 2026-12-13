package com.example.isekai_life.compat;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.fml.ModList;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/**
 * 「把玩家切进 Epic Fight 战斗模式」的双端桥——<b>纯反射，零第三方编译期依赖</b>。
 *
 * <h2>为什么不用 compileOnly 直接调</h2>
 * 本模组的 Boss 过场要在服务端和客户端各切一次战斗模式，但 Epic Fight 不是编译期依赖。
 * 写 {@code compileOnly} 的代价是：构建环境必须挂着那个 jar，一旦版本对不上就整包编不过；
 * 而这里要用的只有两个入口，签名还都对外稳定，反射的维护成本远低于构建耦合。
 *
 * <h2>服务端与客户端为什么要分开两套缓存</h2>
 * 两边的 patch 类型不同：服务端是 {@code ServerPlayerPatch}，客户端是 {@code LocalPlayerPatch}。
 * 更关键的是<b>客户端类不能出现在本类的任何字段/方法签名里</b>——本类会被服务端加载
 * （{@code BossCutsceneBridge} 调 {@link #forceServerBattleMode}），一旦签名里出现
 * {@code net.minecraft.client.*}，专用服务器加载这个类时就可能炸。
 * 所以客户端那条路全程用字符串 {@code Class.forName} + 反射，一个 client 类型都不静态引用。
 *
 * <h2>⛔ 生产环境的坑（比代码本身更重要）</h2>
 * {@code Minecraft#getInstance} 与 {@code Minecraft#player} 在生产环境里名字被重映射成 SRG
 * （{@code m_91087_} / {@code f_91074_}），{@code getDeclaredMethod("getInstance")} 和
 * {@code getDeclaredField("player")} <b>都会失败</b>。而开发环境里又恰恰只有原名。
 * 因此这里的取法统一是「先按名字，失败后按<b>签名</b>扫描」：
 * <ul>
 *   <li>{@code getInstance()}：无参、静态、返回类型就是 {@code Minecraft} 本身——全类唯一；</li>
 *   <li>{@code player}：类型名恰为 {@code net.minecraft.client.player.LocalPlayer} 的字段——全类唯一。</li>
 * </ul>
 * 签名不看名字，所以 dev / 生产都能命中，也不依赖 {@code ObfuscationReflectionHelper}。
 *
 * <p>失败一律<b>降级为 {@code false}</b>并只 warn 一次：过场照常播，只是没能同战斗模式。</p>
 */
public final class EpicFightBattleModeCompat {

    private static final Logger LOGGER = LoggerFactory.getLogger("isekai_life/boss_cutscene");

    /** Epic Fight 的 modid（不是 epicfight_resurrection，也不是 cdmoveset）。 */
    public static final String EPIC_FIGHT_MODID = "epicfight";

    private static final String CAPABILITIES_CLASS = "yesman.epicfight.world.capabilities.EpicFightCapabilities";
    private static final String SERVER_PATCH_CLASS =
            "yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch";
    private static final String LOCAL_PATCH_CLASS =
            "yesman.epicfight.world.capabilities.entitypatch.player.LocalPlayerPatch";

    /** 客户端入口的类名用字符串持有：本类即使被服务端加载，也不会解析到任何 client 类型。 */
    private static final String MINECRAFT_CLASS = "net.minecraft.client.Minecraft";
    private static final String LOCAL_PLAYER_TYPE = "net.minecraft.client.player.LocalPlayer";

    /**
     * 「进战斗模式」的方法名候选。
     *
     * <p>EF 20.x 是 {@code toBattleMode(boolean)}；更早的 0.1x 分支（以及部分衍生构建）叫
     * {@code toEpicFightMode(boolean)}。两个都试，命中哪个用哪个——工程里
     * {@code EpicFightBridge} 走的就是旧名，说明整合包环境里两种都可能存在。</p>
     *
     * <p>参数固定 {@code boolean}：这才是"带参数同步"的入口（内部会下发
     * {@code SPatchToClient#toBattleMode}，客户端动画层才会跟着切）。</p>
     */
    private static final String[] BATTLE_MODE_METHODS = {"toBattleMode", "toEpicFightMode"};

    // ---- 服务端（ServerPlayerPatch）----
    private static boolean serverProbed;
    private static boolean serverWarned;
    private static Class<?> serverPatchType;
    private static Method serverGetPatch;
    private static Method serverToBattleMode;

    // ---- 客户端（LocalPlayerPatch）----
    private static volatile boolean clientProbed;
    private static volatile boolean clientWarned;
    private static Class<?> localPatchType;
    private static Method clientGetPatch;
    private static Method clientToBattleMode;
    private static Method minecraftGetInstance;
    private static Field minecraftPlayerField;

    private EpicFightBattleModeCompat() {
    }

    /** Epic Fight 在不在。早于 mod 加载完成时也可能进来，所以整段包在 try 里。 */
    public static boolean isLoaded() {
        try {
            return ModList.get().isLoaded(EPIC_FIGHT_MODID);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * 服务端把玩家切进战斗模式。
     *
     * <p>调用时机是"拉镜包已经发出去之后"：即使这里失败，客户端的
     * {@code LocalPlayerPatch} 那一路仍会再试一次，两边互为兜底。</p>
     *
     * @return 是否成功调用到 {@code toBattleMode(true)}；<b>不代表 EF 内部一定接受</b>
     *         （它自己还有体力/动画状态等前置），失败时调用方照常播过场
     */
    public static boolean forceServerBattleMode(ServerPlayer player) {
        if (player == null) {
            return false;
        }
        probeServer();
        if (serverGetPatch == null || serverToBattleMode == null || serverPatchType == null) {
            return false;
        }
        try {
            Object patch = serverGetPatch.invoke(null, player, serverPatchType);
            if (patch == null) {
                // 玩家没有 EF patch（比如它是被别的 mod 生成的假玩家）——安静地放弃
                return false;
            }
            serverToBattleMode.invoke(patch, true);
            return true;
        } catch (Throwable error) {
            // 签名对不上 / EF 内部状态异常：降级并停用，避免每 tick 反复抛
            serverToBattleMode = null;
            warnOnce(true, error);
            return false;
        }
    }

    /**
     * 客户端把本地玩家切进战斗模式。
     *
     * <p>只在客户端调用（{@code BossCutsceneTransitionPacket} 的 client 分支里）。服务端误调到
     * 这里也没关系：{@code Class.forName("net.minecraft.client.Minecraft")} 在专用服务器上抛
     * {@code ClassNotFoundException}，被 {@link #probeClient()} 捕获后返回 false。</p>
     *
     * @return 是否成功调用到 {@code toBattleMode(true)}
     */
    public static boolean forceClientBattleMode() {
        probeClient();
        if (clientGetPatch == null || clientToBattleMode == null
                || localPatchType == null || minecraftGetInstance == null || minecraftPlayerField == null) {
            return false;
        }
        try {
            Object minecraft = minecraftGetInstance.invoke(null);
            if (minecraft == null) {
                return false;
            }
            Object localPlayer = minecraftPlayerField.get(minecraft);
            if (localPlayer == null) {
                // 还在加载画面 / 已退出世界：没有本地玩家可切
                return false;
            }
            Object patch = clientGetPatch.invoke(null, localPlayer, localPatchType);
            if (patch == null) {
                return false;
            }
            clientToBattleMode.invoke(patch, true);
            return true;
        } catch (Throwable error) {
            clientToBattleMode = null;
            warnOnce(false, error);
            return false;
        }
    }

    /** 一行状态，给命令/日志用（排查"过场播了但没切战斗"时先看这里）。 */
    public static String statusLine() {
        probeServer();
        boolean loaded = isLoaded();
        return "epicfight=" + (loaded ? "已加载" : "未加载")
                + " server=" + (serverToBattleMode != null ? "就绪" : "不可用");
    }

    // ==================================================================
    // 探测（各一次，幂等）
    // ==================================================================

    private static synchronized void probeServer() {
        if (serverProbed) {
            return;
        }
        serverProbed = true;
        if (!isLoaded()) {
            LOGGER.debug("[boss-cutscene] 未安装 Epic Fight，服务端战斗模式同步跳过");
            return;
        }
        try {
            Class<?> capabilities = Class.forName(CAPABILITIES_CLASS);
            Class<?> patchType = Class.forName(SERVER_PATCH_CLASS);
            Method getPatch = capabilities.getMethod("getEntityPatch", Entity.class, Class.class);
            Method toBattle = findBattleModeSetter(patchType);
            if (toBattle == null) {
                throw new NoSuchMethodException("PlayerPatch 上没有 toBattleMode(boolean) / toEpicFightMode(boolean)");
            }
            serverPatchType = patchType;
            serverGetPatch = getPatch;
            serverToBattleMode = toBattle;
            LOGGER.info("[boss-cutscene] 服务端战斗模式入口就绪: {}#{}", SERVER_PATCH_CLASS, toBattle.getName());
        } catch (Throwable error) {
            serverPatchType = null;
            serverGetPatch = null;
            serverToBattleMode = null;
            warnOnce(true, error);
        }
    }

    private static void probeClient() {
        if (clientProbed) {
            return;
        }
        synchronized (EpicFightBattleModeCompat.class) {
            if (clientProbed) {
                return;
            }
            clientProbed = true;
            if (!isLoaded()) {
                LOGGER.debug("[boss-cutscene] 未安装 Epic Fight，客户端战斗模式同步跳过");
                return;
            }
            try {
                Class<?> capabilities = Class.forName(CAPABILITIES_CLASS);
                Class<?> patchType = Class.forName(LOCAL_PATCH_CLASS);
                Method getPatch = capabilities.getMethod("getEntityPatch", Entity.class, Class.class);
                Method toBattle = findBattleModeSetter(patchType);
                if (toBattle == null) {
                    throw new NoSuchMethodException("LocalPlayerPatch 上没有 toBattleMode(boolean)");
                }

                Class<?> minecraftClass = Class.forName(MINECRAFT_CLASS);
                Method getInstance = findMinecraftInstanceMethod(minecraftClass);
                if (getInstance == null) {
                    throw new NoSuchMethodException("找不到 Minecraft 的单例入口（getInstance）");
                }
                Field playerField = findLocalPlayerField(minecraftClass);
                if (playerField == null) {
                    throw new NoSuchFieldException("找不到 Minecraft 的本地玩家字段（player）");
                }

                localPatchType = patchType;
                clientGetPatch = getPatch;
                clientToBattleMode = toBattle;
                minecraftGetInstance = getInstance;
                minecraftPlayerField = playerField;
                LOGGER.info("[boss-cutscene] 客户端战斗模式入口就绪: {}#{}", LOCAL_PATCH_CLASS, toBattle.getName());
            } catch (Throwable error) {
                localPatchType = null;
                clientGetPatch = null;
                clientToBattleMode = null;
                minecraftGetInstance = null;
                minecraftPlayerField = null;
                warnOnce(false, error);
            }
        }
    }

    /** 在 patch 类（含继承来的 public 方法）上找 {@code xxx(boolean)}。 */
    private static Method findBattleModeSetter(Class<?> patchType) {
        for (String name : BATTLE_MODE_METHODS) {
            try {
                Method method = patchType.getMethod(name, boolean.class);
                method.setAccessible(true);
                return method;
            } catch (Throwable ignored) {
                // 这个名字不存在，试下一个候选
            }
        }
        return null;
    }

    /**
     * 找 {@code Minecraft} 的单例入口：优先 {@code getInstance}，失败则按签名扫。
     *
     * <p>扫描条件是「静态 + 无参 + 返回类型就是 Minecraft 本身」——生产环境里这个方法叫
     * {@code m_91087_}，但签名不变，所以照抓不误。</p>
     */
    private static Method findMinecraftInstanceMethod(Class<?> minecraftClass) {
        try {
            Method named = minecraftClass.getDeclaredMethod("getInstance");
            if (Modifier.isStatic(named.getModifiers())) {
                named.setAccessible(true);
                return named;
            }
        } catch (Throwable ignored) {
            // 生产环境是 SRG 名，走下面的签名扫描
        }
        for (Method candidate : minecraftClass.getDeclaredMethods()) {
            if (!Modifier.isStatic(candidate.getModifiers())) {
                continue;
            }
            if (candidate.getParameterCount() != 0) {
                continue;
            }
            if (candidate.getReturnType() != minecraftClass) {
                continue;
            }
            try {
                candidate.setAccessible(true);
            } catch (Throwable ignored) {
                continue;
            }
            return candidate;
        }
        return null;
    }

    /**
     * 找本地玩家字段：优先 {@code player}，失败则按<b>类型名</b>扫。
     *
     * <p>类型名用字符串比较（{@code field.getType().getName()}），不会触发
     * {@code LocalPlayer} 的类加载，服务端误调也安全。</p>
     */
    private static Field findLocalPlayerField(Class<?> minecraftClass) {
        try {
            Field named = minecraftClass.getDeclaredField("player");
            named.setAccessible(true);
            return named;
        } catch (Throwable ignored) {
            // 生产环境是 SRG 名（f_91074_），走下面的类型扫描
        }
        for (Field candidate : minecraftClass.getDeclaredFields()) {
            if (Modifier.isStatic(candidate.getModifiers())) {
                continue;
            }
            if (!LOCAL_PLAYER_TYPE.equals(candidate.getType().getName())) {
                continue;
            }
            try {
                candidate.setAccessible(true);
            } catch (Throwable ignored) {
                continue;
            }
            return candidate;
        }
        return null;
    }

    /** 失败只警告一次：这条路径每 tick 都可能被调到，刷屏比失败本身更糟。 */
    private static void warnOnce(boolean serverSide, Throwable error) {
        if (serverSide) {
            if (serverWarned) {
                return;
            }
            serverWarned = true;
            LOGGER.warn("[boss-cutscene] 服务端战斗模式同步不可用（过场照常，仅不同步战斗模式）: {}",
                    describe(error));
            return;
        }
        if (clientWarned) {
            return;
        }
        clientWarned = true;
        LOGGER.warn("[boss-cutscene] 客户端战斗模式同步不可用（过场照常，仅不同步战斗模式）: {}",
                describe(error));
    }

    private static String describe(Throwable error) {
        if (error == null) {
            return "未知错误";
        }
        return error.getClass().getSimpleName() + ": " + error.getMessage();
    }
}
