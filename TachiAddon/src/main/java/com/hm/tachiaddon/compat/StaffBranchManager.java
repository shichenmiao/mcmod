package com.hm.tachiaddon.compat;

import com.hm.tachiaddon.Tachiaddon;
import com.hm.tachiaddon.animations.StaffFengChuanHuaAnimation;
import com.hm.tachiaddon.gameasset.AddonAnimations;
import com.hm.tachiaddon.network.StaffBranchPacket.Action;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import yesman.epicfight.api.animation.types.AttackAnimation;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.gameasset.EpicFightSounds;
import yesman.epicfight.skill.SkillDataKeys;
import yesman.epicfight.skill.SkillSlots;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.world.capabilities.entitypatch.player.PlayerPatch;
import yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch;
import yesman.epicfight.world.damagesource.StunType;
import yesman.epicfight.world.entity.eventlistener.DealDamageEvent;
import yesman.epicfight.world.entity.eventlistener.PlayerEventListener.EventType;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Mod.EventBusSubscriber(modid = Tachiaddon.MOD_ID)
public final class StaffBranchManager {
    static final int HOLD_TICKS = 5;
    private static final UUID COUNTER = UUID.fromString("bac93bf4-dc27-424c-8089-1a807f49c18d");
    private static final Map<UUID, State> STATES = new HashMap<>();

    static boolean eligible(Player player, PlayerPatch<?> patch) {
        if (patch == null || !player.isAlive() || player.isSpectator() || !patch.isEpicFightMode()
                || patch.getEntityState().hurt() || patch.getEntityState().knockDown()) return false;
        var stack = player.getMainHandItem();
        var id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        return id != null && "wom".equals(id.getNamespace()) && (id.getPath().contains("staff")
                || "STAFF".equalsIgnoreCase(String.valueOf(EpicFightCapabilities.getItemStackCapability(stack).getWeaponCategory())));
    }

    private static StaticAnimation current(LivingEntityPatch<?> patch) {
        var player = patch.getAnimator().getPlayerFor(null);
        if (player == null || player.isEnd() || player.getRealAnimation() == null) return null;
        return player.getRealAnimation().get();
    }

    // Both sides observe the real animation behind EF's transition layer.
    static final class Window {
        private boolean second;
        private int ended = -1;
        boolean spent;

        void observe(PlayerPatch<?> patch, int tick) {
            var animation = current(patch);
            var name = animation == null ? null : animation.getRegistryName();
            boolean now = name != null && name.getPath().endsWith("staff_auto_2");
            if (now && !second) spent = false;
            if (!now && second) ended = tick;
            if (!now && animation instanceof AttackAnimation) spent = true;
            second = now;
        }

        boolean open(int tick, int grace) {
            return !spent && (second || ended >= 0 && tick - ended <= grace);
        }

        void consume() {
            spent = true;
        }
    }

    private static final class State {
        final ItemStack staff;
        final Window window = new Window();
        final Set<UUID> counters = new HashSet<>();
        int started = -1;
        int tapUntil = -1;

        State(ItemStack staff) {
            this.staff = staff;
        }
    }

