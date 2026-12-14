package com.example.isekai_life.guild;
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

import com.example.isekai_life.data.PlayerData;
import com.example.isekai_life.guild.currency.IsekaiCurrency;
import com.example.isekai_life.guild.party.GuildPartyService;
import net.minecraft.commands.Commands;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraft.resources.ResourceLocation;

@Mod.EventBusSubscriber(modid="isekai_life")
public class Guild {
    public static CompoundTag child(CompoundTag parent,String name) {
        if(!parent.contains(name,10)) parent.put(name,new CompoundTag());
        return parent.getCompound(name);
    }
    public static CompoundTag person(ServerPlayer p) { return PlayerData.guild(p); }
    public static String key(ServerPlayer p) { return p.getUUID().toString(); }
    public static void require(boolean ok,String why) { if(!ok) throw new IllegalArgumentException(why); }
    public static void give(ServerPlayer p,ItemStack s) {
        if(!p.getInventory().add(s)) mail(p,s);
    }
    public static void say(ServerPlayer p,String s) { p.sendSystemMessage(Component.literal(s)); }
    public static void mail(ServerPlayer p,ItemStack stack) {
        if(!stack.isEmpty()) child(person(p),"mail").put(UUID.randomUUID().toString(),stack.save(new CompoundTag()));
    }
    public static boolean local(ServerPlayer p,CompoundTag h) {
        return p.level().dimension().location().toString().equals(h.getString("dimension"))
            && p.blockPosition().closerThan(BlockPos.of(h.getLong("origin")),36);
    }
    public static boolean manager(ServerPlayer p, CompoundTag h) {
        return Set.of("LEADER","OFFICER").contains(h.getCompound("members").getString(key(p)));
    }
    @SubscribeEvent public static void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("isekai_guild")
            .executes(c->run(c.getSource().getPlayerOrException(),"status"))
            .then(Commands.argument("action",StringArgumentType.greedyString())
            .executes(c->run(c.getSource().getPlayerOrException(),StringArgumentType.getString(c,"action")))));
    }
    public static int run(ServerPlayer p,String input) {
        var db=GuildHallSavedData.get(p);
        var h=db.find(p.getUUID());
        String[] a=input.trim().split("\\s+");
        try {
            switch(a[0]) {
                case "mail" -> {
                    var box=child(person(p),"mail");
                    for(String id:new HashSet<>(box.getAllKeys())) {
                        if(p.getInventory().getFreeSlot()<0) break;
                        var stack=ItemStack.of(box.getCompound(id));
                        if(p.getInventory().add(stack)&&stack.isEmpty())box.remove(id);
                        else box.put(id,stack.save(new CompoundTag()));
                    }
                    say(p,"待领取 "+box.size());
                }
                case "depositAll" -> say(p,"已存入 "+IsekaiCurrency.depositAll(p)+" 铜");
                case "deposit" -> {
                    var item=ForgeRegistries.ITEMS.getValue(ResourceLocation.fromNamespaceAndPath("isekai_life",a[1]+"_coin"));
                    require(item instanceof IsekaiCurrency,"无效币种");
                    int count=p.getInventory().countItem(item);
                    IsekaiCurrency.change(p,(long)count*((IsekaiCurrency)item).value);
                    for(int i=0;i<p.getInventory().getContainerSize();i++)
                        if(p.getInventory().getItem(i).is(item))p.getInventory().removeItemNoUpdate(i);
                    p.getInventory().setChanged();
                }
                case "money" -> {
                    require(p.hasPermissions(2),"仅管理员");
                    say(p,"余额 "+IsekaiCurrency.change(p,Long.parseLong(a[1])));
                }
                case "withdraw" -> IsekaiCurrency.withdraw(p,ForgeRegistries.ITEMS.getValue(ResourceLocation.fromNamespaceAndPath("isekai_life",a[1]+"_coin")),Integer.parseInt(a[2]));
                case "create" -> {
                    require(p.hasPermissions(2),"仅管理员");
                    var pos=p.blockPosition();
                    var created=db.create(p,pos,p.getDirection());
                    try {
                        var job=com.example.isekai_life.guild.builder.GuildBuildScheduler.job(0,"","main_hall/hall_lv1");
                        job.putBoolean("initial",true);
                        require(p.level().isEmptyBlock(pos),"脚下位置被占用");
                        com.example.isekai_life.guild.builder.GuildBuildScheduler.start(p.serverLevel(),created,job);
                        p.level().setBlockAndUpdate(pos,ModBlocks.STONE_GUILD.get().defaultBlockState());
                    } catch(IllegalArgumentException ex) {
                        db.halls.remove(created.getString("id"));
                        throw ex;
                    }
                }
                case "help" -> say(p,"/isekai_guild 后接 board | journal | donate | hall | dorm | slot 编号 类型 | shop 商户 [小队号] | stock | craft 配方 | harvest | dojo | teams | mail | roster | sidequest 角色 | recruit 角色");
                case "status" -> say(p,"余额 "+person(p).getLong("walletBalance")+(h==null?" 未入会":" 大厅 Lv."+h.getInt("level")+" "+h.getCompound("members").getString(key(p))+" 建材 "+h.getCompound("pool").getInt("steel")+" "+h.getCompound("construction").getString("phase")+" /isekai_guild help"));
                default -> {
                    require(h!=null,"请先创建或加入公会");
                    switch(a[0]) {
                        case "accept","promote","demote" -> GuildPartyService.manage(p,h,a[0],a[1]);
                        default -> {
                            require((local(p,h)||Set.of("home","follow","dismiss","node","return").contains(a[0]))&&!h.contains("construction"),"请在完工后的大厅附近操作");
                            switch(a[0]) {
                                case "hall","slot","donate","dorm" -> com.example.isekai_life.guild.slot.HallSlotManager.execute(p,h,a);
                                case "gift","tea" -> {
                                    var d=person(p);
                                    var stack=p.getMainHandItem();
                                    if(a[0].equals("tea")){
                                        require(d.getInt("friendship")>=30&&!d.getBoolean("friendQuest")&&stack.is(Items.HONEY_BOTTLE),"请带蜂蜜瓶");
                                        IsekaiCurrency.change(p,200);
                                        d.putBoolean("friendQuest",true);
                                    }else{
                                        require(stack.is(net.minecraft.tags.ItemTags.FLOWERS),"请手持鲜花");
                                        d.putInt("friendship",Math.min(100,d.getInt("friendship")+3));
                                    }
                                    stack.shrink(1);
                                }
                                case "rumor" -> com.example.isekai_life.guild.merchant.GuildServices.locate(p,h);
                                case "node","warp","return" -> com.example.isekai_life.guild.merchant.GuildServices.travel(p,h,a);
                                case "release" -> com.example.isekai_life.guild.dormitory.DormitoryService.release(p,h);
                                case "shop" -> com.example.isekai_life.guild.merchant.GuildMerchant.trade(p,h,a);
                                case "stock","craft" -> com.example.isekai_life.guild.facility.StoreTerminal.access(p,h,a);
                                case "quota" -> {
                                    require(com.example.isekai_life.guild.facility.Logistics.TYPES.contains(a[1]),"补给类型错误");
                                    var quota=child(person(p),"quota");
                                    quota.putInt(a[1],(quota.getInt(a[1])+1)%5);
                                }
                                case "respec" -> {
                                    require(com.example.isekai_life.guild.slot.HallSlotManager.level(h,"training_dojo")>0,"需要演武场");
                                    com.example.isekai_life.skill.SkillTreeHandler.guildReset(p);
                                }
                                case "dojo" -> com.example.isekai_life.guild.facility.TrainingDojo.start(p,h);
                                case "culture","ranch" -> com.example.isekai_life.guild.facility.Ranch.action(p,h,a[0]);
                                case "exchange" -> com.example.isekai_life.guild.merchant.GuildMerchant.exchange(p,h);
                                case "harvest" -> com.example.isekai_life.guild.facility.Facilities.harvest(p,h);
                                case "board","journal","take","stamp","finish" -> com.example.isekai_life.guild.quest.GuildQuestManager.action(p,h,a);
                                case "teams","post","supply","insure","depart" -> com.example.isekai_life.guild.dispatch.DispatchService.action(p,h,a);
                                case "roster","recruit","train","advance","sidequest","home","follow","dismiss" -> com.example.isekai_life.guild.companion.CompanionManager.action(p,h,a);
                                default -> say(p,"未知公会操作");
                            }
                        }
                    }
                }
            }
            return 1;
        } catch(IllegalArgumentException | ArithmeticException | IndexOutOfBoundsException | net.minecraft.ResourceLocationException e) {
            say(p,"无法执行 "+e.getMessage());
            return 0;
        } finally { db.setDirty(); }
    }
}
