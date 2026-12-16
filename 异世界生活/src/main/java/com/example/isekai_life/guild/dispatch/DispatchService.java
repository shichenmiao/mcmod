package com.example.isekai_life.guild.dispatch;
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

import com.example.isekai_life.guild.facility.Facilities;
import com.example.isekai_life.guild.currency.IsekaiCurrency;
import com.example.isekai_life.profession.ChefTalent;
import com.example.isekai_life.profession.Profession;
import com.example.isekai_life.profession.ProfessionData;
import com.example.isekai_life.profession.ProfessionTalentData;
import net.minecraftforge.event.TickEvent;
import static com.example.isekai_life.guild.slot.HallSlotManager.level;

@Mod.EventBusSubscriber(modid="isekai_life")
public class DispatchService {
    static final Map<String,Item> rewards=Map.of("iron",Items.RAW_IRON,"diamond",Items.DIAMOND,"clear",Items.EMERALD,
        "twilightforest:naga",Items.SCUTE,"minecraft:elder_guardian",Items.PRISMARINE_CRYSTALS,"minecraft:wither",Items.NETHER_STAR,"minecraft:ender_dragon",Items.DRAGON_BREATH);
    public static Item bossLoot(String target){return target.contains(":")?rewards.get(target):null;}
    public static boolean away(ServerPlayer p,String key){
        var jobs=person(p).getCompound("dispatch");
        return jobs.getAllKeys().stream().anyMatch(id->jobs.getCompound(id).getCompound("crew").contains(key));
    }
    public static List<String> available(ServerPlayer p){
        var team=person(p).getCompound("companions");
        return team.getAllKeys().stream().filter(id->{
            var record=team.getCompound(id);
            return record.hasUUID("entity")&&!away(p,id)&&
                p.serverLevel().getEntity(record.getUUID("entity")) instanceof com.example.isekai_life.guild.companion.CompanionEntity c
                &&c.isAlive()&&!c.resting()&&!c.down();
        }).sorted().toList();
    }
    public static int estimate(int rate,int size,ItemStack gear){
        int bonus=gearBonus(gear);
        return Math.min(95,40+(rate-100)/5+size*8+bonus);
    }
    private static int gearBonus(ItemStack gear) {
        if(gear.is(ModItems.FIELD_FEAST_CRATE.get())) return 10;
        return gear.getItem() instanceof PotionItem||gear.getItem() instanceof ArmorItem||gear.getItem() instanceof TieredItem?7:gear.isEdible()?3:0;
    }
    public static void publish(ServerPlayer p,CompoundTag h,String request){
        String[] args=request.split(" ");
        require(args.length==6&&local(p,h)&&!h.contains("construction"),"发布信息无效");
        var offer=com.example.isekai_life.guild.quest.CommissionTemplateManager.offers(p,h).stream()
            .filter(o->o.id().equals(args[1])).findFirst().orElseThrow(()->new IllegalArgumentException("委托已变更"));
        int rate=Integer.parseInt(args[2]),slot=Integer.parseInt(args[3]);
        require(rate>=100 && rate<=250,"倍率无效");
        start(p,h,offer,rate,offer.base()*rate/100,slot,args[4],args[5]);
    }

