package com.example.isekai_life.client;

import com.example.isekai_life.skill.BeastStableState;
import net.minecraft.nbt.CompoundTag;

/**
 * 客户端兽栏缓存：最近一次服务端下发的整份状态 + 服务端游戏刻。
 *
 * <p>与 {@code ClientBerserkerData} / {@code ClientSkillTreeData} 同一套口径：
 * 客户端<b>不自己算</b>能不能出战、能不能学技能——界面按这份缓存置灰只是体验，
 * 真正的判定在服务端 handler。客户端自己算一遍的唯一后果是延迟期间两端口径不一致。</p>
 *
 * <p>存服务端刻是因为「休眠还剩几秒」必须用<b>服务端的时钟</b>：客户端自己的 tick 在
 * 暂停/重连后会漂移，用它算倒计时会显示成负数或跳过整段休眠。</p>
 */
public final class ClientBeastStableData {

    private static BeastStableState state = new BeastStableState();
    private static long lastServerTick;
    private static long receivedAt;

    private static long clientTime() {
        var level = net.minecraft.client.Minecraft.getInstance().level;
        return level == null ? 0L : level.getGameTime();
    }

    private ClientBeastStableData() {
    }

    /** 由 {@code SyncBeastStablePacket} 调用。 */
    public static void apply(CompoundTag tag, long serverTick) {
        state = BeastStableState.fromNetworkTag(tag);
        lastServerTick = serverTick;
        receivedAt = clientTime();
    }

    /** 断线 / 换存档时清空，防止在主菜单看到上一个存档的兽栏。 */
    public static void reset() {
        state = new BeastStableState();
        lastServerTick = 0L;
    }

    public static BeastStableState state() {
        return state;
    }

    public static long serverTick() {
        return lastServerTick + Math.max(0L, clientTime() - receivedAt);
    }
}
