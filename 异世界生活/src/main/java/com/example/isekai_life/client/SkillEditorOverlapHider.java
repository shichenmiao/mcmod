package com.example.isekai_life.client;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import com.example.isekai_life.Config;
import com.example.isekai_life.IsekaiLife;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.ModList;

/**
 * 把「整合包里与职业树重叠的现成技能」从 K 键技能编辑器（{@code SkillEditScreen}）里隐藏。
 *
 * <h2>为什么需要</h2>
 * 职业天赋走本模组自己的技能树 + {@code SkillEffects} 效果层，不占 EpicFight 的槽位；
 * 但整合包里已经有别的模组提供了同一批机制（吸血、护盾、低血增益、击杀回复、处决、招架强化、影子位移）。
 * 玩家在 K 界面同时看到「职业树里能点」和「EF 技能书里能学」，会做重复投资，也分不清哪套才是本职业的。
 * 这里把重叠的那批**现成技能**从编辑器列表里摘掉——只摘显示，不注销、不改数值。
 *
 * <h2>清单来源</h2>
 * 2026-11-22 的「整合包技能盘点 × 职业树重叠审查」（254 个技能 × 18 个节点）：
 * <ul>
 *   <li><b>A 档 · 机制级重叠</b>：同一机制，两个都在会破坏数值；</li>
 *   <li><b>B 档 · 主题级重叠</b>：同类玩法，玩家会觉得重复。</li>
 * </ul>
 * 标「武器固有」的技能属于 {@code WEAPON_INNATE} 分类（不可学），K 界面本来就不列它们；
 * 放进清单是为了口径完整——万一将来有模组把它们暴露到可学分类，也会一并隐藏。
 *
 * <h2>为什么走反射</h2>
 * 本模组坚持「零第三方编译期依赖」（见 {@link IsekaiLife} 类注释）。过滤机制由「完美格挡组」
 * （efperfectblock）提供——它已经在 K 界面做了同一套显示层过滤，这里只调它一个公开方法注册清单。
 * 没装「完美格挡组」时整段跳过，只打一行日志，不影响任何战斗逻辑。
 */
public final class SkillEditorOverlapHider {

    /** efperfectblock 里对外提供的注册入口（1.5.2 起）。类名/方法名改动时这里要同步。 */
    private static final String FILTER_CLASS = "com.hm.efperfectblock.client.SkillEditorFilter";
    private static final String FILTER_METHOD = "hideAll";

    /**
     * 要隐藏的技能 id（namespace:path）。
     *
     * <p>⚠ 只加「整合包现有的、与职业树同机制的技能」；本模组自己的 18 个职业节点不在此列
     * （它们在职业树界面，不经过 EF 的技能注册表）。</p>
     */
    private static final String[] HIDDEN = {
            // ---- 武器专属：改成细剑内置效果，不许再当普通技能学 ----
            // efclash_blade:clash_blade 由 RapierClashGrant 在持有 refm:*_rapier 时自动授予，
            // 所以编辑器里不能再列出来，否则玩家会去技能书里重复投资。
            "efclash_blade:clash_blade",

            // ---- A 档：机制级重叠 ----
            "wom:vampirize",                    // 造成伤害 20% 治疗自己 ↔ 血魔之怒（50% 转生命）
            "wom:heart_shield",                 // 20 点护盾 + 静息回复 ↔ 猩红残影（满血溢出转血盾）
            "epicfight_awaken:indestructible",  // 受伤给吸收盾 ↔ 猩红残影

            // ---- B 档：低血增益 ----
            "epicfight:berserker",              // 缺 1% 血 → 攻速/伤害 ↔ 鲜血代偿（残血吸血倍率）
            "wom:adrenaline",                   // <20% 血 +60% 伤害 −40% 受伤 ↔ 鲜血代偿
            "efn:bloodlust",                    // 掉血换增伤（武器固有）
            "wom:true_berserk",                 // 真狂化（武器固有）

            // ---- B 档：击杀回复 ----
            "efn:broadblade",                   // 破锋·浴血（武器固有）
            "epicfight:stamina_pillager",       // 击杀回耐力 ↔ 生命养料（击杀回生命）
            "epicfight:death_harvest",          // 击杀回充能 ↔ 生命养料

            // ---- B 档：处决 ----
            "efn:execution",                    // 猎魂：突进 + 击杀减冷却 ↔ 瞬影杀 / 极限切割
            "epicfight:the_guillotine",         // 断头斧：低血处决（武器固有）↔ 极限切割
            "epicfight:blade_rush",             // 刀锋舞者：叠层处决（武器固有）↔ 极限切割

            // ---- B 档：招架后强化 ----
            "efn:precise_parry",                // 完美招架给增益 ↔ 极限切割（招架升级处决伤害）
            "wom:vengeful_parry",               // 格挡后反射伤害 ↔ 极限切割
            "combat_evolution:shield_counter",  // 格挡成功眩晕 + 回耐力 ↔ 极限切割

            // ---- B 档：影子 / 位移 ----
            "wom:shadow_step",                  // 沉入阴影 + 移动免疫 ↔ 瞬影杀 / 暗影斗篷
            "efn:yamato_step",                  // 瞬身 ↔ 瞬影杀
            "cdmoveset:fatalfalsh",             // 一闪 ↔ 瞬影杀
    };

    private SkillEditorOverlapHider() {
    }

    /**
     * 客户端 setup 阶段调用一次（见 {@code ClientModEvents#onClientSetup}）。
     * 先把字符串解析成 {@link ResourceLocation}（非法 id 单独告警，不整段失败），再交给过滤机制注册。
     */
    public static void register() {
        if (!Config.HIDE_OVERLAPPING_SKILLS.get()) {
            IsekaiLife.LOGGER.info("[{}] 配置关闭：不隐藏技能编辑器里的重叠技能", IsekaiLife.MOD_ID);
            return;
        }

        List<ResourceLocation> ids = new ArrayList<>(HIDDEN.length);

        for (String raw : HIDDEN) {
            ResourceLocation id = ResourceLocation.tryParse(raw);

            if (id == null) {
                // 拼错一个 id 不该拖垮整批：跳过并告警，其余照常注册
                IsekaiLife.LOGGER.warn("[{}] 技能编辑器隐藏清单里有非法 id：{}", IsekaiLife.MOD_ID, raw);
                continue;
            }

            ids.add(id);
        }

        if (!ModList.get().isLoaded("efperfectblock")) {
            // 过滤机制在「完美格挡组」里；没装就只跳过，不影响职业系统本身
            IsekaiLife.LOGGER.info("[{}] 未安装「完美格挡组」，跳过技能编辑器的重叠技能隐藏",
                    IsekaiLife.MOD_ID);
            return;
        }

        try {
            Class<?> filter = Class.forName(FILTER_CLASS);
            Method hideAll = filter.getMethod(FILTER_METHOD, Collection.class);
            Object added = hideAll.invoke(null, ids);
            IsekaiLife.LOGGER.info("[{}] 技能编辑器：已注册 {} 项与职业树重叠的现有技能（新增 {}）",
                    IsekaiLife.MOD_ID, ids.size(), added);
        } catch (Throwable problem) {
            IsekaiLife.LOGGER.warn("[{}] 无法接入「完美格挡组」的技能编辑器过滤，本次不隐藏重叠技能",
                    IsekaiLife.MOD_ID, problem);
        }
    }
}
