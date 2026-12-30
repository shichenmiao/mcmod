package com.example.isekai_sins.curios.sins;

import com.example.isekai_sins.IsekaiSins;

import com.example.isekai_life.curios.GlobalDamagePipelineHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.item.*;
import net.minecraft.world.InteractionResult;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.*;
import net.minecraftforge.eventbus.api.*;
import net.minecraftforge.fml.common.Mod;
import static com.example.isekai_sins.registry.SinItems.*;
import static com.example.isekai_life.curios.sins.CuriosLookup.*;
import static com.example.isekai_life.curios.sins.CuriosLookup.worn;

@Mod.EventBusSubscriber(modid = IsekaiSins.MOD_ID)
public final class NineLivesCatTailHandler {
    private static final int[] CHANCE={0,5,10,20,30,40,55,70,85,100,100};
    private static final String WINDOW="isekai:tail_window";
    public static int chance(int lives) { return CHANCE[Math.max(0,Math.min(10,lives))]; }
    public static int max(ItemStack s) {
        return s.hasTag() && s.getTag().contains("TailMax")?Math.max(8,Math.min(10,s.getTag().getInt("TailMax"))):9;
    }
    public static int lives(ItemStack s) {
        return s.hasTag() && s.getTag().contains("TailLives")?Math.max(0,Math.min(max(s),s.getTag().getInt("TailLives"))):max(s);
    }
    public static boolean protectedNow(ServerPlayer p) {
        return p.getPersistentData().getLong(WINDOW)>p.server.overworld().getGameTime();
    }
    public static void protect(ServerPlayer p,int ticks) {
        var d=p.getPersistentData();
        d.putLong(WINDOW,Math.max(d.getLong(WINDOW),p.server.overworld().getGameTime()+ticks));
    }
    private static ItemStack tail(ServerPlayer p) { return worn(p,NINE_LIVES_CAT_TAIL.get()); }
    public static boolean save(ServerPlayer p) {
        var s=tail(p);
        int n=lives(s);
        if (s.isEmpty() || protectedNow(p) || p.getRandom().nextInt(100)>=chance(n)) return false;
        boolean full=n>=9 && n==max(s);
        int cost=!full && CrownOfPermafrostHandler.wearing(p)?2:1;
        s.getOrCreateTag().putInt("TailLives",Math.max(0,n-cost));
        p.setHealth(p.getMaxHealth()*.30f);
        for (var effect:java.util.List.copyOf(p.getActiveEffects()))
            if (effect.getEffect().getCategory()==MobEffectCategory.HARMFUL) p.removeEffect(effect.getEffect());
        p.clearFire();
        p.fallDistance=0;
        protect(p,36);
        if (full) {
            if (isWearing(p,ENDLESS_HUNGER.get())) EndlessHungerHandler.triggerCatFate(p);
            if (isWearing(p,FURNACE_OF_WRATH.get())) FurnaceOfWrathHandler.triggerCatFate(p);
            if (isWearing(p,GAMBLER_ABYSS.get())) GamblerAbyssHandler.triggerCatFate(p);
            if (CrownOfPermafrostHandler.wearing(p)) CrownOfPermafrostHandler.triggerCatFate(p);
            if (isWearing(p,BEWITCHING_VENOM.get())) BewitchingVenomHandler.triggerCatFate(p);
            if (isWearing(p,TRUE_DELUSION.get())) TrueDelusionHandler.triggerCatFate(p);
        }
        p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.CAT_AMBIENT, SoundSource.PLAYERS, 1.8F, 1.05F);
        p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.CAT_HISS, SoundSource.PLAYERS, 1.4F, 1.0F);
        p.playNotifySound(SoundEvents.CAT_AMBIENT, SoundSource.PLAYERS, 2.0F, 1.05F);
        p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.TOTEM_USE, SoundSource.PLAYERS, 0.35F, 1.3F);
        p.serverLevel().sendParticles(ParticleTypes.TOTEM_OF_UNDYING, p.getX(), p.getY() + 1.0, p.getZ(), 36, 0.5, 0.8, 0.5, 0.25);
        p.serverLevel().sendParticles(ParticleTypes.END_ROD, p.getX(), p.getY() + 1.0, p.getZ(), 20, 0.6, 0.9, 0.6, 0.05);
        p.displayClientMessage(Component.literal("九命归身  "+lives(s)+" / "+max(s)),true);
        return true;
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void reset(LivingDeathEvent e) {
        ServerPlayer p=e.getEntity() instanceof ServerPlayer dead?dead:
                e.getSource().getEntity() instanceof ServerPlayer killer && GlobalDamagePipelineHandler.boss(e.getEntity())?killer:null;
        if (p!=null && !tail(p).isEmpty()) {
            var s=tail(p);
            s.getOrCreateTag().putInt("TailLives",max(s));
        }
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST) public static void food(PlayerInteractEvent.RightClickItem e) {
        var meal=e.getItemStack();
        boolean beef=meal.is(Items.COOKED_BEEF);
        if (!beef && !meal.is(Items.COD) && !meal.is(Items.SALMON) && !meal.is(Items.TROPICAL_FISH) && !meal.is(Items.PUFFERFISH)) return;
        var s=worn(e.getEntity(),NINE_LIVES_CAT_TAIL.get());
        if (s.isEmpty() || (beef?s.hasTag() && s.getTag().getBoolean("TailSteak"):max(s)<=8)) return;
        e.setCanceled(true);
        e.setCancellationResult(InteractionResult.sidedSuccess(e.getLevel().isClientSide));
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        int limit=beef?10:8;
        int remaining=lives(s);
        if (beef) s.getOrCreateTag().putBoolean("TailSteak",true);
        s.getOrCreateTag().putInt("TailMax",limit);
        s.getOrCreateTag().putInt("TailLives",beef?10:Math.min(limit,remaining));
        if (!p.isCreative()) meal.shrink(1);
        var adv=p.server.getAdvancements().getAdvancement(ResourceLocation.tryParse("isekai_sins:"+(beef?"tenth_life":"fish_tax")));
        if (adv!=null) p.getAdvancements().award(adv,"feed");
    }
    @SubscribeEvent public static void tip(ItemTooltipEvent e) {
        var s=e.getItemStack();
        if (!s.is(NINE_LIVES_CAT_TAIL.get())) return;
        int n=lives(s);
        e.getToolTip().add(Component.literal("余命 "+n+"/"+max(s)+" · 免死 "+chance(n)+"%")
                .withStyle(Style.EMPTY.withColor(0xff5348+n*0x000e0c)));
        e.getToolTip().add(Component.literal("§7佩戴于尾部槽位 · 致命伤概率代死，击败首领恢复余命"));
        e.getToolTip().add(Component.literal("猫有九命本身就很不合理。")
                .withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
    }
}
