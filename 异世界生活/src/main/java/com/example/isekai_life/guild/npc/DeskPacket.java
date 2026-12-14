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
import com.example.isekai_life.guild.dispatch.DispatchService;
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
        String greeting=p.getHealth()<p.getMaxHealth()*.35?"你受伤了！先休息一下吧。":
            (p.level().isDay()?"日安":"晚上好")+"，"+PlayerData.getOath(p).id()+" · "+ProfessionData.profession(p).name()+"。";
        switch(page) {
            case 0 -> {
                var orders=d.getCompound("orders");
                for(String id:orders.getAllKeys()){
                    var c=orders.getCompound(id);
                    boolean stamp=c.getString("state").equals("UNREGISTERED");
                    row(rows,actions,(stamp?"盖章 ":"交付 ")+GuildQuestManager.describe(c),(stamp?"stamp ":"finish ")+id);
                }
                if(h.getInt("level")>=3) {
                    row(rows,actions,"批量登记","stamp all");
                    row(rows,actions,"批量交付","finish all");
                }
                row(rows,actions,"查看委托板","board");
            }
            case 1 -> {
                row(rows,actions,GuildQuestManager.journal(p),"journal");
                row(rows,actions,"大厅 Lv."+h.getInt("level")+" · 升级大厅 · 建材 "+h.getCompound("pool").getInt("steel"),"hall");
                row(rows,actions,"升级宿舍 Lv."+h.getInt("dorm"),"dorm");
                row(rows,actions,"捐赠手中锻钢","donate");
                for(var entry:com.example.isekai_life.guild.companion.CompanionManager.stories().entrySet()){
                    var n=entry.getValue();
                    String id=entry.getKey();
                    if(d.getCompound("companions").contains(id))continue;
                    boolean ready=d.getBoolean("side_"+id);
                    row(rows,actions,(ready?"招募 ":"支线 "+n.getString("rank")+" · 交付绿宝石 ×"+n.getInt("cost")+" ")+n.getString("name"),(ready?"recruit ":"sidequest ")+id);
                }
            }
            case 2 -> {
                row(rows,actions,"考核进度 · "+GuildQuestManager.journal(p),"journal");
                row(rows,actions,"钱包 "+d.getLong("walletBalance")+" 铜 · 右键硬币存入","status");
                for(String coin:List.of("copper","silver","gold","platinum"))row(rows,actions,"取出 1 × "+coin,"withdraw "+coin+" 1");
            }
            case 3 -> {
                row(rows,actions,"聊聊近况 · 好感 "+d.getInt("friendship")+"/100","chat");
                row(rows,actions,"领取邮箱物品","mail");
            }
            case 4 -> {
                row(rows,actions,"公会成员 "+h.getCompound("members").size()+" · 地下城推荐 1~2 人 / 野外 Boss 推荐 3~4 人","teams");
                row(rows,actions,"晋升 · 每 5 次委托可申请下一阶","advance");
                var guests=h.getCompound("visitors");
                for(String id:guests.getAllKeys()) {
                    var g=guests.getCompound(id);
                    row(rows,actions,"招募 · "+g.getString("name")+" / "+g.getString("role")+" / "+g.getString("trait"),"recruit "+id);
                }
                var team=d.getCompound("companions");
                for(String id:team.getAllKeys()){
                    var c=team.getCompound(id);
                    row(rows,actions,id+" · 好感 "+c.getInt("bond")+"/100 "+c.getString("job"),"roster");
                }
                var jobs=DispatchService.jobs(p);
                for(String id:jobs.getAllKeys()) {
                    var j=jobs.getCompound(id);
                    row(rows,actions,DispatchService.info(id,j),"teams");
                    if(j.getString("state").equals("READY"))for(String verb:List.of("supply","insure","depart"))
                        row(rows,actions,verb+" #"+id,verb+" "+id);
                }
                row(rows,actions,"发布粗铁悬赏 · 100%","post iron 100");
            }
        }
        NetworkHandler.sendToPlayer(p,new DeskPacket(npc.getId(),page,npc.outfit(),greeting,rows,actions));
    }
    static boolean nearBoard(ServerPlayer p) {
        var h=GuildHallSavedData.get(p).find(p.getUUID());
        if(h==null||!local(p,h)||h.contains("construction"))return false;
        var pos=com.example.isekai_life.guild.builder.GuildBlueprintManager.at(h,-3,1,4);
        return p.blockPosition().closerThan(pos,7)&&p.level().getBlockState(pos).is(ModBlocks.BOARD.get());
    }
    public static void board(ServerPlayer p,int page) {
        if(!nearBoard(p)){say(p,"请在本会委托板前操作");return;}
        var rows=new ArrayList<String>();
        var actions=new ArrayList<String>();
        var pool=com.example.isekai_life.guild.quest.CommissionTemplateManager.board(p);
        if(page==0){
            for(String id:pool.getAllKeys())if(pool.contains(id,10))
                row(rows,actions,"摘取 F · "+GuildQuestManager.describe(pool.getCompound(id)),"take "+id);
        } else {
            var targets=new ArrayList<>(List.of("iron","diamond","clear"));
            targets.addAll(person(p).getCompound("defeated").getAllKeys());
            for(String target:targets)for(int rate=100;rate<=250;rate+=25)
                row(rows,actions,target+" · "+rate+"% · 托管 "+(rate*(target.contains(":")?10:2))+" 铜","post "+target+" "+rate);
        }
        NetworkHandler.sendToPlayer(p,new DeskPacket(-1,page,1,page==0?"摘取后请到前台登记，盖章后开始计数。":"选择目标与赏金，点击即托管。",rows,actions));
    }
    public record Action(int entity,int page,String action) {
        public void encode(FriendlyByteBuf b){b.writeInt(entity).writeInt(page);b.writeUtf(action,80);}
        public static Action decode(FriendlyByteBuf b){return new Action(b.readInt(),b.readInt(),b.readUtf(80));}
        public void handle(Supplier<NetworkEvent.Context> ctx) {
            ctx.get().setPacketHandled(true);
            var p=ctx.get().getSender();
            if(entity==-1&&p!=null&&page>=0&&page<=1&&nearBoard(p)){
                if(action.startsWith("take ")||action.startsWith("post "))Guild.run(p,action);
                board(p,page);
                return;
            }
            if(p==null||page<0||page>4||!(p.level().getEntity(entity) instanceof GuildReceptionistEntity npc)||permitted(p,npc)==null)return;
            if(action.equals("chat")) {
                var d=person(p);
                long day=p.server.overworld().getDayTime()/24000+1;
                if(d.getLong("chatDay")!=day) {
                    d.putLong("chatDay",day);
                    d.putInt("friendship",Math.min(100,d.getInt("friendship")+1));
                }
                say(p,"今天也要平安回来。");
            } else if(!action.isEmpty()) {
                if(!Set.of("roster","advance","recruit","sidequest","board","journal","status","stamp","finish","donate","hall","dorm","withdraw","mail","post","teams","supply","insure","depart").contains(action.split(" ",2)[0]))return;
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
