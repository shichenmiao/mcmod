package com.example.isekai_life.guild.merchant;
import com.example.isekai_life.guild.*;
import com.example.isekai_life.guild.data.GuildHallSavedData;
import com.example.isekai_life.registry.*;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.*;
import static com.example.isekai_life.guild.Guild.*;

import com.example.isekai_life.guild.slot.HallSlotManager;
import com.example.isekai_life.guild.currency.IsekaiCurrency;
import com.example.isekai_life.profession.*;
import net.minecraft.world.effect.*;

public class GuildMerchant {
    public static void resonance(ServerPlayer p,BlockPos pos,ItemStack potion) {
        var h=GuildHallSavedData.get(p).find(p.getUUID());
        if(h==null||!local(p,h)||h.contains("construction"))return;
        int lv=HallSlotManager.level(h,"alchemist");
        if(lv==0||p.getRandom().nextFloat()>=.1f*lv)return;
        for(var neighbor:BlockPos.betweenClosed(pos.offset(-3,-1,-3),pos.offset(3,1,3))){
            if(!pos.equals(neighbor)&&p.level().isLoaded(neighbor)&&
                p.level().getBlockEntity(neighbor) instanceof com.example.isekai_life.brewing.BrewingCauldronBlockEntity){
                give(p,potion.copy());
                say(p,"双釜共鸣 · 额外获得一瓶");
                return;
            }
        }
    }
    public static void exchange(ServerPlayer p,CompoundTag h){
        require(HallSlotManager.level(h,"appraisal")>0,"需要鉴定行");
        var s=p.getMainHandItem();
        require(s.is(ModItems.GUILD_CHARM.get())||s.getTags().anyMatch(t->t.location().getNamespace().equals("curios")),"请手持重复饰品");
        for(var other:p.getInventory().items)if(ItemStack.isSameItemSameTags(s,other)&&(other!=s||s.getCount()>1)){
            other.shrink(1);s.shrink(1);
            give(p,new ItemStack(ModItems.APPRAISAL_VOUCHER.get()));
            return;
        }
        throw new IllegalArgumentException("同款饰品不足两件");
    }
    public static void trade(ServerPlayer p,CompoundTag h,String[] args) {
        String type=args[1];
        var drop=deliveryTarget(p,args);
        int lv=HallSlotManager.level(h,type);
        require(lv>0,"商户未入驻");
        var stock=child(person(p),"stock");
        long day=p.server.overworld().getDayTime()/24000;
        if(stock.getLong("day")!=day) {stock=new CompoundTag();stock.putLong("day",day);person(p).put("stock",stock);}
        require(stock.getInt(type)<lv*3,"今日已售罄");
        var hand=p.getMainHandItem();
        ItemStack reward=ItemStack.EMPTY;
        switch(type) {
            case "blacksmith" -> {
                if(p.isShiftKeyDown()){
                    require(net.minecraftforge.fml.ModList.get().isLoaded("tconstruct"),"淬火需要匠魂");
                    require(person(p).getLong("walletBalance")>=200,"余额不足");
                    var copy=hand.copy();
                    require(com.example.isekai_life.compat.ForgesmithQuench.canApply(copy)&&
                        com.example.isekai_life.compat.ForgesmithQuench.apply(copy,lv),"请手持可淬火的匠魂工具");
                    IsekaiCurrency.change(p,-200);
                    p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,copy);
                    break;
                }
                IsekaiCurrency.change(p,-100);
                if(hand.isDamaged()) {hand.setDamageValue(0);hand.setRepairCost(0);}
                else reward=new ItemStack(ModItems.FORGE_STEEL_INGOT.get());
                if(ProfessionData.has(p,Profession.FORGESMITH)) ProfessionData.addXp(p,ForgesmithRules.xpForRepair()*lv);
            }
            case "alchemist" -> {
                String goods=args.length>=3&&isAlchemistGood(args[2])?args[2]:null;
                if(goods!=null) {
                    IsekaiCurrency.change(p,-alchemistGoodPrice(goods));
                    reward=new ItemStack(alchemistGoodItem(goods));
                    if(ProfessionData.has(p,Profession.ALCHEMIST)) ProfessionData.addXp(p,AlchemistRules.xpForBrew(1,1));
                } else if(hand.is(Items.ROTTEN_FLESH)||hand.is(Items.SPIDER_EYE)||hand.is(Items.BONE)) {
                    IsekaiCurrency.change(p,25L*lv*hand.getCount());
                    hand.setCount(0);
                } else if(hand.isEmpty()||p.getOffhandItem().isEmpty()||p.isShiftKeyDown()) {
                    say(p,"炼金货架：油膏罐 40 铜 / 炼金弹壳 50 铜 / 凝萃稳定剂 240 铜 / 星纹戒指底座 180 铜 / 魔纹医疗绷带包 90 铜（shop alchemist <oil_jar|flask|stabilizer|ring_base|bandage>）");
                    return;
                } else {
                    IsekaiCurrency.change(p,-60);
                    reward=net.minecraft.world.item.alchemy.PotionUtils.setPotion(new ItemStack(Items.POTION),net.minecraft.world.item.alchemy.Potions.STRONG_HEALING);
                    net.minecraft.world.item.alchemy.PotionUtils.setCustomEffects(reward,List.of(new MobEffectInstance(MobEffects.REGENERATION,200*lv)));
                    if(ProfessionData.has(p,Profession.ALCHEMIST)) ProfessionData.addXp(p,AlchemistRules.xpForBrew(1,1));
                }
            }
            case "tavern" -> {
                IsekaiCurrency.change(p,-80);
                for(var member:p.serverLevel().players()) if(h.getCompound("members").contains(key(member))&&local(member,h))
                    member.addEffect(new MobEffectInstance(MobEffects.SATURATION,100*lv));
                reward=new ItemStack(Items.COOKED_BEEF,lv*2);
            }
            case "appraisal" -> {
                if(hand.is(ModItems.UNIDENTIFIED_RELIC.get())){
                    if(p.getOffhandItem().is(ModItems.APPRAISAL_VOUCHER.get()))p.getOffhandItem().shrink(1);
                    else IsekaiCurrency.change(p,-40);
                    hand.shrink(1);
                    if (p.getOffhandItem().is(ModItems.RARE_CATALYST.get())) {
                        p.getOffhandItem().shrink(1);
                        reward=net.minecraft.world.item.enchantment.EnchantmentHelper.enchantItem(p.getRandom(),
                                new ItemStack(ModItems.GUILD_BLADE.get()),30,true);
                        give(p,new ItemStack(ModItems.FORGE_STEEL_INGOT.get(),2));
                        break;
                    }
                    reward=p.getRandom().nextBoolean()?new ItemStack(ModItems.GUILD_CHARM.get()):
                        net.minecraft.world.item.enchantment.EnchantmentHelper.enchantItem(p.getRandom(),new ItemStack(ModItems.GUILD_BLADE.get()),10*lv,false);
                    break;
                }
                require(hand.is(Items.AMETHYST_SHARD),"请提供紫水晶碎片");
                IsekaiCurrency.change(p,-40);
                hand.shrink(1);
                reward=new ItemStack(p.getRandom().nextInt(8)<lv?Items.DIAMOND:Items.EMERALD);
            }
            case "arcane_library" -> {
                if (hand.isEmpty()) {
                    require(person(p).getLong("walletBalance") >= 60, "余额不足");
                    IsekaiCurrency.change(p, -60);
                    reward = new ItemStack(ModItems.AETHER_CHISEL.get(), 12);
                    break;
                }
                require(hand.isEnchanted()&&hand.getCount()==1,"请手持单件附魔物品");
                IsekaiCurrency.change(p,-150);
                reward=new ItemStack(Items.ENCHANTED_BOOK);
                net.minecraft.world.item.enchantment.EnchantmentHelper.setEnchantments(
                    net.minecraft.world.item.enchantment.EnchantmentHelper.getEnchantments(hand),reward);
                hand.removeTagKey("Enchantments");
            }
            default -> throw new IllegalArgumentException("商户无效");
        }
        stock.putInt(type,stock.getInt(type)+1);
        if(!reward.isEmpty()) {
            if(drop!=null) com.example.isekai_life.guild.dispatch.DispatchService.supply(p,drop,reward);
            else give(p,reward);
        }
    }
    private static CompoundTag deliveryTarget(ServerPlayer p,String[] args) {
        if(args.length<3) return null;
        if(isAlchemistGood(args[2])) return null;
        var j=com.example.isekai_life.guild.dispatch.DispatchService.jobs(p).getCompound(args[2]);
        require(j.getString("state").equals("READY")&&j.getCompound("gear").size()<8,"无法空投");
        return j;
    }
    private static boolean isAlchemistGood(String key) {
        return key != null && switch (key) {
            case "oil_jar","flask","stabilizer","ring_base","bandage","coarse_backpack" -> true;
            default -> false;
        };
    }
    private static Item alchemistGoodItem(String key) {
        return switch (key) {
            case "oil_jar" -> ModItems.OIL_JAR.get();
            case "flask" -> ModItems.ALCHEMY_FLASK.get();
            case "stabilizer" -> ModItems.CONCENTRATED_STABILIZER.get();
            case "ring_base" -> ModItems.RING_BASE.get();
            case "bandage" -> ModItems.MEDICAL_BANDAGE_PACK.get();
            case "coarse_backpack" -> ModItems.COARSE_BACKPACK.get();
            default -> throw new IllegalArgumentException("炼金商品无效");
        };
    }
    private static int alchemistGoodPrice(String key) {
        return switch (key) {
            case "oil_jar" -> 40;
            case "flask" -> 50;
            case "stabilizer" -> 240;
            case "ring_base" -> 180;
            case "bandage" -> 90;
            case "coarse_backpack" -> 120;
            default -> throw new IllegalArgumentException("炼金商品无效");
        };
    }
}
