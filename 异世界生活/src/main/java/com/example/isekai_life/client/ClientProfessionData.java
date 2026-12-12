package com.example.isekai_life.client;

import com.example.isekai_life.profession.TalentCatalog;
import com.example.isekai_life.profession.TalentRules;
import com.example.isekai_life.profession.Profession;
import com.example.isekai_life.profession.ProfessionTalent;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 客户端缓存：当前副职业与熟练度进度。
 *
 * <p>只存服务端推过来的值，<b>不在这里套一遍经验曲线</b>。原因见
 * {@code SyncProfessionPacket} 的类注释：曲线会调，两边各算一遍必然分叉。</p>
 */
public final class ClientProfessionData {

    private static Profession profession = Profession.NONE;
    private static int xp;
    private static int level = 1;
    private static int floorXp;
    private static int ceilXp;
    private static int talentPoints;
    private static final Set<String> talents = new LinkedHashSet<>();

    private ClientProfessionData() {
    }

    /** 由 {@code SyncProfessionPacket} 调用。 */
    public static void apply(Profession newProfession, int newXp, int newLevel, int newFloor, int newCeil,
                             int newTalentPoints, List<String> newTalents) {
        profession = newProfession == null ? Profession.NONE : newProfession;
        xp = Math.max(0, newXp);
        level = Math.max(1, newLevel);
        floorXp = Math.max(0, newFloor);
        ceilXp = Math.max(floorXp, newCeil);
        talentPoints = Math.max(0, newTalentPoints);
        talents.clear();
        if (newTalents != null) {
            talents.addAll(newTalents);
        }
    }

    /** 断开连接时清空，免得在主菜单/别的存档里看到上一个存档的等级。 */
    public static void reset() {
        profession = Profession.NONE;
        xp = 0;
        level = 1;
        floorXp = 0;
        ceilXp = 0;
        talentPoints = 0;
        talents.clear();
    }

    public static Profession getProfession() {
        return profession;
    }

    public static int getXp() {
        return xp;
    }

    public static int getLevel() {
        return level;
    }

    public static int getFloorXp() {
        return floorXp;
    }

    public static int getCeilXp() {
        return ceilXp;
    }

    /** 当前等级内的进度（0..1）。满级时返回 1，界面画满条。 */
    public static float progress() {
        int span = ceilXp - floorXp;
        if (span <= 0) {
            return 1.0F;
        }
        return Math.max(0.0F, Math.min(1.0F, (xp - floorXp) / (float) span));
    }

    public static int getTalentPoints() {
        return talentPoints;
    }

    /** 已学天赋 id 的快照（界面只读）。 */
    public static Set<String> getTalents() {
        return new LinkedHashSet<>(talents);
    }

    public static boolean hasTalent(String id) {
        return id != null && talents.contains(id);
    }

    /**
     * 客户端预估的「学这个还差多少点」。
     *
     * <p>只用于按钮置灰与提示文案；真正的判定在服务端。这里的等级/已学/点数全部来自服务端推送，
     * 客户端不自己推进等级。</p>
     */
    public static boolean canLearnTalent(ProfessionTalent talent) {
        return TalentRules.canLearn(talent, level, TalentCatalog.of(profession), talents).learnable();
    }

    /** 是否已经修习了某个副职业。 */
    public static boolean has(Profession target) {
        return target != null && target.isReal() && profession == target;
    }
}
