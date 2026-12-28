package com.example.isekai_life.guild.artisan;

import com.example.isekai_life.guild.Guild;
import com.example.isekai_life.guild.currency.IsekaiCurrency;
import com.example.isekai_life.guild.npc.DeskPacket;
import com.example.isekai_life.network.NetworkHandler;
import static com.example.isekai_life.registry.ModItems.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.*;
import java.util.*;
import java.util.function.Supplier;

public final class ArtisanOrderService {
    private record Job(String title,Supplier<Item> output,Item material,int count,int gold,int days) {
        String label(){return title+"   "+material.getDescription().getString()+" ×"+count+"   "+gold+" 金 · "+days+" 日";}
        boolean matches(ItemStack s){return s.is(material) && !s.hasTag();}
    }
    private static final List<Job> jobs=List.of(
            new Job("星纹戒指底座",RING_BASE,Items.GOLD_INGOT,4,2,2),
            new Job("基础药水袋 · 6 格",POTION_POUCH,Items.LEATHER,6,1,1),
            new Job("灵质刻凿",AETHER_CHISEL,Items.IRON_INGOT,3,1,1),
            new Job("铭文手札",INSCRIPTION_TOME,Items.BOOK,2,2,2),
            new Job("魔纹行囊 · 27 格",MAGEWEAVE_BACKPACK,Items.LEATHER,8,2,1),
            new Job("星辉行囊 · 36 格",ASTRAL_BACKPACK,Items.AMETHYST_SHARD,8,4,2));
    public static boolean ready(CompoundTag order,long now,int completed){
        return !order.isEmpty() && (now>=order.getLong("due") || completed>order.getInt("completed"));
    }
    private static String change(ServerPlayer p,String action,ArtisanOrderSavedData data,long now,int completed){
        if (action.equals("artisan")) return "";
        var order=data.order(p);
        if (!order.isEmpty()) {
            if (!action.equals("artisan claim") || !ready(order,now,completed)) return "订单尚未完成";
            int i=order.getInt("job");
            if (i<0 || i>=jobs.size()) return "配方不可用";
            if (p.getInventory().getFreeSlot()<0) return "请先腾出一个背包格";
            if (!p.getInventory().add(new ItemStack(jobs.get(i).output.get()))) return "领取失败";
            data.replace(p,new CompoundTag());
            return "已领取 "+jobs.get(i).title;
        }
        for (int i=0;i<jobs.size();i++) {
            if (!action.equals("artisan "+i)) continue;
            Job job=jobs.get(i);
            long cost=job.gold*10000L;
            if (Guild.person(p).getLong("walletBalance")<cost) return "公会钱包余额不足";
            var items=p.getInventory().items;
            if (items.stream().filter(job::matches).mapToInt(ItemStack::getCount).sum()<job.count) return "材料不足，请使用普通材料";
            IsekaiCurrency.change(p,-cost);
            int remaining=job.count;
            for (var stack:items) if (job.matches(stack)) {
                int n=Math.min(remaining,stack.getCount());
                stack.shrink(n);
                remaining-=n;
                if (remaining==0) break;
            }
            order.putInt("job",i);
            order.putLong("due",now+job.days*24000L);
            order.putInt("completed",completed);
            data.replace(p,order);
            return "已下单";
        }
        return "";
    }
    public static void handle(ServerPlayer p,int entity,String action){
        var data=ArtisanOrderSavedData.get(p);
        long now=p.server.overworld().getGameTime();
        int done=Guild.person(p).getInt("completed");
        String msg=change(p,action,data,now,done);
        var order=data.order(p);
        var rows=new ArrayList<String>();
        var actions=new ArrayList<String>();
        if (order.isEmpty()) {
            for (int i=0;i<jobs.size();i++){rows.add(jobs.get(i).label());actions.add("artisan "+i);}
        } else {
            boolean ready=ready(order,now,done);
            int job=order.getInt("job");
            if (job<0 || job>=jobs.size()) return;
            rows.add(jobs.get(job).title+(ready?" · 可领取":" · 剩余 "+((order.getLong("due")-now+19)/20)+" 秒"));
            actions.add(ready?"artisan claim":"artisan");
        }
        if (p instanceof net.minecraftforge.common.util.FakePlayer) return;
        NetworkHandler.sendToPlayer(p,new DeskPacket(entity,6,0,msg+"  钱包 "+Guild.person(p).getLong("walletBalance")/10000+" 金",rows,actions));
    }
}
