package com.example.isekai_life.client;

import com.example.isekai_life.network.NetworkHandler;
import com.example.isekai_life.network.RequestBeastActionPacket;
import com.example.isekai_life.skill.BeastRules;
import com.example.isekai_life.skill.BeastStableState;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * 游侠的「契约兽兽栏」界面。
 *
 * <h2>布局</h2>
 * <pre>
 * ┌──────────────────────────┬────────────────────────────┐
 * │ 契约兽兽栏      3 / 4 格  │ 物种 / 等级 / 经验条 / 技能点 │
 * │ ▸ 灰狼      Lv.7          │ 通用技能 ×3                 │
 * │   Boss 魂兽 休眠 12s      │ 物种独有技能 ×1              │
 * │   空契约槽                │                            │
 * │ [出战/收起] [放生]        │                            │
 * └──────────────────────────┴────────────────────────────┘
 * </pre>
 *
 * <h2>为什么所有操作都只发包</h2>
 * <p>客户端不修改 {@link ClientBeastStableData} 里的缓存（它只有 {@code apply} 一个写入口，
 * 由同步包驱动）。按钮点击只发 {@link RequestBeastActionPacket}，等服务端回包后再刷新——
 * 这样「连点两次学技能」不会在客户端先扣点、再被服务端拒绝，出现点数瞬间跳变。
 * 代价是操作有一帧延迟，收益是两端永远同一份状态。</p>
 *
 * <p>⚠ 客户端用 {@code Entry#sleepRemaining(serverTick)} 算倒计时，不能用客户端自己的
 * tick：重连/暂停过的客户端时钟与服务端不同步，倒计时会显示成负数或直接跳过整个休眠。</p>
 */
public class BeastStableScreen extends Screen {

    private static final int PANEL_W = 424;
    private static final int PANEL_H = 238;
    private static final int LEFT_W = 196;
    private static final int ROW_H = 30;
    private static final int LIST_TOP = 28;

    private static final int COLOR_BG = 0xE6101018;
    private static final int COLOR_BORDER = 0xFF6A5ACD;
    private static final int COLOR_TEXT = 0xFFE8E8F0;
    private static final int COLOR_DIM = 0xFF9A9AB0;
    private static final int COLOR_ACCENT = 0xFFFFE58A;
    private static final int COLOR_SELECT = 0x50FFD86B;
    private static final int COLOR_SLEEP = 0xFF9C7BD8;
    private static final int COLOR_BAR_BG = 0xFF2A2A3A;
    private static final int COLOR_BAR_XP = 0xFF4CD964;
    private static final int COLOR_BAR_MAX = 0xFFB8860B;

    /** 通用技能按钮的顺序（物种独有技能固定占第 4 个）。 */
    private static final List<BeastRules.BeastSkill> UNIVERSAL_SKILLS = List.of(
            BeastRules.BeastSkill.ROBUST_BODY,
            BeastRules.BeastSkill.SWIFT_POUNCE,
            BeastRules.BeastSkill.LOYAL_GUARDIAN);

    private int left;
    private int top;
    private int selected;
    private String pendingRelease;
    private long confirmUntil;

    private Button actionButton;
    private Button releaseButton;
    private final Button[] skillButtons = new Button[4];
    /** 第 i 个技能按钮当前绑定哪个技能（物种按钮会随选中的兽变化）。 */
    private final BeastRules.BeastSkill[] buttonSkills = new BeastRules.BeastSkill[4];

    public BeastStableScreen() {
        super(Component.literal("契约兽兽栏"));
    }

    @Override
    protected void init() {
        super.init();
        this.left = Math.max(4, (this.width - PANEL_W) / 2);
        this.top = Math.max(4, (this.height - PANEL_H) / 2);

        // 打开界面主动拉一次全量状态：玩家可能刚上线 / 刚收服，本地缓存是空的
        send(RequestBeastActionPacket.Action.REQUEST_SYNC, -1, "");

        this.actionButton = this.addRenderableWidget(Button.builder(
                        Component.literal("出战"), b -> toggleSummon())
                .bounds(left + 10, top + PANEL_H - 30, 84, 20).build());

        this.releaseButton = this.addRenderableWidget(Button.builder(
                Component.literal("放生"), b -> confirmRelease())
                .bounds(left + 104, top + PANEL_H - 30, 80, 20).build());

        for (int i = 0; i < skillButtons.length; i++) {
            final int index = i;
            this.skillButtons[i] = this.addRenderableWidget(Button.builder(
                            Component.literal("-"), b -> learnSkill(index))
                    .bounds(left + LEFT_W + 22, top + 108 + i * 24, 180, 20).build());
        }

        this.addRenderableWidget(Button.builder(Component.literal("关闭"), b -> this.onClose())
                .bounds(left + PANEL_W - 56, top + 5, 46, 18).build());
    }

    // ------------------------------------------------------------------
    // 绘制
    // ------------------------------------------------------------------

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        BeastStableState state = ClientBeastStableData.state();
        if (state != null && this.selected >= state.size()) {
            pendingRelease = null;
            this.selected = Math.max(0, state.size() - 1);
        }

        this.renderBackground(graphics);
        drawPanel(graphics, state);
        drawList(graphics, state);
        drawDetail(graphics, state);
        refreshButtons(state);

        // 按钮最后画，保证压在自绘面板之上
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    private void drawPanel(GuiGraphics graphics, BeastStableState state) {
        graphics.fill(left, top, left + PANEL_W, top + PANEL_H, COLOR_BG);
        graphics.fill(left, top, left + PANEL_W, top + 1, COLOR_BORDER);
        graphics.fill(left, top + PANEL_H - 1, left + PANEL_W, top + PANEL_H, COLOR_BORDER);
        graphics.fill(left, top, left + 1, top + PANEL_H, COLOR_BORDER);
        graphics.fill(left + PANEL_W - 1, top, left + PANEL_W, top + PANEL_H, COLOR_BORDER);
        // 左右分栏线
        graphics.fill(left + LEFT_W, top + 4, left + LEFT_W + 1, top + PANEL_H - 4, 0x40FFFFFF);

        int used = state == null ? 0 : state.usedSlots();
        int cap = state == null ? BeastRules.DEFAULT_CAPACITY : state.capacity();
        graphics.drawString(this.font, "契约兽兽栏", left + 10, top + 8, COLOR_ACCENT, false);
        graphics.drawString(this.font, used + " / " + cap + " 格", left + 92, top + 8, COLOR_DIM, false);
    }

    private void drawList(GuiGraphics graphics, BeastStableState state) {
        int x = left + 8;
        int width = LEFT_W - 16;
        int cap = state == null ? BeastRules.DEFAULT_CAPACITY : state.capacity();
        int count = state == null ? 0 : state.size();
        long serverTick = ClientBeastStableData.serverTick();

        for (int i = 0; i < cap; i++) {
            int y = top + LIST_TOP + i * ROW_H;
            boolean isSelected = i == this.selected;
            graphics.fill(x, y, x + width, y + ROW_H - 2, isSelected ? COLOR_SELECT : 0x30FFFFFF);

            BeastStableState.BeastEntry entry = i < count ? state.getEntry(i) : null;
            if (entry == null) {
                graphics.drawString(this.font, "空契约槽", x + 8, y + 9, COLOR_DIM, false);
                continue;
            }

            boolean active = state.activeSlot() == i;
            String name = entry.displayName();
            String shown = this.font.plainSubstrByWidth(name, width - 78);
            graphics.drawString(this.font, (active ? "▶ " : "") + shown,
                    x + 6, y + 4, active ? COLOR_ACCENT : COLOR_TEXT, false);

            String meta = "Lv." + entry.level() + (entry.isBossSoul() ? "  魂兽" : "");
            graphics.drawString(this.font, meta, x + 6, y + 16, COLOR_DIM, false);

            long sleep = entry.sleepRemaining(serverTick);
            if (sleep > 0) {
                // 20 tick = 1 秒；向上取整，避免「剩 0.4 秒」显示成 0s
                graphics.drawString(this.font, "休眠 " + ((sleep + 19) / 20) + "s",
                        x + width - 52, y + 16, COLOR_SLEEP, false);
            } else if (entry.rank(BeastRules.BeastSkill.LOYAL_GUARDIAN.id()) > 0) {
                graphics.drawString(this.font, "护主", x + width - 30, y + 16, 0xFF7BD89C, false);
            }
        }
    }

    private void drawDetail(GuiGraphics graphics, BeastStableState state) {
        int x = left + LEFT_W + 14;
        int y = top + 26;
        BeastStableState.BeastEntry entry = selectedEntry(state);
        if (entry == null) {
            graphics.drawString(this.font, "在左侧选择一只契约兽", x, y + 6, COLOR_DIM, false);
            graphics.drawString(this.font, "收服：手持灵魂契约对准目标右键", x, y + 24, COLOR_DIM, false);
            return;
        }

        long serverTick = ClientBeastStableData.serverTick();
        graphics.drawString(this.font, "物种：" + entry.entityType(), x, y, COLOR_TEXT, false);
        graphics.drawString(this.font, "等级：Lv." + entry.level()
                + "    技能点：" + entry.skillPoints(), x, y + 12, COLOR_TEXT, false);

        int need = BeastRules.nextLevelXp(entry.level());
        int barY = y + 28;
        int barW = 188;
        graphics.fill(x, barY, x + barW, barY + 6, COLOR_BAR_BG);
        if (need > 0) {
            int filled = (int) (barW * Math.min(1.0D, entry.xp() / (double) need));
            if (filled > 0) {
                graphics.fill(x, barY, x + filled, barY + 6, COLOR_BAR_XP);
            }
            graphics.drawString(this.font, "经验 " + entry.xp() + " / " + need, x, barY + 9, COLOR_DIM, false);
        } else {
            graphics.fill(x, barY, x + barW, barY + 6, COLOR_BAR_MAX);
            graphics.drawString(this.font, "经验 MAX（已达 20 级上限）", x, barY + 9, COLOR_DIM, false);
        }

        long sleep = entry.sleepRemaining(serverTick);
        String stateLine = sleep > 0
                ? "灵魂休眠：" + ((sleep + 19) / 20) + " 秒后可行"
                : (state.activeSlot() >= 0 && state.getActiveEntry() == entry ? "状态：出战中" : "状态：待命");
        graphics.drawString(this.font, stateLine, x, y + 50, sleep > 0 ? COLOR_SLEEP : COLOR_DIM, false);

        graphics.drawString(this.font, "技能（点击学习）", x, y + 66, COLOR_ACCENT, false);
        graphics.drawString(this.font, "通用", x, y + 80, COLOR_DIM, false);
    }

    // ------------------------------------------------------------------
    // 按钮状态
    // ------------------------------------------------------------------

    private void confirmRelease() {
        var entry = selectedEntry(ClientBeastStableData.state());
        if (entry == null) return;
        String id = entry.uuid().toString();
        long now = net.minecraft.Util.getMillis();
        if (id.equals(pendingRelease) && now < confirmUntil) {
            pendingRelease = null;
            send(RequestBeastActionPacket.Action.RELEASE, selected, id);
        } else {
            pendingRelease = id;
            confirmUntil = now + 3000L;
        }
    }

    private void refreshButtons(BeastStableState state) {
        BeastStableState.BeastEntry entry = selectedEntry(state);
        boolean hasEntry = entry != null;
        long serverTick = ClientBeastStableData.serverTick();

        if (this.actionButton != null) {
            this.actionButton.active = hasEntry;
            if (hasEntry) {
                boolean active = state.activeSlot() == this.selected;
                this.actionButton.setMessage(Component.literal(active ? "收起" : "出战"));
                if (!active && entry.sleepRemaining(serverTick) > 0) {
                    // 休眠中的兽不能出战：按钮置灰，点了也只会等服务端拒绝
                    this.actionButton.active = false;
                }
            }
        }
        if (this.releaseButton != null) {
            this.releaseButton.active = hasEntry;
            if (!hasEntry || !entry.uuid().toString().equals(pendingRelease)
                    || net.minecraft.Util.getMillis() >= confirmUntil) pendingRelease = null;
            this.releaseButton.setMessage(pendingRelease == null ? Component.literal("放生")
                    : Component.literal("确认放生?").withStyle(net.minecraft.ChatFormatting.RED));
        }

        this.buttonSkills[0] = BeastRules.BeastSkill.ROBUST_BODY;
        this.buttonSkills[1] = BeastRules.BeastSkill.SWIFT_POUNCE;
        this.buttonSkills[2] = BeastRules.BeastSkill.LOYAL_GUARDIAN;
        this.buttonSkills[3] = entry == null ? null
                : BeastRules.speciesSkillFor(entry.entityType(), entry.isBossSoul());

        for (int i = 0; i < skillButtons.length; i++) {
            Button button = skillButtons[i];
            if (button == null) {
                continue;
            }
            BeastRules.BeastSkill skill = this.buttonSkills[i];
            if (skill == null) {
                button.setMessage(Component.literal("—"));
                button.active = false;
                continue;
            }
            int rank = entry == null ? 0 : entry.rank(skill.id());
            button.setMessage(Component.literal(skill.displayName() + "   " + rank + "/" + skill.maxRank()));
            button.active = entry != null && BeastRules.canLearnSkill(skill, entry.entityType(),
                    entry.isBossSoul(), rank, entry.skillPoints());
        }
    }

    // ------------------------------------------------------------------
    // 操作
    // ------------------------------------------------------------------

    private void toggleSummon() {
        BeastStableState state = ClientBeastStableData.state();
        if (selectedEntry(state) == null) {
            return;
        }
        if (state.activeSlot() == this.selected) {
            send(RequestBeastActionPacket.Action.RECALL, this.selected, "");
        } else {
            send(RequestBeastActionPacket.Action.SUMMON, this.selected, "");
        }
    }

    private void learnSkill(int buttonIndex) {
        if (buttonIndex < 0 || buttonIndex >= this.buttonSkills.length) {
            return;
        }
        BeastRules.BeastSkill skill = this.buttonSkills[buttonIndex];
        if (skill == null) {
            return;
        }
        send(RequestBeastActionPacket.Action.LEARN_SKILL, this.selected, skill.id());
    }

    private void send(RequestBeastActionPacket.Action action, int slot, String skillId) {
        NetworkHandler.sendToServer(new RequestBeastActionPacket(action, slot, skillId));
    }

    private BeastStableState.BeastEntry selectedEntry(BeastStableState state) {
        if (state == null || !state.isValidSlot(this.selected)) {
            return null;
        }
        return state.getEntry(this.selected);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            BeastStableState state = ClientBeastStableData.state();
            int count = state == null ? 0 : state.size();
            for (int i = 0; i < count; i++) {
                int y = top + LIST_TOP + i * ROW_H;
                if (mouseX >= left + 8 && mouseX <= left + 8 + LEFT_W - 16
                        && mouseY >= y && mouseY < y + ROW_H - 2) {
                    if (selected != i) pendingRelease = null;
                    this.selected = i;
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
