package com.example.isekai_life.compat;

import com.example.isekai_life.enchanting.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.ItemStack;
import slimeknights.tconstruct.library.modifiers.*;
import slimeknights.tconstruct.library.tools.item.IModifiable;
import slimeknights.tconstruct.library.tools.nbt.ToolStack;
import java.util.*;

/** Loaded exclusively behind ModList's tconstruct gate. Runic upgrades use runic slots. */
public final class RunicTinkerModifiers {
    private static final String LEDGER="RunicModifierLevels";
    private static final Map<String,String> POOL=Map.of(
        "sharpness","melee", "reinforced","durability", "haste","harvest",
        "fiery","melee", "smite","melee", "bane_of_arthropods","melee",
        "magnetic","melee/weapon|harvest", "experienced","melee|harvest|ranged/launcher");
    private static ModifierId id(String key) { return new ModifierId(key.substring(5)); }
    public static AffixInstance read(CompoundTag tag) {
        String key=tag.getString("id");
        if (!key.startsWith("tcon:tconstruct:") || !POOL.containsKey(key.substring(15))) return null;
        if (!ModifierManager.INSTANCE.contains(id(key))) return null;
        return new AffixInstance(key,1,Set.of(PartType.values()),TetrominoShape.values()[0],"modifier.tconstruct."+key.substring(15),0);
    }
    public static Component label(String key) { return ModifierManager.getValue(id(key)).getDisplayName(1); }
    public static Component description(String key) { return ModifierManager.getValue(id(key)).getDescription(1); }
    private static boolean compatible(ItemStack stack,String key) {
        if (!(stack.getItem() instanceof IModifiable) || !key.startsWith("tcon:tconstruct:")) return false;
        String tag=POOL.get(key.substring(15));
        return tag!=null && ModifierManager.INSTANCE.contains(id(key)) && Arrays.stream(tag.split("\\|")).anyMatch(part -> stack.is(TagKey.create(Registries.ITEM,new ResourceLocation("tconstruct","modifiable/"+part))));
    }
    public static List<AffixInstance> pool(ItemStack stack) {
        List<AffixInstance> result=new ArrayList<>();
        for (String name:new TreeSet<>(POOL.keySet())) {
            String key="tcon:tconstruct:"+name;
            if (!compatible(stack,key)) continue;
            var test=stack.copy();
            var t=new CompoundTag();t.putString("id",key);t.putInt("level",1);
            test.getOrCreateTagElement(WeaponAffixHelper.SLOTS).put("0",t);
            if (reconcile(test)) result.add(read(t));
        }
        return result;
    }
    /** Transaction on a copy: subtract our previous contribution, then apply the new maximum per ID. */
    public static boolean reconcile(ItemStack stack) {
        if (!(stack.getItem() instanceof IModifiable)) {
            for (String storage:List.of(WeaponAffixHelper.SLOTS,WeaponAffixHelper.GEMS)) {
                var slots=stack.getTagElement(storage);
                if(slots!=null) for(String key:slots.getAllKeys()) if(slots.getCompound(key).getString("id").startsWith("tcon:")) return false;
            }
            return true;
        }
        ItemStack copy=stack.copy();
        ToolStack tool=ToolStack.from(copy);
        var old=copy.getTagElement(LEDGER);
        if(old!=null) for(String key:old.getAllKeys()) tool.removeModifier(new ModifierId(key),Math.min(old.getInt(key),tool.getUpgrades().getLevel(new ModifierId(key))));
        var desired=new CompoundTag();
        for(String storage:List.of(WeaponAffixHelper.SLOTS,WeaponAffixHelper.GEMS)) {
            var slots=copy.getTagElement(storage);
            if(slots==null) continue;
            for(String key:slots.getAllKeys()) {
                String affix=slots.getCompound(key).getString("id");
                if(!affix.startsWith("tcon:")) continue;
                if(!compatible(copy,affix)) return false;
                desired.putInt(affix.substring(5),1);
            }
        }
        for(String key:desired.getAllKeys()) {
            var modifier=new ModifierId(key);
            // Conservative ceiling, including innate traits and normal upgrades.
            int cap=key.endsWith(":magnetic")?1:5;
            if(tool.getModifiers().getLevel(modifier)>=cap) return false;
            tool.addModifier(modifier,1);
        }
        if(tool.tryValidate()!=null) return false;
        tool.updateStack(copy);
        copy.getOrCreateTag().put(LEDGER,desired);
        stack.setTag(copy.getTag());
        return true;
    }
}