    public static void publishCustom(ServerPlayer p,CompoundTag h,String request) {
        var a=request.split(" ",-1);
        require(a.length==8 && a[0].equals("publish_custom") && h!=null && local(p,h) && !h.contains("construction"),"发布信息无效");
        boolean hunt=a[1].equals("hunt");
        require(hunt || a[1].equals("gather"),"委托类别无效");
        var id=net.minecraft.resources.ResourceLocation.tryParse(a[2]);
        require(BountyRules.allowed(id,hunt) && id.toString().equals(a[2]),"不可委托的目标");
        int amount,price,slot;
        try {
            amount=Integer.parseInt(a[3]);
            price=Integer.parseInt(a[4]);
            slot=Integer.parseInt(a[5]);
        } catch (NumberFormatException invalid) { throw new IllegalArgumentException("委托数量或赏金格式错误"); }
        require(amount>=1 && amount<=BountyRules.limit(id,hunt),"委托数量无效");
        int floor=BountyRules.minimum(id,hunt,amount);
        require(price>=floor && price<=1_000_000,"赏金需在 "+floor+" 至 1000000 铜之间");
        int rate=BountyRules.rate(price,floor);
        Item loot;
        int count=amount;
        if (hunt) {
            var entity=net.minecraftforge.registries.ForgeRegistries.ENTITY_TYPES.getValue(id);
            require(entity.create(p.serverLevel()) instanceof net.minecraft.world.entity.LivingEntity,"讨伐目标不是生物");
            loot=bossLoot(a[2]);
            if (loot!=null) {
                require(person(p).getCompound("defeated").getBoolean(a[2]),"请先亲自击败该首领");
                count=1;
            } else {
                loot=price>=1000?ModItems.MONSTER_CORE.get():Items.EMERALD;
                count=Math.min(loot.getMaxStackSize(),Math.max(1,amount*rate/200));
            }
        } else loot=net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(id);
        var offer=new com.example.isekai_life.guild.quest.CommissionTemplateManager.Offer(a[2],a[2],"自定×"+amount,
                hunt,floor,BountyRules.seconds(floor,amount,rate,level(h,"war_room")>0),loot,count);
        start(p,h,offer,rate,price,slot,a[6],a[7]);
    }

