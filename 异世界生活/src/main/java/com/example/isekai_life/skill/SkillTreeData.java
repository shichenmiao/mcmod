package com.example.isekai_life.skill;

import com.example.isekai_life.Config;
import com.example.isekai_life.data.PlayerData;
import com.example.isekai_life.oath.BloodOath;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 技能树的持久化（存 ForgeData，和 {@link PlayerData} 同一套容器）。
 *
 * <p>存的东西只有两样：<b>已学节点 id 列表</b> + <b>技能点</b>。节点的 cost / 前置 / 互斥全部
 * 从 {@link SkillNode} 现算——不存「能不能学」，那是推导值。存推导值就会分叉，1.0 已经在
 * 「技能是否生效」上守过这条线。</p>
 *
 * <h2>与 1.0 存档的兼容</h2>
 * 1.0 的玩家刻印狂战士之后立刻有「护甲换血」。现在这个效果挂在根节点上，如果直接改判定，
 * 老玩家一升级就会「职业还在、效果没了」——所以首次初始化时做一次迁移：
 * <b>已刻印狂战士且一个技能都没学的玩家，自动补学根节点</b>。<br>
 * 迁移用一次性标记 {@link #NBT_MIGRATED} 保住，不会在玩家主动洗点后又偷偷把根节点塞回去。
 */
public final class SkillTreeData {

    /** 已学节点 id 列表（ListTag of String）。 */
    public static final String NBT_LEARNED = "isekai:skills";
    /** 技能树可用点数（和「血誓点」是两个独立字段，别混）。 */
    public static final String NBT_POINTS = "isekai:tree_points";
    /** 一次性迁移标记：1.0 存档补根技能只做一次。 */
    public static final String NBT_MIGRATED = "isekai:tree_migrated";

    private SkillTreeData() {
    }

    // ------------------------------------------------------------------
    // 读
    // ------------------------------------------------------------------

    /** 已学节点 id。返回可变副本，调用方可以随意改（改完要自己 {@link #setLearned}）。 */
    public static Set<String> learned(Player player) {
        Set<String> result = new LinkedHashSet<>();
        ListTag list = player.getPersistentData().getList(NBT_LEARNED, Tag.TAG_STRING);
        for (int i = 0; i < list.size(); i++) {
            String id = list.getString(i);
            // 只收认得出来的 id：改过名字/删掉的旧节点直接忽略，不让脏数据进规则层
            if (SkillNode.byId(id) != null) {
                result.add(id);
            }
        }
        return result;
    }

    public static boolean has(Player player, SkillNode node) {
        return node != null && learned(player).contains(node.id());
    }

    public static int points(Player player) {
        return player.getPersistentData().getInt(NBT_POINTS);
    }

    // ------------------------------------------------------------------
    // 写
    // ------------------------------------------------------------------

    public static void setLearned(Player player, Set<String> ids) {
        ListTag list = new ListTag();
        if (ids != null) {
            for (String id : ids) {
                if (SkillNode.byId(id) != null) {
                    list.add(StringTag.valueOf(id));
                }
            }
        }
        player.getPersistentData().put(NBT_LEARNED, list);
    }

    public static void setPoints(Player player, int points) {
        player.getPersistentData().putInt(NBT_POINTS, Math.max(0, points));
    }

    /**
     * 学一个节点：写 id + 扣点。<b>不校验规则</b>——校验在 {@link SkillTreeRules#canLearn}，
     * 由服务端 handler 先判定再调它。这样这个类可以在迁移/调试里被直接使用。
     *
     * @return 是否真的改了数据（已学过则返回 false，不扣点）
     */
    public static boolean learn(Player player, SkillNode node) {
        if (node == null || has(player, node)) {
            return false;
        }
        Set<String> ids = learned(player);
        ids.add(node.id());
        setLearned(player, ids);
        setPoints(player, points(player) - node.cost());
        return true;
    }

    /** 调试用：清空已学节点（不退还点数，退款由命令层决定）。 */
    public static void clear(Player player) {
        setLearned(player, new LinkedHashSet<>());
    }

    /**
     * 清空整棵技能树并退还所有已学节点的点数，返回退还的总点数。
     *
     * <p>撤销血誓时调用：一个已经不属于任何职业的技能树没有存在意义，
     * 留着只会白占点数、并让下一个职业的判定读到别家的节点。</p>
     */
    public static int resetTree(Player player) {
        java.util.List<SkillNode> all = new java.util.ArrayList<>();
        for (String id : learned(player)) {
            SkillNode node = SkillNode.byId(id);
            if (node != null) {
                all.add(node);
            }
        }
        return forgetNodes(player, all);
    }

    /**
     * 只保留属于 {@code job} 的节点，其余移除并退还点数，返回退还点数。
     *
     * <p>刻印新血誓时调用。真机上出现过：血誓切成刺客，`isekai:skills` 里还躺着
     * 狂战士的 `unbreakable`——效果不生效（各职业只读自己的节点），但白占 1 点，
     * 玩家会以为「技能点丢了」。这里在换血誓的那一刻把别家的节点作废并退点，
     * 被作废的节点数量与退还点数由调用方提示。</p>
     */
    public static int pruneToJob(Player player, BloodOath job) {
        java.util.List<SkillNode> stale = new java.util.ArrayList<>();
        for (String id : learned(player)) {
            SkillNode node = SkillNode.byId(id);
            if (node != null && node.job() != job) {
                stale.add(node);
            }
        }
        return forgetNodes(player, stale);
    }

    /** 已学集合里不属于 {@code job} 的节点数（给提示文案用，不修改任何数据）。 */
    public static int countForeign(Player player, BloodOath job) {
        int count = 0;
        for (String id : learned(player)) {
            SkillNode node = SkillNode.byId(id);
            if (node != null && node.job() != job) {
                count++;
            }
        }
        return count;
    }

    /**
     * 遗忘一批节点并退还点数。
     *
     * <p>只退还<b>真的从已学集合里移除掉</b>的那些节点的 cost：计划里混进一个没学过的节点时
     * 不会白送点数。返回实际退还的总点数。</p>
     */
    public static int forgetNodes(Player player, java.util.Collection<SkillNode> nodes) {
        if (nodes == null || nodes.isEmpty()) {
            return 0;
        }
        Set<String> ids = learned(player);
        int refund = 0;
        for (SkillNode node : nodes) {
            if (node != null && ids.remove(node.id())) {
                refund += node.cost();
            }
        }
        setLearned(player, ids);
        setPoints(player, points(player) + refund);
        return refund;
    }

    // ------------------------------------------------------------------
    // 初始化与迁移
    // ------------------------------------------------------------------

    /**
     * 幂等地补齐技能树字段。服务端登录、重生、每 tick 都会走到，必须便宜。
     *
     * <p>⚠ 坑：这里<b>不能</b>用 {@code getInt} 的默认值来判断「有没有初始化过」——
     * 技能点花光后就是 0，和「没有这个字段」区分不开，会导致每次登录白送一次点数。
     * 用 {@code contains} 判断。</p>
     */
    public static void ensureDefaults(ServerPlayer player) {
        CompoundTag data = player.getPersistentData();

        if (!data.contains(NBT_POINTS)) {
            data.putInt(NBT_POINTS, Config.STARTING_TREE_POINTS.get());
        }
        if (!data.contains(NBT_MIGRATED)) {
            data.putBoolean(NBT_MIGRATED, true);
            // 1.0 老档：刻印了狂战士却一个技能都没学的玩家，补上根节点（否则效果凭空消失）
            if (PlayerData.getOath(player) == BloodOath.BERSERKER && learned(player).isEmpty()) {
                Set<String> ids = learned(player);
                ids.add(SkillNode.UNBREAKABLE.id());
                setLearned(player, ids);
            }
        }
    }
}
