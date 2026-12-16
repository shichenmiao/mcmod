package com.example.isekai_life.brewing;

import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.curios.sins.CuriosLookup;
import com.example.isekai_life.profession.AlchemistTalentRules;
import com.example.isekai_life.profession.Profession;
import com.example.isekai_life.profession.ProfessionData;
import com.example.isekai_life.profession.ProfessionTalentData;
import com.example.isekai_life.registry.ModItems;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Set;

/**
 * 服务端启动完成时先把投料表建好。
 *
 * <p>建表要向 Forge 的酿造注册表发几千次查询（整合包里模组配方可能上百条），
 * 放在「第一次右键炼药锅」那一下会卡在主线程上一个可感知的停顿。
 * 挪到启动完成时做，代价藏进读条之后——那里多几十毫秒没人看得出来。</p>
 *
 * <p>只在服务端总线（FORGE）上监听：投料判定本来就全在服务端，
 * 客户端不需要这张表（网络包里只带结果，不带配方）。</p>
 */
@Mod.EventBusSubscriber(modid = IsekaiLife.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class BrewingEvents {

    private BrewingEvents() {
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        // 幂等：这里建过之后，第一次投料时 ensureBuilt 直接返回
        BrewingCatalog.ensureBuilt();
    }

    /**
     * 喝药起手：缩短使用时长。
     *
     * <p>疾饮调配（+25%）与药水袋（+20%）叠加，按比例缩短；最短 4 tick，
     * 避免高加成时药水变成瞬发。只在服务端改，客户端由同步收尾。</p>
     */
    @SubscribeEvent
    public static void onItemUseStart(LivingEntityUseItemEvent.Start event) {
        if (!(event.getEntity() instanceof Player player) || player.level().isClientSide) {
            return;
        }
        ItemStack stack = event.getItem();
        if (stack.isEmpty() || stack.getUseAnimation() != UseAnim.DRINK) {
            return;
        }
        Set<String> talents = ProfessionTalentData.learned(player);
        double bonus = AlchemistTalentRules.drinkSpeedBonus(talents);
        if (CuriosLookup.isWearing(player, ModItems.POTION_POUCH.get())) {
            bonus += 0.20D;
        }
        if (bonus <= 0.0D) {
            return;
        }
        int original = event.getDuration();
        if (original <= 4) {
            return;
        }
        int shortened = Math.max(4, (int) Math.round(original / (1.0D + bonus)));
        event.setDuration(shortened);
    }

    /**
     * 喝药完成：药理升华让本次药水中的正面效果等级 +1（上限 amplifier &lt;= 3）。
     *
     * <p>原版在 finishUsingItem 里已经先施加了原等级效果；这里补一次更高等级，
     * {@code addEffect} 会用更高等级覆盖，相当于整瓶强化。</p>
     */
    @SubscribeEvent
    public static void onItemUseFinish(LivingEntityUseItemEvent.Finish event) {
        if (!(event.getEntity() instanceof Player player) || player.level().isClientSide) {
            return;
        }
        if (ProfessionData.profession(player) != Profession.ALCHEMIST) {
            return;
        }
        Set<String> talents = ProfessionTalentData.learned(player);
        if (AlchemistTalentRules.positiveAmplifierBonus(talents) <= 0) {
            return;
        }
        ItemStack stack = event.getItem();
        if (stack.isEmpty() || stack.getUseAnimation() != UseAnim.DRINK) {
            return;
        }
        for (MobEffectInstance effect : PotionUtils.getMobEffects(stack)) {
            if (effect == null || effect.getEffect() == null || !effect.getEffect().isBeneficial()) {
                continue;
            }
            int amplifier = effect.getAmplifier();
            if (amplifier >= 3) {
                // 封顶：IV 级不再往上叠，避免无限溢出
                continue;
            }
            int boosted = amplifier + Math.max(1, AlchemistTalentRules.positiveAmplifierBonus(talents));
            boosted = Math.min(3, boosted);
            if (boosted <= amplifier) {
                continue;
            }
            player.addEffect(new MobEffectInstance(effect.getEffect(), effect.getDuration(), boosted,
                    effect.isAmbient(), effect.isVisible(), effect.showIcon()));
        }
    }

    /** 近战命中（重击判定用原版下坠+离地）时触发主手武器上的刃油。 */
    @SubscribeEvent
    public static void onLivingHurt(LivingHurtEvent event) {
        if (!(event.getSource().getEntity() instanceof Player player) || player.level().isClientSide) {
            return;
        }
        ItemStack weapon = player.getMainHandItem();
        if (!BladeOilHelper.hasOil(weapon)) {
            return;
        }
        boolean isCrit = player.fallDistance > 0.0F && !player.onGround();
        BladeOilHelper.onWeaponHit(player, event.getEntity(), weapon, isCrit);
    }

    /** 物品 Tooltip：渲染武器上的刃油层数与剩余次数。 */
    @SubscribeEvent
    public static void onItemTooltip(ItemTooltipEvent event) {
        BladeOilHelper.appendTooltip(event.getItemStack(), event.getToolTip());
    }
}
