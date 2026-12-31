package com.hm.efperfectblock.mixin.client;

import java.util.stream.Stream;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.hm.efperfectblock.client.SkillEditorFilter;

import yesman.epicfight.skill.Skill;
import yesman.epicfight.world.capabilities.skill.CapabilitySkill;

/**
 * 生存模式下 K 界面列的是「已学技能」：{@code CapabilitySkill#listAcquiredSkills()}，
 * 再由 {@code SkillEditScreen} 自己按分类过滤。这里在流返回时再滤掉
 * {@link SkillEditorFilter} 点名的技能。
 *
 * <p>只在返回的 {@link Stream} 上追加一次 {@code filter}，不改 {@code learnedSkills} 里的任何内容 ——
 * 玩家的技能、槽位、存档数据都不动。stream 是惰性的，调用方不做终端操作就不会有额外开销。</p>
 */
@Mixin(value = CapabilitySkill.class, remap = false)
public class MixinCapabilitySkill {
    @Inject(method = "listAcquiredSkills", at = @At("RETURN"), cancellable = true, remap = false)
    private void efperfectblock$hideSkillsInEditor(CallbackInfoReturnable<Stream<Skill>> cir) {
        if (!SkillEditorFilter.isSkillEditorOpen()) {
            return;
        }

        Stream<Skill> original = cir.getReturnValue();

        if (original == null) {
            return;
        }

        cir.setReturnValue(original.filter(skill -> !SkillEditorFilter.isHidden(skill)));
    }
}
