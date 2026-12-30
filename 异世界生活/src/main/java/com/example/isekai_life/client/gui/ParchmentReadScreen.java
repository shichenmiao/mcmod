package com.example.isekai_life.client.gui;

import com.example.isekai_life.client.ClientCameraTransitionHandler;
import com.example.isekai_life.client.ClientParchmentReadHandler;
import com.example.isekai_life.guild.npc.DeskPacket;
import com.example.isekai_life.guild.quest.CommissionParchmentItem;
import com.example.isekai_life.network.NetworkHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

import static com.example.isekai_life.client.ParchmentAnimConfig.*;
import static com.example.isekai_life.guild.quest.CommissionParchmentItem.*;

public final class ParchmentReadScreen extends Screen {
    private static final int INK = 0xff482c1b, OCHRE = 0xff855128, RED = 0xff912e20;
    private static final String[] LIVE_FIELDS = {"progress", "state", "count", "reward"};
    private final InteractionHand hand;
    private final int slot;
    private final String orderKey;
    private ItemStack sheet;
    private boolean confirming;

    private ParchmentReadScreen(InteractionHand hand, ItemStack stack, int slot) {
        super(Component.literal("冒险者协会 · 委托书"));
        this.hand = hand;
        this.slot = slot;
        orderKey = getOrderKey(stack);
        sheet = stack.copy();
    }

    private static boolean valid(ItemStack stack) {
        return hasCommission(stack) && stack.getItem() instanceof CommissionParchmentItem
                && !getOrderKey(stack).isBlank();
    }

