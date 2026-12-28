package com.example.isekai_life.backpack;

import com.example.isekai_life.enchanting.RunicRecipe;
import com.google.gson.JsonObject;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapedRecipe;

/**
 * 行囊无损进阶合成配方（继承 {@link ShapedRecipe}，因此 JEI 原生工作台分类可直接识别渲染）。
 *
 * <p>在工作台合成时自动检索 3×3 网格中的旧 {@link ItemBackpack}，
 * 通过 {@link BackpackData#upgrade(ItemStack, net.minecraft.world.item.Item)} 将内部全部主槽物品、
 * 功能插件、饰品挂件、过滤模式、织匠印记与自定义命名 100% 迁移至新行囊成品。</p>
 */
public final class BackpackUpgradeRecipe extends ShapedRecipe {

    public BackpackUpgradeRecipe(ShapedRecipe base) {
        super(base.getId(), base.getGroup(), base.category(),
                base.getWidth(), base.getHeight(), base.getIngredients(),
                base.getResultItem(RegistryAccess.EMPTY), base.showNotification());
    }

    @Override
    public ItemStack assemble(CraftingContainer container, RegistryAccess access) {
        ItemStack resultTemplate = super.assemble(container, access);
        if (resultTemplate.isEmpty()) {
            return ItemStack.EMPTY;
        }
        for (int i = 0; i < container.getContainerSize(); i++) {
            ItemStack slot = container.getItem(i);
            if (!slot.isEmpty() && slot.getItem() instanceof ItemBackpack) {
                return BackpackData.upgrade(slot, resultTemplate.getItem());
            }
        }
        return resultTemplate;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return RunicRecipe.BACKPACK_UPGRADE.get();
    }

    public static final class Serializer implements RecipeSerializer<BackpackUpgradeRecipe> {
        private final ShapedRecipe.Serializer vanilla = new ShapedRecipe.Serializer();

        @Override
        public BackpackUpgradeRecipe fromJson(ResourceLocation id, JsonObject json) {
            return new BackpackUpgradeRecipe(this.vanilla.fromJson(id, json));
        }

        @Override
        public BackpackUpgradeRecipe fromNetwork(ResourceLocation id, FriendlyByteBuf buf) {
            return new BackpackUpgradeRecipe(this.vanilla.fromNetwork(id, buf));
        }

        @Override
        public void toNetwork(FriendlyByteBuf buf, BackpackUpgradeRecipe recipe) {
            this.vanilla.toNetwork(buf, recipe);
        }
    }
}
