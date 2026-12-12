package com.example.isekai_life.glyph;

import com.example.isekai_life.data.PlayerData;
import com.example.isekai_life.skill.SkillTreeData;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Optional;
import java.util.Set;

/**
 * 定位魔符的服务端辅助：<b>准入判定 + 提示</b>。
 *
 * <h2>为什么这里不再有队列、存档、tick</h2>
 * 0.7.0 时定位魔符自带一套「定点延时触发」：把后续链扣下来存进玩家 NBT，自己 tick 计时，
 * 到点重建 resolver 结算。0.8.0 按「延迟交给法术书里原生的延时魔符」重做之后，那些东西全部失去
 * 存在理由——延时魔符本来就会锁存命中结果并跨 tick 恢复，我们再做一遍只是两套并列的调度。
 *
 * <p>于是这个类只剩下三件 MC 侧的事：判断能不能放（{@link #checkCast}）、
 * 把「目标已经挪到哪儿」说给玩家听（{@link #announceRedirect}）、
 * 以及存读那份定位锚点（{@link #recordAnchor} / {@link #readAnchor}）。
 * 真正的行为——改 {@code SpellResolver.hitResult}——必须在
 * {@code compat.ArsNouveauListener} 里做，因为它要碰新生魔艺的事件与类型。</p>
 *
 * <h2>定位魔符从「效果」改成「增强」之后多了什么状态</h2>
 * 0.9.0 起它不再是 {@code AbstractEffect}，而是 {@code AbstractAugment}：它本身不结算，
 * 只在 {@code SpellResolveEvent.Pre} 里改写施法方式给出的命中结果。四种施法方式的语义因此分叉：
 * <ul>
 *   <li>「足下 + 定位」：把目标从脚底地板改到<b>脚所在格中心</b>，并记录锚点；</li>
 *   <li>「自身 + 定位」：读取已记录的锚点，把整条链重定向过去；</li>
 *   <li>「弹射物 / 接触 + 定位」：不改本次命中，只把命中点记成新的锚点。</li>
 * </ul>
 *
 * <p>于是有了<b>唯一一份</b>跨施法的轻量状态：定位锚点（维度 + 方块坐标），存在玩家 ForgeData 的
 * {@link #NBT_ANCHOR} 下。它必须持久：玩家先「接触 + 定位」记点时用的是一套法术，
 * 之后「自身 + 定位」是另一次施法，中间可能隔着几分钟甚至重登。</p>
 *
 * <h2>为什么锚点不是「待触发的法术」</h2>
 * 只是三个整数加一个维度字符串，读完即用、不调度任何 tick。真正的定时仍然交给原生的延时魔符
 * （它把命中结果锁进 {@code DelayedSpellEvent}）——这里不重复造那套调度。
 */
public final class GlyphHandler {

    private static final Logger LOGGER = LoggerFactory.getLogger("isekai_life/glyph");

    /**
     * 定位锚点在玩家 ForgeData 里的键。
     *
     * <p>一个复合标签：{@code dim}（维度 id 字符串）+ {@code x/y/z}（整数方块坐标）。
     * 与 {@code PlayerData} 的其它键同一套命名（{@code isekai:} 前缀），但常量留在这里——
     * 它是魔符子系统自己的数据，不该让 PlayerData 替它维护 schema 版本。</p>
     */
    public static final String NBT_ANCHOR = "isekai:glyph_anchor";

    private static final String ANCHOR_DIM = "dim";
    private static final String ANCHOR_X = "x";
    private static final String ANCHOR_Y = "y";
    private static final String ANCHOR_Z = "z";

    private GlyphHandler() {
    }

    /**
     * 已记录的定位锚点。
     *
     * <p><b>为什么要带维度</b>：坐标本身没有维度含义，主世界 (0,64,0) 和下界 (0,64,0) 是两个地方。
     * 「自身 + 定位」跨维度时必须拒绝——否则会把效果打到另一个维度的同坐标上，
     * 而那个位置可能根本不加载，玩家看到的是「法术没反应」。</p>
     *
     * @param dimension 维度 id（{@code minecraft:overworld} 这种全名）
     * @param pos       方块坐标
     */
    public record Anchor(String dimension, BlockPos pos) {
    }


    // ==================================================================
    // 天赋 → 新生魔艺法术书的同步钩子（本类不 import 任何 ars_nouveau.*）
    // ==================================================================

    /**
     * 由 {@code compat.ArsGlyphCompat} 在注册魔符时注入的回调；没装新生魔艺时恒为 {@code null}。
     *
     * <h2>为什么用「回调字段」而不是直接调兼容层</h2>
     * 本类是 {@code selfCheck} 与无新生魔艺整合包都要加载的类，一旦 import
     * {@code com.hollingsworth.arsnouveau.*}，没装模组的客户端会直接
     * {@code NoClassDefFoundError}。把「真正碰法术书的那段」放在
     * {@code compat.ArsGlyphCompat} 里、只用 {@link java.util.function.Consumer} 接进来，
     * 本类就保持了零 Ars 依赖：没装模组时 {@code arsSyncHook == null}，调用点自然变成空操作。
     */
    private static java.util.function.Consumer<ServerPlayer> arsSyncHook;

