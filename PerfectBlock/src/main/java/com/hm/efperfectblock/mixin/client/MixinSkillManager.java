package com.hm.efperfectblock.mixin.client;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Predicate;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.hm.efperfectblock.client.SkillEditorFilter;

import yesman.epicfight.api.data.reloader.SkillManager;
import yesman.epicfight.skill.Skill;

/**
 * 创造模式下 K 界面列技能走的是 {@code SkillManager#getSkills(Predicate)}（注册表全量 + 分类过滤）。
 * 这里在它返回后再摘掉 {@link SkillEditorFilter} 点名的技能。
 *
 * <p>安全性：{@code getSkills} 也被技能书等界面调用，所以只在
 * {@link SkillEditorFilter#isSkillEditorOpen()} 为真时才改动返回值；其余调用原样返回。
 * 本 mixin 只登记在 {@code efperfectblock.mixins.json} 的 {@code client} 段，
 * dedicated server 不会加载它（处理器里会用到 {@code Minecraft}）。</p>
 */
@Mixin(value = SkillManager.class, remap = false)
public class MixinSkillManager {
    @Inject(method = "getSkills", at = @At("RETURN"), cancellable = true, remap = false)
    private static void efperfectblock$hideSkillsInEditor(Predicate<Skill> predicate,
            CallbackInfoReturnable<Collection<Skill>> cir) {
        if (!SkillEditorFilter.isSkillEditorOpen()) {
            return;
        }

        Collection<Skill> all = cir.getReturnValue();

        if (all == null || all.isEmpty()) {
            return;
        }

        List<Skill> visible = new ArrayList<>(all.size());

        for (Skill skill : all) {
            if (!SkillEditorFilter.isHidden(skill)) {
                visible.add(skill);
            }
        }

        // 没命中隐藏项时保持原集合引用，别让别的调用方看到类型/实现被换掉
        if (visible.size() != all.size()) {
            cir.setReturnValue(visible);
        }
    }
}
