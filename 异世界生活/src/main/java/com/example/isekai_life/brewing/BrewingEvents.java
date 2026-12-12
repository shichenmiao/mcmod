package com.example.isekai_life.brewing;

import com.example.isekai_life.IsekaiLife;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 服务端启动完成时先把投料表建好。
 *
 * <p>建表要向 Forge 的酿造注册表发几千次查询（整合包里模组配方可能上百条），
 * 放在「第一次右键炼药锅」那一下会卡在主线程上一个可感知的停顿。
 * 挪到启动完成时做，代价藏进读条之后——那里多几十毫秒没人看得出来。</p>
 *
 * <p>只在服务端总线（FORGE）上监听：投料判定本来就全在服务端，
 * 客户端不需要这张表（网络包里只带结果，不带配方）。</p>
 */
@Mod.EventBusSubscriber(modid = IsekaiLife.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class BrewingEvents {

    private BrewingEvents() {
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        // 幂等：这里建过之后，第一次投料时 ensureBuilt 直接返回
        BrewingCatalog.ensureBuilt();
    }
}
