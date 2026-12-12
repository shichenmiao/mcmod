package com.example.isekai_life.compat;

import java.lang.reflect.Method;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import com.example.isekai_life.IsekaiLife;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * 把「冲击之刃」（{@code efclash_blade:clash_blade}）改成细剑的专属内置技能。
 *
 * <h2>为什么不是「武器固有（innate）」</h2>
 * {@code ClashBladeSkill} 继承的是 {@code PassiveSkill}，而 EpicFight 的
 * {@code WEAPON_INNATE} 槽要求 {@code WeaponInnateSkill}（主动招式）；而且它自带分类与槽
 * （{@code EFClashBladeSkillCategories.CLASH_BLADE} / {@code EFClashBladeSkillSlots.CLASH_BLADE}），
 * {@code SkillContainer#setSkill} 里有硬校验「技能分类必须等于槽分类」。
 * 所以放不进 innate 槽，正确做法是**往它自己的槽里授予/收回**。
 *
 * <h2>怎么做</h2>
 * 服务端每 10 tick 看一次主手：
 * <ul>
 *   <li>主手是细剑（{@code refm:*_rapier}）→ 若槽里没有这个技能就 {@code setSkill(clash_blade)}，
 *       这会触发它的 {@code onInitiate}（挂上「受击时格挡」的监听）；</li>
 *   <li>主手不是细剑 → 若槽里是这个技能就 {@code setSkill(null)}，触发 {@code onRemoved} 摘掉监听。</li>
 * </ul>
 * 这样「其他武器既拿不到也用不了」：K 界面里它已被隐藏（{@link com.example.isekai_life.client.SkillEditorOverlapHider}），
 * 就算用命令硬塞进去，下一个检查周期也会被收回。
 *
 * <h2>为什么全部走反射</h2>
 * 本模组对第三方保持「零编译期依赖」（见 {@link IsekaiLife} 类注释）。这里只碰 4 个符号：
 * 槽枚举常量、技能字段、{@code CapabilitySkill#getSkillContainerFor}、{@code SkillContainer#getSkill/setSkill}。
 * 未装 {@code efclash_blade} 时整段跳过；任何反射失败都只降级成「不授予」，不带崩战斗。
 */
public final class RapierClashGrant {

    private static final String CLASH_MOD_ID = "efclash_blade";
    /** 细剑来自 refm（Rapier Epic Fight Mod），7 把物品都是 {@code refm:*_rapier}。 */
    private static final String RAPIER_NAMESPACE = "refm";
    private static final String RAPIER_SUFFIX = "_rapier";
    /** 检查间隔：10 tick 足够跟上换手，又不会每 tick 反射一轮。 */
    private static final int CHECK_INTERVAL_TICKS = 10;

    private static boolean initialized;
    private static boolean available;

    private static Object clashSlot;
    private static Object clashSkill;
    private static Method getServerPlayerPatch;
    private static Method getSkillCapability;
    private static Method getSkillContainerFor;
    private static Method getSkill;
    private static Method setSkill;

    /** 每个玩家只打一次「已授予 / 已收回」日志，避免换武器时刷屏。 */
    private static final Set<UUID> GRANT_LOGGED = Collections.synchronizedSet(new HashSet<>());
    private static final Set<UUID> REVOKE_LOGGED = Collections.synchronizedSet(new HashSet<>());
    /** 诊断用：反射链异常只打一次，不按玩家去重（否则会被「已收回」那条占用掉）。 */
    private static boolean errorLogged;
    /** 诊断用：setSkill 返回 false 时打一次。 */
    private static boolean setSkillRejectedLogged;

    private RapierClashGrant() {
    }

    /** 注册在 {@code MinecraftForge.EVENT_BUS} 上（见 {@link IsekaiLife} 构造器）。 */
    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (event.player.level().isClientSide()) {
            return;   // 只在服务端做：监听挂在服务端的 PlayerPatch 上
        }
        if (!(event.player instanceof ServerPlayer player)) {
            return;
        }
        if (player.tickCount % CHECK_INTERVAL_TICKS != 0) {
            return;
        }

        apply(player);
    }

    private static void apply(ServerPlayer player) {
        ensureInit();

        if (!available) {
            return;
        }

        boolean rapier = isRapier(player.getMainHandItem());

        try {
            Object patch = getServerPlayerPatch.invoke(null, player);

            if (patch == null) {
                return;
            }

            Object capability = getSkillCapability.invoke(patch);

            if (capability == null) {
                return;
            }

            Object container = getSkillContainerFor.invoke(capability, clashSlot);

            if (container == null) {
                return;
            }

            Object current = getSkill.invoke(container);

            if (rapier) {
                if (current != clashSkill) {
                    Object accepted = setSkill.invoke(container, clashSkill);

                    if (Boolean.FALSE.equals(accepted) && !setSkillRejectedLogged) {
                        setSkillRejectedLogged = true;
                        IsekaiLife.LOGGER.warn(
                                "[{}] setSkill 被拒（分类/槽不匹配？）slot={} skill={} containerSlot={}",
                                IsekaiLife.MOD_ID, clashSlot, clashSkill, slotOf(container));
                    }

                    if (GRANT_LOGGED.add(player.getUUID())) {
                        IsekaiLife.LOGGER.info("[{}] 细剑内置「冲击之刃」已授予 {}（换非细剑会自动收回）",
                                IsekaiLife.MOD_ID, player.getName().getString());
                    }
                }
            } else if (current == clashSkill) {
                // Method.invoke 的可变参数：传 new Object[]{null} 才是「一个 null 参数」
                setSkill.invoke(container, new Object[] { null });

                if (REVOKE_LOGGED.add(player.getUUID())) {
                    IsekaiLife.LOGGER.info("[{}] 非细剑：已收回「冲击之刃」（{}）",
                            IsekaiLife.MOD_ID, player.getName().getString());
                }
            }
        } catch (Throwable problem) {
            // 只降级：反射链任何一环失败都不该影响战斗，也不能刷屏
            if (!errorLogged) {
                errorLogged = true;
                IsekaiLife.LOGGER.warn("[{}] 「冲击之刃」授予链反射失败，本次跳过", IsekaiLife.MOD_ID, problem);
            }
        }
    }

    /** 诊断用：把容器的槽名打出来，方便判断是不是「槽分类不匹配」导致 setSkill 被拒。 */
    private static Object slotOf(Object container) {
        try {
            Method getSlot = container.getClass().getMethod("getSlot");
            return getSlot.invoke(container);
        } catch (Throwable ignored) {
            return "?";
        }
    }

    /** 主手是不是 refm 的细剑。包内可见：{@link RapierClashGuard} 也要用同一套判定。 */
    static boolean isRapier(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }

        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());

        return id != null
                && RAPIER_NAMESPACE.equals(id.getNamespace())
                && id.getPath().endsWith(RAPIER_SUFFIX);
    }

    // ------------------------------------------------------------------
    // 生命周期
    // ------------------------------------------------------------------

    /**
     * 登出：摘掉「已授予 / 已收回」的日志去重标记。
     *
     * <p>不清的话，同一 UUID 下次进服务器时这两条日志不会再打，排查「细剑技能没生效」时
     * 恰好丢掉最关键的一行证据。真正的授予状态由下一 tick 的 {@link #apply} 重新对齐，
     * 所以这里不需要额外收回技能。</p>
     */
    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        GRANT_LOGGED.remove(id);
        REVOKE_LOGGED.remove(id);
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        GRANT_LOGGED.clear();
        REVOKE_LOGGED.clear();
    }

    private static void ensureInit() {
        if (initialized) {
            return;
        }

        initialized = true;

        if (!ModList.get().isLoaded(CLASH_MOD_ID)) {
            IsekaiLife.LOGGER.info("[{}] 未安装「冲击之刃」模组，细剑内置技能不启用", IsekaiLife.MOD_ID);
            return;
        }

        try {
            Class<?> slotClass = Class.forName("com.pla.efclash_blade.gameasset.EFClashBladeSkillSlots");

            for (Object constant : slotClass.getEnumConstants()) {
                if (constant instanceof Enum<?> e && "CLASH_BLADE".equals(e.name())) {
                    clashSlot = constant;
                    break;
                }
            }

            Class<?> skillsClass = Class.forName("com.pla.efclash_blade.gameasset.EFClashBladeSkills");
            clashSkill = skillsClass.getField("CLASH_BLADE").get(null);

            Class<?> capabilitiesClass = Class.forName("yesman.epicfight.world.capabilities.EpicFightCapabilities");
            getServerPlayerPatch = capabilitiesClass.getMethod("getServerPlayerPatch", ServerPlayer.class);

            Class<?> patchClass = Class.forName(
                    "yesman.epicfight.world.capabilities.entitypatch.player.PlayerPatch");
            getSkillCapability = patchClass.getMethod("getSkillCapability");

            Class<?> capabilityClass = Class.forName("yesman.epicfight.world.capabilities.skill.CapabilitySkill");
            Class<?> slotInterface = Class.forName("yesman.epicfight.skill.SkillSlot");
            getSkillContainerFor = capabilityClass.getMethod("getSkillContainerFor", slotInterface);

            Class<?> containerClass = Class.forName("yesman.epicfight.skill.SkillContainer");
            Class<?> skillClass = Class.forName("yesman.epicfight.skill.Skill");
            getSkill = containerClass.getMethod("getSkill");
            setSkill = containerClass.getMethod("setSkill", skillClass);

            available = clashSlot != null && clashSkill != null;
            IsekaiLife.LOGGER.info("[{}] 细剑内置「冲击之刃」已就绪（slot={}, skill={}）",
                    IsekaiLife.MOD_ID, clashSlot, clashSkill);
        } catch (Throwable problem) {
            available = false;
            IsekaiLife.LOGGER.warn("[{}] 无法接入「冲击之刃」的槽与技能，细剑内置效果不启用",
                    IsekaiLife.MOD_ID, problem);
        }
    }
}
