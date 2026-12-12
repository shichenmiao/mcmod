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

    private DeathOmen() {
    }

    /** 当前层数（负数脏数据按 0 处理）。 */
    public static int stacks(LivingEntity entity) {
        return Math.max(0, entity.getPersistentData().getInt(NBT_STACKS));
    }

    public static void setStacks(LivingEntity entity, int stacks) {
        entity.getPersistentData().putInt(NBT_STACKS, Math.max(0, stacks));
    }

    /** 叠一层（不超过上限），返回叠完后层数。 */
    public static int addStack(LivingEntity entity) {
        int next = Math.min(AssassinRules.OMEN_MAX_STACKS, stacks(entity) + 1);
        setStacks(entity, next);
        return next;
    }
}
