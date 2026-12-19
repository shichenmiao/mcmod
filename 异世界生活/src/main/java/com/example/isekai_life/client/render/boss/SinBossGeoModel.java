package com.example.isekai_life.client.render.boss;

import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.entity.boss.AbstractSinBossEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

/**
 * 大罪 Boss 通用 GeckoLib 模型定位器。
 *
 * <p>按 bossId 约定资源路径，所有 GeckoLib 大罪 Boss 共用同一套目录规则：</p>
 * <ul>
 *   <li>模型：{@code geo/entity/boss/<bossId>.geo.json}</li>
 *   <li>贴图：{@code textures/entity/boss/<bossId>_geo.png}</li>
 *   <li>动画：{@code animations/entity/boss/<bossId>.animation.json}</li>
 * </ul>
 */
public class SinBossGeoModel<T extends AbstractSinBossEntity> extends GeoModel<T> {

    private final ResourceLocation model;
    private final ResourceLocation texture;
    private final ResourceLocation animation;

    public SinBossGeoModel(String bossId) {
        this.model = ResourceLocation.fromNamespaceAndPath(
                IsekaiLife.MOD_ID, "geo/entity/boss/" + bossId + ".geo.json");
        this.texture = ResourceLocation.fromNamespaceAndPath(
                IsekaiLife.MOD_ID, "textures/entity/boss/" + bossId + "_geo.png");
        this.animation = ResourceLocation.fromNamespaceAndPath(
                IsekaiLife.MOD_ID, "animations/entity/boss/" + bossId + ".animation.json");
    }

    @Override
    public ResourceLocation getModelResource(T animatable) {
        return this.model;
    }

    @Override
    public ResourceLocation getTextureResource(T animatable) {
        return this.texture;
    }

    @Override
    public ResourceLocation getAnimationResource(T animatable) {
        return this.animation;
    }
}
