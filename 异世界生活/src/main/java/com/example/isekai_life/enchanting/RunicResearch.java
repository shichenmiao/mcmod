package com.example.isekai_life.enchanting;

import com.example.isekai_life.profession.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

public final class RunicResearch {
    public static boolean talent(ServerPlayer p, RunesmithTalent t) {
        return ProfessionData.has(p, Profession.RUNESMITH) && ProfessionTalentData.has(p, t);
    }

    public static void xp(ServerPlayer p, int amount) {
        if (ProfessionData.has(p, Profession.RUNESMITH)) {
            ProfessionData.addXp(p, amount);
            if (!(p instanceof net.minecraftforge.common.util.FakePlayer)) ProfessionHandler.syncNow(p);
        }
    }

    public static double progress(double base, int count, boolean study) {
        return base * (study ? 1.5 : 1) / (1 + .5 * (count - 1));
    }

    static void message(ServerPlayer p, String text) { p.displayClientMessage(Component.literal(text), true); }
}
