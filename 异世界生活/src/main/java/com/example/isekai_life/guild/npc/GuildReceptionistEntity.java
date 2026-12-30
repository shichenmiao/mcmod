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

import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.*;
import net.minecraft.network.syncher.*;
import net.minecraftforge.event.TickEvent;
import com.example.isekai_life.network.NetworkHandler;
import com.example.isekai_life.guild.quest.CommissionParchmentItem;
import com.example.isekai_life.guild.quest.GuildQuestManager;
import static com.example.isekai_life.guild.builder.GuildBlueprintManager.at;

@Mod.EventBusSubscriber(modid="isekai_life")
public class GuildReceptionistEntity extends PathfinderMob {
    private static final EntityDataAccessor<Integer> OUTFIT=SynchedEntityData.defineId(GuildReceptionistEntity.class,EntityDataSerializers.INT);
    public static final net.minecraftforge.registries.RegistryObject<EntityType<GuildReceptionistEntity>> TYPE=
        ModEntities.ENTITIES.register("guild_receptionist",()->EntityType.Builder.of(GuildReceptionistEntity::new,MobCategory.CREATURE)
            .sized(.6f,1.8f).build("guild_receptionist"));
    public String hall="";
    public int stampTicks;
    public GuildReceptionistEntity(EntityType<? extends PathfinderMob> type,Level level) {
        super(type,level);
        setInvulnerable(true);
        setPersistenceRequired();
        setCustomName(Component.literal("公会接待员 · 莉雅"));
        setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.BOOK));
        setDropChance(EquipmentSlot.MAINHAND,0);
    }
    protected void defineSynchedData(){super.defineSynchedData();entityData.define(OUTFIT,1);}
    public int outfit(){return entityData.get(OUTFIT);}
    public boolean isPushable(){return false;}
    public boolean canBeLeashed(Player p){return false;}
    public boolean hurt(net.minecraft.world.damagesource.DamageSource s,float amount){return false;}
    public void addAdditionalSaveData(CompoundTag n){super.addAdditionalSaveData(n);n.putString("hall",hall);}
    public void readAdditionalSaveData(CompoundTag n){super.readAdditionalSaveData(n);hall=n.getString("hall");}
    public void handleEntityEvent(byte id){if(id==61)stampTicks=16;else super.handleEntityEvent(id);}
    public void tick(){
        super.tick();
        if(stampTicks>0)stampTicks--;
        if(level() instanceof ServerLevel l&&tickCount%20==0) {
            var h=GuildHallSavedData.get(l).halls.getCompound(hall);
            if(h.isEmpty()){discard();return;}
            var home=at(h,0,1,8);
            if(!blockPosition().equals(home))moveTo(home.getX()+.5,home.getY(),home.getZ()+.5);
            int lv=h.getInt("level");
            entityData.set(OUTFIT,lv>=5?5:lv>=3?3:1);
            var p=l.getNearestPlayer(this,6);
            if(p!=null)getLookControl().setLookAt(p,90,60);
            else if(tickCount%120==0)playSound(net.minecraft.sounds.SoundEvents.BOOK_PAGE_TURN,.4f,1);
        }
    }
    @SubscribeEvent public static void spawn(TickEvent.LevelTickEvent e) {
        if(e.phase!=TickEvent.Phase.END||!(e.level instanceof ServerLevel l)||l.getGameTime()%60!=0)return;
        var halls=GuildHallSavedData.get(l).halls;
        for(String id:halls.getAllKeys()){
            var h=halls.getCompound(id);
            if(!l.dimension().location().toString().equals(h.getString("dimension"))||h.contains("construction"))continue;
            var home=at(h,0,1,8);
            if(!l.isLoaded(home)||!l.getBlockState(at(h,0,1,7)).is(ModBlocks.DESK.get()))continue;
            if(!l.getEntitiesOfClass(GuildReceptionistEntity.class,new net.minecraft.world.phys.AABB(home).inflate(12),n->id.equals(n.hall)).isEmpty())continue;
            var npc=TYPE.get().create(l);
            if(npc!=null){
                npc.hall=id;
                npc.moveTo(home.getX()+.5,home.getY(),home.getZ()+.5,Direction.from2DDataValue(h.getInt("facing")).getOpposite().toYRot(),0);
                l.addFreshEntity(npc);
            }
        }
    }
    public InteractionResult mobInteract(Player player,InteractionHand hand) {
        if(hand==InteractionHand.MAIN_HAND){
            ItemStack stack=player.getMainHandItem();
            if(stack.getItem() instanceof CommissionParchmentItem&&CommissionParchmentItem.hasCommission(stack)){
                if(player instanceof ServerPlayer p)handleParchment(p,stack);
                return InteractionResult.sidedSuccess(level().isClientSide);
            }
        }
        if(player instanceof ServerPlayer p) DeskPacket.open(p,this,0);
        return InteractionResult.sidedSuccess(level().isClientSide);
    }
    /** 前台直接递纸：按羊皮纸 orderKey 查 orders，依次处理盖章 / 进度提示 / 交付结算。 */
    private void handleParchment(ServerPlayer p,ItemStack stack) {
        var h=DeskPacket.permitted(p,this);
        if(h==null){say(p,"仅限本会成员在完工后办理");return;}
        String orderKey=CommissionParchmentItem.getOrderKey(stack);
        var orders=person(p).getCompound("orders");
        if(orderKey.isEmpty()||!orders.contains(orderKey,10)){
            say(p,"这份委托单已失效或已结清");
            stack.shrink(1);
            return;
        }
        var card=orders.getCompound(orderKey);
        String state=card.getString("state");
        if("UNREGISTERED".equals(state)){
            if(GuildQuestManager.stampSingle(p,h,orderKey)){
                CommissionParchmentItem.syncFromCard(stack,orderKey,orders.getCompound(orderKey));
                p.serverLevel().broadcastEntityEvent(this,(byte)61);
                this.playSound(net.minecraft.sounds.SoundEvents.ANVIL_USE,.45f,1.4f);
                p.serverLevel().sendParticles(net.minecraft.core.particles.ParticleTypes.TOTEM_OF_UNDYING,
                        this.getX(),this.getY()+1,this.getZ(),15,.3,.2,.3,.05);
                say(p,"莉雅在委托书上盖下了公会火漆印，委托已生效！");
            }else say(p,"盖章失败，请稍后再试");
        }else if("ACTIVE".equals(state)){
            int progress=card.getInt("progress");
            int count=card.getInt("count");
            if(progress>=count){
                try{
                    if(GuildQuestManager.finishSingle(p,h,orderKey)){
                        stack.shrink(1);
                        this.playSound(net.minecraft.sounds.SoundEvents.PLAYER_LEVELUP,.7f,1.0f);
                        p.serverLevel().sendParticles(net.minecraft.core.particles.ParticleTypes.HAPPY_VILLAGER,
                                this.getX(),this.getY()+1,this.getZ(),20,.3,.2,.3,.05);
                        say(p,"委托交付完成！报酬已发放。");
                    }else say(p,"交付失败，请稍后再试");
                }catch(ArithmeticException overflow){
                    say(p,"余额已满，请取款后再来交付");
                }
            }else say(p,"莉雅翻看了一下委托书：当前进度 "+progress+"/"+count+"，完成后再来交付吧。");
        }else say(p,"这份委托单已失效或已结清");
    }
    @Mod.EventBusSubscriber(modid="isekai_life",bus=Mod.EventBusSubscriber.Bus.MOD)
    public static class Attributes {
        @SubscribeEvent public static void add(net.minecraftforge.event.entity.EntityAttributeCreationEvent e){
            e.put(TYPE.get(),Mob.createMobAttributes().build());
            e.put(com.example.isekai_life.guild.companion.CompanionEntity.TYPE.get(),Mob.createMobAttributes()
                .add(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE,4).build());
        }
    }
    public static void register(){ com.example.isekai_life.guild.companion.CompanionEntity.TYPE.getId(); }
}
