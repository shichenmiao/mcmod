package com.example.isekai_life.client;

import com.example.isekai_life.client.gui.GuildUiTheme;
import com.example.isekai_life.network.NetworkHandler;
import com.example.isekai_life.network.RequestBeastActionPacket;
import com.example.isekai_life.skill.BeastRules;
import com.example.isekai_life.skill.BeastStableState;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * 游侠的「契约兽兽栏」界面（统一接入 {@link GuildUiTheme} 视觉体系）。
 *
 * <h2>布局（420 × 232，427×240 的 GUI 空间下居中留边）</h2>
 * <pre>
 * ┌────────────────────────────────────────────────────────────┐
 * │ 契约兽兽栏                       [used / cap 格] [关闭]     │
 * ├──────────────────────┬─────────────────────────────────────┤
 * │ ▸ 名字      [出战中] │ 物种：狼            [Boss 魂兽 · 占 2 格]│
 * │   Lv.7 狼  [护主]    │ Lv.7 待命          可用技能点：3     │
 * │   ...                │ [经验条] 经验 12 / 100               │
 * │   空契约槽（提示）   │ ┌ 生命 x1.20      攻击 x1.36 ┐       │
 * │   ...                │ └ 移速 x1.00      扑咬 x3.00 ┘       │
 * │                      │ 通用技能 ──────────                  │
 * │                      │ [健壮体魄 0/5]                       │
 * │                      │ [迅捷突袭 0/5]                       │
 * │                      │ [忠犬护主 0/1]                       │
 * │ [出战/收起] [放生]   │ 物种独有技 ────────                  │
 * │                      │ [群狼嚎叫 0/3]                       │
 * └──────────────────────┴─────────────────────────────────────┘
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

    private static final int PANEL_W = 420;
    private static final int PANEL_H = 232;
    private static final int LEFT_W = 180;
    private static final int ROW_H = 27;
    private static final int LIST_TOP = 31;

    /** 右栏相对面板左缘的起点与可用宽度。 */
    private static final int RIGHT_X = LEFT_W + 12;
    private static final int RIGHT_W = PANEL_W - RIGHT_X - 10;

    /** 通用技能三颗按钮与物种按钮的纵坐标（均相对面板顶边）。 */
    private static final int SKILL_Y = 129;
    private static final int SKILL_STEP = 20;
    private static final int SKILL_H = 18;
    private static final int SPECIES_SKILL_Y = 204;

    private static final int BOTTOM_Y = PANEL_H - 28;
    private static final int TITLE_Y = 5;

    private static final int COLOR_EMPTY = 0xff7f8fa2;
    private static final int COLOR_SLEEP = 0xffb7a4f5;
    private static final int COLOR_GUARDIAN_BG = 0x66205846;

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

    private GuildUiTheme.GoldButton actionButton;
    private GuildUiTheme.GoldButton releaseButton;
    private GuildUiTheme.GoldButton closeButton;
    private final GuildUiTheme.GoldButton[] skillButtons = new GuildUiTheme.GoldButton[4];
    /** 第 i 个技能按钮当前绑定哪个技能（物种按钮会随选中的兽变化）。 */
    private final BeastRules.BeastSkill[] buttonSkills = new BeastRules.BeastSkill[4];
    /** 与技能按钮一一对应的悬停说明，由 refreshButtons 按当前等级重建。 */
    private final String[] skillTooltips = new String[4];

    public BeastStableScreen() {
        super(Component.literal("契约兽兽栏"));
    }

    @Override
    protected void init() {
        super.init();
        // 427x240 的 GUI 空间：left=(427-420)/2=3、top=(240-232)/2=4；
        // frame 的投影会外扩 2px/3px，这样四周仍然完整落在屏幕内。
        this.left = Math.max(3, (this.width - PANEL_W) / 2);
        this.top = Math.max(3, (this.height - PANEL_H) / 2);

        // 打开界面主动拉一次全量状态：玩家可能刚上线 / 刚收服，本地缓存是空的
        send(RequestBeastActionPacket.Action.REQUEST_SYNC, -1, "");

        int bottomY = top + BOTTOM_Y;
        this.actionButton = this.addRenderableWidget(new GuildUiTheme.GoldButton(
                left + 10, bottomY, 86, 18, Component.literal("出战"),
                GuildUiTheme.Style.PRIMARY, this::toggleSummon));

        this.releaseButton = this.addRenderableWidget(new GuildUiTheme.GoldButton(
                left + 100, bottomY, 70, 18, Component.literal("放生"),
                GuildUiTheme.Style.NORMAL, this::confirmRelease));

        for (int i = 0; i < skillButtons.length; i++) {
            final int index = i;
            int y = top + (i < UNIVERSAL_SKILLS.size() ? SKILL_Y + i * SKILL_STEP : SPECIES_SKILL_Y);
            skillButtons[i] = this.addRenderableWidget(new GuildUiTheme.GoldButton(
                    left + RIGHT_X, y, RIGHT_W, SKILL_H, Component.literal("—"),
                    GuildUiTheme.Style.NORMAL, () -> learnSkill(index)));
            skillButtons[i].active = false;
            skillButtons[i].visible = false;
            skillTooltips[i] = null;
        }

        this.closeButton = this.addRenderableWidget(new GuildUiTheme.GoldButton(
                left + PANEL_W - 60, top + TITLE_Y, 50, 18, Component.literal("关闭"),
                GuildUiTheme.Style.NORMAL, this::onClose));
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
        // 说明文字放到全部控件之后绘制，避免被后画的按钮（如相邻技能按钮）遮住
        renderTooltips(graphics, mouseX, mouseY);
    }

    private void drawPanel(GuiGraphics graphics, BeastStableState state) {
        GuildUiTheme.frame(graphics, left, top, PANEL_W, PANEL_H);

        // 标题与容量徽章；右侧留给关闭按钮
        graphics.drawString(this.font, "契约兽兽栏", left + 12, top + 9, GuildUiTheme.GOLD, false);
        GuildUiTheme.divider(graphics, left + 10, top + 26, PANEL_W - 20);

        int used = state == null ? 0 : state.usedSlots();
        int cap = state == null ? BeastRules.DEFAULT_CAPACITY : state.capacity();
        String badge = used + " / " + cap + " 格";
        int badgeW = Math.max(56, this.font.width(badge) + 16);
        int closeX = left + PANEL_W - 60;
        GuildUiTheme.chip(graphics, closeX - 8 - badgeW, top + TITLE_Y, badgeW, badge,
                GuildUiTheme.GOLD, false);

        // 左右分栏：暗金底线 + 中段亮金
        int divX = left + LEFT_W;
        graphics.fill(divX, top + 31, divX + 1, top + PANEL_H - 10, GuildUiTheme.EDGE);
        graphics.fill(divX, top + 84, divX + 1, top + 148, GuildUiTheme.GOLD);
    }

    private void drawList(GuiGraphics graphics, BeastStableState state) {
        int x = left + 10;
        int width = LEFT_W - 20;
        int cap = state == null ? BeastRules.DEFAULT_CAPACITY : state.capacity();
        int count = state == null ? 0 : state.size();
        long serverTick = ClientBeastStableData.serverTick();

        for (int i = 0; i < cap; i++) {
            int y = top + LIST_TOP + i * ROW_H;
            BeastStableState.BeastEntry entry = state != null && i < count ? state.getEntry(i) : null;
            boolean isSelected = entry != null && i == this.selected;
            GuildUiTheme.slot(graphics, x, y, width, ROW_H - 2, isSelected);

            if (entry == null) {
                GuildUiTheme.line(graphics, "空契约槽（按右键或灵魂契约收服）",
                        x + 6, y + 8, width - 12, COLOR_EMPTY);
                continue;
            }

            boolean active = state.activeSlot() == i;
            boolean boss = entry.isBossSoul();
            long sleep = entry.sleepRemaining(serverTick);

            // 右上角只放一个优先级最高的状态角标，避免挤占名字
            String badge = null;
            int badgeColor = GuildUiTheme.GOLD;
            if (sleep > 0) {
                // 20 tick = 1 秒；向上取整，避免「剩 0.4 秒」显示成 0s
                badge = "休眠 " + ((sleep + 19) / 20) + "s";
                badgeColor = COLOR_SLEEP;
            } else if (active) {
                badge = "出战中";
            } else if (boss) {
                badge = "Boss魂兽";
            }
            int badgeW = badge == null ? 0 : this.font.width(badge);
            String prefix = active ? "▶ " : "";
            int nameMax = Math.max(1,
                    width - 12 - (badgeW > 0 ? badgeW + 8 : 0) - this.font.width(prefix));
            String name = this.font.plainSubstrByWidth(entry.displayName(), nameMax);
            graphics.drawString(this.font, prefix + name, x + 6, y + 3,
                    active ? GuildUiTheme.GOLD : GuildUiTheme.PAPER, false);
            if (badge != null) {
                graphics.drawString(this.font, badge, x + width - 6 - badgeW, y + 3, badgeColor, false);
            }

            // 第二行：等级 + 中文物种名 + 绿色「护主」徽章
            int line2Y = y + 14;
            String lv = "Lv." + entry.level();
            graphics.drawString(this.font, lv, x + 6, line2Y, GuildUiTheme.GOLD, false);
            boolean guardian = entry.rank(BeastRules.BeastSkill.LOYAL_GUARDIAN.id()) > 0;
            int guardianW = guardian ? this.font.width("护主") : 0;
            int guardianX = x + width - 6 - guardianW;
            int speciesX = x + 6 + this.font.width(lv) + 4;
            int speciesMax = (guardian ? guardianX - 5 : x + width - 6) - speciesX;
            GuildUiTheme.line(graphics, speciesName(entry), speciesX, line2Y, speciesMax, GuildUiTheme.MUTED);
            if (guardian) {
                graphics.fill(guardianX - 3, line2Y - 1, guardianX + guardianW + 3, line2Y + 9, COLOR_GUARDIAN_BG);
                graphics.drawString(this.font, "护主", guardianX, line2Y, GuildUiTheme.GREEN, false);
            }
        }
    }

    private void drawDetail(GuiGraphics graphics, BeastStableState state) {
        int x = left + RIGHT_X;
        BeastStableState.BeastEntry entry = selectedEntry(state);
        if (entry == null) {
            drawEmptyGuide(graphics, state);
            return;
        }

        long serverTick = ClientBeastStableData.serverTick();
        boolean boss = entry.isBossSoul();

        // 物种：本地化中文名；Boss 魂兽在右上角追加金色标签
        int speciesMax = RIGHT_W;
        if (boss) {
            String tag = "Boss 魂兽 · 占 " + BeastRules.BOSS_SOUL_SLOT_COST + " 格";
            int tagW = this.font.width(tag) + 14;
            int tagX = x + RIGHT_W - tagW;
            GuildUiTheme.chip(graphics, tagX, top + 28, tagW, tag, GuildUiTheme.GOLD, false);
            speciesMax = tagX - 6 - x;
        }
        GuildUiTheme.line(graphics, "物种：" + speciesName(entry), x, top + 32, speciesMax, GuildUiTheme.PAPER);

        // 等级 / 状态 / 可用技能点
        String lv = "Lv." + entry.level();
        graphics.drawString(this.font, lv, x, top + 48, GuildUiTheme.GOLD, false);
        long sleep = entry.sleepRemaining(serverTick);
        boolean active = state.activeSlot() == this.selected;
        String status = sleep > 0
                ? "灵魂休眠 " + ((sleep + 19) / 20) + "s"
                : (active ? "出战中" : "待命");
        int statusColor = sleep > 0 ? COLOR_SLEEP : (active ? GuildUiTheme.GOLD : GuildUiTheme.MUTED);
        String pointsText = "可用技能点：" + entry.skillPoints();
        int pointsX = x + RIGHT_W - this.font.width(pointsText);
        int statusX = x + this.font.width(lv) + 8;
        int statusMax = pointsX - 6 - statusX;
        if (statusMax > 8) {
            GuildUiTheme.line(graphics, status, statusX, top + 48, statusMax, statusColor);
        }
        graphics.drawString(this.font, pointsText, pointsX, top + 48,
                entry.skillPoints() > 0 ? GuildUiTheme.GREEN : GuildUiTheme.MUTED, false);

        // 经验条：满级时显示 MAX 与等级上限
        int need = BeastRules.nextLevelXp(entry.level());
        int percent;
        String xpLine;
        if (need > 0) {
            double ratio = Math.max(0.0D, Math.min(1.0D, entry.xp() / (double) need));
            percent = (int) Math.round(ratio * 100.0D);
            xpLine = "经验 " + entry.xp() + " / " + need;
        } else {
            percent = 100;
            xpLine = "经验 MAX · 已达 " + BeastRules.MAX_LEVEL + " 级上限";
        }
        GuildUiTheme.meter(graphics, x, top + 59, RIGHT_W, percent, false);
        graphics.drawString(this.font, xpLine, x, top + 70, GuildUiTheme.MUTED, false);

        // 实战倍率卡片（等级 + 当前已学技能实时计算）
        int cardY = top + 82;
        GuildUiTheme.card(graphics, x, cardY, RIGHT_W, 30, GuildUiTheme.EDGE, 0xff152538, 0xff0a1424);
        int col1 = x + 8;
        int col2 = x + RIGHT_W / 2 + 2;
        int robustRank = entry.rank(BeastRules.BeastSkill.ROBUST_BODY.id());
        int swiftRank = entry.rank(BeastRules.BeastSkill.SWIFT_POUNCE.id());
        drawStat(graphics, col1, cardY + 5, "生命", BeastRules.healthMultiplier(entry.level(), robustRank));
        drawStat(graphics, col2, cardY + 5, "攻击", BeastRules.attackMultiplier(entry.level()));
        drawStat(graphics, col1, cardY + 16, "移速", BeastRules.speedMultiplier(entry.level(), swiftRank));
        drawStat(graphics, col2, cardY + 16, "扑咬", BeastRules.dashDamageMultiplier(swiftRank));

        // 技能分区标题；四个 GoldButton 由 super.render 绘制
        GuildUiTheme.sectionTitle(graphics, x, top + 116, RIGHT_W, "通用技能");
        GuildUiTheme.sectionTitle(graphics, x, top + 192, RIGHT_W, "物种独有技");
    }

    /** 未选中 / 空兽栏时的收服指引卡片。 */
    private void drawEmptyGuide(GuiGraphics graphics, BeastStableState state) {
        int x = left + RIGHT_X;
        int y = top + 31;
        int w = RIGHT_W;
        int h = 112;
        GuildUiTheme.card(graphics, x, y, w, h, GuildUiTheme.EDGE, 0xff152538, 0xff0a1424);
        GuildUiTheme.sectionTitle(graphics, x + 8, y + 7, w - 16, "契约兽收服指引");

        int tx = x + 10;
        int tw = w - 20;
        GuildUiTheme.line(graphics, "① 右键自己已驯服的宠物 → 直接收编", tx, y + 24, tw, GuildUiTheme.PAPER);
        GuildUiTheme.line(graphics, "② 手持「灵魂契约」右键收服", tx, y + 37, tw, GuildUiTheme.PAPER);
        GuildUiTheme.line(graphics, "    目标：25% 生命以下的野兽 / Boss 魂兽", tx, y + 48, tw, GuildUiTheme.MUTED);
        GuildUiTheme.line(graphics, "③ 按 B 键随时开关兽栏", tx, y + 61, tw, GuildUiTheme.PAPER);
        GuildUiTheme.divider(graphics, tx, y + 75, tw);

        if (state == null) {
            graphics.drawString(this.font, "正在同步兽栏数据…", tx, y + 83, GuildUiTheme.GOLD, false);
            graphics.drawString(this.font, "请稍候，若长时间无数据可重开界面", tx, y + 96, GuildUiTheme.MUTED, false);
        } else {
            GuildUiTheme.line(graphics, "左键点选契约兽，查看详情并学习技能", tx, y + 83, tw, GuildUiTheme.MUTED);
            if (state.size() == 0) {
                GuildUiTheme.line(graphics, "兽栏还是空的，快去收服第一只契约兽吧", tx, y + 96, tw, GuildUiTheme.GOLD);
            }
        }
    }

    private void drawStat(GuiGraphics graphics, int x, int y, String label, double value) {
        graphics.drawString(this.font, label, x, y, GuildUiTheme.MUTED, false);
        graphics.drawString(this.font, String.format(Locale.ROOT, "x%.2f", value),
                x + this.font.width(label) + 4, y, GuildUiTheme.GOLD, false);
    }

    /** 实体类型 id → 本地化中文名；解析失败时回退原始 id，空 id 显示占位文案。 */
    private String speciesName(BeastStableState.BeastEntry entry) {
        String raw = entry.entityType();
        if (raw == null || raw.isEmpty()) {
            return "未知物种";
        }
        ResourceLocation key = ResourceLocation.tryParse(raw);
        if (key != null) {
            var type = BuiltInRegistries.ENTITY_TYPE.getOptional(key);
            if (type.isPresent()) {
                String name = type.get().getDescription().getString();
                if (name != null && !name.isBlank()) {
                    return name;
                }
            }
        }
        return raw;
    }

    // ------------------------------------------------------------------
    // 说明文字
    // ------------------------------------------------------------------

    /**
     * 在全部控件之后绘制悬停说明。
     *
     * <p>为什么不直接用 {@code GoldButton#setTooltip}：按钮的 tooltip 在按钮自己的
     * render 里绘制，后画的相邻技能按钮会盖住它；统一放到 {@code super.render} 之后
     * 调用 {@code renderTooltip} 就能保证说明永远在最上层。</p>
     */
    private void renderTooltips(GuiGraphics graphics, int mouseX, int mouseY) {
        for (int i = 0; i < skillButtons.length; i++) {
            GuildUiTheme.GoldButton button = skillButtons[i];
            if (button == null || !button.visible || skillTooltips[i] == null) {
                continue;
            }
            if (isOver(button, mouseX, mouseY)) {
                drawTooltip(graphics, skillTooltips[i], mouseX, mouseY);
                return;
            }
        }
        if (actionButton != null && actionButton.visible && isOver(actionButton, mouseX, mouseY)) {
            drawTooltip(graphics,
                    "出战：召唤当前选中的契约兽跟随作战\n"
                            + "收起：把已出战的契约兽收回兽栏（等级与技能保留）\n"
                            + "灵魂休眠中的契约兽需等倒计时结束才能出战",
                    mouseX, mouseY);
            return;
        }
        if (releaseButton != null && releaseButton.visible && releaseButton.active
                && isOver(releaseButton, mouseX, mouseY)) {
            drawTooltip(graphics,
                    "首次点击后 3 秒内再次点击确认放生\n"
                            + "放生会永久移除这只契约兽，等级与技能不会保留",
                    mouseX, mouseY);
            return;
        }
        if (closeButton != null && closeButton.visible && isOver(closeButton, mouseX, mouseY)) {
            drawTooltip(graphics, "关闭兽栏（按 B 键可再次打开）", mouseX, mouseY);
        }
    }

    private void drawTooltip(GuiGraphics graphics, String text, int mouseX, int mouseY) {
        List<Component> lines = new ArrayList<>();
        for (String line : text.split("\n")) {
            lines.add(Component.literal(line));
        }
        graphics.renderTooltip(this.font, lines, Optional.empty(), mouseX, mouseY);
    }

    private static boolean isOver(GuildUiTheme.GoldButton button, double mouseX, double mouseY) {
        return mouseX >= button.getX() && mouseX < button.getX() + button.getWidth()
                && mouseY >= button.getY() && mouseY < button.getY() + button.getHeight();
    }

    /** 拼技能说明：当前等级 + 满级 + 全部档位数值 + 当前能否学习。 */
    private static String buildSkillTooltip(BeastRules.BeastSkill skill, int rank, int points) {
        int r = Math.max(0, Math.min(rank, skill.maxRank()));
        String text = skillEffectTooltip(skill, r);
        if (r >= skill.maxRank()) {
            return text + "\n已满级";
        }
        if (points <= 0) {
            return text + "\n技能点不足（升级可获得技能点）";
        }
        return text + "\n点击学习（消耗 1 技能点）";
    }

    private static String skillEffectTooltip(BeastRules.BeastSkill skill, int r) {
        String head = skill.displayName() + "（" + r + "/" + skill.maxRank() + "）";
        return switch (skill) {
            case ROBUST_BODY -> head
                    + "\n每级最大生命 +10%"
                    + "\n当前 +" + (r * 10) + "%，满级 +50%"
                    + "\n与等级提供的生命倍率叠加";
            case SWIFT_POUNCE -> head
                    + "\n每级移速 +15%、陷阱扑咬伤害 +15%"
                    + String.format(Locale.ROOT, "\n当前：移速 +%d%%，陷阱扑咬伤害 +%d%%（倍率 x%.2f）",
                            r * 15, r * 15, BeastRules.dashDamageMultiplier(r))
                    + "\n满级 5/5：移速 +75%，陷阱扑咬伤害 +75%（倍率 x5.25）";
            case LOYAL_GUARDIAN -> head
                    + "\n主人受致命伤时替主人挡下 30% 伤害"
                    + "\n随后进入 45 秒灵魂休眠（休眠期间无法出战）"
                    + "\n满级 1/1";
            case PACK_HOWL -> head
                    + "\n· 狼 · 攻击或主人 12 格内联动触发（16s CD）"
                    + "\n主人与自身获得 6s 伤害 +10% / +18% / +26%"
                    + "\n并附带速度 I"
                    + "\n当前 +" + tier(r, 10, 18, 26) + "%（满级 +26%）";
            case SHADOW_PAW -> head
                    + "\n· 猫/豹猫 · 攻击或主人 12 格内联动触发（6s CD）"
                    + "\n附加目标当前生命 5% / 8% / 11% 暗影伤害"
                    + "\nBoss 上限 6 / 10 / 14 点，并施加 3s 失明、虚弱 I"
                    + "\n当前 " + tier(r, 5, 8, 11) + "%（Boss 上限 " + tier(r, 6, 10, 14) + " 点）"
                    + "；满级 11%（Boss 上限 14 点）";
            case WAR_TRAMPLE -> head
                    + "\n· 马/驴/骡 · 攻击、扑咬或主人 12 格内联动触发（10s CD）"
                    + "\n4 格范围造成 4 / 7 / 10 伤害，并击退目标"
                    + "\n附加 2 / 3 / 4s 缓慢 II"
                    + "\n当前：伤害 " + tier(r, 4, 7, 10) + "，缓慢 " + tier(r, 2, 3, 4) + "s"
                    + "；满级：伤害 10，缓慢 4s";
            case SPIRIT_AGILITY -> head
                    + "\n· 狐狸 · 受击时 20% / 32% / 45% 概率免疫伤害（1.5s CD）"
                    + "\n闪避成功后使主人获得 3s 速度 I"
                    + "\n当前 " + tier(r, 20, 32, 45) + "%（满级 45%）";
            case SOUL_DOMINION -> head
                    + "\n· Boss 魂兽 · 攻击或主人 12 格内联动触发（10s CD）"
                    + "\n4.5 格范围施加 4 / 5 / 6s 凋零 II 与虚弱 I"
                    + "\n同时为主人回复 2 / 3 / 4 生命"
                    + "\n当前：凋零 " + tier(r, 4, 5, 6) + "s、回复 " + tier(r, 2, 3, 4) + " 生命"
                    + "；满级：6s、回复 4";
            case WILD_INSTINCT -> head
                    + "\n· 其他动物 · 自身攻击按实际扣血吸血 15% / 25% / 35%"
                    + "\n血量低于 50% 时伤害 +15% / +25% / +35%"
                    + "\n当前：吸血 " + tier(r, 15, 25, 35) + "%、低血增伤 +" + tier(r, 15, 25, 35) + "%"
                    + "（满级 35% / +35%）";
        };
    }

    /** 0 级（未习得）返回 0，其余按 1/2/3 级取对应档位。 */
    private static int tier(int rank, int r1, int r2, int r3) {
        if (rank <= 0) {
            return 0;
        }
        if (rank == 1) {
            return r1;
        }
        if (rank == 2) {
            return r2;
        }
        return r3;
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
        long now = net.minecraft.Util.getMillis();

        if (this.actionButton != null) {
            this.actionButton.active = hasEntry;
            if (hasEntry) {
                boolean active = state.activeSlot() == this.selected;
                this.actionButton.setMessage(Component.literal(active ? "收起" : "出战"));
                this.actionButton.setStyle(active ? GuildUiTheme.Style.SELECTED : GuildUiTheme.Style.PRIMARY);
                if (!active && entry.sleepRemaining(serverTick) > 0) {
                    // 休眠中的兽不能出战：按钮置灰，点了也只会等服务端拒绝
                    this.actionButton.active = false;
                }
            } else {
                this.actionButton.setMessage(Component.literal("出战"));
                this.actionButton.setStyle(GuildUiTheme.Style.PRIMARY);
            }
        }

        if (this.releaseButton != null) {
            this.releaseButton.active = hasEntry;
            this.releaseButton.setStyle(GuildUiTheme.Style.NORMAL);
            String releaseId = hasEntry ? entry.uuid().toString() : null;
            if (releaseId == null || !releaseId.equals(pendingRelease) || now >= confirmUntil) {
                pendingRelease = null;
            }
            this.releaseButton.setMessage(releaseId != null && releaseId.equals(pendingRelease)
                    ? Component.literal("确认放生?").withStyle(ChatFormatting.RED)
                    : Component.literal("放生"));
        }

        for (int i = 0; i < UNIVERSAL_SKILLS.size(); i++) {
            this.buttonSkills[i] = UNIVERSAL_SKILLS.get(i);
        }
        this.buttonSkills[3] = hasEntry
                ? BeastRules.speciesSkillFor(entry.entityType(), entry.isBossSoul())
                : null;

        for (int i = 0; i < skillButtons.length; i++) {
            GuildUiTheme.GoldButton button = skillButtons[i];
            if (button == null) {
                continue;
            }
            BeastRules.BeastSkill skill = this.buttonSkills[i];
            button.visible = hasEntry;
            if (!hasEntry || skill == null) {
                button.active = false;
                button.setMessage(Component.literal("—"));
                button.setStyle(GuildUiTheme.Style.NORMAL);
                skillTooltips[i] = null;
                continue;
            }
            int rank = entry.rank(skill.id());
            boolean learnable = BeastRules.canLearnSkill(skill, entry.entityType(),
                    entry.isBossSoul(), rank, entry.skillPoints());
            button.active = learnable;
            button.setMessage(Component.literal(skill.displayName() + "   " + rank + "/" + skill.maxRank()));
            button.setStyle(learnable ? GuildUiTheme.Style.PRIMARY
                    : (rank > 0 ? GuildUiTheme.Style.SELECTED : GuildUiTheme.Style.NORMAL));
            skillTooltips[i] = buildSkillTooltip(skill, rank, entry.skillPoints());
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
                if (mouseX >= left + 10 && mouseX <= left + 10 + LEFT_W - 20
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
