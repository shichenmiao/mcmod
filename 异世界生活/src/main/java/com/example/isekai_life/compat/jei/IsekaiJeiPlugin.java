package com.example.isekai_life.compat.jei;

import com.example.isekai_life.brewing.*;
import com.example.isekai_life.weaving.SourceLoomBlockEntity;
import com.example.isekai_life.registry.ModItems;
import mezz.jei.api.*;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.registration.*;
import mezz.jei.api.recipe.*;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraftforge.registries.ForgeRegistries;
import java.util.*;

/** JEI discovers this class itself. Never referenced from common mod bootstrap. */
@JeiPlugin
public final class IsekaiJeiPlugin implements IModPlugin {
    public record WorkshopRecipe(List<ItemStack> inputs,ItemStack output,String note) {}
    private static final RecipeType<WorkshopRecipe> BREW=RecipeType.create("isekai_life","cauldron",WorkshopRecipe.class);
    private static final RecipeType<WorkshopRecipe> LOOM=RecipeType.create("isekai_life","source_loom",WorkshopRecipe.class);
    public ResourceLocation getPluginUid() { return new ResourceLocation("isekai_life","workshops"); }
    public void registerCategories(IRecipeCategoryRegistration r) {
        var gui=r.getJeiHelpers().getGuiHelper();
        r.addRecipeCategories(new Category(gui,BREW,"炼药锅熬制",new ItemStack(ModItems.BREWING_CAULDRON.get())),
                new Category(gui,LOOM,"魔源织机编织",new ItemStack(ModItems.SOURCE_LOOM.get())));
    }
    public void registerRecipeCatalysts(IRecipeCatalystRegistration r) {
        r.addRecipeCatalyst(new ItemStack(ModItems.BREWING_CAULDRON.get()),BREW);
        r.addRecipeCatalyst(new ItemStack(ModItems.SOURCE_LOOM.get()),LOOM);
    }
    public void registerRecipes(IRecipeRegistration r) {
        List<WorkshopRecipe> loom=new ArrayList<>();
        List<ItemStack> inputs=new ArrayList<>(List.of(new ItemStack(Items.STRING),new ItemStack(ModItems.MAGE_THREAD.get()),
                new ItemStack(ModItems.ASTRAL_SILK.get()),new ItemStack(ModItems.SHADOW_WEAVE.get())));
        for(int tier=1;tier<=2;tier++) {
            var pouch=new ItemStack(ModItems.POTION_POUCH.get());pouch.getOrCreateTag().putInt("PouchTier",tier);inputs.add(pouch);
        }
        inputs.add(new ItemStack(ModItems.COARSE_BACKPACK.get()));
        inputs.add(new ItemStack(ModItems.MAGEWEAVE_BACKPACK.get()));
        for(var input:inputs) for(var output:List.of(SourceLoomBlockEntity.result(input),SourceLoomBlockEntity.alternate(input))) {
            if(!output.isEmpty()) loom.add(new WorkshopRecipe(List.of(input),output,
                    "常规消耗 100 魔源；无新生魔艺时用 2 青金石供能。高阶需编织工；披风分支在织机中选择，药袋与行囊升级均完整保留内部物品。"));
        }
        r.addRecipes(LOOM,loom);
        List<WorkshopRecipe> brew=new ArrayList<>();
        for(var item:ForgeRegistries.ITEMS.getValues()) {
            var kind=BrewingCatalog.kindOf(item);
            if(kind==BrewingCatalog.Kind.NONE) continue;
            var potion=BrewingCatalog.basePotion(item);
            ItemStack output=potion==null?ItemStack.EMPTY:BrewedPotionType.NORMAL.create(potion.getEffects(),null);
            String note=switch(kind) {
                case POWER -> "药力剂：在有水且加热的锅中投入，增加药力容量，然后加入药效剂。";
                case EFFECT -> "药效剂：药力充足时投入，添加该药效。图示为基础效果；成品强度由配方、职业和稳定度决定。成锅后用容器分装。";
                case ENHANCE -> "增强剂：作用于锅内已有效果；依照实际酿造配方延长或强化，无对应配方的效果不会改变。";
                case MODIFIER -> "转化剂：转化锅内兼容药效（例如发酵蜘蛛眼）；需已有可转化的效果。";
                default -> "";
            };
            brew.add(new WorkshopRecipe(List.of(new ItemStack(item)),output,note));
        }
        brew.add(new WorkshopRecipe(List.of(new ItemStack(ModItems.CONCENTRATED_STABILIZER.get())),ItemStack.EMPTY,"浓缩稳定剂用于稳定锅药液；依照炼药锅当前阶段和职业条件操作。"));
        var example=net.minecraft.world.item.alchemy.Potions.SWIFTNESS.getEffects();
        for(var type:List.of(BrewedPotionType.NORMAL,BrewedPotionType.OIL,BrewedPotionType.FLASK,BrewedPotionType.ELIXIR)) {
            Item container=type==BrewedPotionType.NORMAL?Items.GLASS_BOTTLE:type.item();
            brew.add(new WorkshopRecipe(List.of(new ItemStack(container)),type.create(example,null),
                    "容器分装：手持空容器右键已完成的锅药液。输出以迅捷为示例，继承实际锅内效果；弹壳药效系数 75%，秘药 60%，油罐用于涂刃。火药和龙息不可直接投入锅中。"));
        }
        r.addRecipes(BREW,brew);
        info(r,"炼药锅：加水、加热，依次投入药力剂和药效剂；增强剂调整效果，完成后用玻璃瓶或专用空容器分装。按 U 查看本页投料与容器说明。",ModItems.BREWING_CAULDRON.get(),ModItems.POTION_LADLE.get());
        info(r,"魔源织机：放入线或织物，选择编织或披风分支。需要魔源；未安装新生魔艺时消耗青金石。高阶织物、药袋及行囊升级需要编织工。",ModItems.SOURCE_LOOM.get(),ModItems.MAGE_THREAD.get(),ModItems.ASTRAL_SILK.get(),ModItems.SHADOW_WEAVE.get(),ModItems.POTION_POUCH.get());
        info(r,"异世界行囊：佩戴于独立 Curios 行囊槽（pack），按 B 键或手持右键打开。粗布行囊可在魔源织机依次无损升级为魔纹行囊、星辉行囊，再在工作台分支进化为 54 格次元折跃行囊或 6 款副职业专属行囊。右侧侧翼可安装功能插件及挂扣饰品（兼容永效炼金戒指与旅人护符）。",
                ModItems.COARSE_BACKPACK.get(),ModItems.MAGEWEAVE_BACKPACK.get(),ModItems.ASTRAL_BACKPACK.get(),ModItems.DIMENSIONAL_BACKPACK.get(),
                ModItems.MINER_BACKPACK.get(),ModItems.ALCHEMIST_BACKPACK.get(),ModItems.FORGESMITH_BACKPACK.get(),ModItems.CHEF_BACKPACK.get(),ModItems.RUNESMITH_BACKPACK.get(),ModItems.WEAVER_BACKPACK.get(),
                ModItems.PLUGIN_MAGNET.get(),ModItems.PLUGIN_FILTER.get(),ModItems.PLUGIN_REFILL.get(),ModItems.PLUGIN_STACK.get(),ModItems.PLUGIN_VOID.get(),
                ModItems.CHARM_WIND_BELL.get(),ModItems.CHARM_MINER_LANTERN.get(),ModItems.CHARM_LUCKY_CAT_BELL.get(),ModItems.CHARM_SENIOR_BADGE.get(),ModItems.CHARM_FEATHER_CLASP.get());
        info(r,"灵质铭刻：在附魔台放入单件武器或铭文载体与刻凿。每格敲击三次消耗一个刻凿，完整挖出图案获得词条；部件铭刻页可镶嵌。匠魂工具可获得兼容的匠魂强化。原生词条可拖入背包中的手札或空符文宝石，宝石再嵌入工具宝石孔。手持手札点击讲台研究自研词条，书架提供共鸣。",Items.ENCHANTING_TABLE,Items.LECTERN,ModItems.AETHER_CHISEL.get(),ModItems.INSCRIPTION_TOME.get(),ModItems.INSCRIPTION_CODEX.get(),ModItems.INSCRIPTION_GRIMOIRE.get(),ModItems.RUNE_GEM.get());
        info(r,"公会设施：使用公会基石建立公会据点，委托板用于查看、接取和提交公会委托；按界面要求提交材料或完成目标领取报酬。",ModItems.CORNERSTONE.get(),ModItems.GUILD_BOARD.get());
        info(r,"七宗罪饰品：装备至兼容的饰品槽后生效，各自拥有特殊收益与代价。具体触发条件、冷却和效果见物品提示；装备前留意职业及槽位限制。",ModItems.ENDLESS_HUNGER.get(),ModItems.FURNACE_OF_WRATH.get(),ModItems.GAMBLER_ABYSS.get(),ModItems.NINE_LIVES_CAT_TAIL.get(),ModItems.CROWN_OF_PERMAFROST.get(),ModItems.BEWITCHING_VENOM.get(),ModItems.TRUE_DELUSION.get());
        info(r,"行军宴席补给箱：长按使用 3 秒，在身前空地布置蛋糕宴席并消耗一个箱子。宴席继承制作人的厨师印记与盛宴等级；前方需要有支撑地面及空位。",ModItems.FIELD_FEAST_CRATE.get());
        info(r,"炼金容器：空油罐、炼金弹壳或秘药瓶可在成锅后右键分装。刃油用于涂抹武器；弹壳投掷触发；秘药快速饮用。药效由锅内配方决定。",ModItems.OIL_JAR.get(),ModItems.ALCHEMY_FLASK.get(),ModItems.ELIXIR_VIAL.get(),ModItems.BREWED_POTION.get());
        info(r,"异世界生活手账用于查看角色成长与职业信息；技能卷轴与精通法典用于对应成长系统，具体使用要求见物品提示。",ModItems.ISEKAI_LEDGER.get(),ModItems.SKILL_POINT_SCROLL.get(),ModItems.MASTERY_CODEX.get());
    }
    private static void info(IRecipeRegistration r,String text,Item... items) {
        r.addIngredientInfo(Arrays.stream(items).map(ItemStack::new).toList(),VanillaTypes.ITEM_STACK,Component.literal(text));
    }
    private static final class Category implements IRecipeCategory<WorkshopRecipe> {
        private final RecipeType<WorkshopRecipe> type;
        private final Component title;
        private final IDrawable background,icon;
        Category(IGuiHelper gui,RecipeType<WorkshopRecipe> type,String title,ItemStack icon) {
            this.type=type;this.title=Component.literal(title);this.background=gui.createBlankDrawable(170,114);
            this.icon=gui.createDrawableIngredient(VanillaTypes.ITEM_STACK,icon);
        }
        public RecipeType<WorkshopRecipe> getRecipeType(){return type;}
        public Component getTitle(){return title;}
        public IDrawable getBackground(){return background;}
        public IDrawable getIcon(){return icon;}
        public void setRecipe(IRecipeLayoutBuilder b,WorkshopRecipe recipe,IFocusGroup focus) {
            for(int i=0;i<recipe.inputs().size();i++) b.addSlot(RecipeIngredientRole.INPUT,8+i*20,5).addItemStack(recipe.inputs().get(i));
            if(!recipe.output().isEmpty()) b.addSlot(RecipeIngredientRole.OUTPUT,140,5).addItemStack(recipe.output());
        }
        public void draw(WorkshopRecipe recipe,IRecipeSlotsView slots,GuiGraphics g,double mx,double my) {
            var font=Minecraft.getInstance().font;
            g.drawString(font,recipe.output().isEmpty()?"投料步骤":"→",80,9,0xff555555,false);
            g.drawWordWrap(font,Component.literal(recipe.note()),4,30,162,0xff333333);
        }
    }
}
