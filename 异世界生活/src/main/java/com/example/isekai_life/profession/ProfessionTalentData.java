package com.example.isekai_life.profession;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 副职业天赋的持久化（ForgeData，与 {@link ProfessionData} 同一个容器）。
 *
 * <p>只存「学了哪些 id」。点数、已花费、显示态全部由 {@link TalentRules} 现算——
 * 存推导值就会出现「学了 3 个、点数还剩 2」这种自相矛盾的档。</p>
 *
 * <h2>为什么反查要带职业</h2>
 * 这里存的是<b>裸 id 字符串</b>（没有职业字段）。炼药师与锻造师各有一棵树，
 * 若拿 id 全局反查，{@code mastery} 这种名字会串职业。所以每次读取都先用
 * {@link ProfessionData#profession} 取当前职业，再交给 {@link TalentCatalog#byId(Profession, String)}。
 *
 * <h2>换副职业时天赋一起清空</h2>
 * 天赋是这门手艺的一部分，与熟练度同步清零才算真的「换了职业」。否则
 * 「先把炼药师练满、点满天赋，再转别的职业」会白拿一套永久加成。
 */
public final class ProfessionTalentData {

    public static final String NBT_TALENTS = "isekai:talents";

    private ProfessionTalentData() {
    }

    // ------------------------------------------------------------------
    // 读
    // ------------------------------------------------------------------

    /**
     * 已学节点 id（只收当前职业认得的，脏数据不进规则层）。返回可变副本。
     *
     * <p>跨职业的残留 id 会被自然过滤掉：切职业时已经清空，但如果老档里混进了
     * 别的职业的 id，这里不会把它当成「已学」而白占点数。</p>
     */
    public static Set<String> learned(Player player) {
        Set<String> result = new LinkedHashSet<>();
        Profession profession = ProfessionData.profession(player);
        ListTag list = player.getPersistentData().getList(NBT_TALENTS, Tag.TAG_STRING);
        for (int i = 0; i < list.size(); i++) {
            ProfessionTalent talent = TalentCatalog.byId(profession, list.getString(i));
            if (talent != null) {
                result.add(talent.id());
            }
        }
        return result;
    }

    public static boolean has(Player player, ProfessionTalent talent) {
        return talent != null && learned(player).contains(talent.id());
    }

    /** 当前职业目录（界面/规则共用）。 */
    public static List<ProfessionTalent> catalog(Player player) {
        return TalentCatalog.of(ProfessionData.profession(player));
    }

    public static int availablePoints(Player player) {
        return TalentRules.availablePoints(ProfessionData.level(player),
                catalog(player), learned(player));
    }

    // ------------------------------------------------------------------
    // 写
    // ------------------------------------------------------------------

    /**
     * 学习一个天赋。所有失败路径「不改状态」。
     *
     * @return {@code true} 表示真的写入了
     */
    public static boolean learn(Player player, ProfessionTalent talent) {
        Profession profession = ProfessionData.profession(player);
        if (!profession.isReal() || talent == null) {
            return false;
        }
        // 节点必须属于当前职业的树：客户端可以随便发一个 id 上来
        if (TalentCatalog.byId(profession, talent.id()) == null) {
            return false;
        }
        int level = ProfessionData.level(player);
        Set<String> owned = learned(player);
        List<ProfessionTalent> catalog = catalog(player);
        if (!TalentRules.canLearn(talent, level, catalog, owned).learnable()) {
            return false;
        }
        owned.add(talent.id());
        setLearned(player, owned);
        return true;
    }

    /**
     * 遗忘一个天赋（连同已学的后代）。
     *
     * @return 被遗忘的节点（空表表示没学过/不能遗忘）
     */
    public static List<ProfessionTalent> forget(Player player, ProfessionTalent talent) {
        List<ProfessionTalent> plan = TalentRules.forgetPlan(talent, catalog(player), learned(player));
        if (plan.isEmpty()) {
            return plan;
        }
        Set<String> owned = learned(player);
        for (ProfessionTalent node : plan) {
            owned.remove(node.id());
        }
        setLearned(player, owned);
        return plan;
    }

    /** 换副职业时清空。 */
    public static void clear(Player player) {
        player.getPersistentData().remove(NBT_TALENTS);
    }

    private static void setLearned(Player player, Set<String> ids) {
        ListTag list = new ListTag();
        for (String id : ids) {
            list.add(StringTag.valueOf(id));
        }
        CompoundTag data = player.getPersistentData();
        if (list.isEmpty()) {
            data.remove(NBT_TALENTS);
        } else {
            data.put(NBT_TALENTS, list);
        }
    }

    /** 已学节点的列表副本（调试命令用）。 */
    public static List<String> knownIds(Player player) {
        return new ArrayList<>(learned(player));
    }
}
