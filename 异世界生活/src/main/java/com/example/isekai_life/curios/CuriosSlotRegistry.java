package com.example.isekai_life.curios;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.*;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.Event;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.event.CurioEquipEvent;

/** Loaded only when Curios is present. Slot sizes and assignments live in data/isekai_life/curios. */
public final class CuriosSlotRegistry {
    public static void install() { MinecraftForge.EVENT_BUS.addListener(CuriosSlotRegistry::equip); }

    public static ItemStack find(LivingEntity e,Item item) {
        return CuriosApi.getCuriosInventory(e).resolve().flatMap(h->h.findFirstCurio(item))
                .map(r->r.stack()).orElse(ItemStack.EMPTY);
    }

    public static ItemStack findPack(LivingEntity e) {
        return CuriosApi.getCuriosInventory(e).resolve()
                .flatMap(h->h.findFirstCurio(stack->stack.getItem() instanceof com.example.isekai_life.backpack.ItemBackpack))
                .map(r->r.stack()).orElse(ItemStack.EMPTY);
    }

    public static void rings(LivingEntity e,java.util.function.Consumer<ItemStack> use) {
        CuriosApi.getCuriosInventory(e).ifPresent(h->h.findCurios(
            stack->stack.is(com.example.isekai_life.registry.ModItems.ALCHEMY_RING.get())).forEach(r->use.accept(r.stack())));
    }

    private static void equip(CurioEquipEvent e) {
        var s=e.getStack();
        var ctx=e.getSlotContext();
        if (!SinCurioValidator.unique(s)) return;
        CuriosApi.getCuriosInventory(e.getEntity()).ifPresent(h->{
            for (var other:h.findCurios(stack->SinCurioValidator.conflicts(s,stack))) {
                var at=other.slotContext();
                if (ctx.index()!=at.index() || !ctx.identifier().equals(at.identifier())) {
                    e.setResult(Event.Result.DENY);
                    return;
                }
            }
        });
    }
}
