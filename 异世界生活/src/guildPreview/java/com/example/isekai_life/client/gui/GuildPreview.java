package com.example.isekai_life.client.gui;

import com.example.isekai_life.guild.npc.DeskPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.api.distmarker.Dist;
import java.util.List;

// Opt-in render smoke test. No player, world or networking required.
@Mod.EventBusSubscriber(modid="isekai_life",value=Dist.CLIENT)
public class GuildPreview {
    private static int tick;
    @SubscribeEvent public static void preview(TickEvent.ClientTickEvent event){
        var mc=Minecraft.getInstance();
        if(event.phase!=TickEvent.Phase.END||mc.getOverlay()!=null||mc.screen==null)return;
        tick++;
        switch(tick){
            case 15 -> ReceptionistScreen.show(new DeskPacket(1,0,3,"日安，剑士。今天的委托已经整理好了。",List.of("盖章承接 · 讨伐僵尸  0/12   奖励 300 铜","交付结算 · 粗铁采集  8/8   奖励 300 铜","批量登记","批量交付"),List.of("stamp 1","finish 2","stamp all","finish all")));
            case 45,75,105,135,165,195,225,255,285,315,345 -> Screenshot.grab(mc.gameDirectory,"guild-"+tick+".png",mc.getMainRenderTarget(),s->{});
            case 50 -> ReceptionistScreen.show(new DeskPacket(-1,0,1,"每日委托",List.of("F · 僵尸 12","F · 骷髅 9","F · 粗铁 14","F · 骷髅 11"),List.of("take 1","take 2","take 3","take 4")));
            case 80 -> ReceptionistScreen.show(new DeskPacket(-2,1,75,"大厅 Lv.3   宿舍 Lv.2   锻钢 12",List.of("槽 1 · 锻钢铁匠铺 Lv.1   锻钢 4","槽 1 · 冒险者酒馆 Lv.1   锻钢 4","槽 1 · 魔导书库 Lv.1   锻钢 4"),List.of("slot 1 blacksmith","slot 1 tavern","slot 1 arcane_library")));
            case 110 -> ReceptionistScreen.show(new DeskPacket(-2,3,75,"仓库",List.of("minecraft:diamond 48","minecraft:oak_log 23","橡木木板"),List.of("","","craft minecraft:oak_planks")));
            case 140 -> {
                com.example.isekai_life.client.WalletView.receive(new com.example.isekai_life.network.SyncWalletPacket(246810,0,3,true,"D"));
                ReceptionistScreen.show(new DeskPacket(1,2,3,"日安，剑士。",List.of("考核进度 · 评级 D 声望 90","-还需完成 1 单"),List.of("journal","advance")));
            }
            case 170 -> mc.setScreen(new net.minecraft.client.gui.screens.Screen(net.minecraft.network.chat.Component.literal("协会基石和委托板")){
                @Override public void render(net.minecraft.client.gui.GuiGraphics g,int x,int y,float partial){
                    g.fill(0,0,width,height,0xff172536);
                    g.pose().pushPose();
                    g.pose().translate(width/2f-150,height/2f-64,0);
                    g.pose().scale(8,8,1);
                    g.renderItem(new net.minecraft.world.item.ItemStack(com.example.isekai_life.registry.ModItems.CORNERSTONE.get()),0,0);
                    g.renderItem(new net.minecraft.world.item.ItemStack(com.example.isekai_life.registry.ModItems.GUILD_BOARD.get()),22,0);
                    g.pose().popPose();
                    g.pose().pushPose();
                    g.pose().translate(width/2f-24,height/2f+66,0);
                    g.pose().scale(3,3,1);
                    g.renderItem(new net.minecraft.world.item.ItemStack(com.example.isekai_life.registry.ModItems.ISEKAI_LEDGER.get()),0,0);
                    g.pose().popPose();
                }
            });
            case 200 -> ReceptionistScreen.show(new DeskPacket(-1,1,100,"qishuang,noah",
                List.of("采集|minecraft:raw_iron|F|300|120","采集|minecraft:diamond|E|500|120","讨伐|minecraft:zombie|F|300|120","讨伐|minecraft:skeleton|F|300|120","讨伐|minecraft:wither|A|1000|120"),
                List.of("gather_raw_iron","gather_diamond","hunt_zombies","hunt_skeletons","minecraft:wither")));
            case 230 -> com.example.isekai_life.client.AdventurerCredentialScreen.open(2);
            case 260 -> com.example.isekai_life.client.AdventurerCredentialScreen.open(0);
            case 290 -> com.example.isekai_life.client.AdventurerCredentialScreen.open(1);
            case 320 -> {
                com.example.isekai_life.client.WalletView.receive(new com.example.isekai_life.network.SyncWalletPacket(0,0,1,false,"F"));
                com.example.isekai_life.client.AdventurerCredentialScreen.open(2);
            }
            case 360 -> ReceptionistScreen.show(new DeskPacket(-1,1,100,"qishuang,noah",
                    List.of("采集|minecraft:raw_iron|F|300|120"),List.of("gather_raw_iron")));
            case 365 -> {
                var board=(GuildBoardScreen)mc.screen;
                int split=Math.min(board.w*42/100,board.w-183);
                board.mouseClicked(board.left+split-16,board.top+35,0);
            }
            case 385,415,445,475 -> Screenshot.grab(mc.gameDirectory,"revision-"+tick+".png",mc.getMainRenderTarget(),s->{});
            case 390,420,450 -> mc.setScreen(new WorkshopPreview(tick));
            case 490,520,550 -> mc.setScreen(new WorkshopPreview(tick));
            case 580 -> ReceptionistScreen.show(new DeskPacket(-1,6,0,"钱包 5 金",
                    List.of("星纹戒指底座   金锭 ×4   2 金 · 2 日","基础药水袋 · 6 格   皮革 ×6   1 金 · 1 日","灵质刻凿   铁锭 ×3   1 金 · 1 日","铭文手札   书 ×2   2 金 · 2 日"),
                    List.of("artisan 0","artisan 1","artisan 2","artisan 3")));
            case 515,545,575,605 -> Screenshot.grab(mc.gameDirectory,"work-"+tick+".png",mc.getMainRenderTarget(),s->{});
            case 620 -> mc.stop();
        }
    }
}
