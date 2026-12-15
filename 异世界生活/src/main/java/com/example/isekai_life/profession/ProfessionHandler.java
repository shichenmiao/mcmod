package com.example.isekai_life.profession;

import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.network.NetworkHandler;
import com.example.isekai_life.network.RequestProfessionPacket;
import com.example.isekai_life.network.RequestTalentPacket;
import com.example.isekai_life.network.SyncProfessionPacket;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 副职业的服务端逻辑：修习 / 取消 / 同步。
 *
 * <h2>为什么「客户端点按钮、服务端定结果」</h2>
 * 与血誓同一套：界面只负责把点击变成一个请求包，能不能修习、熟练度多少全部由这里判定。
 * 客户端改 jar 也刷不出等级——等级是服务端从 NBT 现算，再推回客户端的。
 *
 * <h2>生命周期同步</h2>
 * 登录 / 重生 / 换维度各推一次。跟 {@code BerserkerHandler} 一样挂三个点：
 * 副职业本身不会每 tick 变，没必要做脏标记 + 周期同步。
 */
@Mod.EventBusSubscriber(modid = IsekaiLife.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ProfessionHandler {

    /** 「无操作」，仅用于协议的防御性默认值。 */
    public static final byte ACTION_NONE = RequestProfessionPacket.ACTION_NONE;
    /** 修习当前选中的副职业。 */
    public static final byte ACTION_SIGN = RequestProfessionPacket.ACTION_SIGN;
    /** 取消当前副职业。 */
    public static final byte ACTION_CLEAR = RequestProfessionPacket.ACTION_CLEAR;

    private ProfessionHandler() {
    }

    // ==================================================================
    // 请求处理
    // ==================================================================

    /** 处理客户端请求。所有失败路径「只提示、不改状态」。 */
    public static void handleRequest(ServerPlayer player, byte action, byte professionIndex) {
        ProfessionData.ensureDefaults(player);
        if (action == ACTION_CLEAR) {
            clear(player);
        } else if (action == ACTION_SIGN) {
            sign(player, Profession.byIndex(professionIndex));
        }
        // 无论成功还是被拒，都把最新状态推一次：界面上不会出现「点了没反应」的死状态
        syncNow(player);
    }

    public static boolean sign(ServerPlayer player, Profession target) {
        if (target == null || !target.isAvailable()) {
            player.displayClientMessage(Component.translatable("isekai.message.profession_invalid"), true);
            return false;
        }
        Profession current = ProfessionData.profession(player);
        if (current == target) {
            player.displayClientMessage(Component.translatable("isekai.message.profession_already",
                    current.displayName()), true);
            return false;
        }
        if (current.isReal()) {
            // 一人一条：与血誓一样，不做「同时练两门手艺」
            player.displayClientMessage(Component.translatable("isekai.message.profession_slot_taken",
                    current.displayName()), true);
            return false;
        }
        // 换职业 = 熟练度与天赋一起归零。天赋不清的话，「练满炼药师→转别的职业」会白拿永久加成。
        ProfessionTalentData.clear(player);
        ProfessionData.setProfession(player, target);
        if (target == Profession.RUNESMITH) com.example.isekai_life.enchanting.RunicRecipe.unlock(player,true);
        player.displayClientMessage(Component.translatable("isekai.message.profession_signed",
                target.displayName()), true);
        // 提示文案按职业分：炼药师是「加水点火投料」，锻造师是「去铸造台」。
        // 共用一个键会让另一个职业的玩家照着错的步骤做。
        player.displayClientMessage(Component.translatable(target == Profession.RUNESMITH
                ? "isekai.profession.runesmith.desc" : target == Profession.FORGESMITH
                ? "isekai.message.forgesmith.signed_hint"
                : "isekai.message.profession_signed_hint"), true);
        return true;
    }

    public static boolean clear(ServerPlayer player) {
        Profession current = ProfessionData.profession(player);
        if (!current.isReal()) {
            player.displayClientMessage(Component.translatable("isekai.message.profession_none"), true);
            return false;
        }
        ProfessionTalentData.clear(player);
        ProfessionData.setProfession(player, Profession.NONE);
        if (current == Profession.RUNESMITH) com.example.isekai_life.enchanting.RunicRecipe.unlock(player,false);
        player.displayClientMessage(Component.translatable("isekai.message.profession_cleared",
                current.displayName()), true);
        return true;
    }

    // ==================================================================
    // 同步
    // ==================================================================

    public static void syncNow(ServerPlayer player) {
        Profession profession = ProfessionData.profession(player);
        int level = ProfessionData.level(player);
        NetworkHandler.sendToPlayer(player, new SyncProfessionPacket(
                (byte) profession.ordinal(),
                ProfessionData.xp(player),
                level,
                ProfessionRules.levelFloorXp(profession, level),
                ProfessionRules.levelCeilXp(profession, level),
                ProfessionTalentData.availablePoints(player),
                new java.util.ArrayList<>(ProfessionTalentData.learned(player))));
    }

    // ==================================================================
    // 熟练度入口（各职业自己的采集点调这里）
    // ==================================================================

    /**
     * 给锻造师加熟练度。铸造台 / 后续的强化台都从这里进。
     *
     * <p>非锻造师调用直接返回 0：采集点（mixin）不判断职业，判断只在这里做一次，
     * 免得每个采集点各自写一遍「如果玩家是锻造师」。</p>
     *
     * @return 提升了几级（0 = 没升级）
     */
    public static int grantForgesmithXp(ServerPlayer player, int gain) {
        if (gain <= 0 || !ProfessionData.has(player, Profession.FORGESMITH)) {
            return 0;
        }
        int levels = ProfessionData.addXp(player, gain);
        if (levels > 0) {
            int level = ProfessionData.level(player);
            // 锻造师的升级收益是「印记上限」，和炼药师的「产量」不是同一个概念，
            // 所以用单独的提示键，别硬套炼药师那条带瓶数的文案。
            player.displayClientMessage(Component.translatable("isekai.message.forgesmith.level_up",
                    level, ForgesmithRules.markLevelCap(level)), false);
        }
        syncNow(player);
        return levels;
    }

    // ==================================================================
    // 天赋（副职业的「技能树」）
    // ==================================================================

    /**
     * 处理天赋学习 / 遗忘请求。
     *
     * <p>所有判定都走 {@link TalentRules}，与客户端按钮用的是同一份规则；
     * 服务端仍然自己重算一次——客户端改 jar 刷不出天赋点。</p>
     *
     * <p>节点按<b>当前职业</b>的目录反查：客户端发一个别的职业的 id 上来也只会得到
     * 「未知节点」，不会跨树学。</p>
     */
    public static void handleTalentRequest(ServerPlayer player, byte action, String talentId) {
        ProfessionData.ensureDefaults(player);
        Profession profession = ProfessionData.profession(player);
        if (!profession.isReal()) {
            player.displayClientMessage(Component.translatable("isekai.message.talent_need_profession"), true);
            syncNow(player);
            return;
        }
        ProfessionTalent talent = TalentCatalog.byId(profession, talentId);
        if (talent == null) {
            player.displayClientMessage(Component.translatable("isekai.message.talent_unknown"), true);
            syncNow(player);
            return;
        }
        Component talentName = Component.translatable(talent.nameKey());

        if (action == RequestTalentPacket.ACTION_FORGET) {
            java.util.List<ProfessionTalent> plan = ProfessionTalentData.forget(player, talent);
            if (plan.isEmpty()) {
                player.displayClientMessage(Component.translatable("isekai.message.talent_not_learned",
                        talentName), true);
            } else {
                int refund = TalentRules.refund(plan);
                player.displayClientMessage(Component.translatable("isekai.message.talent_forgotten",
                        talentName, plan.size(), refund), true);
            }
        } else {
            int level = ProfessionData.level(player);
            TalentRules.Check check = TalentRules.canLearn(
                    talent, level, TalentCatalog.of(profession), ProfessionTalentData.learned(player));
            if (!ProfessionTalentData.learn(player, talent)) {
                player.displayClientMessage(Component.translatable(check.reasonKey() == null
                        ? "isekai.message.talent_cannot" : check.reasonKey(),
                        talentName), true);
            } else {
                player.displayClientMessage(Component.translatable("isekai.message.talent_learned",
                        talentName), true);
            }
        }
        syncNow(player);
    }

    // ==================================================================
    // 生命周期
    // ==================================================================

    @SubscribeEvent
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !player.level().isClientSide) {
            ProfessionData.ensureDefaults(player);
            syncNow(player);
        }
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !player.level().isClientSide) {
            ProfessionData.ensureDefaults(player);
            syncNow(player);
        }
    }

    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !player.level().isClientSide) {
            // 换维度会换一个 ServerPlayer 实例，客户端那份缓存得重新推一遍
            syncNow(player);
        }
    }
}
