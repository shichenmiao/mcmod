package com.example.isekai_life.network;

import com.example.isekai_life.client.ClientCameraTransitionHandler;
import com.example.isekai_life.compat.EpicFightBattleModeCompat;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 服务端 → 客户端：Boss 过场结束，开始平滑拉镜并同步切入 Epic Fight 战斗模式。
 *
 * <h2>为什么拉镜要由服务端下指令，而不是客户端自己判断</h2>
 * 「Boss 过场结束了」这件事只有服务端知道（它驱动 Boss 的 AI 与阶段计时）。客户端若靠
 * 「Boss 血条掉到 X」或「附近有 Boss」自己猜，会在服务端拒绝、Boss 进二阶段、玩家刚好在
 * 范围外等情况全部猜错，表现就是「镜头莫名其妙拉了一下」。所以终点状态由服务端一次性算好发过来。
 *
 * <h2>字段为什么是「终点相机的绝对坐标」</h2>
 * 发绝对坐标而不是『相对玩家偏移』：服务端和客户端的实体位置存在插值误差，相对偏移会把误差
 * 叠加进镜头；而绝对坐标在客户端只需要做一次 lerp，终点是确定的。yaw / pitch 同理——
 * 用绝对值能保证「拉镜结束时玩家的朝向就是 Boss 的方向」，切回控制不会回弹。
 *
 * <p>⚠ {@code durationTicks} 是<b>服务端已经钳制过</b>的值（含快速收镜的 8 tick）。
 * 客户端不要再套 {@code clampDuration(…, false)}：那会把 8 抬回 16，玩家按了 ESC 反而变慢。</p>
 */
public record BossCutsceneTransitionPacket(
        double cutsceneX,
        double cutsceneY,
        double cutsceneZ,
        float cutsceneYaw,
        float cutscenePitch,
        int durationTicks,
        boolean forceBattleMode) {

    public void encode(FriendlyByteBuf buffer) {
        buffer.writeDouble(cutsceneX);
        buffer.writeDouble(cutsceneY);
        buffer.writeDouble(cutsceneZ);
        buffer.writeFloat(cutsceneYaw);
        buffer.writeFloat(cutscenePitch);
        buffer.writeVarInt(durationTicks);
        buffer.writeBoolean(forceBattleMode);
    }

    public static BossCutsceneTransitionPacket decode(FriendlyByteBuf buffer) {
        return new BossCutsceneTransitionPacket(
                buffer.readDouble(),
                buffer.readDouble(),
                buffer.readDouble(),
                buffer.readFloat(),
                buffer.readFloat(),
                buffer.readVarInt(),
                buffer.readBoolean());
    }

    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        BossCutsceneTransitionPacket packet = this;

        // 专用服务器上没有 ClientCameraTransitionHandler / EpicFightBattleModeCompat 的客户端路径，
        // 必须走 DistExecutor 做侧检查（与 ExtremeSlashWindowPacket 同一条纪律）。
        //
        // ⚠ 战斗模式同步必须放在<b>同一个 client lambda 内</b>：拆到外面会让服务端也执行到
        // forceClientBattleMode()，虽然内部有 Class.forName 兜底，但那是「靠异常兜底」，
        // 不是「靠侧检查兜底」——侧检查才是正确做法。
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> {
            ClientCameraTransitionHandler.startTransition(
                    packet.cutsceneX,
                    packet.cutsceneY,
                    packet.cutsceneZ,
                    packet.cutsceneYaw,
                    packet.cutscenePitch,
                    packet.durationTicks,
                    packet.forceBattleMode);
            if (packet.forceBattleMode) {
                EpicFightBattleModeCompat.forceClientBattleMode();
            }
        });

        context.setPacketHandled(true);
    }
}
