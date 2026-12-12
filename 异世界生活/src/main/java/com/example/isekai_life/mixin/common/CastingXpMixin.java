package com.example.isekai_life.mixin.common;

import com.example.isekai_life.profession.ForgesmithRules;
import com.example.isekai_life.profession.Profession;
import com.example.isekai_life.profession.ProfessionData;
import com.example.isekai_life.profession.ProfessionTalentData;
import com.example.isekai_life.profession.ProfessionHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import slimeknights.tconstruct.smeltery.block.entity.CastingBlockEntity;

/**
 * 铸造台 → 锻造师熟练度 + 产能加成（D3：用 mixin 采集）。
 *
 * <h2>为什么必须 mixin</h2>
 * 匠魂 3.11.2 的公开事件只有 {@code MaterialsLoadedEvent} / {@code TinkerToolEvent} /
 * {@code ToolEquipmentChangeEvent} 三类，<b>没有</b>「铸造完成」。想在铸造时给经验，
 * 只能在方块实体上挂点。
 *
 * <h2>为什么锚这三个方法（都是匠魂自有方法，名字不会被混淆）</h2>
 * <ul>
 *   <li>{@code interact(Player, InteractionHand)}：唯一能拿到「谁在用这台机器」的入口，
 *       记下来给后面两个注入点用；</li>
 *   <li>{@code loadRecipe(Level, ResourceLocation)}：配方装载完成后 {@code coolingTime} 才有效，
 *       在这里按等级缩短它；</li>
 *   <li>{@code serverTick(Level, BlockPos)}：每 tick 跑一次，用 output 槽的<b>上升沿</b>
 *       （空 → 非空）判定「刚铸出一件」。</li>
 * </ul>
 * 刻意<b>不</b>注入 {@code setItem(int, ItemStack)}：它是 MC 的 {@code Container} 方法，
 * 正式环境里是 SRG 名（{@code m_6836_}），mixin 到第三方类上的 MC 方法名容易因 refmap
 * 匹配不到而静默失效。匠魂自己的方法名没有这个问题。
 *
 * <h2>降级</h2>
 * 没装匠魂时目标类不存在，{@code isekai_life.mixins.json} 是 {@code required:false} +
 * {@code defaultRequire:0}，注入被跳过、不影响启动。匠魂改版本导致方法名变化时同理
 * ——只是这条采集失效（职业还在，只是练不动），不会崩。
 */
@Mixin(value = CastingBlockEntity.class, remap = false)
public abstract class CastingXpMixin {

    /** 降温时间（tick）。匠魂在装载配方后写入，serverTick 按它倒计时。 */
    @Shadow
    private int coolingTime;

    /** 最近一次操作这台机器的玩家（服务端）。 */
    @Unique
    private Player isekai$user;

    /** 记录玩家时的 gameTime，用来判断「他还在不在附近」。 */
    @Unique
    private long isekai$userAt;

    /** 上一 tick 的输出槽是否非空（上升沿检测用）。 */
    @Unique
    private boolean isekai$hadOutput;

    @Inject(method = "interact", at = @At("HEAD"))
    private void isekai$rememberUser(Player player, InteractionHand hand, CallbackInfo ci) {
        if (player != null && !player.level().isClientSide) {
            this.isekai$user = player;
            this.isekai$userAt = player.level().getGameTime();
        }
    }

    /**
     * 缩短铸造冷却。
     *
     * <p>只对「正在操作这台机器的锻造师」生效：冶炼厂/铸造台是多方块共享的，
     * 没有所有者概念，用最近交互者是最接近玩家直觉的归属方式。离开 8 格或超过 60 秒
     * 就不再算他的。</p>
     */
    @Inject(method = "loadRecipe", at = @At("RETURN"))
    private void isekai$shortenCooling(Level level, ResourceLocation recipe, CallbackInfo ci) {
        if (this.coolingTime <= 0 || !this.isekai$isActiveUser()) {
            return;
        }
        int pct = ForgesmithRules.coolingPct(ProfessionData.level(this.isekai$user),
                ProfessionTalentData.learned(this.isekai$user));
        if (pct <= 0) {
            return;
        }
        int shortened = (int) Math.round(this.coolingTime * (1.0D - pct / 100.0D));
        this.coolingTime = Math.max(1, shortened);
    }

    /**
     * 每 tick 检查「刚铸出一件」。
     *
     * <p>上升沿而不是「output 非空」：玩家不取货时 output 一直非空，用「非空」会在
     * 每 tick 都发一次经验。</p>
     */
    @Inject(method = "serverTick", at = @At("TAIL"))
    private void isekai$onServerTick(Level level, BlockPos pos, CallbackInfo ci) {
        ItemStack output = ((Container) this).getItem(CastingBlockEntity.OUTPUT);
        boolean hasOutput = output != null && !output.isEmpty();
        boolean justFinished = hasOutput && !this.isekai$hadOutput;
        this.isekai$hadOutput = hasOutput;

        if (!justFinished || !this.isekai$isActiveUser()) {
            return;
        }
        Player player = this.isekai$user;
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return;
        }
        if (!ProfessionData.has(serverPlayer, Profession.FORGESMITH)) {
            return;
        }

        int gained = (int) Math.round(ForgesmithRules.xpForCast(2)
                * ForgesmithRules.xpMultiplier(ProfessionTalentData.learned(serverPlayer)));
        ProfessionHandler.grantForgesmithXp(serverPlayer, gained);

        // 天赋「一模多铸」：额外产出一件。上限受堆叠限制，不硬塞。
        double extraChance = ForgesmithRules.extraCastChance(ProfessionTalentData.learned(serverPlayer));
        if (extraChance > 0 && level.random.nextDouble() < extraChance
                && output.getCount() < output.getMaxStackSize()) {
            output.grow(1);
        }
    }

    /** 玩家还在不在有效范围内（8 格 / 60 秒内交互过）。 */
    @Unique
    private boolean isekai$isActiveUser() {
        Player player = this.isekai$user;
        if (player == null || player.level().isClientSide) {
            return false;
        }
        // ⚠ 必须强转成 BlockEntity 再调 getLevel/getBlockPos：它们的 owner 是 MC 类，
        // 直接写成 ((CastingBlockEntity)(Object)this).getLevel() 会让调用的 owner 变成第三方类，
        // 正式环境 reobf 解析不到 SRG 名。
        BlockEntity self = (BlockEntity) (Object) this;
        if (player.level() != self.getLevel()) {
            return false;
        }
        long elapsed = player.level().getGameTime() - this.isekai$userAt;
        if (elapsed > 1200L) {
            return false;
        }
        BlockPos pos = self.getBlockPos();
        return player.distanceToSqr(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D) <= 64.0D;
    }
}
