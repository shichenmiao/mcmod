package com.example.isekai_life.client;

import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.client.gui.GuildRenderers;
import com.example.isekai_life.client.gui.GuildUiTheme;
import com.example.isekai_life.guild.currency.IsekaiCurrency;
import com.example.isekai_life.network.NetworkHandler;
import com.example.isekai_life.network.RequestProfilePacket;
import com.example.isekai_life.network.SyncProfilePacket;
import com.example.isekai_life.network.RequestBeastActionPacket;
import com.example.isekai_life.oath.BloodOath;
import com.example.isekai_life.skill.SkillNode;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import static net.minecraft.world.entity.ai.attributes.Attributes.*;

/**
 * 冒险者凭证第 1 页：精装手账展开式角色档案。
 *
 * <p>左半区是角色立绘展台、战斗属性与主/副职业快捷卡（点击卡片跳到对应标签页），
 * 右半区是公会履历、冒险战绩与随身金库。所有坐标在 {@link #init()} 里按面板尺寸算好，
 * 绘制与点击命中用同一套字段，避免滚动/缩放时两边对不上。</p>
 */
public final class PlayerProfileScreen extends AdventurerCredentialScreen {
    public static SyncProfilePacket state;
    private static final int PANEL_H = 216;
    private boolean requested;

    private int panelX,panelY,panelW;
    private int leftX,leftW,rightX,rightW,topY;
    private int modelX,modelY;
    private int oathX,oathY,oathW,oathH;
    private int jobX,jobY,jobW,jobH;

    private Button stableButton;

    private boolean canOpenStable() {
        return ClientBerserkerData.getOath() == BloodOath.RANGER && ClientSkillTreeData.has(SkillNode.BEAST_PACT);
    }

    public PlayerProfileScreen() { super(Component.literal("冒险者档案"), TAB_PROFILE); }

    @Override protected void init() {
        panelW = Math.min(width - 20, 412);
        panelX = (width - panelW) / 2;
        panelY = Math.max(21, (height - PANEL_H + 18) / 2);

        int contentX = panelX + 8;
        int contentW = panelW - 16;
        leftW = (contentW - 8) / 2;
        leftX = contentX;
        rightX = leftX + leftW + 8;
        rightW = contentW - leftW - 8;
        topY = panelY + 28;

        // 展台 58x78：模型脚底落在展台下沿上方 4px，鼠标参考点在脚上方 38px。
        modelX = leftX + 29;
        modelY = topY + 74;

        int cardY = topY + 84;
        oathX = leftX; oathY = cardY; oathW = leftW; oathH = 46;
        jobX = leftX; jobY = cardY + 50; jobW = leftW; jobH = 46;

        navigation(panelY - 20);
        stableButton = addRenderableWidget(Button.builder(Component.literal("兽栏(B)"),
                b -> minecraft.setScreen(new BeastStableScreen()))
                .bounds(oathX + oathW - 52, oathY + 15, 48, 15).build());
        stableButton.visible = canOpenStable();
        if (stableButton.visible) {
            NetworkHandler.sendToServer(new RequestBeastActionPacket(RequestBeastActionPacket.Action.REQUEST_SYNC, -1, ""));
        }
        if (!requested) {
            requested = true;
            state = null;
            NetworkHandler.sendToServer(new RequestProfilePacket());
        }
    }

    private static String num(double n) { return String.format(java.util.Locale.ROOT,"%.2f",n).replaceFirst("[.]?0+$",""); }

    private static String roleLabel(SyncProfilePacket d) {
        if (!d.joined()) return "冒险者";
        String role = d.role() == null ? "" : d.role();
        return switch (role) {
            case "LEADER" -> "会长";
            case "OFFICER" -> "管理";
            default -> "成员";
        };
    }