    /**
     * 注入同步钩子。只由 {@code ArsGlyphCompat.register} 调用一次。
     *
     * @param hook 接收「需要重算法术书解锁状态的玩家」的回调
     */
    public static void installArsSyncHook(java.util.function.Consumer<ServerPlayer> hook) {
        arsSyncHook = hook;
    }

    /**
     * 把「职业 + 天赋」的当前状态同步进新生魔艺的法术书。
     *
     * <h2>为什么需要这一步</h2>
     * 法术书只画 {@code IPlayerCap.getKnownGlyphs()} 里的魔符。我们注册了部件与物品，
     * 那只让魔符「存在」；玩家在技能树学了 {@code magician_glyph_locate} 之后，
     * 还得有人把这份已学状态翻译成「解锁 / 撤销解锁」并同步给客户端，法术书里才看得到它。
     *
     * <h2>为什么要「撤销」而不是只解锁</h2>
     * 洗点、换血誓都会让天赋失效。只加不减的话，玩家放弃魔法师后法术书里仍留着定位魔符，
     * 点下去只会被 {@link GlyphRules#canCast} 挡回来（「只提示、不生效」），看着像坏了。
     *
     * <p>幂等：钩子内部先比对「应该有 / 实际有」，一致就不发同步包，所以登录、重生、
     * 每次学技能都调一遍不会有额外开销。</p>
     */
    public static void reapplySkills(ServerPlayer player) {
        if (player != null && !player.level().isClientSide && arsSyncHook != null) {
            arsSyncHook.accept(player);
        }
    }

    /**
     * 施放准入：职业 → 天赋，失败时把原因发给玩家。
     *
     * <p>抽成一个方法而不是让 {@code compat} 自己判：{@code /isekai glyph} 的状态行、
     * 法术部件、{@code selfCheck} 读的是同一份 {@link GlyphRules#canCast}，提示文案也只有一处。</p>
     *
     * @return 通过返回 {@code true}
     */
    public static boolean checkCast(ServerPlayer player, IsekaiGlyph glyph) {
        GlyphRules.Failure failure = GlyphRules.canCast(
                PlayerData.getOath(player), SkillTreeData.learned(player), glyph);
        switch (failure) {
            case WRONG_JOB -> {
                player.displayClientMessage(
                        Component.translatable("isekai.message.glyph_wrong_job"), true);
                return false;
            }
            case NOT_UNLOCKED -> {
                player.displayClientMessage(Component.translatable("isekai.message.glyph_locked",
                        Component.translatable(glyph.nameKey())), true);
                return false;
            }
            case NONE -> {
                return true;
            }
        }
        return false;
    }

    /**
     * 告诉玩家「之后的效果会被打到哪儿」。
     *
     * <p>必须有这条反馈：定位魔符的可见效果取决于链里后面放了什么，单独一条「定位」施放时
     * 屏幕上什么都不会发生，没有提示的话玩家会以为魔符坏了。</p>
     */
    public static void announceRedirect(ServerPlayer player, BlockPos pos) {
        player.displayClientMessage(Component.translatable("isekai.message.glyph_retarget",
                pos.getX(), pos.getY(), pos.getZ()), true);
        LOGGER.info("[glyph] locate retarget player={} dim={} pos={}",
                player.getGameProfile().getName(),
                player.level().dimension().location(), pos.toShortString());
    }

    /** 命令状态行：已解锁哪些魔符，以及当前有没有定位锚点。 */
    public static String statusLine(ServerPlayer player) {
        Set<IsekaiGlyph> unlocked = GlyphRules.unlockedGlyphs(
                PlayerData.getOath(player), SkillTreeData.learned(player));
        StringBuilder line = new StringBuilder("unlocked=")
                .append(unlocked.isEmpty() ? "[-]" : unlocked);
        Optional<Anchor> anchor = readAnchor(player);
        line.append("　anchor=");
        if (anchor.isEmpty()) {
            line.append("[-]");
        } else {
            BlockPos pos = anchor.get().pos();
            line.append(anchor.get().dimension()).append('@')
                    .append(pos.getX()).append(',').append(pos.getY()).append(',').append(pos.getZ());
        }
        return line.toString();
    }

    // ==================================================================
    // 定位锚点：唯一一份跨施法的指针（维度 + 坐标）
    //
    // ⚠ 本段依然零 ars_nouveau 依赖：只碰 ForgeData 与 actionbar。
    //    「记录 / 读取」由兼容层在 SpellResolveEvent.Pre 里按施法方式调用。
    // ==================================================================

