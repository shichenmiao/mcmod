package com.hm.tachiaddon.compat;

import com.hm.tachiaddon.Tachiaddon;
import com.hm.tachiaddon.gameasset.TachiComboSkill;
import net.corruptdog.cdm.world.CDWeaponCapabilityPresets;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import yesman.epicfight.api.forgeevent.WeaponCapabilityPresetRegistryEvent;
import yesman.epicfight.world.capabilities.item.CapabilityItem;
import yesman.epicfight.world.capabilities.item.WeaponCapability;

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
    }
}
