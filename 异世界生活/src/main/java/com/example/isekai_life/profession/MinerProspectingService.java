package com.example.isekai_life.profession;

import com.example.isekai_life.miner.MinerEvents;
import com.example.isekai_life.network.*;
import com.example.isekai_life.registry.ModItems;
import net.minecraft.core.*;
import net.minecraft.core.particles.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.*;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.*;

@Mod.EventBusSubscriber(modid="isekai_life")
public final class MinerProspectingService {
    private static final String BURST="isekai:burst_at", SIGHT="isekai:sight_until";
    private static boolean miner(ServerPlayer p){return ProfessionData.has(p,Profession.MINER) && !p.isSpectator();}
    private static int rank(Block b) {
        if (b==Blocks.AMETHYST_CLUSTER || b==Blocks.BUDDING_AMETHYST) return 5;
        String id=b.getDescriptionId();
        if (id.contains("diamond") || id.contains("emerald") || id.contains("ancient_debris")) return 6;
        if (id.contains("lapis")) return 4;
        if (id.contains("gold") || id.contains("redstone")) return 3;
        return 1;
    }
    private static List<BlockPos> scan(ServerPlayer p,BlockPos origin,int radius,int min) {
        var level=p.serverLevel();
        var placed=MinerEvents.PlayerPlacedSavedData.get(level);
        var list=new ArrayList<BlockPos>();
        for (var pos:BlockPos.betweenClosed(origin.offset(-radius,-radius,-radius),origin.offset(radius,radius,radius))) {
            if (pos.distSqr(origin)>radius*radius || !level.hasChunkAt(pos)) continue;
            var s=level.getBlockState(pos);
            if ((s.is(Blocks.BUDDING_AMETHYST)||s.is(Blocks.AMETHYST_CLUSTER)||MinerEvents.isOre(s))
                    && rank(s.getBlock())>=min && !placed.isPlaced(pos)) list.add(pos.immutable());
        }
        return list;
    }
    public static boolean pulse(ServerPlayer p,ItemStack hammer,BlockPos origin) {
        if (p.isSpectator() || p.getCooldowns().isOnCooldown(hammer.getItem()) ||
                !p.level().getBlockState(origin).is(net.minecraft.tags.BlockTags.MINEABLE_WITH_PICKAXE)) return false;
        p.getCooldowns().addCooldown(hammer.getItem(),40);
        boolean sonar=ProfessionTalentData.has(p,MinerTalent.T1_VEIN_SONAR);
        var best=scan(p,origin,sonar?20:12,1).stream().max(Comparator.comparingDouble(
                pos->rank(p.level().getBlockState(pos).getBlock())*1000-pos.distSqr(origin)));
        if (best.isEmpty()) { p.displayClientMessage(net.minecraft.network.chat.Component.literal("未听见矿脉回响"),true); return false; }
        int color=!sonar?0xe5edff:rank(p.level().getBlockState(best.get()).getBlock())>=4?0x38fff4:0xffcb43;
        NetworkHandler.sendToPlayer(p,new ProspectingPulsePacket(origin,best.get(),color));
        hammer.hurtAndBreak(1,p,user->user.broadcastBreakEvent(user.getMainHandItem()==hammer?
                net.minecraft.world.InteractionHand.MAIN_HAND:net.minecraft.world.InteractionHand.OFF_HAND));
        return true;
    }
    public static void sight(ServerPlayer p) {
        long now=p.level().getGameTime();
        if (!miner(p) || !ProfessionTalentData.has(p,MinerTalent.T3_MINER_SIGHT)) {
            p.displayClientMessage(net.minecraft.network.chat.Component.literal("需要矿工天赋「矿工之眼」才可开启矿脉透视"),true);
            return;
        }
        long sightUntil=p.getPersistentData().getLong(SIGHT);
        if (sightUntil>now) {
            long remainSeconds=(sightUntil-now+19)/20;
            p.displayClientMessage(net.minecraft.network.chat.Component.literal("矿工之眼冷却中，还需 "+remainSeconds+" 秒"),true);
            return;
        }
        if (p.getFoodData().getFoodLevel()<2) {
            p.displayClientMessage(net.minecraft.network.chat.Component.literal("饱食度不足，无法开启矿工之眼"),true);
            return;
        }
        p.getPersistentData().putLong(SIGHT,now+200);
        p.getFoodData().setFoodLevel(p.getFoodData().getFoodLevel()-2);
        var found=scan(p,p.blockPosition(),14,3);
        NetworkHandler.sendToPlayer(p,new MinerSightPacket(found,-1));
        p.displayClientMessage(net.minecraft.network.chat.Component.literal("§b矿工之眼已开启（10秒）· 侦测到 "+found.size()+" 处中高阶矿脉"),true);
        p.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME,SoundSource.PLAYERS,1.0F,1.2F);
    }
    // Keep the same face while looking away and back, without storing every ore in world data.
    private static Direction face(ServerPlayer p,BlockPos pos) {
        long seed=pos.asLong()^p.getUUID().getLeastSignificantBits()^p.getPersistentData().getLong("isekai:survey");
        return Direction.from3DDataValue(new Random(seed).nextInt(6));
    }
    public static void mark(ServerPlayer p,BlockPos pos) {
        if (MinerEvents.isOre(p.level().getBlockState(pos)) && miner(p) &&
                !MinerEvents.PlayerPlacedSavedData.get(p.serverLevel()).isPlaced(pos))
            NetworkHandler.sendToPlayer(p,new MinerSightPacket(List.of(pos),face(p,pos).get3DDataValue()));
    }
    @SubscribeEvent public static void hit(PlayerInteractEvent.LeftClickBlock e) {
        if (e.getEntity() instanceof ServerPlayer p) mark(p,e.getPos());
    }
    public static boolean precise(ServerPlayer p,BlockPos pos) {
        if (!miner(p) || p.isCreative() || !p.hasCorrectToolForDrops(p.level().getBlockState(pos)) ||
                !MinerEvents.isOre(p.level().getBlockState(pos)) ||
                MinerEvents.PlayerPlacedSavedData.get(p.serverLevel()).isPlaced(pos)) return false;
        if (!(p.pick(7,1,false) instanceof BlockHitResult hit) || hit.getType()!=HitResult.Type.BLOCK || !hit.getBlockPos().equals(pos)) return false;
        Direction target=face(p,pos);
        return hit.getDirection()==target || ProfessionTalentData.has(p,MinerTalent.T2_WEAKPOINT_MASTERY)
                && hit.getLocation().subtract(Vec3.atCenterOf(pos)).dot(Vec3.atLowerCornerOf(target.getNormal()))>.25;
    }
    public static void reward(ServerPlayer p,BlockPos pos) {
        Block.popResource(p.level(),pos,new ItemStack(ModItems.UNCUT_GEM_BLANK.get()));
        ProfessionData.addXp(p,35);
        p.level().playSound(null,pos,SoundEvents.AMETHYST_CLUSTER_BREAK,SoundSource.BLOCKS,1,1.4f);
        if (pos.getY()<0 && p.getRandom().nextFloat()<.25f && !p.getPersistentData().contains(BURST)) {
            p.getPersistentData().putLong(BURST,p.level().getGameTime()+30);
            p.displayClientMessage(net.minecraft.network.chat.Component.literal("§6岩爆预警 · 准备格挡"),true);
        }
    }
    public static void clearStone(ServerPlayer p,BlockPos pos) {
        var l=p.serverLevel();
        if (!l.hasChunkAt(pos) || !l.mayInteract(p,pos) || !p.mayBuild() || !l.getWorldBorder().isWithinBounds(pos)) return;
        var s=l.getBlockState(pos);
        if (!(s.is(Blocks.STONE)||s.is(Blocks.DEEPSLATE)||s.is(Blocks.ANDESITE)||s.is(Blocks.GRANITE)||s.is(Blocks.DIORITE)||s.is(Blocks.TUFF))) return;
        if (!net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(new net.minecraftforge.event.level.BlockEvent.BreakEvent(l,pos,s,p))
                && l.getBlockState(pos)==s) l.destroyBlock(pos,true,p);
    }
    @SubscribeEvent public static void tick(TickEvent.PlayerTickEvent e) {
        if (e.phase!=TickEvent.Phase.END || !(e.player instanceof ServerPlayer p) || !p.isAlive()) return;
        if (p.tickCount%5==0 && miner(p) && p.pick(7,1,false) instanceof BlockHitResult hit && hit.getType()==HitResult.Type.BLOCK)
            mark(p,hit.getBlockPos());
        var data=p.getPersistentData();
        if (!data.contains(BURST)) return;
        long now=p.level().getGameTime();
        if (now<data.getLong(BURST)) {
            p.serverLevel().sendParticles(new BlockParticleOption(ParticleTypes.FALLING_DUST,Blocks.DEEPSLATE.defaultBlockState()),
                    p.getX(),p.getY()+2,p.getZ(),4,.7,.1,.7,0);
            return;
        }
        data.remove(BURST);
        if (data.getLong("isekai:ore_parry")>=now || ProfessionTalentData.has(p,MinerTalent.T3_ROCK_ARMOR)) {
            for (var pos:BlockPos.betweenClosed(p.blockPosition().offset(-1,-1,-1),p.blockPosition().offset(1,1,1))) clearStone(p,pos.immutable());
        } else p.hurt(p.damageSources().fallingBlock(p),6);
    }
}
