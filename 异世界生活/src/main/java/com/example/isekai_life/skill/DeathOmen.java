package com.example.isekai_life.skill;

import net.minecraft.world.entity.LivingEntity;

/**
 * 「死兆」的易伤层数：存在目标实体的 ForgeData 上（跟着实体存档，重进世界不丢）。
 *
 * <p>放在目标身上而不是玩家身上：同一个目标可能被多个刺客标记/处决，
 * 层数应该跟着「这只怪」走，而不是跟着某个玩家走。</p>
 */
public final class DeathOmen {

    /** 目标身上的易伤层数。 */
    public static final String NBT_STACKS = "isekai:omen_stacks";

    /** 死兆标记的到期刻（game time）。 */
    public static final String NBT_EXPIRE_TICK = "isekai:omen_expire";

    private DeathOmen() {
    }

    /** 当前生效层数：标记过期、Buff 消失或层数脏数据都会归零并清理 NBT。 */
    public static int stacks(LivingEntity entity) {
        int stored = Math.max(0, entity.getPersistentData().getInt(NBT_STACKS));
        if (stored <= 0) {
            return 0;
        }
        long expire = entity.getPersistentData().getLong(NBT_EXPIRE_TICK);
        long now = entity.level().getGameTime();
        boolean hasBuff = entity.hasEffect(
                com.example.isekai_life.registry.ModEffects.OMEN_VULNERABILITY.get());
        int active = AssassinRules.activeOmenStacks(stored, expire, now, hasBuff);
        if (active <= 0) {
            clear(entity);
            return 0;
        }
        return active;
    }

    public static void setStacks(LivingEntity entity, int stacks) {
        entity.getPersistentData().putInt(NBT_STACKS, Math.max(0, stacks));
    }

    /** 清理目标身上的死兆层数与到期刻，防止标记结束后残留永久易伤。 */
    public static void clear(LivingEntity entity) {
        entity.getPersistentData().remove(NBT_STACKS);
        entity.getPersistentData().remove(NBT_EXPIRE_TICK);
    }

    /** 叠一层并同步标记到期刻（已过期或无 Buff 的旧层数先归零），返回叠完后层数。 */
    public static int addStack(LivingEntity entity, long expireTick) {
        int current = stacks(entity);
        int next = Math.min(AssassinRules.OMEN_MAX_STACKS, current + 1);
        entity.getPersistentData().putInt(NBT_STACKS, next);
        entity.getPersistentData().putLong(NBT_EXPIRE_TICK, expireTick);
        return next;
    }
}
