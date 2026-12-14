package com.example.isekai_life.guild.party;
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

import net.minecraftforge.event.entity.player.PlayerEvent;
@Mod.EventBusSubscriber(modid="isekai_life")
public class GuildPartyService {
    public static boolean sameParty(ServerLevel level,UUID owner,UUID other){
        var hall=GuildHallSavedData.get(level).find(owner);
        return hall!=null&&hall.getCompound("members").contains(other.toString());
    }

    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.EventPriority.HIGHEST)
    public static void attack(net.minecraftforge.event.entity.living.LivingAttackEvent e){
        if(com.example.isekai_life.skill.TeamRules.friendlyDamage(e.getSource(),e.getEntity()))e.setCanceled(true);
    }

    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.EventPriority.HIGHEST)
    public static void hurt(net.minecraftforge.event.entity.living.LivingHurtEvent e){
        if(com.example.isekai_life.skill.TeamRules.friendlyDamage(e.getSource(),e.getEntity())){
            e.setAmount(0);
            e.setCanceled(true);
        }
    }

    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.EventPriority.HIGHEST)
    public static void direct(net.minecraftforge.event.entity.player.AttackEntityEvent e){
        if(com.example.isekai_life.skill.TeamRules.isAlliedCompanion(e.getEntity(),e.getTarget()))e.setCanceled(true);
    }
    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent e) {
        if(e.getEntity() instanceof ServerPlayer p && !person(p).getBoolean("issued")) {
            give(p,new ItemStack(ModItems.CORNERSTONE.get()));
            say(p,"欢迎来到冒险者协会！放置基石后右键预览，潜行右键旋转。背包满时用 /isekai_guild mail 领取。");
            person(p).putBoolean("issued",true);
        }
    }
    public static void apply(ServerPlayer p, CompoundTag h) {
        require(GuildHallSavedData.get(p).find(p.getUUID())==null,"已有公会");
        require(!person(p).contains("stone"),"请先潜行空手左键收回自己的基石");
        child(h,"requests").putString(key(p),p.getScoreboardName());
        GuildHallSavedData.get(p).setDirty();
        say(p,"已提交申请");
        for(ServerPlayer member:p.server.getPlayerList().getPlayers())
            if(manager(member,h)) say(member,"入会申请 /isekai_guild accept "+p.getScoreboardName());
    }
    public static void manage(ServerPlayer p,CompoundTag h,String action,String name) {
        require(manager(p,h),"权限不足");
        ServerPlayer target=p.server.getPlayerList().getPlayerByName(name);
        require(target!=null,"对方须在线");
        var members=child(h,"members");
        if(action.equals("accept")) {
            require(!person(target).contains("stone")&&child(h,"requests").contains(key(target)) && GuildHallSavedData.get(p).find(target.getUUID())==null,"申请无效");
            child(h,"requests").remove(key(target));
            members.putString(key(target),"MEMBER");
            if(target.getInventory().clearOrCountMatchingItems(s->s.is(ModItems.CORNERSTONE.get()),1,target.inventoryMenu.getCraftSlots())>0)
                give(target,new ItemStack(ModItems.STARTER.get()));
        } else {
            require("LEADER".equals(members.getString(key(p))) && target!=p && members.contains(key(target)),"仅会长可调整成员职位");
            members.putString(key(target),action.equals("promote")?"OFFICER":"MEMBER");
        }
        say(target,"公会职位 "+members.getString(key(target)));
    }
}
