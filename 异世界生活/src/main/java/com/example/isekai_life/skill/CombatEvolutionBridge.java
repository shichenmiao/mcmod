package com.example.isekai_life.skill;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Method;

/** CE 为可选依赖。只有明确不支持的目标才允许本地致命演出。 */
public final class CombatEvolutionBridge {
    private static final Logger LOGGER = LoggerFactory.getLogger("isekai_life/combatevolution");
    private static final String ROOT = "net.shelmarow.combat_evolution.execution.";
    private static final String EF = "yesman.epicfight.world.capabilities.";

    private CombatEvolutionBridge() {}

    // 正值为本次实际选中动画的持续刻数，拒绝和不支持必须区分。
    static final int UNSUPPORTED = -1;
    static final int REJECTED = 0;

    private record Api(Class<?> patch, Method getPatch, Method supported, Method select,
                       Object dagger, Method duration, Method force, Method active) {}

    private static final Api API = resolve();

    private static Api resolve() {
        try {
            Class<?> handler = Class.forName(ROOT + "ExecutionHandler");
            Class<?> manager = Class.forName(ROOT + "ExecutionTypeManager");
            Class<?> type = Class.forName(ROOT + "ExecutionTypeManager$Type");
            Class<?> patch = Class.forName(EF + "entitypatch.LivingEntityPatch");
            return new Api(patch, Class.forName(EF + "EpicFightCapabilities").getMethod(
                    "getEntityPatch", net.minecraft.world.entity.Entity.class, Class.class),
                    handler.getMethod("isTargetSupported", patch, patch),
                    manager.getMethod("getAssassinationType", patch, patch),
                    manager.getField("ASSASSINATION_DAGGER_TYPE").get(null),
                    type.getMethod("totalTick"),
                    handler.getMethod("entityForceExecute", LivingEntity.class, LivingEntity.class,
                            boolean.class, type),
                    handler.getMethod("isExecutingTarget", LivingEntity.class, LivingEntity.class));
        } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
            LOGGER.warn("CE 背刺接口不可用：{}", error.toString());
            return null;
        }
    }

    static boolean executing(ServerPlayer player, LivingEntity target) {
        if (API == null) return false;
        try {
            return Boolean.TRUE.equals(API.active.invoke(null, player, target));
        } catch (ReflectiveOperationException | RuntimeException error) {
            LOGGER.warn("无法读取 CE 处决状态", error);
            return true; // 交给超时释放
        }
    }

    static int forceExecute(ServerPlayer player, LivingEntity target) {
        if (AssassinHandler.isExecutionBoss(target)) return REJECTED;
        if (API == null) {
            return net.minecraftforge.fml.ModList.get().isLoaded("combat_evolution") ? REJECTED : UNSUPPORTED;
        }
        try {
            Object attacker = API.getPatch.invoke(null, player, API.patch);
            Object victim = API.getPatch.invoke(null, target, API.patch);
            if (attacker == null || executing(player, target)) return REJECTED;
            if (victim == null || !Boolean.TRUE.equals(API.supported.invoke(null, attacker, victim))) {
                return UNSUPPORTED;
            }
            Object type = API.select.invoke(null, attacker, victim);
            if (type == null) type = API.dagger;
            int ticks = (int) API.duration.invoke(type);
            if (ticks <= 0) return REJECTED;
            return Boolean.TRUE.equals(API.force.invoke(null, player, target, false, type))
                    ? ticks : REJECTED;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            LOGGER.warn("CE 背刺未启动", error);
            return REJECTED;
        }
    }
}