    private static boolean inside(int x,int y,int w,int h,double mx,double my) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    @Override public void render(GuiGraphics g,int mx,int my,float dt) {
        renderBackground(g);
        GuildUiTheme.frame(g, panelX, panelY, panelW, PANEL_H);

        var p = minecraft == null ? null : minecraft.player;
        var d = state;

        // ── 顶部标题栏（高 22px）──────────────────────────────
        String name = p == null ? "冒险者" : p.getName().getString();
        g.drawString(font, name, panelX + 10, panelY + 7, GuildUiTheme.PAPER);
        if (p != null) {
            g.drawString(font, "Lv." + p.experienceLevel,
                    panelX + 10 + font.width(name) + 6, panelY + 7, GuildUiTheme.GOLD);
        }
        if (d != null) {
            String rankStr = d.rank() == null || d.rank().isEmpty() ? "F" : d.rank();
            String grade = roleLabel(d) + " · 评级 " + rankStr;
            int badgeX = panelX + panelW - 10 - 15;
            GuildRenderers.RankBadge.draw(g, badgeX, panelY + 4, rankStr);
            g.drawString(font, grade, badgeX - 5 - font.width(grade), panelY + 7, GuildUiTheme.TEAL);
        }
        GuildUiTheme.divider(g, panelX + 8, panelY + 22, panelW - 16);

        // ── 左半区：立绘 + 战斗属性 + 主副职业快捷卡 ─────────────
        if (p == null) {
            GuildUiTheme.slot(g, leftX, topY, 58, 78, false);
            g.drawCenteredString(font, "…", leftX + 29, topY + 34, GuildUiTheme.MUTED);
            GuildUiTheme.line(g, "正在读取角色信息…", leftX + 64, topY + 6, leftW - 64, GuildUiTheme.MUTED);
        } else {
            renderFigureAndStats(g, p, mx, my);
        }
        renderOathCard(g, mx, my);
        renderJobCard(g, mx, my);

        // ── 右半区：公会履历 / 冒险战绩 / 随身与金库 ─────────────
        renderArchive(g, d);

        super.render(g, mx, my, dt);
    }

    private void renderFigureAndStats(GuiGraphics g, Player p, int mx, int my) {
        GuildUiTheme.slot(g, leftX, topY, 58, 78, false);
        InventoryScreen.renderEntityInInventoryFollowsMouse(g, modelX, modelY, 26,
                (float)(modelX - mx), (float)(modelY - 38 - my), p);

        int ax = leftX + 64;
        int aw = leftW - 64;
        float maxHp = p.getMaxHealth();
        int hpPct = maxHp > 0.0F ? Math.round(100.0F * p.getHealth() / maxHp) : 0;
        GuildUiTheme.line(g, "生命 " + num(p.getHealth()) + " / " + num(maxHp), ax, topY + 1, aw, GuildUiTheme.PAPER);
        GuildUiTheme.meter(g, ax, topY + 11, aw, hpPct, true);
        GuildUiTheme.line(g, "护甲 " + p.getArmorValue() + " · 韧性 " + num(p.getAttributeValue(ARMOR_TOUGHNESS)),
                ax, topY + 23, aw, GuildUiTheme.PAPER);
        GuildUiTheme.line(g, "攻击 " + num(p.getAttributeValue(ATTACK_DAMAGE)) + " · 攻速 " + num(p.getAttributeValue(ATTACK_SPEED)),
                ax, topY + 35, aw, GuildUiTheme.PAPER);
        GuildUiTheme.line(g, "移速 " + num(p.getAttributeValue(MOVEMENT_SPEED)) + " · 抗击退 "
                + num(100.0D * p.getAttributeValue(KNOCKBACK_RESISTANCE)) + "%", ax, topY + 47, aw, GuildUiTheme.PAPER);
        GuildUiTheme.line(g, "幸运 " + num(p.getAttributeValue(LUCK)), ax, topY + 59, aw, GuildUiTheme.PAPER);
    }

