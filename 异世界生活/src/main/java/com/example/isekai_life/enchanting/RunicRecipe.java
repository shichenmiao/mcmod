package com.example.isekai_life.enchanting;

import com.example.isekai_life.profession.*;
import com.google.gson.JsonObject;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.Level;
import net.minecraftforge.registries.*;

public final class RunicRecipe extends ShapelessRecipe {
    public static final DeferredRegister<RecipeSerializer<?>> RECIPES =
            DeferredRegister.create(ForgeRegistries.RECIPE_SERIALIZERS, "isekai_life");
    public static final RegistryObject<Serializer> TYPE = RECIPES.register("runesmith", Serializer::new);
    public static final RegistryObject<com.example.isekai_life.backpack.BackpackUpgradeRecipe.Serializer> BACKPACK_UPGRADE =
            RECIPES.register("backpack_upgrade", com.example.isekai_life.backpack.BackpackUpgradeRecipe.Serializer::new);

    public static void unlock(net.minecraft.server.level.ServerPlayer player, boolean active) {
        var recipes = new java.util.ArrayList<Recipe<?>>();
        for (var recipe : player.server.getRecipeManager().getAllRecipesFor(RecipeType.CRAFTING))
            if (recipe instanceof RunicRecipe) recipes.add(recipe);
        if (active) player.awardRecipes(recipes);
        else player.resetRecipes(recipes);
    }

    private RunicRecipe(ShapelessRecipe base) {
        super(base.getId(), base.getGroup(), base.category(), base.getResultItem(RegistryAccess.EMPTY), base.getIngredients());
    }

    @Override public RecipeSerializer<?> getSerializer() { return TYPE.get(); }

    @Override public boolean matches(CraftingContainer grid, Level level) {
        if (!super.matches(grid, level)) return false;
        if (level.isClientSide) return true;
        if (!(grid instanceof com.example.isekai_life.mixin.common.RunicGridAccessor access)) return false;
        var menu = access.isekaiLife$getMenu();
        for (var slot : menu.slots) {
            if (slot.container instanceof net.minecraft.world.entity.player.Inventory inv)
                return inv.player.containerMenu == menu && ProfessionData.has(inv.player,Profession.RUNESMITH);
        }
        return false;
    }

    public static final class Serializer implements RecipeSerializer<RunicRecipe> {
        private final ShapelessRecipe.Serializer vanilla = new ShapelessRecipe.Serializer();
        public RunicRecipe fromJson(ResourceLocation id, JsonObject json) {
            return new RunicRecipe(vanilla.fromJson(id,json));
        }
        public RunicRecipe fromNetwork(ResourceLocation id, FriendlyByteBuf buf) {
            return new RunicRecipe(vanilla.fromNetwork(id,buf));
        }
        public void toNetwork(FriendlyByteBuf buf, RunicRecipe recipe) { vanilla.toNetwork(buf,recipe); }
    }
}
