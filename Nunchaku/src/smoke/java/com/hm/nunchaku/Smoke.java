package com.hm.nunchaku;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.gameasset.Armatures;

@GameTestHolder(Nunchaku.ID)
@PrefixGameTestTemplate(false)
public class Smoke {
    @GameTest(templateNamespace="minecraft", template="bastion/mobs/empty")
    public static void moves(GameTestHelper helper) {
        var cap = EpicFightCapabilities.getItemStackCapability(Nunchaku.IRON.get().getDefaultInstance());
        helper.assertTrue(cap.getWeaponCategory()==Nunchaku.Category.NUNCHAKU, "Wrong weapon preset");
        var combo = cap.getAutoAttackMotion(null);
        helper.assertTrue(combo.size()==5, "Missing slots");
        for (var a : combo) {
            helper.assertTrue(a.get() instanceof Swing, "Wrong animation class");
            helper.assertTrue(Math.abs(a.get().getTotalTime()-.7f)<.01, "Wrong duration " + a.get().getTotalTime());
            var rig = Armatures.BIPED.get();
            var pose = a.get().getAnimationClip().getPoseInTime(.25f);
            var hand = rig.getBoundTransformFor(pose, rig.toolR);
            float x = hand.m30-hand.m20, y = hand.m31-hand.m21, z = hand.m32-hand.m22;
            System.out.println("Nunchaku contact " + a + " " + x + " " + y + " " + z);
            helper.assertTrue(Math.abs(x)<.6 && y>.7 && y<1.9 && z < -1.15, "Tool missed frontal zone");
        }
        helper.succeed();
    }
}
