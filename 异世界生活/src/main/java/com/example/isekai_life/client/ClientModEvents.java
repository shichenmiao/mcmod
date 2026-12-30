package com.example.isekai_life.client;

import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.guild.quest.CommissionParchmentItem;
import com.example.isekai_life.client.render.BrewingCauldronRenderer;
import com.example.isekai_life.client.render.ThrownDaggerRenderer;
import com.example.isekai_life.registry.ModBlockEntities;
import com.example.isekai_life.registry.ModEntities;
import com.example.isekai_life.registry.ModItems;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterClientTooltipComponentFactoriesEvent;
import net.minecraftforge.client.event.RegisterColorHandlersEvent;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

/**
 * 客户端 MOD 总线事件（注册 HUD 图层 / 实体与方块实体渲染器 / 物品染色 / 技能编辑器过滤清单）。
 *
 * <p>HUD 挂在 {@code VanillaGuiOverlay.EXPERIENCE_BAR} 之上：经验条是原版最靠上的一条 HUD，
 * 在它上面意味着我们的条不会和经验等级数字打架。</p>
 */
@Mod.EventBusSubscriber(modid = IsekaiLife.MOD_ID, value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ClientModEvents {

    private ClientModEvents() {
    }

    /**
     * 客户端初始化：把「与职业树重叠的现成技能」注册到技能编辑器的隐藏清单里。
     *
     * <p>必须 {@code enqueueWork}：注册动作会触碰 Minecraft 客户端类，直接在主线程的
     * 模组加载阶段执行会撞上「窗体还没建好」。清单为空/没装「完美格挡组」时该方法自身会跳过。</p>
     */
    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            SkillEditorOverlapHider.register();
            // 委托羊皮纸模型覆写谓词：已盖章（ACTIVE）返回 1.0F，未盖章返回 0.0F。
            net.minecraft.client.renderer.item.ItemProperties.register(
                    ModItems.COMMISSION_PARCHMENT.get(),
                    net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("isekai_life", "stamped"),
                    (stack, level, entity, seed) -> CommissionParchmentItem.isStamped(stack) ? 1.0F : 0.0F);
        });
    }

    /**
     * HUD 图层注册。
     *
     * <p>两个图层都挂在 {@code EXPERIENCE_BAR} 之上、都在同一个 {@code height - 44} 行：
     * 血池（狂战士）与影点（刺客连击流）职业互斥，不会同时出现，所以叠在同一行不会互相遮挡。</p>
     *
     * <p>⚠ 注册名必须唯一：{@code registerAbove} 的第二个参数是图层 id，撞名会在
     * 客户端启动期抛「duplicate overlay id」，而不是静默覆盖。</p>
     */
    @SubscribeEvent
    public static void onRegisterOverlays(RegisterGuiOverlaysEvent event) {
        event.registerAbove(VanillaGuiOverlay.EXPERIENCE_BAR.id(), "berserker_pool", new BerserkerHud());
        event.registerAbove(VanillaGuiOverlay.EXPERIENCE_BAR.id(), "assassin_combo", new AssassinComboHud());
        // P2-1 剑士：盾势 / 剑势槽位（两条流派互斥，同一个图层内部二选一渲染）。
        event.registerAbove(VanillaGuiOverlay.EXPERIENCE_BAR.id(), "swordsman_hud", new SwordsmanHud());
    }

    /**
     * 成装魔药的颜色：只给第 0 层（液体）上色，玻璃瓶那层保持原样。
     *
     * <p>⚠ 坑：模型里两层的顺序必须是 layer0=液体、layer1=瓶身。反过来的话
     * 这里染的是瓶身，药水会变成一块纯色玻璃。</p>
     */
    @SubscribeEvent
    public static void onRegisterItemColors(RegisterColorHandlersEvent.Item event) {
        // 三种容器共用同一套「layer0 = 液体」染色（贴图结构与原版药水一致）
        event.register((stack, tintIndex) -> tintIndex == 0 ? PotionUtils.getColor(stack) : 0xFFFFFFFF,
                ModItems.BREWED_POTION.get(),
                ModItems.BREWED_SPLASH_POTION.get(),
                ModItems.BREWED_LINGERING_POTION.get());
    }

    /**
     * 渲染器注册。
     *
     * <p>⚠ 必须挂在 MOD 总线（{@code RegisterRenderers}）里，且只在这个类的 {@code Dist.CLIENT}
     * 限定下加载——专用服务端没有渲染类，混进去会 NoClassDefFoundError。</p>
     *
     * <ul>
     *   <li>飞刀：渲染「投掷时复制的那份匕首 ItemStack」，不需要自制模型/贴图；</li>
     *   <li>炼药锅水面：由 {@link BrewingCauldronRenderer} 每帧按 BE 里的药水色现画。
     *       不走 {@code BlockColors}——方块染色在区块烘焙时拿不到 BlockEntity（详见该类注释）。</li>
     * </ul>
     */
    @SubscribeEvent
    public static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ModEntities.THROWN_DAGGER.get(), ThrownDaggerRenderer::new);
        event.registerBlockEntityRenderer(ModBlockEntities.BREWING_CAULDRON.get(),
                BrewingCauldronRenderer::new);
    }

    /**
     * 技能树「适配武器」悬浮框的工厂注册（P0-3）。
     *
     * <p>原版 tooltip 管线只认 {@code TooltipComponent → ClientTooltipComponent} 的映射表：
     * 界面里把 {@link WeaponIconTooltipComponent.Data} 塞进
     * {@code graphics.renderTooltip(...)} 的 {@code Optional<TooltipComponent>} 之后，
     * 是靠这张表才找到 {@link WeaponIconTooltipComponent} 去画的。漏注册的表现是
     * 「图标行静默消失、只剩文字」，而且不报错——所以这条必须和界面一起进。</p>
     *
     * <p>⚠ 这是 MOD 总线事件（{@code IModBusEvent}），与 {@link #onClientSetup} 同一个 bus；
     * 不能挂到 FORGE 总线上，否则永远不触发。</p>
     */
    @SubscribeEvent
    public static void onRegisterTooltipComponents(RegisterClientTooltipComponentFactoriesEvent event) {
        event.register(WeaponIconTooltipComponent.Data.class, WeaponIconTooltipComponent::new);
    }
}
