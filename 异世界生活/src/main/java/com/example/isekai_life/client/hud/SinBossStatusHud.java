package com.example.isekai_life.client.hud;

import com.example.isekai_life.entity.boss.AbstractSinBossEntity;
import com.example.isekai_life.entity.boss.WrathBlacksmithBossEntity;
import com.example.isekai_life.network.boss.SyncBossStateMachinePacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 大罪 Boss 架势条 HUD：显示在原生 Boss 血条正下方（约 y=26）。
 *
 * <h2>布局</h2>
 * <ul>
 *   <li>居中 182×5 的架势条：深色半透明边框 {@code 0xAA141016} + 暗色底槽；</li>
 *   <li>正常状态填充暖金/琥珀色 {@code 0xFFE8A838}；失衡（{@code STAGGERED} 或架势 &lt;= 0）
 *       整条闪烁猩红，并在条下方居中显示 {@code 失衡！伤害+35%}；</li>
 *   <li>左侧小字：阶段 &gt;= 2 显示 {@code P2/P3...}，否则显示 {@code 架势}；</li>
 *   <li>右侧：暴怒黑匠 Boss 且炉心层数 &gt; 0 时显示橙红色 {@code 炉心 ×N}；</li>
 *   <li>条内底部 1px 细线显示 {@code specialProgress} 特殊进度（非失衡时）。</li>
 * </ul>
 *
 * <h2>数据流</h2>
 * 静态块把 {@link #onStateSync} 挂到 {@link SyncBossStateMachinePacket}；按 bossEntityId
 * 缓存阶段/状态机/动作/架势/特殊进度/视觉变体/更新时间。每帧只查找玩家 48 格内存活且最近的
 * {@link AbstractSinBossEntity}（按实体 ID 取缓存，不每帧新建对象）；切换 {@link ClientLevel}
 * 时清空缓存，避免跨世界残留。
 */
public class SinBossStatusHud implements IGuiOverlay {

    private static final double SEARCH_RANGE = 48.0D;
    private static final double SEARCH_RANGE_SQ = SEARCH_RANGE * SEARCH_RANGE;

    private static final int BAR_WIDTH = 182;
    private static final int BAR_HEIGHT = 5;
    private static final int BAR_Y = 26;

    /** 深色半透明边框背景。 */
    private static final int BAR_BORDER_COLOR = 0xAA141016;
    /** 条内暗色底槽。 */
    private static final int BAR_TRACK_COLOR = 0xCC201A24;
    /** 正常架势填充：暖金/琥珀色。 */
    private static final int POSTURE_NORMAL_COLOR = 0xFFE8A838;
    /** 填充条顶部 1px 高光。 */
    private static final int POSTURE_TOP_HIGHLIGHT = 0x55FFE6A0;
    /** 填充条底部 1px 阴影。 */
    private static final int POSTURE_BOTTOM_SHADOW = 0x44000000;
    /** 左侧小字颜色。 */
    private static final int LABEL_COLOR = 0xFFE8D8B0;
    /** 右侧炉心层数颜色（橙红）。 */
    private static final int HEAT_COLOR = 0xFFFF6A3D;
    /** 失衡文字基础颜色（猩红，随闪烁脉动）。 */
    private static final int STAGGER_TEXT_R = 230;
    private static final int STAGGER_TEXT_G = 70;
    private static final int STAGGER_TEXT_B = 55;

    private static final String POSTURE_LABEL = "架势";
    private static final String STAGGER_TEXT = "失衡！伤害+35%";
    private static final String[] PHASE_LABELS = {"P0", "P1", "P2", "P3", "P4", "P5", "P6", "P7", "P8", "P9"};
    private static final String[] HEAT_LABELS = new String[16];

    /** 猩红闪烁周期（毫秒）。 */
    private static final long FLASH_PERIOD_MS = 520L;

    private static final String STAGGERED_STATE_NAME = "STAGGERED";

    /** bossEntityId → 最近一次同步包内容。 */
    private static final Map<Integer, BossHudState> STATES = new ConcurrentHashMap<>();

    /** 当前追踪的客户端世界；切换时清空缓存。 */
    private static volatile ClientLevel trackedLevel;

    static {
        for (int i = 0; i < HEAT_LABELS.length; i++) {
            HEAT_LABELS[i] = i == 0 ? "" : "炉心 ×" + i;
        }
        // 静态注册：HUD 在 onRegisterOverlays 被实例化时即完成绑定
        SyncBossStateMachinePacket.setClientHandler(SinBossStatusHud::onStateSync);
    }

    /**
     * 收到服务端 Boss 状态同步：覆盖对应实体缓存（仅在网络包到达时分配一次状态对象）。
     */
    static void onStateSync(SyncBossStateMachinePacket packet) {
        if (packet == null) {
            return;
        }
        String stateName = packet.stateName() == null ? "" : packet.stateName();
        String actionId = packet.actionId() == null ? "" : packet.actionId();
        STATES.put(packet.bossEntityId(), new BossHudState(
                packet.phase(),
                stateName,
                actionId,
                packet.posture(),
                packet.specialProgress(),
                packet.visualVariant(),
                System.currentTimeMillis()));
    }

    @Override
    public void render(ForgeGui gui, GuiGraphics graphics, float partialTick, int screenWidth, int screenHeight) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level != trackedLevel) {
            trackedLevel = level;
            STATES.clear();
        }
        if (level == null || minecraft.player == null || minecraft.options.hideGui) {
            return;
        }

        AbstractSinBossEntity boss = findNearestBoss(level, minecraft.player);
        if (boss == null) {
            return;
        }

        BossHudState cached = STATES.get(boss.getId());
        // 架势值优先取实体同步数据；缓存仅在实体尚未同步到有效值时兜底
        float posture = boss.getPosture();
        if (cached != null && (!Float.isFinite(posture) || posture < 0.0F)) {
            posture = cached.posture();
        }
        posture = Mth.clamp(posture, 0.0F, AbstractSinBossEntity.MAX_POSTURE);
        int phase = cached != null ? cached.phase() : boss.getPhase();
        float specialProgress = Mth.clamp(
                cached != null ? cached.specialProgress() : boss.getSpecialProgress(), 0.0F, 1.0F);

        boolean staggered = posture <= 0.0F
                || (cached != null && STAGGERED_STATE_NAME.equals(cached.stateName()));

        float flash = 0.5F + 0.5F * Mth.sin(
                (System.currentTimeMillis() % FLASH_PERIOD_MS) / (float) FLASH_PERIOD_MS
                        * (float) (Math.PI * 2.0D));

        int x = (screenWidth - BAR_WIDTH) / 2;
        int y = BAR_Y;

        // 深色半透明边框背景 + 条内暗色底槽
        graphics.fill(x - 1, y - 1, x + BAR_WIDTH + 1, y + BAR_HEIGHT + 1, BAR_BORDER_COLOR);
        graphics.fill(x, y, x + BAR_WIDTH, y + BAR_HEIGHT, BAR_TRACK_COLOR);

        int filled;
        int fillColor;
        if (staggered) {
            // 失衡：整条闪烁猩红（暗红 ↔ 亮猩红平滑脉动）
            filled = BAR_WIDTH;
            int red = 170 + (int) (85 * flash);
            int green = 24 + (int) (34 * flash);
            int blue = 18 + (int) (20 * flash);
            fillColor = 0xFF000000 | (red << 16) | (green << 8) | blue;
        } else {
            filled = Math.round(BAR_WIDTH * posture / AbstractSinBossEntity.MAX_POSTURE);
            fillColor = POSTURE_NORMAL_COLOR;
        }
        filled = Mth.clamp(filled, 0, BAR_WIDTH);

        if (filled > 0) {
            graphics.fill(x, y, x + filled, y + BAR_HEIGHT, fillColor);
            // 顶部 1px 高光 + 底部 1px 阴影，给 5px 条带一点立体层次
            graphics.fill(x, y, x + filled, y + 1, staggered ? 0x44FFFFFF : POSTURE_TOP_HIGHLIGHT);
            graphics.fill(x, y + BAR_HEIGHT - 1, x + filled, y + BAR_HEIGHT, POSTURE_BOTTOM_SHADOW);
        }

        // 特殊进度：条内底部 1px 微光细线（非失衡且进度 > 0 时）
        if (!staggered && specialProgress > 0.0F) {
            int specialWidth = Math.round((BAR_WIDTH - 2) * specialProgress);
            if (specialWidth > 0) {
                graphics.fill(x + 1, y + BAR_HEIGHT - 1, x + 1 + specialWidth, y + BAR_HEIGHT, 0xCCFFE7A8);
            }
        }

        Font font = minecraft.font;
        // 左侧小字：阶段 >= 2 显示 P2/P3…，否则显示「架势」
        String leftLabel = phaseLabel(phase);
        int leftX = Math.max(2, x - 4 - font.width(leftLabel));
        graphics.drawString(font, leftLabel, leftX, y - 2,
                staggered ? 0xFFFF9A8A : LABEL_COLOR, true);

        // 右侧：暴怒黑匠的炉心层数
        if (boss instanceof WrathBlacksmithBossEntity wrath) {
            int stacks = wrath.getHeatStacks();
            if (stacks > 0) {
                String heatText = heatLabel(stacks);
                int rightX = x + BAR_WIDTH + 4;
                int maxRightX = screenWidth - font.width(heatText) - 2;
                if (rightX > maxRightX) {
                    rightX = Math.max(2, maxRightX);
                }
                graphics.drawString(font, heatText, rightX, y - 2, HEAT_COLOR, true);
            }
        }

        // 失衡提示：条下方居中，颜色同步闪烁
        if (staggered) {
            int textRed = 230 + (int) (25 * flash);
            int textGreen = STAGGER_TEXT_G + (int) (60 * flash);
            int textBlue = STAGGER_TEXT_B + (int) (45 * flash);
            int textColor = 0xFF000000 | (textRed << 16) | (textGreen << 8) | textBlue;
            int textWidth = font.width(STAGGER_TEXT);
            int textX = (screenWidth - textWidth) / 2;
            int textY = y + BAR_HEIGHT + 4;
            graphics.drawString(font, STAGGER_TEXT, textX, textY, textColor, true);
        }
    }

    /** 查找 48 格内存活且最近的 Boss（无则返回 null）。 */
    private static AbstractSinBossEntity findNearestBoss(ClientLevel level, LocalPlayer player) {
        AABB searchBox = player.getBoundingBox().inflate(SEARCH_RANGE);
        List<AbstractSinBossEntity> candidates = level.getEntitiesOfClass(AbstractSinBossEntity.class, searchBox);
        AbstractSinBossEntity nearest = null;
        double nearestDistSq = Double.MAX_VALUE;
        for (int i = 0, size = candidates.size(); i < size; i++) {
            AbstractSinBossEntity candidate = candidates.get(i);
            if (candidate == null || !candidate.isAlive()) {
                continue;
            }
            double distSq = candidate.distanceToSqr(player);
            if (distSq <= SEARCH_RANGE_SQ && distSq < nearestDistSq) {
                nearestDistSq = distSq;
                nearest = candidate;
            }
        }
        return nearest;
    }

    private static String phaseLabel(int phase) {
        if (phase < 2) {
            return POSTURE_LABEL;
        }
        if (phase < PHASE_LABELS.length) {
            return PHASE_LABELS[phase];
        }
        return "P" + phase;
    }

    private static String heatLabel(int stacks) {
        if (stacks > 0 && stacks < HEAT_LABELS.length) {
            return HEAT_LABELS[stacks];
        }
        return stacks <= 0 ? "" : "炉心 ×" + stacks;
    }

    /** 单个 Boss 的状态缓存（仅在收到同步包时创建，HUD 渲染阶段只读）。 */
    private record BossHudState(int phase, String stateName, String actionId, float posture,
                                float specialProgress, int visualVariant, long lastUpdateMs) {
    }
}
