package com.example.isekai_life.brewing;

import com.example.isekai_life.profession.Profession;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.Optional;
import java.util.UUID;

/**
 * 一瓶药水的「炼药人档案」，存在药水自己的 NBT 里（{@code isekai:brewer}）。
 *
 * <h2>为什么要绑在人身上</h2>
 * 这不是装饰。多效果药水是炼药师的产出，绑定之后才有下面这些可能：
 * <ul>
 *   <li>职业系统按「谁炼的」结算（炼药师自己喝有加成、别人喝只有基础效果）；</li>
 *   <li>交易/任务系统能验证「这瓶是不是本人做的」；</li>
 *   <li>出问题时能回答「这瓶三效果药水是谁做的、几级做的」——没有这条就只能靠猜。</li>
 * </ul>
 *
 * <h2>字段为什么是「快照」而不是引用</h2>
 * 存的是炼制<b>当时</b>的职业与等级（{@code professionLevel}），不是「现在去查这个 UUID 的等级」。
 * 后者会让同一瓶药水的说明随着炼药师升级而变化，甚至在他删号后变成乱码。
 * 快照读起来是死数据，但也正是「这瓶药是什么时候、什么水平做出来的」的唯一可信记录。
 *
 * <h2>与职业系统对接的预留位</h2>
 * {@code professionId} 是字符串而不是枚举序号：以后加「药剂师」「厨子」时，
 * 老药水不需要迁移就能读懂。将来要加「品质/星级」也只需要在 {@link #save()} 里多写一个键，
 * {@link #read} 对缺失字段一律给默认值，不会把老药水读崩。
 */
public record BrewerStamp(UUID brewerId,
                          String brewerName,
                          Profession profession,
                          int professionLevel,
                          long gameTime,
                          int batch) {

    /** NBT 根键（compound）。 */
    public static final String TAG = "isekai:brewer";
    private static final String KEY_ID = "brewer_id";
    private static final String KEY_NAME = "brewer_name";
    private static final String KEY_PROFESSION = "profession";
    private static final String KEY_LEVEL = "profession_level";
    private static final String KEY_TIME = "brewed_at";
    private static final String KEY_BATCH = "batch";

    /** 从玩家身上拍一份快照。{@code batch} 由调用方给（同一锅的几瓶共用一个批次号）。 */
    public static BrewerStamp of(Player player, Profession profession, int level, long gameTime, int batch) {
        return new BrewerStamp(
                player.getUUID(),
                player.getGameProfile().getName(),
                profession == null ? Profession.NONE : profession,
                Math.max(1, level),
                gameTime,
                batch);
    }

    /** 写进药水 NBT。调用方负责 {@code stack.getOrCreateTag().put(TAG, save())}。 */
    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString(KEY_ID, this.brewerId.toString());
        tag.putString(KEY_NAME, this.brewerName);
        tag.putString(KEY_PROFESSION, this.profession.id());
        tag.putInt(KEY_LEVEL, this.professionLevel);
        tag.putLong(KEY_TIME, this.gameTime);
        tag.putInt(KEY_BATCH, this.batch);
        return tag;
    }

    /**
     * 从物品读档案。任何字段缺失/损坏都返回 {@link Optional#empty()}，<b>绝不抛异常</b>：
     * 一段坏 NBT 不该让玩家的背包 tooltip 直接崩客户端。
     */
    public static Optional<BrewerStamp> read(ItemStack stack) {
        CompoundTag root = stack.getTagElement(TAG);
        return root == null ? Optional.empty() : Optional.ofNullable(fromTag(root));
    }

    /**
     * 从「已经取出来的档案 compound」读。
     *
     * <p>炼药锅会把整份档案冻结在 BlockEntity 里（起锅那一刻的炼药人），
     * 装瓶时直接复用，所以需要一个不经过 ItemStack 的入口。</p>
     *
     * <p>任何字段缺失/损坏都返回 {@code null}，<b>绝不抛异常</b>：
     * 一段坏 NBT 不该让整口锅的装瓶流程崩掉。</p>
     */
    public static BrewerStamp fromTag(CompoundTag root) {
        if (root == null) {
            return null;
        }
        UUID id;
        try {
            id = UUID.fromString(root.getString(KEY_ID));
        } catch (IllegalArgumentException e) {
            return null;
        }
        return new BrewerStamp(
                id,
                root.getString(KEY_NAME),
                Profession.byId(root.getString(KEY_PROFESSION)),
                Math.max(1, root.getInt(KEY_LEVEL)),
                root.getLong(KEY_TIME),
                root.getInt(KEY_BATCH));
    }

    /** 「炼药师 · Lv.1」这一行；没有副职业时只显示「无副职业」。 */
    public Component professionLine() {
        if (!this.profession.isReal()) {
            return Component.translatable("isekai.potion.brewer.none");
        }
        return Component.translatable("isekai.potion.brewer.profession",
                this.profession.displayName(), this.professionLevel);
    }

    /** 「炼药人：DSH」这一行。 */
    public Component brewerLine() {
        return Component.translatable("isekai.potion.brewer.name", this.brewerName);
    }

    /** 「批次 #1a2b」——同一锅出的几瓶共号，便于对账。 */
    public Component batchLine() {
        return Component.translatable("isekai.potion.brewer.batch",
                String.format("%04x", this.batch & 0xFFFF)).withStyle(ChatFormatting.DARK_GRAY);
    }
}