    private static State update(ServerPlayer player, ServerPlayerPatch patch) {
        UUID id = player.getUUID();
        if (!eligible(player, patch)) {
            STATES.remove(id);
            return null;
        }
        State state = STATES.get(id);
        if (state == null || state.staff != player.getMainHandItem()) {
            state = new State(player.getMainHandItem());
            STATES.put(id, state);
            patch.getEventListener().addEventListener(EventType.DEAL_DAMAGE_EVENT_HURT, COUNTER,
                    event -> counter(player, event));
            patch.getEventListener().addEventListener(EventType.SKILL_CAST_EVENT, COUNTER, event -> {
                if (event.getSkillContainer().getSlot() != SkillSlots.BASIC_ATTACK) return;
                State active = STATES.get(id);
                if (active == null || active.tapUntil < player.tickCount) return;
                active.tapUntil = -1;
                if (active.staff != player.getMainHandItem() || !eligible(player, patch)
                        || !event.isExecutable() || event.isCanceled()) return;
                active.window.observe(patch, player.tickCount);
                // EF expires its counter after 16 attackable ticks. A valid late press can
                // outlive that timeout while the client waits to distinguish a tap.
                if (active.window.open(player.tickCount, 16 + HOLD_TICKS)) {
                    var data = event.getSkillContainer().getDataManager();
                    var key = SkillDataKeys.COMBO_COUNTER.get();
                    if (Integer.valueOf(0).equals(data.getDataValue(key))) data.setData(key, 2);
                    active.window.consume();
                }
            });
        }
        state.window.observe(patch, player.tickCount);
        if (player.tickCount - state.started > 25 || state.window.spent) state.started = -1;
        return state;
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase == TickEvent.Phase.END && event.player instanceof ServerPlayer player) {
            update(player, EpicFightCapabilities.getEntityPatch(player, ServerPlayerPatch.class));
        }
    }

    public static void handle(ServerPlayer player, Action action) {
        var patch = EpicFightCapabilities.getEntityPatch(player, ServerPlayerPatch.class);
        State state = update(player, patch);
        if (state == null) return;
        int start = state.started;
        if (action != Action.HOLD_START) state.started = -1;
        if (action == Action.CANCEL) {
            if (start >= 0 && player.tickCount - start <= HOLD_TICKS + 1) state.tapUntil = player.tickCount + 2;
            return;
        }
        if (state.window.spent) return;

        var data = patch.getSkill(SkillSlots.BASIC_ATTACK).getDataManager();
        var combo = SkillDataKeys.COMBO_COUNTER.get();
        int tick = player.tickCount;
        if (!state.window.open(tick, 16) && !Integer.valueOf(2).equals(data.getDataValue(combo))) return;
        if (action == Action.HOLD_START) {
            state.tapUntil = -1;
            if (start < 0) state.started = tick;
            return;
        }
        if (start < 0 || tick - start < HOLD_TICKS - 1 || !patch.getEntityState().canBasicAttack()
                || player.isUsingItem() || patch.isInAir()) return;

        state.window.consume();
        state.counters.clear();
        patch.playAnimationSynchronized(AddonAnimations.STAFF_FENG_CHUAN_HUA, 0.05F);
        data.setData(combo, 0);
    }

    private static void counter(ServerPlayer attacker, DealDamageEvent.Hurt event) {
        var source = event.getDamageSource();
        if (source.getAnimation() != AddonAnimations.STAFF_FENG_CHUAN_HUA || event.getAttackDamage() <= 0) return;
        State state = STATES.get(attacker.getUUID());
        var target = event.getTarget();
        LivingEntityPatch<?> patch = EpicFightCapabilities.getEntityPatch(target, LivingEntityPatch.class);
        boolean attacking = patch == null ? target.swinging && target.swingTime > 0
                : patch.getEntityState().attacking() || current(patch) instanceof AttackAnimation;
        if (state == null || !attacking || !state.counters.add(target.getUUID())) return;

        var hurt = event.getForgeEvent();
        hurt.setAmount(hurt.getAmount() * (1.6F / StaffFengChuanHuaAnimation.BASE_DAMAGE));
        if (patch != null) {
            // EF processes the phase stun after this callback. Suppress its second, weaker stagger.
            source.setStunType(StunType.NONE);
            if (!patch.applyStun(StunType.NEUTRALIZE, 1.5F) && !patch.applyStun(StunType.LONG, 1.5F)) {
                patch.applyStun(StunType.KNOCKDOWN, 1.5F);
            }
            if (patch instanceof PlayerPatch<?> victim) {
                float drain = Math.max(8.0F, victim.getMaxStamina() * 0.5F);
                victim.setStamina(Math.max(0.0F, victim.getStamina() - drain));
            }
        } else {
            target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 35, 4));
            target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 35, 1));
            target.swinging = false;
            target.swingTime = 0;
            target.knockback(0.35D, attacker.getX() - target.getX(), attacker.getZ() - target.getZ());
        }

        var level = attacker.serverLevel();
        var pos = target.getBoundingBox().getCenter();
        level.playSound(null, target.blockPosition(), EpicFightSounds.CLASH.get(), SoundSource.PLAYERS, 1F, 1F);
        level.playSound(null, target.blockPosition(), SoundEvents.ANVIL_PLACE, SoundSource.PLAYERS, 0.22F, 1.3F);
        level.sendParticles(ParticleTypes.CRIT, pos.x, pos.y, pos.z, 18, 0.3, 0.35, 0.3, 0.15);
        level.sendParticles(ParticleTypes.FLASH, pos.x, pos.y, pos.z, 1, 0, 0, 0, 0);
        attacker.displayClientMessage(Component.literal("§6✦ 破势！打断敌方攻击"), true);
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) { clear(event.getEntity()); }

    @SubscribeEvent
    public static void respawn(PlayerEvent.PlayerRespawnEvent event) { clear(event.getEntity()); }

    @SubscribeEvent
    public static void clone(PlayerEvent.Clone event) { clear(event.getOriginal()); clear(event.getEntity()); }

    private static void clear(Player player) {
        if (player instanceof ServerPlayer) STATES.remove(player.getUUID());
    }

    @SubscribeEvent
    public static void stop(ServerStoppedEvent event) { STATES.clear(); }
}
