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
    static boolean spear(ItemStack stack){
        if(stack.is(Items.TRIDENT))return true;
        if(!ModList.get().isLoaded("epicfight"))return false;
        try{
            var api=Class.forName("yesman.epicfight.world.capabilities.EpicFightCapabilities");
            var cap=api.getMethod("getItemStackCapability",ItemStack.class).invoke(null,stack);
            if(cap==null)return false;
            Object category=cap.getClass().getMethod("getWeaponCategory").invoke(cap);
            return "SPEAR".equalsIgnoreCase(category instanceof Enum<?> e?e.name():String.valueOf(category));
        }catch(ReflectiveOperationException|LinkageError ex){return false;}
    }
    static boolean charm(ItemStack s){
        return s.is(com.example.isekai_life.registry.ModItems.GUILD_CHARM.get())||s.getTags().anyMatch(t->t.location().getNamespace().equals("curios"))||s.is(Items.TOTEM_OF_UNDYING);
    }
    static boolean intrinsic(ItemStack s){return s.hasTag()&&s.getTag().getBoolean("guild_bound");}
}
