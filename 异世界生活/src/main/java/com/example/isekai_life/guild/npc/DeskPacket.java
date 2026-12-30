package com.example.isekai_life.guild.npc;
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

import com.example.isekai_life.network.NetworkHandler;
import com.example.isekai_life.guild.quest.GuildQuestManager;
import com.example.isekai_life.guild.quest.CommissionParchmentItem;
import com.example.isekai_life.guild.quest.CommissionTemplateManager;
import com.example.isekai_life.guild.dispatch.DispatchService;
import com.example.isekai_life.guild.companion.CompanionEntity;
import com.example.isekai_life.guild.companion.CompanionMenu;
import com.example.isekai_life.profession.ProfessionData;
import com.example.isekai_life.data.PlayerData;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;

public record DeskPacket(int entity,int page,int outfit,String greeting,List<String> rows,List<String> actions) {
    public void encode(FriendlyByteBuf b) {
        b.writeInt(entity).writeInt(page).writeInt(outfit);
        b.writeUtf(greeting);
        b.writeCollection(rows,FriendlyByteBuf::writeUtf);
        b.writeCollection(actions,FriendlyByteBuf::writeUtf);
    }
    public static DeskPacket decode(FriendlyByteBuf b) {
        return new DeskPacket(b.readInt(),b.readInt(),b.readInt(),b.readUtf(),b.readList(x->x.readUtf()),b.readList(x->x.readUtf()));
    }
    public void handle(Supplier<NetworkEvent.Context> ctx) {
        net.minecraftforge.fml.DistExecutor.unsafeRunWhenOn(net.minecraftforge.api.distmarker.Dist.CLIENT,
            ()->()->com.example.isekai_life.client.gui.ReceptionistScreen.show(this));
        ctx.get().setPacketHandled(true);
    }
    static void row(List<String> rows,List<String> actions,String label,String action){rows.add(label);actions.add(action);}
    static CompoundTag permitted(ServerPlayer p,GuildReceptionistEntity npc) {
        var h=GuildHallSavedData.get(p).find(p.getUUID());
        return h!=null&&npc.hall.equals(h.getString("id"))&&p.distanceTo(npc)<7&&local(p,h)&&!h.contains("construction")?h:null;
    }
    public static void open(ServerPlayer p,GuildReceptionistEntity npc,int page) {
        var h=permitted(p,npc);
        if(h==null){say(p,"仅限本会成员在完工后办理");return;}
        var d=person(p);
        var rows=new ArrayList<String>();
        var actions=new ArrayList<String>();
        String greeting=p.getHealth()<p.getMaxHealth()*.30?"你受伤了！先休息一下吧。":
            (p.level().isDay()?"日安":"晚上好")+"，"+GuildLabels.label(PlayerData.getOath(p).id())+(ProfessionData.profession(p).isReal()?" · "+GuildLabels.label(ProfessionData.profession(p).id()):"")+"。";
        switch(page) {
            case 0 -> {
                row(rows,actions,"发布职业委托 · NPC 代工","artisan");
                var orders=d.getCompound("orders");
                for(String id:orders.getAllKeys()){
                    var c=orders.getCompound(id);
                    boolean stamp=c.getString("state").equals("UNREGISTERED");
                    row(rows,actions,(stamp?"盖章承接 · ":"交付结算 · ")+GuildQuestManager.describe(c),(stamp?"stamp ":"finish ")+id);
                }
                if(h.getInt("level")>=3) {
                    row(rows,actions,"批量登记","stamp all");
                    row(rows,actions,"批量交付","finish all");
                }
                row(rows,actions,"前往主线与支线","quests");
            }
            case 1 -> {
                row(rows,actions,GuildQuestManager.journal(p).replace("ch1_01_guild_foundation","协会奠基").replace("ch1_02_diamond_awakening","钻石觉醒").replace("rank_f_to_e","晋升考核"),"journal");
                for(var entry:com.example.isekai_life.guild.companion.CompanionManager.stories().entrySet()){
                    var n=entry.getValue();
                    String id=entry.getKey();
                    if(d.getCompound("companions").contains(id)||!GuildQuestManager.eligible(p,n.getString("rank")))continue;
                    boolean ready=d.getBoolean("side_"+id);
                    row(rows,actions,(ready?"招募 ":"支线 "+n.getString("rank")+" · 交付绿宝石 ×"+n.getInt("cost")+" ")+n.getString("name"),(ready?"recruit ":"sidequest ")+id);
                }
            }
            case 2 -> {
                row(rows,actions,"考核进度 · "+GuildQuestManager.journal(p).replace("ch1_01_guild_foundation","协会奠基").replace("ch1_02_diamond_awakening","钻石觉醒").replace("rank_f_to_e","晋升考核"),"journal");
                int rank=Math.max(0,"FEDCBAS".indexOf(d.getString("rank")));
                int missing=rank*5-d.getInt("completed");
                row(rows,actions,rank==0?"-请先完成 E 级考核":rank==6?"-已达到最高评级":missing>0?"-还需完成 "+missing+" 单":"+符合晋升条件","advance");
                com.example.isekai_life.guild.currency.IsekaiCurrency.sync(p,0);
            }
            case 3 -> {
                row(rows,actions,"聊聊近况 · 好感 "+d.getInt("friendship")+"/100","chat");
                row(rows,actions,"赠送主手鲜花 · 好感 +3","gift");
                row(rows,actions,"打听情报 · 25 铜","rumor");
                if(d.getInt("friendship")>=30&&!d.getBoolean("friendQuest"))row(rows,actions,"莉雅的茶会 · 蜂蜜瓶换 200 铜","tea");
                row(rows,actions,"领取邮箱物品","mail");
            }
            case 4 -> {
                row(rows,actions,"公会成员 "+h.getCompound("members").size()+" · 地下城推荐 1~2 人 / 野外 Boss 推荐 3~4 人","teams");

                var guests=h.getCompound("visitors");
                for(String id:guests.getAllKeys()) {
                    var g=guests.getCompound(id);
                    row(rows,actions,"招募 · "+g.getString("name")+" / "+GuildLabels.label(g.getString("role"))+" / "+g.getString("trait"),"recruit "+id);
                }
                var team=d.getCompound("companions");
                for(String id:team.getAllKeys()){
                    var c=team.getCompound(id);
                    String status=c.getString("job").isEmpty()?"同行":c.getString("job").equals("guard")?"驻守":"居家 · "+c.getString("job");
                    var body=c.hasUUID("entity")?p.serverLevel().getEntity(c.getUUID("entity")):null;
                    if(body instanceof CompanionEntity companion&&companion.resting())status="休养";
                    if(DispatchService.away(p,id))status="外派中";
                    String displayName=c.getString("name");
                    if(displayName.isBlank()&&body instanceof CompanionEntity mate&&mate.hasCustomName())
                        displayName=mate.getDisplayName().getString();
                    if(displayName.isBlank()&&c.hasUUID("entity"))
                        displayName=h.getCompound("locations").getCompound(c.getUUID("entity").toString()).getString("name");
                    if(displayName.isBlank())displayName=GuildLabels.label(id);
                    if(displayName.equals(id)&&id.startsWith("guest"))displayName="随机同伴";
                    row(rows,actions,displayName+" · 好感 "+c.getInt("bond")+"/100 "+status,"inspect "+id);
                    row(rows,actions,"紧急集结 · "+displayName,"recall "+id);

                }
                var jobs=DispatchService.jobs(p);
                for(String id:jobs.getAllKeys()) {
                    var j=jobs.getCompound(id);
                    row(rows,actions,DispatchService.info(id,j),"teams");
                    for(int i=0;i<3;i++)if(j.contains("stats"+i))row(rows,actions,"成员 "+(i+1)+"   "+Arrays.toString(j.getIntArray("stats"+i)),"");
                    if(j.getString("state").equals("READY")){
                        row(rows,actions,"拖入装备或药水 → 小队 #"+id,"supply "+id);
                        row(rows,actions,(j.getBoolean("insured")?"☑ 已投保":"☐ 购买空间回收保险"),j.getBoolean("insured")?"":"insure "+id);
                        row(rows,actions,"派出小队 #"+id,"depart "+id);
                    }
                    if(j.getString("state").equals("AWAY")){
                        long duration=com.example.isekai_life.guild.slot.HallSlotManager.level(h,"war_room")>0?1920:2400;
                        row(rows,actions,"远征进度 "+Math.max(0,Math.min(100,100-(j.getLong("end")-p.server.overworld().getGameTime())*100/duration))+"%","");
                    }
                }
                row(rows,actions,"发布委托 · 配置小队与赏金","publish");
            }
        }
        NetworkHandler.sendToPlayer(p,new DeskPacket(npc.getId(),page,npc.outfit(),greeting,rows,actions));
    }
    static boolean nearBoard(ServerPlayer p) {
        var h=GuildHallSavedData.get(p).find(p.getUUID());
        if(h==null||!local(p,h)||h.contains("construction"))return false;
        if(!p.getPersistentData().contains("isekai:active_board"))return false;
        var pos=net.minecraft.core.BlockPos.of(p.getPersistentData().getLong("isekai:active_board"));
        return p.blockPosition().closerThan(pos,7)&&p.level().getBlockState(pos).is(ModBlocks.BOARD.get());
    }
    public static void board(ServerPlayer p,int page) {
        if(!nearBoard(p)){say(p,"请在本会委托板前操作");return;}
        var rows=new ArrayList<String>();
        var actions=new ArrayList<String>();
        var pool=com.example.isekai_life.guild.quest.CommissionTemplateManager.board(p);
        if(page==0){
            for(String id:pool.getAllKeys())if(pool.contains(id,10))
                row(rows,actions,"摘取 "+pool.getCompound(id).getString("rank")+" · "+GuildQuestManager.describe(pool.getCompound(id)),"take "+id);
        } else {
            publishList(p,-1);
            return;
        }
        NetworkHandler.sendToPlayer(p,new DeskPacket(-1,page,1,"摘取后请到前台登记，盖章后开始计数。",rows,actions));
    }
    /** 校验 origin 所在的 2×2 木板是否仍存在且玩家在大厅附近（兼容 active_board 指向任意一块木板）。 */
    private static boolean nearAnyBoardPart(ServerPlayer p,BlockPos origin,Direction face) {
        var h=GuildHallSavedData.get(p).find(p.getUUID());
        if(h==null||!local(p,h)||h.contains("construction"))return false;
        for(int i=0;i<4;i++){
            BlockPos part=origin.relative(face.getCounterClockWise(),i%2).above(i/2);
            if(p.level().getBlockState(part).is(ModBlocks.BOARD.get())&&p.blockPosition().closerThan(part,7))return true;
        }
        return false;
    }
    /**
     * 计算 2×2 木板正面精确中心并下发 BoardFocusPacket。
     * 正面中心 = origin 中心 + 沿逆时针 0.5（水平中点）+ 沿 Y 0.5（垂直中点）+ 沿朝向反方向 0.3125（贴近木板正面）。
     */
    public static void boardFocus(ServerPlayer p,BlockPos origin,Direction face,boolean initialOpen) {
        if(p==null)return;
        if(origin==null||face==null||!(nearBoard(p)||nearAnyBoardPart(p,origin,face))){
            say(p,"请在本会委托板前操作");
            return;
        }
        Direction side=face.getCounterClockWise();
        Direction inward=face.getOpposite();
        double centerX=origin.getX()+0.5+side.getStepX()*0.5+inward.getStepX()*0.3125;
        double centerY=origin.getY()+0.5+0.5;
        double centerZ=origin.getZ()+0.5+side.getStepZ()*0.5+inward.getStepZ()*0.3125;
        var pool=CommissionTemplateManager.board(p);
        var keys=new ArrayList<>(pool.getAllKeys());
        keys.sort(Comparator.comparingInt(k->{try{return Integer.parseInt(k);}catch(NumberFormatException ex){return Integer.MAX_VALUE;}}));
        var entries=new ArrayList<BoardFocusPacket.Entry>();
        for(String boardKey:keys){
            if(!pool.contains(boardKey,10))continue;
            var card=pool.getCompound(boardKey);
            String commissionId=card.getString("id");
            String rank=card.getString("rank");
            entries.add(new BoardFocusPacket.Entry(boardKey,commissionId,GuildLabels.label(commissionId),rank,
                    card.getInt("count"),card.getInt("reward"),card.getInt("chisels"),GuildQuestManager.eligible(p,rank)));
        }
        NetworkHandler.sendToPlayer(p,new BoardFocusPacket(origin.asLong(),centerX,centerY,centerZ,
                face.get2DDataValue(),entries,initialOpen));
    }
    static void publishList(ServerPlayer p,int entity){
        var h=GuildHallSavedData.get(p).find(p.getUUID());
        if(h==null)return;
        var rows=new ArrayList<String>();
        var actions=new ArrayList<String>();
        for(var o:com.example.isekai_life.guild.quest.CommissionTemplateManager.offers(p,h))
            row(rows,actions,(o.hunt()?"讨伐":"采集")+"|"+o.target()+"|"+o.rank()+"|"+o.base()+"|"+o.seconds(),o.id());
        var crew=String.join(",",DispatchService.available(p));
        int fee=com.example.isekai_life.guild.slot.HallSlotManager.level(h,"appraisal")>0?70:100;
        NetworkHandler.sendToPlayer(p,new DeskPacket(entity,entity==-1?1:5,fee,crew,rows,actions));
    }
    public record Action(int entity,int page,String action) {
        public void encode(FriendlyByteBuf b){b.writeInt(entity).writeInt(page);b.writeUtf(action,512);}
        public static Action decode(FriendlyByteBuf b){return new Action(b.readInt(),b.readInt(),b.readUtf(512));}
        public void handle(Supplier<NetworkEvent.Context> ctx) {
            ctx.get().setPacketHandled(true);
            var p=ctx.get().getSender();
            if (entity == -3 && p != null && p.isAlive() && !p.isSpectator() && action.startsWith("abandon ")) {
                String orderKey = action.substring(8).trim();
                if (!orderKey.isEmpty()) {
                    for (ItemStack s : p.getInventory().items) {
                        if (s.getItem() instanceof CommissionParchmentItem
                                && orderKey.equals(CommissionParchmentItem.getOrderKey(s))) {
                            GuildQuestManager.abandonSingle(p, orderKey);
                            s.shrink(1);
                            say(p, "已放弃该委托并收毁委托书。");
                            p.getInventory().setChanged();
                            return;
                        }
                    }
                    for (ItemStack s : p.getInventory().offhand) {
                        if (s.getItem() instanceof CommissionParchmentItem
                                && orderKey.equals(CommissionParchmentItem.getOrderKey(s))) {
                            GuildQuestManager.abandonSingle(p, orderKey);
                            s.shrink(1);
                            say(p, "已放弃该委托并收毁委托书。");
                            p.getInventory().setChanged();
                            return;
                        }
                    }
                }
                return;
            }
            if (p!=null && (action.equals("artisan") || page==6 && action.startsWith("artisan "))) {
                if (p.isAlive() && !p.isSpectator() && (entity==-1 ? nearBoard(p) :
                        p.level().getEntity(entity) instanceof GuildReceptionistEntity worker && permitted(p,worker)!=null))
                    com.example.isekai_life.guild.artisan.ArtisanOrderService.handle(p,entity,action);
                return;
            }
            if(p!=null&&(entity==-1&&page==1&&nearBoard(p)||page==5&&p.level().getEntity(entity) instanceof GuildReceptionistEntity desk&&permitted(p,desk)!=null)){
                if(action.startsWith("publish ") || action.startsWith("publish_custom ")){
                    try{
                        var hall=GuildHallSavedData.get(p).find(p.getUUID());
                        if (hall==null) return;
                        if (action.startsWith("publish_custom ")) DispatchService.publishCustom(p,hall,action);
                        else DispatchService.publish(p,hall,action);
                        if(entity==-1)board(p,0);
                        else open(p,(GuildReceptionistEntity)p.level().getEntity(entity),4);
                        return;
                    }catch(IllegalArgumentException|ArithmeticException ex){
                        say(p,ex.getMessage());
                        if(action.startsWith("publish_custom ")) return;
                    }
                }
                publishList(p,entity);
                return;
            }
            if(entity==-2&&p!=null){Management.open(p,page,action);return;}
            if(entity==-1&&p!=null&&page>=0&&page<=1&&nearBoard(p)){
                if(action.startsWith("take ")||action.startsWith("post "))Guild.run(p,action);
                if(page==0){
                    BlockPos active=BlockPos.of(p.getPersistentData().getLong("isekai:active_board"));
                    var state=p.level().getBlockState(active);
                    if(state.is(ModBlocks.BOARD.get())){
                        Direction face=state.getValue(com.example.isekai_life.guild.block.GuildBoardBlock.FACING);
                        BlockPos origin=active.relative(face.getClockWise(),
                                state.getValue(com.example.isekai_life.guild.block.GuildBoardBlock.RIGHT)?1:0)
                            .below(state.getValue(com.example.isekai_life.guild.block.GuildBoardBlock.TOP)?1:0);
                        boardFocus(p,origin,face,!action.startsWith("take "));
                    } else board(p,page);
                    return;
                }
                board(p,page);
                return;
            }
            if(p==null||page<0||page>4||!(p.level().getEntity(entity) instanceof GuildReceptionistEntity npc)||permitted(p,npc)==null)return;
            if(action.startsWith("inspect ")){
                String id=action.substring(8).trim();
                var team=person(p).getCompound("companions");
                if(page!=4||!team.contains(id))return;
                if(DispatchService.away(p,id)){say(p,"同伴外派中，归来后可查看装备");return;}
                var record=team.getCompound(id);
                var body=record.hasUUID("entity")?p.serverLevel().getEntity(record.getUUID("entity")):null;
                if(body instanceof CompanionEntity companion&&companion.isAlive()&&p.getUUID().equals(companion.contractOwner())){
                    CompanionMenu.openFromDesk(p,companion);
                    return;
                }
                say(p,"同伴不在附近，请先点击『集结』");
            }else if(action.startsWith("recall ")){
                try{com.example.isekai_life.guild.companion.Recall.start(p,permitted(p,npc),action.substring(7));}
                catch(IllegalArgumentException ex){say(p,ex.getMessage());}
            }else if(action.startsWith("drop ")){
                var parts=action.split(" ");
                if(parts.length!=3||!parts[2].matches("[0-9]{1,2}"))return;
                int slot=Integer.parseInt(parts[2]);
                if(slot>=36)return;
                try{DispatchService.supply(p,DispatchService.jobs(p).getCompound(parts[1]),p.getInventory().getItem(slot));}
                catch(IllegalArgumentException ignored){return;}
                p.getInventory().setChanged();
            }else if(action.equals("chat")) {
                var d=person(p);
                long day=p.server.overworld().getDayTime()/24000+1;
                if(d.getLong("chatDay")!=day) {
                    d.putLong("chatDay",day);
                    d.putInt("friendship",Math.min(100,d.getInt("friendship")+1));
                }
                say(p,"今天也要平安回来。");
            } else if(!action.isEmpty()) {
                if(!Set.of("convert","deposit","depositAll","rumor","gift","tea","roster","advance","recruit","sidequest","board","journal","status","stamp","finish","withdraw","mail","post","teams","supply","insure","depart").contains(action.split(" ",2)[0]))return;
                if(Guild.run(p,action)==1&&action.startsWith("stamp ")) {
                    var l=p.serverLevel();
                    l.broadcastEntityEvent(npc,(byte)61);
                    npc.playSound(net.minecraft.sounds.SoundEvents.ANVIL_USE,.45f,1.4f);
                    l.sendParticles(net.minecraft.core.particles.ParticleTypes.TOTEM_OF_UNDYING,npc.getX(),npc.getY()+1,npc.getZ(),15,.3,.2,.3,.05);
                }
            }
            open(p,npc,page);
        }
    }
}
