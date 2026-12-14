package com.example.isekai_life.skill;

import com.example.isekai_life.guild.companion.CompanionEntity;
import com.example.isekai_life.guild.party.GuildPartyService;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.server.level.ServerLevel;
import java.util.UUID;

/** 统一处理实体归属和技能的友军判定。 */
public final class TeamRules {

    public static boolean isAlliedCompanion(Entity attacker,Entity target) {
        if (!(target instanceof CompanionEntity ally) || attacker==null) return false;
        UUID owner=ally.contractOwner();
        if(owner==null)return false;
        if(attacker instanceof Projectile projectile && projectile.getOwner()!=null)attacker=projectile.getOwner();
        UUID id=attacker instanceof CompanionEntity companion ? companion.contractOwner()
            : attacker instanceof OwnableEntity pet ? pet.getOwnerUUID() : attacker.getUUID();
        return owner.equals(id) || id!=null && target.level() instanceof ServerLevel level
            && GuildPartyService.sameParty(level,owner,id);
    }

    public static boolean friendlyDamage(DamageSource source,Entity target){
        return isAlliedCompanion(source.getEntity(),target)||isAlliedCompanion(source.getDirectEntity(),target);
    }

    private TeamRules() {
    }

    /**
     * 这个目标算不算「自己人」。
     *
     * @param isSelf        就是玩家本人
     * @param sameTeam      与玩家在同一个计分板队伍 / 同一阵营
     * @param ownedByPlayer 玩家的宠物 / 召唤物（{@code getOwner()} 指向该玩家）
     * @param isFriendlyNpc 整合包提供的友方 NPC（村民类的功能性 NPC 不算，见调用点）
     */
    public static boolean isFriendly(boolean isSelf, boolean sameTeam, boolean ownedByPlayer,
                                     boolean isFriendlyNpc) {
        // 四个条件取并集：任意一条成立就是友军。分开写而不是塞进一个表达式，
        // 是为了让调用点与断言都能一眼看出「哪一条生效」。
        return isSelf || sameTeam || ownedByPlayer || isFriendlyNpc;
    }

    /**
     * 敌对渠道能不能作用到这个目标：<b>友军一律不行</b>（含自己）。
     *
     * <p>注意参数语义与 {@link #isFriendly} 完全一致，只是判定取反——保持同一组入参，
     * 才不会出现「A 处认为同队、B 处认为不同队」的口径漂移。</p>
     */
    public static boolean canAffectAsEnemy(boolean isSelf, boolean sameTeam, boolean ownedByPlayer,
                                           boolean isFriendlyNpc) {
        return !isFriendly(isSelf, sameTeam, ownedByPlayer, isFriendlyNpc);
    }

    /**
     * 友方渠道能不能作用到这个目标：<b>友军全部可以，自己也可以</b>（自我治疗 / 自我增益）。
     *
     * <p>与 {@link #canAffectAsEnemy} 不是简单的「一个取反、一个不取反」：
     * 敌对渠道把自己排除掉，友方渠道把自己包含进来。这正是「自己」必须单独分支的原因。</p>
     */
    public static boolean canAffectAsAlly(boolean isSelf, boolean sameTeam, boolean ownedByPlayer,
                                          boolean isFriendlyNpc) {
        return isFriendly(isSelf, sameTeam, ownedByPlayer, isFriendlyNpc);
    }
}
