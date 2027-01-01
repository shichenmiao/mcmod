package com.hm.tachiaddon.compat;

import com.hm.tachiaddon.Tachiaddon;
import com.hm.tachiaddon.gameasset.TachiComboSkill;
import net.corruptdog.cdm.world.CDWeaponCapabilityPresets;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import yesman.epicfight.api.data.reloader.SkillManager;
import yesman.epicfight.api.forgeevent.WeaponCapabilityPresetRegistryEvent;
import yesman.epicfight.skill.Skill;
import yesman.epicfight.world.capabilities.item.CapabilityItem;
import yesman.epicfight.world.capabilities.item.WeaponCapability;
import yesman.epicfight.world.capabilities.item.WeaponCapabilityPresets;

import java.util.Map;
import java.util.function.Function;

/**
 * 武器能力：复用 cdmoveset 的 S_TACHI 预设，只把固有技换成自己的连招技能。
 *
 * <p>这样连招（longsword_twohand_auto_1..4 / dash / airslash）、guard、collider、
 * living motion 全部沿用原版强化太刀，一个字段都不用重抄；只有 innate 被替换成
 * {@link TachiComboSkill#TACHI_COMBO}，从而腾出 WEAPON_INNATE 槽给无坚不摧的连招树。</p>
 */
@Mod.EventBusSubscriber(modid = Tachiaddon.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class TachiWeaponCapabilities {

    private TachiWeaponCapabilities() {
    }

    @SubscribeEvent
    public static void onRegisterPresets(WeaponCapabilityPresetRegistryEvent event) {
        // 原样复用 cdmoveset 的 S_TACHI
        event.getTypeEntry().put(Tachiaddon.rl("s_tachi"), CDWeaponCapabilityPresets.S_TACHI);

        // 复制一份，只替换 innate（WEAPON_INNATE 槽改由连招树接管）
        event.getTypeEntry().put(Tachiaddon.rl("s_tachi_combo"), item -> {
            CapabilityItem.Builder base = CDWeaponCapabilityPresets.S_TACHI.apply(item);
            if (base instanceof WeaponCapability.Builder weaponBuilder) {
                weaponBuilder.innateSkill(CapabilityItem.Styles.TWO_HAND, stack -> TachiComboSkill.TACHI_COMBO);
            }
            return base;
        });

        // 融合镰刀「蚀月死镰」：继承 EpicFight Nightfall 赤月（efn:scythe）普攻5连/冲刺/跳劈/待机/奔跑，
        // 并将 WEAPON_INNATE 槽替换为 EpicFight-Extra 的 ScytheSkill（60能量条 + 抓取/斩首/吸血派生）。
        final Map<ResourceLocation, Function<Item, CapabilityItem.Builder>> entries = event.getTypeEntry();
        entries.put(Tachiaddon.rl("eclipse_scythe"), item -> {
            Function<Item, CapabilityItem.Builder> efnScythe =
                    entries.get(new ResourceLocation("efn", "scythe"));
            CapabilityItem.Builder base = efnScythe != null
                    ? efnScythe.apply(item)
                    : WeaponCapabilityPresets.LONGSWORD.apply(item);
            if (base instanceof WeaponCapability.Builder weaponBuilder) {
                Skill scytheSkill = SkillManager.getSkill("epicfightx:scythe_skill");
                if (scytheSkill != null) {
                    weaponBuilder.innateSkill(CapabilityItem.Styles.TWO_HAND, stack -> scytheSkill);
                    weaponBuilder.innateSkill(CapabilityItem.Styles.OCHS, stack -> scytheSkill);
                    weaponBuilder.innateSkill(CapabilityItem.Styles.ONE_HAND, stack -> scytheSkill);
                    weaponBuilder.innateSkill(CapabilityItem.Styles.SHEATH, stack -> scytheSkill);
                } else {
                    Tachiaddon.LOGGER.warn("[tachiaddon] epicfightx:scythe_skill not found; eclipse_scythe keeps fallback innate");
                }
            }
            return base;
        });
    }
}
