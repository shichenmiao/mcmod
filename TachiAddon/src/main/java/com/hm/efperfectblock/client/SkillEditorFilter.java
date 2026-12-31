package com.hm.efperfectblock.client;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import com.hm.efperfectblock.PerfectBlockMod;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import yesman.epicfight.client.gui.screen.SkillEditScreen;
import yesman.epicfight.skill.Skill;

/**
 * K 键「技能编辑器」（{@link SkillEditScreen}）的显示层过滤。
 *
 * <h2>为什么要过滤</h2>
 * K 界面右侧的技能列表直接来自技能注册表，按「槽分类」筛选：
 * <ul>
 *   <li>创造模式：{@code SkillManager#getSkills(skill -> skill.getCategory() == 槽.category())}；</li>
 *   <li>生存模式：{@code CapabilitySkill#listAcquiredSkills()} 再按分类过滤。</li>
 * </ul>
 * 想让它不显示，只能在这条「注册表 → 列表」的路上摘掉它（见 {@code mixin/client} 下两个 Mixin）。
 *
 * <h2>边界（本类只做显示层）</h2>
 * <ul>
 *   <li>不注销技能、不改 {@code SkillContainer}，技能本体与数值/触发逻辑原样保留；</li>
 *   <li>只在 {@link SkillEditScreen} 打开时生效，技能书界面（{@code SkillBookScreen}）、
 *       技能树（epicskills）等其它界面完全不受影响；</li>
 *   <li>不改存档中的任何 NBT，老存档读进来是什么就是什么。</li>
 * </ul>
 *
 * <h2>谁能往里加</h2>
 * <ul>
 *   <li>本模组自己：{@code wom:counter_attack}（1.5.0 起完美格挡已内置这套反击表现）；</li>
 *   <li>其它模组：调用 {@link #hide(ResourceLocation)} / {@link #hideAll(Collection)} 注册。
 *       典型用法是职业系统把「和职业树重叠的现成技能」藏掉，避免玩家重复投资。
 *       注册是客户端行为，必须在客户端 setup 阶段完成（服务端没有这个界面）。</li>
 * </ul>
 */
public final class SkillEditorFilter {
    /**
     * 只在 K 界面里隐藏的技能。
     * <p>{@code wom:counter_attack}（WOM「反击」）：1.5.0 起完美格挡已经内置了这套反击表现，
     * 技能树节点也在数据包里删掉了，编辑器里再列一条只会让玩家以为还要自己点。</p>
     * <p>用 {@link LinkedHashSet} 而不是 {@code Set.of}：1.5.2 起允许其它模组运行时注册。</p>
     */
    private static final Set<ResourceLocation> HIDDEN_IN_SKILL_EDITOR = new LinkedHashSet<>();

    static {
        HIDDEN_IN_SKILL_EDITOR.add(new ResourceLocation("wom", "counter_attack"));
    }

    /** 只往日志里打一次「已隐藏」，避免每次开界面刷屏；同时也是验收时的证据行。 */
    private static final AtomicBoolean LOGGED = new AtomicBoolean(false);

    private SkillEditorFilter() {
    }

    /**
     * 注册一项「只在 K 界面隐藏」的技能。重复注册同一 id 不会产生额外影响。
     *
     * <p>⚠ 必须在客户端主线程（FMLClientSetupEvent 的 {@code enqueueWork} 里）调用；
     * 集合本身不做并发保护，靠调用时机保证安全。</p>
     */
    public static void hide(ResourceLocation id) {
        if (id != null) {
            HIDDEN_IN_SKILL_EDITOR.add(id);
        }
    }

    /** 批量注册，返回真正新增的条数（用于日志与验收）。 */
    public static int hideAll(Collection<ResourceLocation> ids) {
        if (ids == null || ids.isEmpty()) {
            return 0;
        }

        int added = 0;

        for (ResourceLocation id : ids) {
            if (id != null && HIDDEN_IN_SKILL_EDITOR.add(id)) {
                added++;
            }
        }

        return added;
    }

    /** 当前隐藏清单的条数（调试/日志用）。 */
    public static int hiddenCount() {
        return HIDDEN_IN_SKILL_EDITOR.size();
    }

    /**
     * 当前是不是正停在技能编辑器上。
     * <p>两个注入点都可能是别的界面在调（技能书、技能同步），必须靠这个判断把影响面锁死在 K 界面。</p>
     */
    public static boolean isSkillEditorOpen() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft != null && minecraft.screen instanceof SkillEditScreen;
    }

    /** 该技能是否应从 K 界面的列表里隐藏。{@code null} 或未注册（registryName 为空）的实例一律不隐藏。 */
    public static boolean isHidden(Skill skill) {
        if (skill == null) {
            return false;
        }

        ResourceLocation id = skill.getRegistryName();

        if (id == null || !HIDDEN_IN_SKILL_EDITOR.contains(id)) {
            return false;
        }

        if (LOGGED.compareAndSet(false, true)) {
            // 只报第一条 + 当前清单总条数：既证明过滤真的命中，又不会在每次开界面时刷屏
            PerfectBlockMod.LOGGER.info(
                    "[{}] skill editor: '{}' is hidden from the list (hidden entries: {})",
                    PerfectBlockMod.MOD_ID, id, HIDDEN_IN_SKILL_EDITOR.size());
        }

        return true;
    }
}
