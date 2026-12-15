package com.example.isekai_life.client.gui;

import com.example.isekai_life.client.*;
import com.example.isekai_life.enchanting.*;
import com.example.isekai_life.registry.ModItems;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.*;

/** Render only, so the preview never ticks a player or sends container actions. */
final class WorkshopPreview extends Screen {
    private final int page;
    private Screen view;
    WorkshopPreview(int page) { super(Component.empty()); this.page=page; }
    @Override protected void init() {
        var inv=new Inventory(null);
        var book=new ItemStack(ModItems.INSCRIPTION_TOME.get());
        WeaponAffixHelper.write(book,List.of(AffixCatalog.EDGE.at(2,45),AffixCatalog.TEMPO.at(2,70),
                AffixCatalog.REBOUND.at(1,0),AffixCatalog.WARD.at(1,40),AffixCatalog.DRAIN.at(2,18)));
        if (page==390) {
            var menu=new RunicResearchMenu(1,inv,BlockPos.ZERO);
            menu.getSlot(0).set(book);
            menu.getSlot(1).set(new ItemStack(Items.ENCHANTED_BOOK));
            view=new RunicResearchScreen(menu,inv,title);
        } else {
            var menu=new RunicEnchantMenu(1,inv,BlockPos.ZERO);
            menu.getSlot(0).set(new ItemStack(Items.DIAMOND_SWORD));
            menu.getSlot(1).set(new ItemStack(ModItems.AETHER_CHISEL.get(),12));
            inv.setItem(0,book);
            menu.hints.set(34,7);
            for (int i=0;i<4;i++) menu.hints.set(30+i,i==3?1:i+1);
            for (int i=0;i<30;i++) {
                menu.hints.set(35+i,i%4);
                if (i%4==3) menu.hints.set(i,1);
            }
            view=new RunicEnchantScreen(menu,inv,title);
        }
        view.init(minecraft,width,height);
        if (page==450) {
            int x=(width-294)/2, y=(height-226)/2;
            view.mouseClicked(x+140,y+12,0);
            view.mouseClicked(x+110,y+70,0);
            view.mouseClicked(x+165,y+36,0);
        }
    }
    @Override public void render(GuiGraphics g,int x,int y,float dt) { view.render(g,1,1,dt); }
}
