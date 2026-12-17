package com.example.isekai_life.enchanting;

import com.example.isekai_life.compat.RapierClashGuard;
import com.example.isekai_life.item.*;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.event.ItemAttributeModifierEvent;
import net.minecraftforge.event.GrindstoneEvent;
import net.minecraftforge.event.entity.living.*;
import net.minecraftforge.event.entity.player.*;
import net.minecraftforge.eventbus.api.*;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.NetworkHooks;
import static com.example.isekai_life.enchanting.WeaponAffixHelper.*;
import static com.example.isekai_life.enchanting.AffixCatalog.*;

@Mod.EventBusSubscriber(modid="isekai_life")
public final class RunicEvents {
    @SubscribeEvent public static void interact(PlayerInteractEvent.RightClickBlock e) {
        var state = e.getLevel().getBlockState(e.getPos());
        boolean table = state.is(Blocks.ENCHANTING_TABLE);
        if (!table && !(state.is(Blocks.LECTERN) && e.getEntity().getMainHandItem().getItem() instanceof ItemInscriptionTome)) return;
        e.setCanceled(true);
        e.setCancellationResult(InteractionResult.sidedSuccess(e.getLevel().isClientSide));
        if (e.getHand()!=InteractionHand.MAIN_HAND || !(e.getEntity() instanceof ServerPlayer p) || p.isSpectator()) return;
        if (!table) {
            if (((ItemInscriptionTome)e.getEntity().getMainHandItem().getItem()).legacy) {
                p.displayClientMessage(Component.literal("旧版手札请先在空中右键无损转换"), true);
                return;
            }
            NetworkHooks.openScreen(p,new SimpleMenuProvider((id,inv,user) ->
                    new RunicResearchMenu(id,inv,e.getPos()),Component.literal("铭文研究台")),e.getPos());
            if (p.containerMenu instanceof RunicResearchMenu m && RunicResearchMenu.modern(p.getMainHandItem()))
                m.getSlot(0).set(p.getInventory().removeItemNoUpdate(p.getInventory().selected));
        }
        else NetworkHooks.openScreen(p, new SimpleMenuProvider(
                (id,inv,user) -> new RunicEnchantMenu(id,inv,e.getPos()), Component.literal("灵质铭刻")), e.getPos());
    }

    @SubscribeEvent public static void tooltip(ItemTooltipEvent e) {
        var s = e.getItemStack();
        var lines = e.getToolTip();
        String hint=s.getItem() instanceof ItemGuildBlade?"blade":s.getItem() instanceof ItemGuildCharm?"charm":
                s.is(com.example.isekai_life.registry.ModItems.RARE_CATALYST.get())?"catalyst":null;
        if (hint!=null) lines.add(Component.translatable("isekai.guild."+hint+".desc").copy().withStyle(net.minecraft.ChatFormatting.AQUA));
        boolean tome = s.getItem() instanceof ItemInscriptionTome;
        var pool = free(s);
        if (tome) {
            if (((ItemInscriptionTome)s.getItem()).legacy) lines.add(Component.literal("§e旧版手札 · 空中右键无损转换"));
            lines.add(Component.literal("§6铭文 "+pool.size()+"/"+capacity(s)+" · 手持右击讲台研究"));
        } else if (s.getItem() instanceof ItemRuneGem && pool.isEmpty()) lines.add(Component.literal("§7空白 · 在附魔台挖掘"));
        for (var a : pool) {
            int max = AffixRegistry.maxLevel(a.affixId());
            String progress = (max <= 0 || a.level() >= max) ? "已满级" : Math.round(a.researchProgress())+"%";
            lines.add(Component.literal("§b◇ ").append(a.label()).append(tome ? " · "+progress : ""));
            lines.add(a.details().copy().withStyle(net.minecraft.ChatFormatting.GRAY));
        }
        int holes=gemSlots(s);
        for (int i=0;i<holes;i++) {
            var a=read(gem(s,i));
            lines.add(a==null ? Component.literal("§7◇ 空宝石孔 "+(i+1)) : Component.literal("§d◆ ").append(a.label()));
            if (a!=null) lines.add(a.description().copy().withStyle(net.minecraft.ChatFormatting.GRAY));
        }
        if (s.getTagElement(SLOTS)==null) return;
        var parts = parts(s);
        for (int i=0; i<parts.size(); i++) {
            var slot = socket(s,i);
            var a = read(slot);
            if (a!=null) lines.add(Component.literal(slot.getBoolean("gem") ? "§d◆ " : "§a✦ ")
                    .append(Component.translatable("isekai.part."+parts.get(i))).append(" · ").append(a.label()));
            if (a!=null) lines.add(a.details().copy().withStyle(net.minecraft.ChatFormatting.GRAY));
        }
    }

    private static boolean runicExternal(ItemStack s) {
        if (s == null || s.isEmpty()) return false;
        if (s.getTagElement(EnchantmentAffixProvider.LEDGER) != null) return true;
        for (String container : new String[]{SLOTS, GEMS}) {
            var slots = s.getTagElement(container);
            if (slots == null) continue;
            for (String key : slots.getAllKeys())
                if (slots.getCompound(key).getString("id").startsWith(EnchantmentAffixProvider.PREFIX)) return true;
        }
        return false;
    }

    @SubscribeEvent public static void grindstone(GrindstoneEvent.OnPlaceItem e) {
        if (runicExternal(e.getTopItem()) || runicExternal(e.getBottomItem())) e.setCanceled(true);
    }

    @SubscribeEvent public static void attributes(ItemAttributeModifierEvent e) {
        if (e.getSlotType()!=EquipmentSlot.MAINHAND) return;
        var s = e.getItemStack();
        int edge = level(s,EDGE), tempo = level(s,TEMPO);
        if (edge>0) e.addModifier(Attributes.ATTACK_DAMAGE,new AttributeModifier(
                UUID.fromString("7355c6df-e160-438b-a631-8d2fe7b96825"),"Rune edge",edge,AttributeModifier.Operation.ADDITION));
        if (tempo>0) e.addModifier(Attributes.ATTACK_SPEED,new AttributeModifier(
                UUID.fromString("7355c6df-e160-438b-a631-8d2fe7b96826"),"Rune tempo",tempo*.05,AttributeModifier.Operation.MULTIPLY_TOTAL));
    }

    @SubscribeEvent public static void hurt(LivingHurtEvent e) {
        if (!(e.getSource().getDirectEntity() instanceof ServerPlayer p) || p==e.getEntity()) return;
        var s = p.getMainHandItem();
        int draw = level(s,DRAW);
        int bonus = draw>0 && RapierClashGuard.isBatto(p) ? 10*draw : 0;
        if (level(s,TEMPER)>0 && !toolParts(s).isEmpty()) bonus += 5*level(s,TEMPER);
        if (bonus>0) e.setAmount(e.getAmount()*(1+bonus*.01f));
    }

    @SubscribeEvent(priority=EventPriority.LOWEST) public static void drain(LivingDamageEvent e) {
        if (e.getSource().getDirectEntity() instanceof ServerPlayer p && p!=e.getEntity()) {
            float heal = Math.min(e.getAmount(), e.getEntity().getHealth())*.03f*level(p.getMainHandItem(),DRAIN);
            if (heal>0) p.heal(heal);
        }
    }

    public static void block(Player p) {
        if (!(p instanceof ServerPlayer)) return;
        var s = p.getMainHandItem();
        int ward = level(s,WARD);
        if (ward>0) p.heal(ward);
        if (level(s,REBOUND)>0) p.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                net.minecraft.world.effect.MobEffects.DAMAGE_BOOST,40,0));
    }
}
