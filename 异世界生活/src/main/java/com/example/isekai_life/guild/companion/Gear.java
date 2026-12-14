package com.example.isekai_life.guild.companion;

import com.google.common.collect.Multimap;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.item.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.fml.ModList;
import java.util.*;
import static com.example.isekai_life.guild.Guild.*;

public final class Gear {
    static String keyAt(int i){return i==0?"accessory":"accessory"+i;}
    private final Map<AttributeInstance,List<UUID>> applied=new HashMap<>();
    private void add(CompanionEntity c,Attribute a,AttributeModifier mod){
        var instance=c.getAttribute(a);
        if(instance==null||instance.getModifier(mod.getId())!=null)return;
        instance.addTransientModifier(mod);
        applied.computeIfAbsent(instance,k->new ArrayList<>()).add(mod.getId());
    }
    void refresh(CompanionEntity c){
        applied.forEach((a,ids)->ids.forEach(a::removeModifier));
        applied.clear();
        for(int i=0;i<3;i++){
            var stack=ItemStack.of(c.profile.getCompound(keyAt(i)));
            if(stack.isEmpty())continue;
            UUID id=UUID.nameUUIDFromBytes(("guild_accessory"+i).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            if(ModList.get().isLoaded("curios")&&readCurios(c,stack,i,id))continue;
            add(c,Attributes.ARMOR,new AttributeModifier(id,"Guild charm",1,AttributeModifier.Operation.ADDITION));
        }
    }
    private boolean readCurios(CompanionEntity c,ItemStack s,int i,UUID uuid){
        try {
            var context=Class.forName("top.theillusivec4.curios.api.SlotContext");
            var type=s.getTags().map(t->t.location()).filter(k->k.getNamespace().equals("curios")).map(k->k.getPath()).findFirst().orElse("curio");
            var slot=context.getConstructor(String.class,LivingEntity.class,int.class,boolean.class,boolean.class)
                .newInstance(type,c,i,false,true);
            var map=(Multimap<?,?>)Class.forName("top.theillusivec4.curios.api.CuriosApi")
                .getMethod("getAttributeModifiers",context,UUID.class,ItemStack.class).invoke(null,slot,uuid,s);
            for(var entry:map.entries())if(entry.getKey() instanceof Attribute a&&entry.getValue() instanceof AttributeModifier mod)add(c,a,mod);
            return !map.isEmpty();
        }catch(ReflectiveOperationException|LinkageError|RuntimeException ignored){return false;}
    }
    public static void rows(ServerPlayer p,String id,List<String> labels,List<String> actions){
        CompanionEntity c;
        try{c=CompanionManager.get(p,id);}catch(IllegalArgumentException ex){return;}
        labels.add("攻击 "+Math.round(c.getAttributeValue(Attributes.ATTACK_DAMAGE))+"   护甲 "+c.getArmorValue()+"   生命 "+Math.round(c.getHealth())+"/"+Math.round(c.getMaxHealth()));
        actions.add("");
        for(int i=0;i<9;i++){
            ItemStack stack=i<6?c.getItemBySlot(EquipmentSlot.values()[i]):ItemStack.of(c.profile.getCompound(keyAt(i-6)));
            labels.add(List.of("主手","副手","靴","护腿","胸甲","头盔","饰品 Ⅰ","饰品 Ⅱ","饰品 Ⅲ").get(i)+" · "+(stack.isEmpty()?"空":stack.getHoverName().getString())+"  | 主手替换 · 空手取回");
            actions.add("equip "+id+" "+i);
        }
    }
    public static void swap(ServerPlayer p,String id,int i){
        require(i>=0&&i<9,"槽位错误");
        var c=CompanionManager.get(p,id);
        var hand=p.getMainHandItem();
        if(i>=6){
            require(hand.isEmpty()||charm(hand),"需要饰品");
            String key=keyAt(i-6);
            mail(p,ItemStack.of(c.profile.getCompound(key)));
            c.profile.put(key,hand.split(1).save(new CompoundTag()));
            c.gear.refresh(c);
        }else{
            var slot=EquipmentSlot.values()[i];
            if(!hand.isEmpty()&&slot.getType()==EquipmentSlot.Type.ARMOR)require(Mob.getEquipmentSlotForItem(hand)==slot,"防具部位错误");
            if(!hand.isEmpty()&&slot==EquipmentSlot.MAINHAND&&"qishuang".equals(id))
                require(com.example.isekai_life.skill.EpicFightBridge.holdsSpear(p,net.minecraft.world.InteractionHand.MAIN_HAND),"柒霜只接受长矛");
            if(!intrinsic(c.getItemBySlot(slot)))mail(p,c.getItemBySlot(slot));
            c.setItemSlot(slot,hand.split(1));
        }
    }
    static boolean charm(ItemStack s){
        return s.is(com.example.isekai_life.registry.ModItems.GUILD_CHARM.get())||s.getTags().anyMatch(t->t.location().getNamespace().equals("curios"))||s.is(Items.TOTEM_OF_UNDYING);
    }
    static boolean intrinsic(ItemStack s){return s.hasTag()&&s.getTag().getBoolean("guild_bound");}
}
