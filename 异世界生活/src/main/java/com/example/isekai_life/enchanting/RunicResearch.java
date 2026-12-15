package com.example.isekai_life.enchanting;

import com.example.isekai_life.item.ItemInscriptionTome;
import com.example.isekai_life.profession.*;
import static com.example.isekai_life.enchanting.WeaponAffixHelper.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;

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

    public static void use(ServerPlayer p) {
        var tome = p.getMainHandItem();
        var entries = free(tome);
        if (entries.isEmpty()) { message(p,"手札尚未记载铭文"); return; }
        if (p.isShiftKeyDown()) {
            entries.add(entries.remove(0));
            write(tome, entries);
            p.displayClientMessage(entries.get(0).label(), true);
            return;
        }
        var target = entries.get(0);
        var type = AffixCatalog.find(target.affixId());
        if (target.level() >= type.max) { message(p,"已达上限，潜行点击切换词条"); return; }
        var source = p.getOffhandItem();
        int gain;
        if (source.is(Items.ENCHANTED_BOOK)) {
            source.shrink(1);
            gain = 50;
        } else if (source.isEmpty()) {
            if (p.experienceLevel < 1) { message(p,"需要 1 级经验"); return; }
            p.giveExperienceLevels(-1);
            gain = 20;
        } else if (source.getItem() instanceof ItemInscriptionTome) {
            var donors = free(source);
            var donor = donors.stream().filter(a -> a.affixId().equals(type.id) && a.level() <= target.level())
                    .findFirst().orElse(null);
            if (donor == null) { message(p,"副手手札缺少同名同级或低级词条"); return; }
            donors.remove(donor);
            write(source, donors);
            gain = 80;
        } else { message(p,"副手放手札、附魔书或留空注入经验"); return; }
        double total = target.researchProgress() + progress(gain, entries.size(), talent(p, RunesmithTalent.STUDY));
        boolean upgrade = total >= 100 - 1e-8;
        var result = type.at(target.level() + (upgrade ? 1 : 0), Math.max(0,total - (upgrade ? 100 : 0)));
        entries.set(0,result);
        write(tome, entries);
        xp(p, 12);
        p.displayClientMessage(result.label().copy().append("  "+Math.round(result.researchProgress())+"%"), true);
    }

    static void message(ServerPlayer p, String text) { p.displayClientMessage(Component.literal(text), true); }
}