    private void renderOathCard(GuiGraphics g, int mx, int my) {
        var oath = ClientBerserkerData.getOath();
        boolean hot = inside(oathX, oathY, oathW, oathH, mx, my);
        GuildUiTheme.card(g, oathX, oathY, oathW, oathH,
                hot ? GuildUiTheme.TEAL : GuildUiTheme.EDGE,
                hot ? 0xff24485a : 0xff192d49,
                hot ? 0xff367675 : GuildUiTheme.INK);

        if (oath.iconPath() != null) {
            ResourceLocation icon = new ResourceLocation(IsekaiLife.MOD_ID, oath.iconPath());
            g.blit(icon, oathX + 5, oathY + 13, 0, 0, 20, 20, 20, 20);
        }
        int tx = oathX + 30;
        int tw = oathW - 34;
        String title = (oath.isReal() ? oath.displayName().getString() : "未刻印血誓")
                + " · 技能点 " + ClientBerserkerData.getPoints();
        GuildUiTheme.line(g, title, tx, oathY + 5, tw, GuildUiTheme.GOLD);
        String resource = switch (oath) {
            case BERSERKER -> "血池 " + num(ClientBerserkerData.getPool()) + " / " + num(ClientBerserkerData.getCap());
            case ASSASSIN -> "影点 " + ClientAssassinComboData.getShadowPoints();
            case SWORDSMAN -> "盾势 " + ClientSwordsmanData.getShieldStacks() + " · 剑势 " + ClientSwordsmanData.getBladeStacks();
            case RANGER -> "陷阱 " + ClientRangerData.getActiveTrapCount();
            default -> oath.isReal() ? oath.role().getString() : "点击选择战斗血誓";
        };
        stableButton.visible = canOpenStable();
        if (stableButton.visible) {
            var stable = ClientBeastStableData.state();
            resource += " · 兽栏 " + stable.usedSlots() + "/" + stable.capacity();
        }
        GuildUiTheme.line(g, resource, tx, oathY + 18, stableButton.visible ? tw - 50 : tw, GuildUiTheme.PAPER);
        GuildUiTheme.line(g, "主职业 · 点击前往血誓与技能 ›", tx, oathY + 31, tw,
                hot ? GuildUiTheme.GOLD : GuildUiTheme.MUTED);
    }

    private void renderJobCard(GuiGraphics g, int mx, int my) {
        var job = ClientProfessionData.getProfession();
        boolean hot = inside(jobX, jobY, jobW, jobH, mx, my);
        GuildUiTheme.card(g, jobX, jobY, jobW, jobH,
                hot ? GuildUiTheme.TEAL : GuildUiTheme.EDGE,
                hot ? 0xff24485a : 0xff192d49,
                hot ? 0xff367675 : GuildUiTheme.INK);

        if (job.isReal() && job.iconPath() != null) {
            ResourceLocation icon = new ResourceLocation(IsekaiLife.MOD_ID, job.iconPath());
            g.blit(icon, jobX + 5, jobY + 13, 0, 0, 20, 20, 20, 20);
        }
        int tx = jobX + 30;
        int tw = jobW - 34;
        if (job.isReal()) {
            GuildUiTheme.line(g, job.displayName().getString() + " · Lv." + ClientProfessionData.getLevel(),
                    tx, jobY + 5, tw, GuildUiTheme.GOLD);
            int pct = Math.round(ClientProfessionData.progress() * 100.0F);
            GuildUiTheme.meter(g, tx, jobY + 18, tw, pct, false);
            int floor = ClientProfessionData.getFloorXp();
            int ceil = ClientProfessionData.getCeilXp();
            String progress = ceil > floor
                    ? "熟练度 " + ClientProfessionData.getXp() + " / " + ceil
                    : "熟练度 · 已满级";
            GuildUiTheme.line(g, progress, tx, jobY + 30, tw, GuildUiTheme.PAPER);
        } else {
            GuildUiTheme.line(g, "未修习副职业", tx, jobY + 5, tw, GuildUiTheme.GOLD);
            GuildUiTheme.line(g, "点击前往副职业与天赋 ›", tx, jobY + 21, tw,
                    hot ? GuildUiTheme.GOLD : GuildUiTheme.MUTED);
        }
    }

