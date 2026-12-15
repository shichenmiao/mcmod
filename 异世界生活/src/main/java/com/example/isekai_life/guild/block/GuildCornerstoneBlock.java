package com.example.isekai_life.guild.block;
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

import com.example.isekai_life.guild.builder.*;
import com.example.isekai_life.guild.party.GuildPartyService;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import static com.example.isekai_life.guild.builder.GuildBlueprintManager.*;

@Mod.EventBusSubscriber(modid="isekai_life")
public class GuildCornerstoneBlock extends Block {
    public static class StoneItem extends net.minecraft.world.item.BlockItem {
        public StoneItem(){super(ModBlocks.STONE_GUILD.get(),new Item.Properties().stacksTo(1));}
        public InteractionResult place(net.minecraft.world.item.context.BlockPlaceContext ctx) {
            if(ctx.getPlayer() instanceof ServerPlayer p){
                if(GuildHallSavedData.get(p).find(p.getUUID())!=null){say(p,"你已加入公会");return InteractionResult.FAIL;}
                if(person(p).contains("stone")){say(p,"请先收回已放置的基石");return InteractionResult.FAIL;}
            }
            return super.place(ctx);
        }
    }
    public GuildCornerstoneBlock(){super(Properties.of().strength(-1,3600000).noOcclusion().lightLevel(s->8));}
    public void setPlacedBy(Level l,BlockPos pos,BlockState state,net.minecraft.world.entity.LivingEntity who,ItemStack s) {
        if(who instanceof ServerPlayer p) {
            var data=person(p);
            data.putLong("stone",pos.asLong());
            data.putString("world",l.dimension().location().toString());
            data.putInt("rotation",p.getDirection().get2DDataValue());
            data.remove("preview");
            say(p,"右键预览，再次右键确认。潜行右键旋转，空手潜行左键收回");
        }
    }
    @SubscribeEvent public static void reclaim(net.minecraftforge.event.entity.player.PlayerInteractEvent.LeftClickBlock e) {
        if(e.getEntity() instanceof ServerPlayer p && e.getAction()==net.minecraftforge.event.entity.player.PlayerInteractEvent.LeftClickBlock.Action.START && p.isShiftKeyDown() && p.getMainHandItem().isEmpty()
            && e.getLevel().getBlockState(e.getPos()).is(ModBlocks.STONE_GUILD.get()) ) {
            var hall=GuildHallSavedData.get(p).find(p.getUUID());
            if(hall!=null){
                if(hall.getLong("origin")==e.getPos().asLong()&&local(p,hall))try{GuildBuildScheduler.reclaim(p,hall);}catch(IllegalArgumentException ex){say(p,ex.getMessage());}
                return;
            }
            if(!owner(p,e.getPos()))return;
            e.getLevel().removeBlock(e.getPos(),false);
            person(p).remove("stone");
            give(p,new ItemStack(ModItems.CORNERSTONE.get()));
        }
    }
    private static boolean owner(ServerPlayer p,BlockPos pos) {
        return person(p).contains("stone")&&person(p).getLong("stone")==pos.asLong()
            &&person(p).getString("world").equals(p.level().dimension().location().toString());
    }
    public InteractionResult use(BlockState s,Level level,BlockPos pos,Player user,InteractionHand hand,BlockHitResult hit) {
        if(!(user instanceof ServerPlayer p)) return InteractionResult.SUCCESS;
        var db=GuildHallSavedData.get(p);
        var data=person(p);
        try {
            for(String id:db.halls.getAllKeys()) {
                var h=db.halls.getCompound(id);
                if(h.getLong("origin")==pos.asLong()&&h.getString("dimension").equals(level.dimension().location().toString())) {
                    if(h.getCompound("members").contains(key(p))) com.example.isekai_life.guild.npc.Management.open(p,0,"");
                    else GuildPartyService.apply(p,h);
                    return InteractionResult.CONSUME;
                }
            }
            require(owner(p,pos),"请由放置者操作");
            if(p.isShiftKeyDown()) {
                data.putInt("rotation",(data.getInt("rotation")+1)%4);
                data.remove("preview");
            }
            var h=db.create(p,pos,Direction.from2DDataValue(data.getInt("rotation")));
            boolean keep=false;
            try {
                var j=GuildBuildScheduler.job(0,"","main_hall/hall_lv1");
                j.putBoolean("initial",true);
                var l=p.serverLevel();
                if(data.getLong("preview")>l.getGameTime()) {
                    GuildBuildScheduler.start(l,h,j);
                    keep=true;
                    say(p,"开始施工");
                } else {
                    var gold=new net.minecraft.core.particles.DustParticleOptions(new org.joml.Vector3f(1,.69f,.08f),1.6f);
                    var cyan=new net.minecraft.core.particles.DustParticleOptions(new org.joml.Vector3f(0,.95f,1),1.5f);
                    for(int i=0;i<=5;i++) {
                        var c=center(h,i);
                        int r=radius(h,i);
                        for(int x=-r;x<=r;x++) for(int z=-r;z<=r;z++) if(Math.abs(x)==r||Math.abs(z)==r)
                            if(i==0||i==5||(x+z)%2==0)l.sendParticles(p,i==0||i==5?gold:cyan,true,c.getX()+x+.5,c.getY()+.5,c.getZ()+z+.5,1,0,0,0,0);
                    }
                    for(int z=-3;z<=1;z++)for(int x=-2;x<=2;x++)if(x==0||z>=-1&&Math.abs(x)==1-z){
                        var point=at(h,x,1,z);
                        l.sendParticles(p,gold,true,point.getX()+.5,point.getY()+.1,point.getZ()+.5,1,0,0,0,0);
                    }
                    HallBuildTask.plan(l,h,j,true);
                    data.putLong("preview",l.getGameTime()+200);
                    say(p,"10 秒内右键确认建造");
                }
            } finally { if(!keep) db.halls.remove(h.getString("id")); }
        } catch(IllegalArgumentException e){say(p,e.getMessage());}
        return InteractionResult.CONSUME;
    }
}
