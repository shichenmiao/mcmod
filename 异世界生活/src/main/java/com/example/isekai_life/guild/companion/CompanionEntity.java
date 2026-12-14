package com.example.isekai_life.guild.companion;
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

import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.effect.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.network.syncher.*;
import static com.example.isekai_life.guild.builder.GuildBlueprintManager.at;

public class CompanionEntity extends PathfinderMob {
    private static final EntityDataAccessor<Integer> SKIN=SynchedEntityData.defineId(CompanionEntity.class,EntityDataSerializers.INT);
    public static final net.minecraftforge.registries.RegistryObject<EntityType<CompanionEntity>> TYPE=
        ModEntities.ENTITIES.register("guild_companion",()->EntityType.Builder.of(CompanionEntity::new,MobCategory.CREATURE)
            .sized(.6f,1.8f).build("guild_companion"));
    CompoundTag profile=new CompoundTag();
    public CompanionEntity(EntityType<? extends PathfinderMob> t,Level l){
        super(t,l);
        setPersistenceRequired();
        for(var slot:EquipmentSlot.values())setDropChance(slot,0);
    }
    protected void defineSynchedData(){super.defineSynchedData();entityData.define(SKIN,1);}
    public int skin(){return entityData.get(SKIN);}
    public boolean canBeLeashed(Player p){return false;}
    public static CompanionEntity spawn(ServerPlayer p,CompoundTag h,String id,CompoundTag n){
        var c=TYPE.get().create(p.serverLevel());
        require(c!=null,"无法生成同伴");
        n.putUUID("owner",p.getUUID());
        n.putString("id",id);
        n.putInt("bond",50);
        n.putInt("skin",1+2*p.getRandom().nextInt(3));
        c.profile=n;
        c.entityData.set(SKIN,n.getInt("skin"));
        c.setCustomName(Component.literal(n.getString("name")));
        c.setCustomNameVisible(true);
        var home=at(h,-2,1,5);
        c.moveTo(home.getX()+.5,home.getY(),home.getZ()+.5);
        if(!c.mystery()){c.applyStats();c.setHealth(c.getMaxHealth());}
        require(p.serverLevel().addFreshEntity(c),"生成失败");
        return c;
    }
    public void addAdditionalSaveData(CompoundTag n){super.addAdditionalSaveData(n);n.put("profile",profile);}
    public void readAdditionalSaveData(CompoundTag n){
        super.readAdditionalSaveData(n);
        profile=n.getCompound("profile");
        entityData.set(SKIN,profile.getInt("skin"));
    }
    boolean mystery(){return "mystery".equals(profile.getString("role"));}
    boolean owned(ServerPlayer p){return profile.hasUUID("owner")&&profile.getUUID("owner").equals(p.getUUID());}
    String id(){return profile.getString("id");}
    void applyStats(){
        int[] stats=profile.getIntArray("stats");
        getAttribute(Attributes.MAX_HEALTH).setBaseValue(16+stats[2]*2);
        getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(Math.min(.4,.22+stats[1]*.004));
        getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(2+stats[0]*.35);
    }
    void grow(ServerPlayer p){
        long day=p.server.overworld().getDayTime()/24000+1;
        if(profile.getLong("trained")==day)return;
        profile.putLong("trained",day);
        int[] stats=profile.getIntArray("stats"),growth=profile.getIntArray("growth");
        for(int i=0;i<6;i++)stats[i]=Math.min(100,stats[i]+growth[i]);
        profile.putIntArray("stats",stats);
        applyStats();
        bond(p,2);
    }
    void bond(ServerPlayer p,int delta){
        int value=Math.max(0,Math.min(100,profile.getInt("bond")+delta));
        profile.putInt("bond",value);
        CompanionManager.roster(p).getCompound(id()).putInt("bond",value);
        if(value==0) leave(p);
    }
    void leave(ServerPlayer p){
        for(var slot:EquipmentSlot.values()){
            mail(p,getItemBySlot(slot));
            setItemSlot(slot,ItemStack.EMPTY);
        }
        if(profile.contains("accessory"))mail(p,ItemStack.of(profile.getCompound("accessory")));
        CompanionManager.roster(p).remove(id());
        say(p,"同伴离队，装备已寄至邮箱");
        discard();
    }
    long time(){return level().getGameTime();}
    boolean down(){return profile.contains("down");}
    void rescue(){profile.remove("down");setHealth(getMaxHealth()*.4f);setPose(Pose.STANDING);}
    public boolean hurt(DamageSource source,float amount){
        if(profile.contains("visiting")||mystery()||down()||profile.getLong("rest")>time())return false;
        return super.hurt(source,source.getEntity()==null?amount*.15f:amount);
    }
    protected void actuallyHurt(DamageSource s,float amount){
        if(profile.contains("visiting")||mystery()||down())return;
        super.actuallyHurt(s,amount);
        if(getHealth()<=0&&!level().isClientSide){
            setHealth(1);
            profile.putLong("down",time()+200);
            profile.putBoolean("environment",s.getEntity()==null);
            getNavigation().stop();
            setPose(Pose.SWIMMING);
        }
    }
    public InteractionResult mobInteract(Player user,InteractionHand hand){
        if(!(user instanceof ServerPlayer p))return InteractionResult.SUCCESS;
        var s=p.getItemInHand(hand);
        if(mystery()){
            if(s.is(ItemTags.FISHES)){
                ((ServerLevel)level()).sendParticles(net.minecraft.core.particles.ParticleTypes.LARGE_SMOKE,getX(),getY()+1,getZ(),32,.4,.7,.4,.02);
                discard();
            } else {
                if(s.is(Items.COOKED_BEEF)){s.shrink(1);person(p).putBoolean("hiddenBond",true);}
                say(p,"？？？ · 若下一个清晨仍是昨天，你会记得哪一次相遇？");
            }
        } else if(profile.contains("visiting")){
            var hall=GuildHallSavedData.get(p).find(p.getUUID());
            if(hall!=null&&hall.getString("id").equals(profile.getString("visiting"))){
                if(p.isShiftKeyDown()) Guild.run(p,"recruit "+id());
                else say(p,profile.getString("role")+" · "+profile.getString("trait")+" · 潜行右键招募");
            }
        } else if(owned(p)){
            if(down()&&time()<=profile.getLong("down"))rescue();
            else if(s.is(Items.COOKED_BEEF)||s.is(ItemTags.FISHES)){
                boolean hates=id().equals("shichen_clone")&&s.is(ItemTags.FISHES);
                s.shrink(1);
                bond(p,hates?-5:id().equals("shichen_clone")?10:5);
            }else if(p.isShiftKeyDown()&&!s.isEmpty()){
                if(s.getTags().anyMatch(t->t.location().getNamespace().equals("curios"))||s.is(Items.TOTEM_OF_UNDYING)){
                    mail(p,ItemStack.of(profile.getCompound("accessory")));
                    profile.put("accessory",s.split(1).save(new CompoundTag()));
                } else {
                    var slot=Mob.getEquipmentSlotForItem(s);
                    if(slot==EquipmentSlot.MAINHAND&&profile.getString("role").equals("lancer")&&
                        !com.example.isekai_life.skill.EpicFightBridge.holdsSpear(p,hand)){
                        say(p,"柒霜只接受长矛");return InteractionResult.CONSUME;
                    }
                    mail(p,getItemBySlot(slot));
                    setItemSlot(slot,s.split(1));
                }
            } else say(p,profile.getString("role")+" "+Arrays.toString(profile.getIntArray("stats"))+" 好感 "+profile.getInt("bond")+"/100");
        }
        return InteractionResult.CONSUME;
    }
    public void tick(){
        super.tick();
        if(!(level() instanceof ServerLevel l)||tickCount%5!=0)return;
        if(mystery()){
            if(l.getServer().overworld().getDayTime()>=profile.getLong("expires"))discard();
            return;
        }
        if(profile.contains("visiting")){
            var hall=GuildHallSavedData.get(l).halls.getCompound(profile.getString("visiting"));
            if(l.getServer().overworld().getDayTime()>=profile.getLong("expires")||!hall.getCompound("visitors").contains(id()))discard();
            return;
        }
        if(!profile.hasUUID("owner"))return;
        var p=l.getServer().getPlayerList().getPlayer(profile.getUUID("owner"));
        if(p==null)return;
        if(!CompanionManager.roster(p).contains(id()))return;
        if(profile.contains("accessory")&&tickCount%80==0)
            addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE,100,0,false,false));
        if(down()){
            if(time()>=profile.getLong("down")){
                rescue();
                profile.putLong("rest",time()+1200);
                if(!profile.getBoolean("environment"))bond(p,-15);
                if(isRemoved())return;
                var h=GuildHallSavedData.get(p).find(p.getUUID());
                if(h!=null)for(var dest:p.server.getAllLevels())if(dest.dimension().location().toString().equals(h.getString("dimension"))){
                    var pos=at(h,0,1,15);
                    teleportTo(dest,pos.getX()+.5,pos.getY(),pos.getZ()+.5,Set.of(),0,0);
                    break;
                }
            }
            return;
        }
        if(profile.getLong("rest")>time())return;
        String job=profile.getString("job");
        if(!job.isEmpty()){
            var home=BlockPos.of(profile.getLong("home"));
            if(!home.closerThan(blockPosition(),8)) {getNavigation().moveTo(home.getX(),home.getY(),home.getZ(),1);return;}
            if(tickCount%200==0)work(p,l,job,home);
            if(!job.equals("patrol"))return;
        } else if(p.level()!=l||distanceTo(p)>24) {
            if(p.isAlive()&&!p.isSpectator())teleportTo(p.serverLevel(),p.getX(),p.getY(),p.getZ(),Set.of(),0,0);
            return;
        }
        String role=profile.getString("role");
        if(role.equals("priest")){
            for(var ally:l.getEntitiesOfClass(CompanionEntity.class,getBoundingBox().inflate(8)))if(ally.owned(p)&&ally.down()&&time()<ally.profile.getLong("down")){ally.rescue();return;}
            if(tickCount%80==0)p.heal(3);
        }
        var mobs=l.getEntitiesOfClass(Monster.class,getBoundingBox().inflate(9),m->m.isAlive()&&hasLineOfSight(m));
        var target=mobs.stream().min(Comparator.comparingDouble(this::distanceToSqr)).orElse(null);
        if(target==null){
            if(job.isEmpty()&&distanceTo(p)>3)getNavigation().moveTo(p,1.2);
            return;
        }
        getLookControl().setLookAt(target,60,60);
        if(distanceTo(target)>(role.equals("lancer")?3.5:2.3)){getNavigation().moveTo(target,1.2);return;}
        if(tickCount%20!=0)return;
        swing(InteractionHand.MAIN_HAND);
        doHurtTarget(target);
        if(!target.isAlive())grow(p);
        if(role.equals("lancer"))target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN,50,2));
        if(id().equals("noah")){
            boolean harvest=(tickCount/100)%2==1;
            if(harvest){
                for(var enemy:mobs)if(enemy!=target&&distanceTo(enemy)<3)enemy.hurt(damageSources().mobAttack(this),4);
                heal(2);
            }else target.knockback(.6,getX()-target.getX(),getZ()-target.getZ());
            if(getHealth()<getMaxHealth()*.3f){
                addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST,60,2));
                l.sendParticles(net.minecraft.core.particles.ParticleTypes.CRIMSON_SPORE,getX(),getY()+1,getZ(),12,.3,.4,.3,.02);
            }
        }
        if(tickCount%100==0&&id().equals("lan_xinghai"))for(var m:mobs){
            m.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN,60,8));
            m.hurt(damageSources().mobAttack(this),7);
            for(int i=0;i<7;i++){
                double angle=2*Math.PI*i/7;
                l.sendParticles(net.minecraft.core.particles.ParticleTypes.END_ROD,m.getX()+Math.cos(angle)*1.5,m.getY()+1,m.getZ()+Math.sin(angle)*1.5,3,0,.4,0,0);
            }
        }
        if(tickCount%100==0&&id().equals("shichen_clone")){
            if(random.nextBoolean())for(var m:mobs)m.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN,60,10));
            else {
                l.sendParticles(net.minecraft.core.particles.ParticleTypes.LARGE_SMOKE,getX(),getY()+1,getZ(),32,1,.5,1,.05);
                addEffect(new MobEffectInstance(MobEffects.INVISIBILITY,80));
            }
        }
    }
    private void work(ServerPlayer p,ServerLevel l,String job,BlockPos home){
        if(job.equals("farm"))for(var pos:BlockPos.betweenClosed(home.offset(-4,-1,-4),home.offset(4,1,4))){
            if(!l.isLoaded(pos))continue;
            var state=l.getBlockState(pos);
            if(state.getBlock() instanceof CropBlock crop&&!crop.isMaxAge(state)){crop.growCrops(l,pos,state);break;}
        }
        if(p.level()!=l||distanceTo(p)>10)return;
        if(job.equals("repair")&&p.getMainHandItem().isDamaged())p.getMainHandItem().setDamageValue(p.getMainHandItem().getDamageValue()-1);
        if(job.equals("assist")&&com.example.isekai_life.profession.ProfessionData.profession(p)!=com.example.isekai_life.profession.Profession.NONE)
            com.example.isekai_life.profession.ProfessionData.addXp(p,1);
    }
}