    private void renderArchive(GuiGraphics g, SyncProfilePacket d) {
        if (d == null) {
            GuildUiTheme.sectionTitle(g, rightX, topY, rightW, "公会档案");
            GuildUiTheme.line(g, "正在同步公会档案…", rightX, topY + 12, rightW, GuildUiTheme.MUTED);
            return;
        }
        int y = topY;
        String rankStr = d.rank() == null || d.rank().isEmpty() ? "F" : d.rank();
        int rank = Math.max(0, "FEDCBAS".indexOf(rankStr));

        // ── 公会履历 ─────────────────────────────────────────
        GuildUiTheme.sectionTitle(g, rightX, y, rightW, "公会履历");
        String rankNote = rank == 0 ? "需 E 级考核" : rank >= 6 ? "最高评级"
                : "晋升还需 " + Math.max(0, rank * 5 - d.completed()) + " 单";
        GuildUiTheme.line(g, "完成委托 " + d.completed() + " 单 · " + rankNote,
                rightX, y + 11, rightW, GuildUiTheme.PAPER);
        int advance = rank == 0 ? 0 : rank >= 6 ? 100
                : (int) Math.round(100.0 * Math.max(0, Math.min(5, d.completed() - (rank - 1) * 5)) / 5.0);
        GuildUiTheme.meter(g, rightX, y + 22, rightW, advance, false);
        GuildUiTheme.line(g, "声望 " + d.reputation() + " · 前台好感 " + d.friendship() + "/100",
                rightX, y + 33, rightW, GuildUiTheme.PAPER);
        if (d.joined()) {
            GuildUiTheme.line(g, roleLabel(d) + " · 大厅 Lv." + d.guildLevel() + " · 宿舍 Lv." + d.dormLevel(),
                    rightX, y + 44, rightW, GuildUiTheme.PAPER);
            GuildUiTheme.line(g, "筹备池锻钢 " + d.poolSteel(), rightX, y + 55, rightW, GuildUiTheme.PAPER);
        } else {
            GuildUiTheme.line(g, "尚未加入冒险者协会", rightX, y + 44, rightW, GuildUiTheme.MUTED);
        }

        // ── 冒险战绩 ─────────────────────────────────────────
        GuildUiTheme.sectionTitle(g, rightX, y + 69, rightW, "冒险战绩");
        GuildUiTheme.line(g, "同伴 " + d.companionCount() + " · 外派 " + d.dispatchCount(),
                rightX, y + 80, rightW, GuildUiTheme.PAPER);
        GuildUiTheme.line(g, "已击败首领 " + d.defeatedBossCount(), rightX, y + 91, rightW, GuildUiTheme.PAPER);

        // ── 随身与金库 ───────────────────────────────────────
        GuildUiTheme.sectionTitle(g, rightX, y + 105, rightW, "随身与金库");
        GuildUiTheme.line(g, "存款 " + IsekaiCurrency.format(d.balance()), rightX, y + 116, rightW, GuildUiTheme.TEAL);
        GuildUiTheme.line(g, "随身 " + IsekaiCurrency.format(WalletView.cash()), rightX, y + 127, rightW, GuildUiTheme.TEAL);
        String[] coins = WalletView.breakdown().split(" ");
        int cellW = (rightW - 4) / 2;
        for (int i = 0; i < 4 && i < coins.length; i++) {
            int col = i % 2;
            int row = i / 2;
            GuildUiTheme.line(g, coins[i], rightX + col * (cellW + 4), y + 140 + row * 11, cellW, GuildUiTheme.GOLD);
        }
    }

    @Override public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0) {
            if (stableButton.isMouseOver(mx, my)) return super.mouseClicked(mx, my, button);
            if (inside(oathX, oathY, oathW, oathH, mx, my)) {
                AdventurerCredentialScreen.open(TAB_OATH);
                return true;
            }
            if (inside(jobX, jobY, jobW, jobH, mx, my)) {
                AdventurerCredentialScreen.open(TAB_PROFESSION);
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }
}
