package com.example.isekai_life.skill;

import com.example.isekai_life.data.PlayerData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;

/**
 * 游侠的临时状态存档：闪避增伤的截止刻 + 待发射的额外箭。
 *
 * <p>和其它职业一样存在玩家 ForgeData 里（{@link PlayerData#tag}），不新开 capability：
 * 这两个值都是「战斗内有效」的短命状态，跟着玩家数据走、死亡/重生自动保留一份，
 * 不需要自己写同步包（客户端不读它们，伤害结算全在服务端）。</p>
 *
 * <p>⚠ 增伤用「截止刻」而不是「剩余 tick」：剩余量要靠每 tick 递减，服务器卡一下就会多算；
 * 截止刻只和 {@code level.getGameTime()} 比较，是幂等的。</p>
 */
public final class RangerState {

    /** 闪避增伤的截止游戏刻。 */
    public static final String NBT_BUFF_UNTIL = "isekai:ranger_buff_until";
    /** 这次增伤是不是完美闪避给的（决定倍率是 2.0 还是 1.5）。 */
    public static final String NBT_BUFF_PERFECT = "isekai:ranger_buff_perfect";
    /** 下一次射击要额外射几支箭。 */
    public static final String NBT_EXTRA_ARROWS = "isekai:ranger_extra_arrows";

    private RangerState() {
    }

    private static CompoundTag tag(Player player) {
        return PlayerData.tag(player);
    }

    public static long buffUntil(Player player) {
        return tag(player).getLong(NBT_BUFF_UNTIL);
    }

    public static boolean isBuffPerfect(Player player) {
        return tag(player).getBoolean(NBT_BUFF_PERFECT);
    }

    /**
     * 挂一次闪避增伤。
     *
     * <p>完美闪避覆盖普通闪避时取<b>较晚</b>的截止刻 + 较高倍率：玩家先普通闪避（1.5×），
     * 0.2 秒后同一次闪避被判定为完美（2.0×），最终应当是 2.0× 且从此刻重新计时 5 秒。</p>
     *
     * <p>⚠ 判断「身上这次增伤是不是完美档」必须<b>带当前刻</b>：旧实现只看
     * {@link #NBT_BUFF_PERFECT} 这个布尔，一旦完美闪避过一次，之后每次普通闪避都会继承 2.0×
     * （布尔永远不会自己变回 false）。所以这里要求 {@code nowTick}——过期的档位不算数。</p>
     *
     * @param nowTick   当前游戏刻（用来判断旧增伤是否还活着）
     * @param untilTick 新的截止刻
     * @param perfect   这次闪避是不是完美闪避
     */
    public static void applyDodgeBuff(Player player, long nowTick, long untilTick, boolean perfect) {
        CompoundTag data = tag(player);
        long currentUntil = data.getLong(NBT_BUFF_UNTIL);
        boolean currentAlive = currentUntil >= nowTick;
        data.putLong(NBT_BUFF_UNTIL, RangerEffects.buffUntilAfter(currentUntil, nowTick, untilTick));
        data.putBoolean(NBT_BUFF_PERFECT,
                RangerEffects.buffBecomesPerfect(data.getBoolean(NBT_BUFF_PERFECT), currentAlive, perfect));
    }

    public static void clearBuff(Player player) {
        CompoundTag data = tag(player);
        data.remove(NBT_BUFF_UNTIL);
        data.remove(NBT_BUFF_PERFECT);
    }

    public static int extraArrows(Player player) {
        return tag(player).getInt(NBT_EXTRA_ARROWS);
    }

    public static void setExtraArrows(Player player, int arrows) {
        int clamped = Math.max(0, Math.min(arrows, RangerEffects.MAX_EXTRA_ARROWS));
        if (clamped == 0) {
            tag(player).remove(NBT_EXTRA_ARROWS);
        } else {
            tag(player).putInt(NBT_EXTRA_ARROWS, clamped);
        }
    }

    public static void clearExtraArrows(Player player) {
        tag(player).remove(NBT_EXTRA_ARROWS);
    }

    /** 换职业 / 洗点 / 遗忘流派时清干净，别把增伤带到别的职业身上。 */
    public static void reset(Player player) {
        clearBuff(player);
        clearExtraArrows(player);
    }
}