    /**
     * 记录（或覆盖）玩家的定位锚点。
     *
     * <p>「足下 + 定位」「弹射物 + 定位」「接触 + 定位」三条分支都落在这里：
     * 前者的锚点是脚所在格，后两者的锚点是本次命中点。后记的覆盖先记的——
     * 锚点语义就是「最近一次定位指过的地方」，不需要历史。</p>
     *
     * @param player 施法玩家（服务端）
     * @param pos    锚点坐标
     */
    public static void recordAnchor(ServerPlayer player, BlockPos pos) {
        if (player == null || pos == null) {
            return;
        }
        String dimension = player.level().dimension().location().toString();
        CompoundTag anchor = new CompoundTag();
        anchor.putString(ANCHOR_DIM, dimension);
        anchor.putInt(ANCHOR_X, pos.getX());
        anchor.putInt(ANCHOR_Y, pos.getY());
        anchor.putInt(ANCHOR_Z, pos.getZ());
        // 写进去就生效：ForgeData 是「活的」容器，不需要再 set 回玩家
        PlayerData.tag(player).put(NBT_ANCHOR, anchor);

        player.displayClientMessage(Component.translatable("isekai.message.glyph_anchor_set",
                pos.getX(), pos.getY(), pos.getZ()), true);
        LOGGER.info("[glyph] locate anchor set player={} dim={} pos={}",
                player.getGameProfile().getName(), dimension, pos.toShortString());
    }

    /**
     * 读回玩家的定位锚点。
     *
     * <p>缺键、类型不对、维度串为空都返回 {@link Optional#empty()}——
     * 宁可当成「没有锚点」让「自身 + 定位」走拒绝分支，也不要拿半截数据去拼坐标。</p>
     */
    public static Optional<Anchor> readAnchor(ServerPlayer player) {
        if (player == null) {
            return Optional.empty();
        }
        CompoundTag data = PlayerData.tag(player);
        if (!data.contains(NBT_ANCHOR, Tag.TAG_COMPOUND)) {
            return Optional.empty();
        }
        CompoundTag anchor = data.getCompound(NBT_ANCHOR);
        String dimension = anchor.getString(ANCHOR_DIM);
        if (dimension.isEmpty()) {
            return Optional.empty();
        }
        // ⚠ 必须逐个查 TAG_INT：老存档 / 手工改档可能缺一个分量，
        //   直接 getInt 会静默返回 0，于是把效果打到 (x,0,z)——比没有锚点更糟。
        if (!anchor.contains(ANCHOR_X, Tag.TAG_INT)
                || !anchor.contains(ANCHOR_Y, Tag.TAG_INT)
                || !anchor.contains(ANCHOR_Z, Tag.TAG_INT)) {
            return Optional.empty();
        }
        return Optional.of(new Anchor(dimension,
                new BlockPos(anchor.getInt(ANCHOR_X), anchor.getInt(ANCHOR_Y), anchor.getInt(ANCHOR_Z))));
    }

    /** 清掉锚点（目前供调试与将来的「遗忘」入口用；不调用也不会留下副作用）。 */
    public static void clearAnchor(ServerPlayer player) {
        if (player == null) {
            return;
        }
        PlayerData.tag(player).remove(NBT_ANCHOR);
        LOGGER.info("[glyph] locate anchor cleared player={}",
                player.getGameProfile().getName());
    }

    /**
     * 「自身 + 定位」命中锚点时告诉玩家重定向到了哪里。
     *
     * <p>复用原生已有的 {@code isekai.message.glyph_retarget} 文案（「后续效果已指向…」），
     * 语义与「足下 + 定位」完全一致，没必要为同一个意思再造一个键。</p>
     */
    public static void announceAnchorRedirect(ServerPlayer player, BlockPos pos) {
        player.displayClientMessage(Component.translatable("isekai.message.glyph_retarget",
                pos.getX(), pos.getY(), pos.getZ()), true);
        LOGGER.info("[glyph] locate anchor redirect player={} dim={} pos={}",
                player.getGameProfile().getName(),
                player.level().dimension().location(), pos.toShortString());
    }

    /**
     * 「自身 + 定位」没有可用锚点时告诉玩家原因。
     *
     * <p>这条提示是必须的：{@code SpellResolveEvent.Pre} 被取消后整条法术**什么都不做**，
     * 没有提示玩家只会看到「放了没反应」。</p>
     *
     * @param wrongDimension {@code true} = 有锚点但在别的维度；{@code false} = 压根没记录过
     */
    public static void announceAnchorMissing(ServerPlayer player, boolean wrongDimension) {
        player.displayClientMessage(Component.translatable(wrongDimension
                ? "isekai.message.glyph_anchor_wrong_dim"
                : "isekai.message.glyph_anchor_missing"), true);
        LOGGER.info("[glyph] locate anchor missing player={} wrongDimension={}",
                player.getGameProfile().getName(), wrongDimension);
    }
}