    private static void start(ServerPlayer p,CompoundTag h,
            com.example.isekai_life.guild.quest.CommissionTemplateManager.Offer offer,
            int rate,int price,int slot,String insurance,String party) {
        require(insurance.equals("0") || insurance.equals("1"),"保险选项无效");
        boolean insured=insurance.equals("1");
        var crew=new CompoundTag();
        var pool=available(p);
        if(!party.equals("-"))for(String id:party.split(",",-1)){
            require(pool.contains(id)&&!crew.contains(id)&&crew.size()<3,"同伴已不可用");
            crew.putBoolean(id,true);
        }
        var jobs=jobs(p);
        require(jobs.size()<(level(h,"war_room")>0?3:2),"倍率无效或外派已满");
        require(slot>=-1&&slot<36,"背包位置无效");
        var gear=slot<0?ItemStack.EMPTY:p.getInventory().getItem(slot);
        require(slot<0||!gear.isEmpty()&&estimate(100,0,gear)>40,"请选择装备、食物或药水");

        int premium=insured?(level(h,"appraisal")>0?70:100):0;
        var j=new CompoundTag();
        j.putString("target",offer.id());
        if (offer.hunt()) j.putString("huntTarget",offer.target());
        j.putString("rank",offer.rank());
        j.putString("state","AWAY");
        j.putInt("price",price);
        j.putInt("chance",estimate(rate,crew.size(),gear));
        j.put("crew",crew);
        j.putBoolean("insured",insured);
        j.putLong("end",p.server.overworld().getGameTime()+offer.seconds()*20L);
        j.put("loot",new ItemStack(offer.loot(),offer.amount()).save(new CompoundTag()));
        if(slot>=0)child(j,"gear").put("0",gear.save(new CompoundTag()));
        int id=1;
        while(jobs.contains(""+id))id++;
        IsekaiCurrency.change(p,-price-premium);
        if(slot>=0)p.getInventory().removeItem(slot,gear.getCount());
        for(String key:crew.getAllKeys()){
            var uuid=person(p).getCompound("companions").getCompound(key).getUUID("entity");
            if(p.serverLevel().getEntity(uuid) instanceof com.example.isekai_life.guild.companion.CompanionEntity c){
                c.setInvisible(true);
                c.setInvulnerable(true);
                c.setTarget(null);
                c.getNavigation().stop();
                c.getPersistentData().putBoolean("isekai:dispatched",true);
            }
        }
        jobs.put(""+id,j);
        h.remove("reclaimPlan");
        GuildHallSavedData.get(p).setDirty();
        say(p,"已发布并出发 "+info(""+id,j));
    }
    public static CompoundTag jobs(ServerPlayer p){return child(person(p),"dispatch");}
    public static void supply(ServerPlayer p,CompoundTag j,ItemStack item) {
        require(j.getString("state").equals("READY")&&!item.isEmpty(),"小队未备战或物品为空");
        var gear=child(j,"gear");
        require(gear.size()<8,"装备栏已满");
        gear.put(""+gear.size(),item.save(new CompoundTag()));
        item.setCount(0);
    }
    public static String info(String id,CompoundTag j) {
        return "#"+id+" "+GuildLabels.label(j.getString("target"))+" "+GuildLabels.label(j.getString("state"))+" "+j.getString("rank")+" "+j.getInt("price")+" 铜 "+
            (j.getBoolean("insured")?"已投保 ":"")+"装备 "+j.getCompound("gear").size();
    }
    public static void action(ServerPlayer p,CompoundTag h,String[] a) {
        var jobs=jobs(p);
        boolean war=level(h,"war_room")>0;
        if(a[0].equals("post")) {
            require(a.length>=3,"用法：post <目标> <倍率 100~250>");
            int rate;
            try { rate=Integer.parseInt(a[2]); }
            catch(NumberFormatException ex) { throw new IllegalArgumentException("倍率必须是整数 100~250"); }
            require(rate>=100&&rate<=250&&jobs.size()<(war?3:2),"倍率 100~250 或发布数已满");
            require(rewards.containsKey(a[1])&&(!a[1].contains(":")||person(p).getCompound("defeated").getBoolean(a[1])),"未击败目标或目标无效");
            int price=rate*(a[1].contains(":")?10:2);
            IsekaiCurrency.change(p,-price);
            int id=1;
            while(jobs.contains(""+id)) id++;
            var j=child(jobs,""+id);
            j.putInt("rate",rate);
            j.putInt("price",price);
            j.putString("target",a[1]);
            j.putString("state","OPEN");
            say(p,"已托管赏金 "+info(""+id,j));
            return;
        }
        if(a[0].equals("teams")) {
            for(String id:jobs.getAllKeys()) {
                var team=jobs.getCompound(id);
                say(p,info(id,team));
                if(war)say(p,"沙盘建议 · "+switch(team.getString("target")){
                    case "minecraft:wither" -> "携带牛奶与恢复药剂，半血后近战";
                    case "minecraft:ender_dragon" -> "携带缓降药剂，优先摧毁末影水晶";
                    case "minecraft:elder_guardian" -> "携带水肺药剂和牛奶";
                    case "twilightforest:naga" -> "集中攻击头部";
                    default -> "准备护甲和治疗补给";
                });
                for(int i=0;i<3;i++) say(p,"队员 "+(i+1)+" "+Arrays.toString(team.getIntArray("stats"+i)));
                for(String k:team.getCompound("gear").getAllKeys())
                    say(p,ItemStack.of(team.getCompound("gear").getCompound(k)).getHoverName().getString());
            }
            say(p,person(p).getString("report"));
            return;
        }
        var j=jobs.getCompound(a[1]);
        require(j.getString("state").equals("READY"),"小队未处于备战期");
        switch(a[0]) {
            case "supply" -> supply(p,j,p.getMainHandItem());
            case "insure" -> {
                require(!j.getBoolean("insured"),"已投保");
                IsekaiCurrency.change(p,-(level(h,"appraisal")>0?70:100));
                j.putBoolean("insured",true);
            }
            case "depart" -> {
                com.example.isekai_life.guild.facility.Logistics.supply(p,h,j);
                j.putString("state","AWAY");
                j.putLong("end",p.server.overworld().getGameTime()+(war?1920:2400));
            }
        }
        say(p,info(a[1],j));
    }
    @SubscribeEvent public static void update(TickEvent.PlayerTickEvent e) {
        if(e.phase!=TickEvent.Phase.END||!(e.player instanceof ServerPlayer p)||p.tickCount%100!=0||!person(p).contains("dispatch"))return;
        settleReady(p);
    }
    public static void settleReady(ServerPlayer p){
        var h=GuildHallSavedData.get(p).find(p.getUUID());
        if(h==null)return;
        var jobs=jobs(p);
        var r=p.getRandom();
        for(String id:new HashSet<>(jobs.getAllKeys())) {
            var j=jobs.getCompound(id);
            if(j.getString("state").equals("OPEN")&&r.nextInt(100)<j.getInt("rate")/4+level(h,"tavern")*10) {
                int rank=r.nextInt(7);
                j.putString("rank","FEDCBAS".substring(rank,rank+1));
                for(int i=0;i<3;i++) {
                    int[] stats=new int[6];
                    for(int k=0;k<6;k++)stats[k]=5+rank*2+r.nextInt(6);
                    j.putIntArray("stats"+i,stats);
                }
                j.putString("state","READY");
                say(p,info(id,j)+" · supply / insure / depart "+id);
            }
            if(!j.getString("state").equals("AWAY")||p.server.overworld().getGameTime()<j.getLong("end"))continue;
            var gear=j.getCompound("gear");
            int total=0;
            for(int member=0;member<3;member++)total+=Arrays.stream(j.getIntArray("stats"+member)).sum();
            int bonus=0;
            boolean hasFeastCrate=false,hasBandagePack=false;
            for(String k:gear.getAllKeys()){
                var stack=ItemStack.of(gear.getCompound(k));
                bonus+=gearBonus(stack);
                if(stack.is(ModItems.FIELD_FEAST_CRATE.get()))hasFeastCrate=true;
                if(stack.is(ModItems.MEDICAL_BANDAGE_PACK.get()))hasBandagePack=true;
            }
            int chance=j.contains("chance")?j.getInt("chance"):Math.min(95,20+total/5+bonus);
            String outcome=j.getString("result");
            if(outcome.isEmpty()) {
                outcome=r.nextInt(100)<chance?"大成功":r.nextBoolean()?"惨败逃脱":"全军覆没";
                j.putString("result",outcome);
            }
            boolean success=outcome.equals("大成功"),lost=outcome.equals("全军覆没");
            int fee=success?j.getInt("price"):j.getInt("price")/(lost?5:10);
            if(!success) {
                if(hasFeastCrate)fee/=2;
                if(hasBandagePack)fee=fee*9/10;
            }
            try { IsekaiCurrency.change(p,j.getInt("price")-fee); }
            catch(ArithmeticException ex){say(p,"请先取出部分余额再结算");continue;}
            jobs.remove(id);
            if(!lost||j.getBoolean("insured"))for(String k:gear.getAllKeys())
                mail(p,ItemStack.of(gear.getCompound(k)));
            else if(hasFeastCrate&&ProfessionData.has(p,Profession.CHEF)
                    &&ProfessionTalentData.has(p,ChefTalent.FIELD_CATERING)&&r.nextFloat()<0.5f) {
                for(String k:gear.getAllKeys()){
                    var stack=ItemStack.of(gear.getCompound(k));
                    if(stack.is(ModItems.FIELD_FEAST_CRATE.get()))mail(p,stack);
                }
            }
            String target=j.getString("target");
            if(success) {
                Item item=rewards.get(target);
                if("twilightforest:naga".equals(target)){
                    Item scale=net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(
                        net.minecraft.resources.ResourceLocation.tryParse("twilightforest:naga_scale"));
                    if(scale!=null&&scale!=Items.AIR)item=scale;
                }
                Facilities.store(p,h,j.contains("loot")?ItemStack.of(j.getCompound("loot")):new ItemStack(item,target.equals("iron")?12:1));
            }
            String report="#"+id+" "+target+" "+outcome+" 支出 "+fee+" · /isekai_guild mail 领取返还装备";
            person(p).putString("report",report);
            say(p,report);
        }
    }
}
