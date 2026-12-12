package com.example.isekai_life.client;

import net.minecraft.client.Minecraft;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;

/**
 * 刺客影子形态的客户端表现判断。
 *
 * <h2>隐身时盔甲怎么处理：隐藏，而不是半透明</h2>
 * 半透明版本（把 {@code armorCutoutNoCull} 换成 {@code entityTranslucentCull} + 顶点染色）
 * 在开发环境能看到效果，但装进正式整合包后不生效——正式环境的方法名是 SRG，
 * {@code HumanoidArmorLayer} 的盔甲渲染方法在 official/SRG 两套映射下签名不一致，
 * 写死的注入点对不上，于是「显形」照旧（真机实测：下界合金甲仍然清楚可见）。
 * 所以改成最不容易出错的做法：<b>隐身期间直接不画盔甲层</b>。
 * 观感上「连甲一起消失」本来也更像隐身，而且没有半透明排序问题。
 *
 * <h2>判断口径</h2>
 * 只看「身上有隐身效果」：服务端在影子形态开着且没被锁定时会给这个效果，关掉时会移除。
 * 不再要求潜行——潜行和隐身已经解耦（隐身是鼠标侧键开关）。
 */
public final class AssassinRender {

    /** 上次确认隐身的时刻（游戏刻）。保留给以后做淡出用，目前隐藏是硬切。 */
    private static long lastActiveTick = Long.MIN_VALUE / 2;

    private AssassinRender() {
    }

    /** 当前是否处于隐身状态（客户端视角）。 */
    public static boolean isStealthActive() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null) {
            return false;
        }
        if (!minecraft.player.isInvisible()) {
            return false;
        }
        return minecraft.player.hasEffect(MobEffects.INVISIBILITY);
    }

    /** 被渲染的实体是不是「正在隐身的本地玩家」——是就跳过整层盔甲。 */
    public static boolean shouldHideArmor(Entity entity) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || entity != minecraft.player) {
            // 只处理自己：别的玩家/生物本来就不该被这里影响（他们的隐身由原版负责）
            return false;
        }
        boolean hidden = isStealthActive();
        if (hidden) {
            lastActiveTick = gameTime();
        }
        return hidden;
    }

    private static long gameTime() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.level == null ? 0L : minecraft.level.getGameTime();
    }
}