    public static void open(InteractionHand hand, ItemStack stack) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || hand == null || !valid(stack) || !mc.player.isAlive()
                || mc.player.hurtTime > 0 || ClientCameraTransitionHandler.isActive()
                || !ItemStack.isSameItemSameTags(stack, mc.player.getItemInHand(hand))) return;
        if (mc.screen instanceof ParchmentReadScreen current && current.hand == hand
                && current.orderKey.equals(getOrderKey(stack))) {
            current.onClose();
            return;
        }
        var screen = new ParchmentReadScreen(hand, stack, mc.player.getInventory().selected);
        mc.setScreen(screen);
        if (mc.screen == screen) {
            ClientParchmentReadHandler.begin(screen);
            mc.player.playSound(SoundEvents.BOOK_PAGE_TURN, 0.65F, 1.18F);
        }
    }

    // Retain the last valid copy for the exit overlay, even after server-side destruction.
    public boolean refreshHeldItem() {
        var player = Minecraft.getInstance().player;
        if (player == null || !player.isAlive() || player.hurtTime > 0 || ClientCameraTransitionHandler.isActive()
                || (hand == InteractionHand.MAIN_HAND && player.getInventory().selected != slot)) return false;
        ItemStack live = player.getItemInHand(hand);
        if (!valid(live) || !orderKey.equals(getOrderKey(live))) return false;
        if (!ItemStack.isSameItemSameTags(sheet, live)) {
            // Only the fields written by syncFromCard may change during reading.
            ItemStack expected = sheet.copy();
            var oldTag = expected.getTag().getCompound(NBT_KEY);
            var newTag = live.getTag().getCompound(NBT_KEY);
            for (String key : LIVE_FIELDS) {
                if (newTag.contains(key)) oldTag.put(key, newTag.get(key).copy());
                else oldTag.remove(key);
            }
            if (!ItemStack.isSameItemSameTags(expected, live)) return false;
            sheet = live.copy();
        }
        return true;
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override
    public void onClose() {
        if (closing) return;
        closing = true;
        if (minecraft.player != null) minecraft.player.playSound(SoundEvents.BOOK_PAGE_TURN, 0.5F, 0.85F);
        ClientParchmentReadHandler.close(false);
    }

    private boolean closing;

    @Override
    public void removed() {
        ClientParchmentReadHandler.close(true);
        super.removed();
    }

    public void finishClose() {
        super.onClose();
    }

    private float scale() {
        return Math.min(width * WIDTH_FRACTION / PAGE_WIDTH, height * HEIGHT_FRACTION / PAGE_HEIGHT);
    }

    private static boolean overButton(double x, double y) {
        return x >= 18 && x < 88 && y >= 126 && y < 146;
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (button == 1) {
            onClose();
            return true;
        }
        float s = scale();
        double px = (x - width * 0.5) / s + PAGE_WIDTH / 2;
        double py = (y - height * (0.5 + ClientParchmentReadHandler.frame().sway())) / s + PAGE_HEIGHT / 2;
        if (px < 0 || px > PAGE_WIDTH || py < -ROLLER_RADIUS || py > PAGE_HEIGHT + ROLLER_RADIUS) {
            onClose();
        } else if (button == 0 && overButton(px, py) && ClientParchmentReadHandler.reading() && refreshHeldItem()) {
            if (confirming) {
                NetworkHandler.sendToServer(new DeskPacket.Action(-3, 0, "abandon " + orderKey));
                onClose();
            } else confirming = true;
        } else confirming = false;
        return true;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (!refreshHeldItem()) ClientParchmentReadHandler.close(true);
        renderScroll(g, mouseX, mouseY, partialTick);
    }

    public void renderScroll(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        var frame = ClientParchmentReadHandler.frame();
        float s = scale(), halfWidth = PAGE_WIDTH * s * 0.5F, fullHeight = PAGE_HEIGHT * s;
        float left = width * 0.5F - halfWidth;
        float centerY = height * (0.5F + DROP * (1 - frame.appear()) + frame.sway());
        float halfHeight = fullHeight * 0.5F * frame.open();
        float top = centerY - halfHeight, bottom = centerY + halfHeight;
        float pageY = centerY - fullHeight * 0.5F;
        var pose = g.pose();
        if (Math.round(bottom) > Math.round(top)) {
            g.enableScissor(Mth.floor(left) - 2, Math.round(top), Mth.ceil(left + halfWidth * 2) + 2, Math.round(bottom));
            pose.pushPose();
            try {
                pose.translate(left, pageY, PAPER_Z);
                pose.scale(s, s, 1);
                drawPage(g, overButton((mouseX - left) / s, (mouseY - pageY) / s));
                int inset = Math.round(PAGE_HEIGHT * (1 - frame.open()) * 0.5F);
                g.fillGradient(0, inset, PAGE_WIDTH, inset + 14, 0xb4481d06, 0x00481d06);
                g.fillGradient(0, PAGE_HEIGHT - inset - 14, PAGE_WIDTH, PAGE_HEIGHT - inset, 0x00481d06, 0xb4481d06);
            } finally {
                pose.popPose();
                g.disableScissor();
            }
        }
        float curl = CURVE * PAGE_HEIGHT * 4 * frame.open() * (1 - frame.open());
        roller(g, left, top, s, curl);
        roller(g, left, bottom, s, -curl);
        ClientParchmentReadHandler.renderScrollHands(g, width, height, partialTick, top, bottom,
                halfWidth, frame.open(), frame.appear());
    }

    private static void roller(GuiGraphics g, float left, float y, float s, float curl) {
        var p = g.pose();
        p.pushPose();
        p.translate(left, y, ROLLER_Z);
        p.scale(s, s, 1);
        int r = ROLLER_RADIUS;
        g.fill(-CAP_EXTENSION, -4, PAGE_WIDTH + CAP_EXTENSION, 4, 0xff492312);
        for (int x : new int[]{-CAP_EXTENSION, PAGE_WIDTH + CAP_EXTENSION - 7}) {
            g.fill(x, -7, x + 7, 7, 0xff512911);
            g.fillGradient(x + 1, -6, x + 6, 6, 0xffffcf65, 0xff863c16);
            g.fill(x + 1, -4, x + 6, -2, 0xffffe9a6);
        }
        // Vary the winding radius only in the middle. The grip axes stay fixed.
        int bulge = Math.round(Math.abs(curl));
        g.fill(-6, -r, PAGE_WIDTH + 6, r, 0xff633313);
        g.fillGradient(-5, 1-r, PAGE_WIDTH + 5, -2, 0xffb17131, 0xffffedb3);
        g.fillGradient(-5, -2, PAGE_WIDTH + 5, r-1, 0xffffdf92, 0xffa45c25);
        int seam = curl < 0 ? -r + 1 : r - 2;
        g.fill(1, seam, PAGE_WIDTH - 1, seam + 1, 0xff885022);
        for (int i = 1; i <= bulge; i++) {
            int margin = PAGE_WIDTH * i / (2 * (bulge + 1));
            int line = seam + (curl < 0 ? -i : i);
            g.fill(margin, line, PAGE_WIDTH - margin, line + 1, 0xff925321);
        }
        p.popPose();
    }

    private void drawPage(GuiGraphics g, boolean hover) {
        g.fillGradient(0, 0, PAGE_WIDTH, PAGE_HEIGHT, 0xfff8e6b6, 0xffdbb275);
        for (int y = 1; y < PAGE_HEIGHT; y += 3) {
            int edge = (y * 37 % 5) / 2;
            g.fill(-edge, y, 3, y + 3, 0xffba8544);
            g.fill(PAGE_WIDTH - 3, y, PAGE_WIDTH + edge, y + 3, 0xffbc894d);
        }
        g.renderOutline(6, 9, 236, 172, 0xff965c2c);
        g.renderOutline(9, 12, 230, 166, 0x88663814);
        for (int x : new int[]{9, 238}) {
            for (int y : new int[]{12, 177}) diamond(g, x, y, OCHRE);
        }
        for (int y = 81; y <= 121; y += 20) g.fill(18, y, 230, y + 1, 0x296d3813);
        GuildRenderers.RankBadge.draw(g, 19, 17, getRank(sheet));
        centered(g, "冒险者协会 · 委托书", 124, 20, OCHRE);
        String title = fit(CommissionParchmentItem.getTitle(sheet), 150);
        g.pose().pushPose();
        g.pose().translate(124, 37, 1);
        g.pose().scale(1.35F, 1.35F, 1);
        centered(g, title, 0, 0, INK);
        g.pose().popPose();
        g.fill(32, 57, 216, 58, OCHRE);
        diamond(g, 124, 57, RED);

        int progress = getProgress(sheet), count = getCount(sheet);
        String tally = progress + " / " + count;
        int tallyX = 228 - font.width(tally);
        g.drawString(font, fit("目标  " + getTargetDisplayName(sheet), tallyX - 26), 20, 68, INK, false);
        g.drawString(font, tally, tallyX, 68, RED, false);
        float ratio = count > 0 ? Mth.clamp((float) progress / count, 0F, 1F) : 0;
        g.fill(19, 86, 229, 95, 0xff734021);
        g.fill(21, 87, 227, 94, 0xffd2aa69);
        int end = 21 + Math.round(206 * ratio);
        if (end > 21) {
            g.fillGradient(21, 88, end, 93, 0xff417461, 0xff1d473b);
            g.fill(20, 92, end + 1, 93, 0xff183c30);
        }
        for (int i = 1; i < 4; i++) {
            int x = 21 + 206 * i / 4;
            g.fill(x, 86, x + 1, 90, 0xff714325);
        }
        int chisels = getChisels(sheet);
        String reward = "赏金  " + getReward(sheet) + " 铜币" + (chisels > 0 ? "   +   刻凿 × " + chisels : "");
        g.drawString(font, fit(reward, 209), 20, 107, INK, false);

        g.fill(18, 126, 88, 146, confirming ? 0xff9e3923 : hover ? 0x40632d15 : 0x12632d15);
        g.renderOutline(18, 126, 70, 20, confirming ? 0xffefaf56 : 0x966b391b);
        centered(g, confirming ? "确认放弃？" : "放弃委托", 53, 132, confirming ? 0xffffda83 : RED);

        boolean stamped = isStamped(sheet), done = isCompleted(sheet);
        if (stamped || done) {
            waxSeal(g, 202, 137);
            if (done) {
                g.fill(107, 129, 187, 146, 0xff9e301b);
                g.renderOutline(108, 130, 78, 15, 0xffffcb64);
                centered(g, "达成 · 可交付", 147, 133, 0xffffdf86);
            }
        } else {
            for (int x = 153; x < 225; x += 6) {
                g.fill(x, 126, x + 4, 127, OCHRE);
                g.fill(x, 146, x + 4, 147, OCHRE);
            }
            for (int y = 126; y < 146; y += 6) {
                g.fill(153, y, 154, y + 3, OCHRE);
                g.fill(224, y, 225, y + 3, OCHRE);
            }
            centered(g, "待前台盖章", 189, 132, OCHRE);
        }
        centered(g, done ? "委托已完成，请交回前台莉雅结算" :
                stamped ? "已盖章 · 委托进行中" : "请手持交予公会前台莉雅盖章登记", 124, 161, INK);
    }

    private String fit(String text, int width) {
        return font.width(text) <= width ? text : font.plainSubstrByWidth(text, Math.max(0, width - font.width("…"))) + "…";
    }

    private void centered(GuiGraphics g, String text, int x, int y, int color) {
        g.drawString(font, text, x - font.width(text) / 2, y, color, false);
    }

    private static void diamond(GuiGraphics g, int x, int y, int color) {
        for (int i = -3; i <= 3; i++) {
            int span = 3 - Math.abs(i);
            g.fill(x - span, y + i, x + span + 1, y + i + 1, color);
        }
    }

    private static void waxSeal(GuiGraphics g, int x, int y) {
        octagon(g, x + 1, y + 2, 17, 0x70462411);
        octagon(g, x, y, 17, 0xff61151a);
        octagon(g, x, y - 1, 15, 0xffc43929);
        octagon(g, x, y, 12, 0xff71131b);
        octagon(g, x, y + 1, 10, 0xffa51d23);
        g.fill(x - 7, y - 14, x + 1, y - 12, 0xffff9572);
        g.fill(x - 11, y - 11, x - 8, y - 9, 0xffffb187);
        // Gilded winged sword.
        int gold = 0xffffd274;
        g.fill(x - 1, y - 6, x + 2, y + 8, gold);
        diamond(g, x, y - 5, gold);
        for (int i = 0; i < 3; i++) {
            g.fill(x - 8 + 2*i, y - 2 + 2*i, x + 9 - 2*i, y + 2*i, gold);
        }
        g.fill(x - 3, y + 5, x + 4, y + 6, gold);
    }

    private static void octagon(GuiGraphics g, int x, int y, int r, int color) {
        for (int i = -r; i <= r; i++) {
            int span = r - Math.max(0, Math.abs(i) - r * 2 / 5);
            g.fill(x - span, y + i, x + span + 1, y + i + 1, color);
        }
    }
}
