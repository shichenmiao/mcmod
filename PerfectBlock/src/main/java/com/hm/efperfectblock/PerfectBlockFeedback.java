package com.hm.efperfectblock;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;

/**
 * 完美格挡 / 完美闪避的反馈（音效 + 可选粒子）。全部在服务端执行，客户端不需要任何代码。
 *
 * <p>音效事件只有一个（{@code efperfectblock:perfect_block}），靠 pitch 区分格挡与闪避。</p>
 */
public final class PerfectBlockFeedback {
    private PerfectBlockFeedback() {
    }

    /** 完美格挡的「叮」。 */
    public static void play(ServerPlayer player) {
        playSound(player, PerfectBlockConfig.safeGet(PerfectBlockConfig.PITCH, 1.7D));

        if (PerfectBlockConfig.safeGet(PerfectBlockConfig.PARTICLES, false)) {
            player.serverLevel().sendParticles(ParticleTypes.CRIT, player.getX(), player.getY() + 1.1D, player.getZ(), 8,
                    0.25D, 0.25D, 0.25D, 0.02D);
        }
    }

    /** 完美闪避的音效（音调更高；默认关闭，见 {@code perfect_dodge.playSound}）。 */
    public static void playDodge(ServerPlayer player) {
        playSound(player, PerfectBlockConfig.safeGet(PerfectBlockConfig.DODGE_SOUND_PITCH, 2.0D));
    }

    private static void playSound(ServerPlayer player, double pitch) {
        SoundEvent sound = PerfectBlockMod.PERFECT_BLOCK_SOUND.get();

        if (sound == null) {
            return;
        }

        float volume = PerfectBlockConfig.safeGet(PerfectBlockConfig.VOLUME, 1.0D).floatValue();

        if (PerfectBlockConfig.safeGet(PerfectBlockConfig.SOUND_SCOPE, PerfectBlockConfig.SoundScope.NEARBY)
                == PerfectBlockConfig.SoundScope.SELF) {
            // 只发给本人：ServerPlayer#playNotifySound 内部就是给这一个连接发一个声音包
            player.playNotifySound(sound, SoundSource.PLAYERS, volume, (float) pitch);
        } else {
            // null 玩家参数 = 广播给坐标附近所有玩家，半径由 SoundEvent 的可变范围（16 格）决定；
            // 这也是 Epic Fight 自己播放 CLASH 的方式。
            player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(), sound, SoundSource.PLAYERS,
                    volume, (float) pitch);
        }
    }
}
