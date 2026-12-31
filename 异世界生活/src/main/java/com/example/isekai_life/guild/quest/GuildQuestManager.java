package com.example.isekai_life.guild.quest;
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

import com.google.gson.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.*;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraftforge.event.*;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.registries.ForgeRegistries;
import com.example.isekai_life.guild.currency.IsekaiCurrency;
import com.example.isekai_life.guild.mainline.MainlineConfigManager;
import com.example.isekai_life.guild.mainline.MainlineEventTracker;
import com.example.isekai_life.guild.mainline.MainlineProgressService;
import com.example.isekai_life.profession.MinerTalent;
import com.example.isekai_life.profession.Profession;
import com.example.isekai_life.profession.ProfessionData;
import com.example.isekai_life.profession.ProfessionTalentData;
import static com.example.isekai_life.guild.quest.CommissionTemplateManager.board;

@Mod.EventBusSubscriber(modid="isekai_life")
public class GuildQuestManager extends SimpleJsonResourceReloadListener {
    record Quest(String id,int order,String event,String target,int count,String rank){}
    private static volatile List<Quest> quests=List.of();
    private static volatile Map<String, JsonObject> legacyRaw = Map.of();
    public static Map<String, JsonObject> legacyQuestsRaw() { return legacyRaw; }
    public GuildQuestManager(){super(new Gson(),"quests");}
    protected void apply(Map<ResourceLocation,JsonElement> data,ResourceManager rm,ProfilerFiller profiler){
        var list=new ArrayList<Quest>();
        var raw=new LinkedHashMap<String,JsonObject>();
        data.forEach((id,value)->{
            if(!id.getNamespace().equals("isekai_life"))return;
            var j=value.getAsJsonObject();
            raw.put(id.getPath(),j);
            String target=j.get("target").getAsString();
            if(j.has("fallback")&&!net.minecraftforge.fml.ModList.get().isLoaded(target.split(":")[0]))
                target=j.get("fallback").getAsString();
            list.add(new Quest(id.getPath(),j.get("order").getAsInt(),j.get("event").getAsString(),target,
                j.get("count").getAsInt(),j.has("rank")?j.get("rank").getAsString():""));
        });
        list.sort(Comparator.comparingInt(Quest::order));
        quests=List.copyOf(list);
        legacyRaw=Map.copyOf(raw);
    }
    @SubscribeEvent public static void reload(AddReloadListenerEvent e) {
        e.addListener(new GuildQuestManager());
        e.addListener(new CommissionTemplateManager());
    }
    @SubscribeEvent public static void interact(PlayerInteractEvent.RightClickBlock e) {
        if(!(e.getEntity() instanceof ServerPlayer p)||e.getHand()!=net.minecraft.world.InteractionHand.MAIN_HAND)return;
        var s=p.level().getBlockState(e.getPos());
        if(s.is(ModBlocks.BOARD.get())) {
            Direction face=s.getValue(com.example.isekai_life.guild.block.GuildBoardBlock.FACING);
            BlockPos origin=e.getPos()
                    .relative(face.getClockWise(),s.getValue(com.example.isekai_life.guild.block.GuildBoardBlock.RIGHT)?1:0)
                    .below(s.getValue(com.example.isekai_life.guild.block.GuildBoardBlock.TOP)?1:0);
            p.getPersistentData().putLong("isekai:active_board",origin.asLong());
            com.example.isekai_life.guild.npc.DeskPacket.boardFocus(p,origin,face,true);
            e.setCanceled(true);
        }
        if(s.is(ModBlocks.ANCHOR.get())) com.example.isekai_life.guild.npc.Management.open(p,1,"");
        if(s.is(ModBlocks.DESK.get())) Guild.run(p,"journal");
    }
    @SubscribeEvent public static void daily(TickEvent.PlayerTickEvent e) {
        if(e.phase==TickEvent.Phase.END && e.player instanceof ServerPlayer p &&
            p.server.overworld().getDayTime()%24000==0 && GuildHallSavedData.get(p).find(p.getUUID())!=null) board(p);
    }
    public static boolean eligible(ServerPlayer p,String rank){
        String ranks=com.example.isekai_life.guild.companion.CompanionManager.RANKS;
        int current=Math.max(0,ranks.indexOf(person(p).getString("rank")));
        return rank.length()==1&&ranks.indexOf(rank)>=0&&ranks.indexOf(rank)<=current;
    }
    public static String journal(ServerPlayer p) {
        if(!MainlineConfigManager.snapshot().chapters().isEmpty())
            return MainlineProgressService.journalSummary(p);
        var d=person(p);
        String result="评级 "+(d.contains("rank")?d.getString("rank"):"F")+" 声望 "+d.getInt("reputation");
        for(var q:quests) if(!d.getBoolean(q.id)) return result+" | "+q.id+" "+GuildLabels.label(q.target)+" "+d.getInt(q.id+"_progress")+"/"+q.count;
        return result+" | 本章完成";
    }
    static void progress(ServerPlayer p,String event,String target) {
        var h=GuildHallSavedData.get(p).find(p.getUUID());
        if(h==null)return;
        var d=person(p);
        if(MainlineConfigManager.snapshot().chapters().isEmpty()) {
            for(var q:quests) if(!d.getBoolean(q.id)) {
                if(!q.event.equals(event)||!q.target.equals(target))break;
                int n=d.getInt(q.id+"_progress")+1;
                d.putInt(q.id+"_progress",n);
                if(n>=q.count) {
                    d.putBoolean(q.id,true);
                    if(!q.rank.isEmpty()) d.putString("rank",q.rank);
                    say(p,"已完成 "+q.id+" · "+journal(p));
                }
                break;
            }
        }
        if(d.getBoolean("rank_f_to_e")) {
            int milestone=Math.min(5,2+d.getInt("completed")/5);
            h.putInt("milestone",Math.max(milestone,h.getInt("milestone")));
            GuildHallSavedData.get(p).setDirty();
        }
        var orders=d.getCompound("orders");
        for(String id:new HashSet<>(orders.getAllKeys())) {
            var card=orders.getCompound(id);
            if("ACTIVE".equals(card.getString("state"))&&target.equals(card.getString("target"))&&card.getInt("progress")<card.getInt("count"))
            {
                card.putInt("progress",card.getInt("progress")+1);
                if(card.getInt("progress")==card.getInt("count")&&h.getInt("level")>=3&&d.getBoolean("autoDeposit")){
                    try{complete(p,orders,id,card);}
                    catch(ArithmeticException overflow){say(p,"余额已满，请取款后在前台交付");}
                }
            }
        }
        syncParchments(p);
    }
    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public static void death(LivingDeathEvent e) {
        if(e.getSource().getEntity() instanceof ServerPlayer p) {
            String id=ForgeRegistries.ENTITY_TYPES.getKey(e.getEntity().getType()).toString();
            if(Set.of("twilightforest:naga","minecraft:elder_guardian","minecraft:wither","minecraft:ender_dragon").contains(id))
                child(person(p),"defeated").putBoolean(id,true);
            progress(p,"kill",id);
        }
    }
    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public static void mine(BlockEvent.BreakEvent e) {
        if(e.getPlayer() instanceof ServerPlayer p&&!p.isCreative()&&p.hasCorrectToolForDrops(e.getState())&&
            net.minecraft.world.item.enchantment.EnchantmentHelper.getItemEnchantmentLevel(
                net.minecraft.world.item.enchantment.Enchantments.SILK_TOUCH,p.getMainHandItem())==0) {
            if(e.getState().is(net.minecraft.tags.BlockTags.DIAMOND_ORES)&&e.getPos().getY()<p.level().getSeaLevel()) progress(p,"mine","minecraft:diamond");
            var state=e.getState();
            var block=state.getBlock();
            String target=null;
            if (state.is(net.minecraft.tags.BlockTags.IRON_ORES)) target="raw_iron";
            else if (state.is(net.minecraft.tags.BlockTags.COPPER_ORES)) target="raw_copper";
            else if (state.is(net.minecraft.tags.BlockTags.COAL_ORES)) target="coal";
            else if (state.is(net.minecraft.tags.BlockTags.LAPIS_ORES)) target="lapis_lazuli";
            else if (state.is(net.minecraft.tags.BlockTags.REDSTONE_ORES)) target="redstone";
            else if (state.is(net.minecraft.world.level.block.Blocks.GOLD_ORE) || state.is(net.minecraft.world.level.block.Blocks.DEEPSLATE_GOLD_ORE)) target="raw_gold";
            else if (state.is(net.minecraft.world.level.block.Blocks.NETHER_QUARTZ_ORE)) target="quartz";
            else if (state.is(net.minecraft.world.level.block.Blocks.ANCIENT_DEBRIS)) target="ancient_debris";
            else if (state.is(net.minecraft.world.level.block.Blocks.AMETHYST_CLUSTER)) target="amethyst_shard";
            else if (state.is(net.minecraft.world.level.block.Blocks.WHEAT) && block instanceof net.minecraft.world.level.block.CropBlock crop && crop.isMaxAge(state)) target="wheat";
            if (target!=null) progress(p,"mine","minecraft:"+target);
        }
    }
    public static String describe(CompoundTag card) {
        return GuildLabels.label(card.getString("id"))+"  "+card.getInt("progress")+"/"+card.getInt("count")+"  奖励 "+card.getInt("reward")+" 铜"+(card.getInt("chisels")>0?" + 刻凿×"+card.getInt("chisels"):"");
    }
    private static void complete(ServerPlayer p,CompoundTag orders,String id,CompoundTag card){
        var d=person(p);
        String commissionId=card.getString("id");
        int reward=card.getInt("reward");
        if("deliver_miner_gem_blank".equals(commissionId)
                &&ProfessionData.has(p,Profession.MINER)
                &&ProfessionTalentData.has(p,MinerTalent.T4_VEIN_MERCHANT)) {
            reward*=2;
        }
        reward = com.example.isekai_life.backpack.BackpackRules.applySeniorBadgeBonus(
                reward,
                com.example.isekai_life.backpack.BackpackCharmHandler.isActive(
                        p, com.example.isekai_life.backpack.BackpackCharmType.SENIOR_BADGE));
        IsekaiCurrency.reward(p,reward);
        if(commissionId.startsWith("deliver_feast_")&&ProfessionData.has(p,Profession.CHEF)) {
            ProfessionData.addXp(p,20);
            say(p,"厨师委托额外经验 +20");
        }
        if("deliver_weaver_bandage".equals(commissionId)&&ProfessionData.has(p,Profession.WEAVER)) {
            ProfessionData.addXp(p,20);
            say(p,"编织工委托额外经验 +20");
        }
        if (card.getInt("chisels") > 0) {
            p.getInventory().placeItemBackInInventory(new net.minecraft.world.item.ItemStack(
                com.example.isekai_life.registry.ModItems.AETHER_CHISEL.get(), card.getInt("chisels")));
            if (p.getRandom().nextInt(8) == 0) p.getInventory().placeItemBackInInventory(
                new net.minecraft.world.item.ItemStack(com.example.isekai_life.registry.ModItems.INSCRIPTION_TOME.get()));
        }
        orders.remove(id);
        d.putInt("completed",d.getInt("completed")+1);
        d.putInt("reputation",d.getInt("reputation")+10);
        progress(p,"complete","F");
        MainlineEventTracker.onCommissionCompleted(p,card.getString("rank"));
    }
    /** 把玩家背包（含副手）中所有委托羊皮纸与服务端 orders 的最新进度/状态对齐。 */
    public static void syncParchments(ServerPlayer p) {
        if(p==null)return;
        var orders=person(p).getCompound("orders");
        if(orders.isEmpty())return;
        for(ItemStack stack:p.getInventory().items) syncParchment(orders,stack);
        for(ItemStack stack:p.getInventory().offhand) syncParchment(orders,stack);
    }
    private static void syncParchment(CompoundTag orders,ItemStack stack) {
        if(!(stack.getItem() instanceof CommissionParchmentItem))return;
        String orderKey=CommissionParchmentItem.getOrderKey(stack);
        if(orderKey.isEmpty()||!orders.contains(orderKey,10))return;
        CommissionParchmentItem.syncFromCard(stack,orderKey,orders.getCompound(orderKey));
    }
    /** 放弃单张委托：从玩家 orders 中移除指定订单并标记存档脏。返回是否实际移除。 */
    public static boolean abandonSingle(ServerPlayer p, String orderKey) {
        if (p == null || orderKey == null || orderKey.isEmpty()) return false;
        var d = person(p);
        if (!d.contains("orders", 10)) return false;
        var orders = d.getCompound("orders");
        if (!orders.contains(orderKey)) return false;
        orders.remove(orderKey);
        GuildHallSavedData.get(p).setDirty();
        return true;
    }
    /** 前台单张盖章：UNREGISTERED -> ACTIVE。返回是否成功。供 NPC 直接递纸调用。 */
    public static boolean stampSingle(ServerPlayer p,CompoundTag h,String orderKey) {
        if(p==null||h==null||orderKey==null||orderKey.isEmpty())return false;
        var d=person(p);
        if(!d.contains("orders",10))return false;
        var orders=d.getCompound("orders");
        if(!orders.contains(orderKey,10))return false;
        var card=orders.getCompound(orderKey);
        if(!"UNREGISTERED".equals(card.getString("state")))return false;
        card.putString("state","ACTIVE");
        GuildHallSavedData.get(p).setDirty();
        return true;
    }
    /** 前台单张结算：ACTIVE 且进度达标时发奖并移除订单。返回是否成功。供 NPC 直接递纸调用。 */
    public static boolean finishSingle(ServerPlayer p,CompoundTag h,String orderKey) {
        if(p==null||h==null||orderKey==null||orderKey.isEmpty())return false;
        var d=person(p);
        if(!d.contains("orders",10))return false;
        var orders=d.getCompound("orders");
        if(!orders.contains(orderKey,10))return false;
        var card=orders.getCompound(orderKey);
        if(!"ACTIVE".equals(card.getString("state")))return false;
        if(card.getInt("progress")<card.getInt("count"))return false;
        complete(p,orders,orderKey,card);
        GuildHallSavedData.get(p).setDirty();
        return true;
    }
    public static void action(ServerPlayer p,CompoundTag h,String[] a) {
        var d=person(p);
        var orders=child(d,"orders");
        var b=board(p);
        if(a[0].equals("board")||a[0].equals("journal")) {
            say(p,journal(p));
            for(String id:b.getAllKeys()) if(b.contains(id,10)) say(p,"take "+id+" "+describe(b.getCompound(id)));
            for(String id:orders.getAllKeys())say(p,"#"+id+" "+describe(orders.getCompound(id)));
            say(p,"/isekai_guild take 编号 · stamp 编号 · finish 编号 · post iron 100");
            return;
        }
        if(a[0].equals("take")) {
            require(b.contains(a[1],10)&&eligible(p,b.getCompound(a[1]).getString("rank"))&&orders.size()<8,"无此委托或已满");
            var card=b.getCompound(a[1]);
            card.putString("state","UNREGISTERED");
            b.remove(a[1]);
            int i=1;
            while(orders.contains(""+i))i++;
            String orderKey=""+i;
            orders.put(orderKey,card);
            h.remove("reclaimPlan");
            GuildHallSavedData.get(p).setDirty();
            give(p,CommissionParchmentItem.create(orderKey,card));
            say(p,"已摘取委托羊皮纸，请交给前台莉雅盖章。");
            return;
        }
        require(p.blockPosition().closerThan(com.example.isekai_life.guild.builder.GuildBlueprintManager.at(h,0,1,7),6),"请到前台办理");
        boolean batch=a[1].equals("all")&&h.getInt("level")>=3;
        int changed=0;
        for(String id:new HashSet<>(orders.getAllKeys())) {
            if(!batch&&!a[1].equals(id))continue;
            var card=orders.getCompound(id);
            if(a[0].equals("stamp")&&card.getString("state").equals("UNREGISTERED")) {
                card.putString("state","ACTIVE");
                changed++;
            } else if(a[0].equals("finish")&&card.getString("state").equals("ACTIVE")&&card.getInt("progress")>=card.getInt("count")) {
                complete(p,orders,id,card);
                changed++;
            }
        }
        require(changed>0,"没有符合条件的委托");
        say(p,"办理成功 ×"+changed);
        syncParchments(p);
    }
}
