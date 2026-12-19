package com.hm.tachiaddon;

import com.hm.tachiaddon.compat.PerfectBlockBridge;
import com.hm.tachiaddon.gameasset.AddonTabs;
import com.hm.tachiaddon.item.TachiItems;
import com.hm.tachiaddon.network.TachiNetwork;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.slf4j.Logger;

/**
 * 附属模组入口。
 *
 * <p>本模组把 EpicFight-Resurrection（cdmoveset）的「强化太刀」整套搬到自己的命名空间下：
 * 物品/贴图/创造栏是自己的，武器能力与连招沿用 cdmoveset 的 S_TACHI 预设，
 * 动画则拷贝了资源文件并在自己这边注册，便于挂自定义事件（纳刀锁移动、拔刀斩瞬移）。</p>
 */
@Mod(Tachiaddon.MOD_ID)
public class Tachiaddon {
    public static final String MOD_ID = "tachiaddon";
    public static final Logger LOGGER = LogUtils.getLogger();

    public Tachiaddon() {
        IEventBus bus = FMLJavaModLoadingContext.get().getModEventBus();
        TachiItems.ITEMS.register(bus);
        AddonTabs.TABS.register(bus);
        bus.addListener((FMLCommonSetupEvent event) -> event.enqueueWork(() -> {
            LOGGER.info("[tachiaddon] creative tab registered: {}", AddonTabs.TACHI_TAB.getId());
            PerfectBlockBridge.install();
            TachiNetwork.register();
        }));
        LOGGER.info("[{}] tachi addon loaded", MOD_ID);
    }

    public static ResourceLocation rl(String path) {
        return new ResourceLocation(MOD_ID, path);
    }
}
