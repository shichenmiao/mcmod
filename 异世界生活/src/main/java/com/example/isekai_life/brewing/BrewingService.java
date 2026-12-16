package com.example.isekai_life.brewing;

import com.example.isekai_life.Config;
import com.example.isekai_life.profession.AlchemistRules;
import com.example.isekai_life.profession.AlchemistTalentRules;
import com.example.isekai_life.profession.Profession;
import com.example.isekai_life.profession.ProfessionData;
import com.example.isekai_life.profession.ProfessionTalentData;
import com.example.isekai_life.profession.ProfessionHandler;
import com.example.isekai_life.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 炼药锅的全部交互：加水 / 投料 / 装瓶 / 批量装瓶 / 倒掉 / 查看。
 *
 * <h2>装瓶模型（本轮重做）</h2>
 * 旧版是「魔药勺一挥，3 瓶全进背包」。现在改成原版的节奏：
 * <b>空玻璃瓶右键一次装一瓶，水面（渲染高度）随剩余瓶数等量下降</b>，装完最后一瓶锅自动清空。
 * 魔药勺保留为「批量装瓶」：把整锅一次装完，但仍要消耗等量的空玻璃瓶——产量加成
 * （等级 + 天赋）体现为同一桶水能装出更多瓶，而不是凭空多瓶子。
 *
 * <h2>成锅（锁定）发生在第一次装瓶那一刻</h2>
 * 投料阶段玩家随时可能还想补一剂增强剂，所以不能在投完药效剂时就把配方冻死。
 * 第一次用空瓶右键时才结算：效果、容器类型、总瓶数、炼药人快照一起冻结进 BlockEntity，
 * 之后每一瓶只是复制同一份数据——避免「同一锅不同瓶，效果跟着装瓶人的天赋变」。
 *
 * <h2>为什么交互全在方块上</h2>
 * 1.20.1 里右键方块会先调 {@code BlockState#use}，只有它返回 PASS 才轮到物品的
 * {@code useOn}。两边都写会走两遍逻辑，典型表现是「投一份材料扣两份」。
 * 所以规则是：<b>方块负责全部判定，物品只负责 tooltip 与耐久</b>。
 *
 * <h2>返回值的分寸</h2>
 * <ul>
 *   <li>真的做了事（加水/投料/装瓶/倒掉）：{@code SUCCESS}；</li>
 *   <li>手里是方块物品：{@code PASS}，让玩家能对着锅搭方块；</li>
 *   <li>重复投药力剂/药效剂：静默忽略，<b>不弹任何文字</b>（需求明确要求）；</li>
 *   <li>客户端一律 {@code SUCCESS}，判定全在服务端。</li>
 * </ul>
 */
public final class BrewingService {

    /** 增强剂自己算的时候的封顶：等级最高 III。 */
    private static final int MAX_AMPLIFIER = 2;
    /** 增强剂自己算的时候的时长封顶：20 分钟。 */
    private static final int MAX_DURATION_TICKS = 20 * 60 * 20;

    private BrewingService() {
    }

    // ==================================================================
    // 入口
    // ==================================================================

    public static InteractionResult interact(BlockState state, Level level, BlockPos pos,
                                             Player player, InteractionHand hand) {
        if (level.isClientSide) {
            // 客户端只负责「抬手 + 不再处理」，服务端才是唯一裁判
            return InteractionResult.SUCCESS;
        }
        BlockEntity entity = level.getBlockEntity(pos);
        if (!(entity instanceof BrewingCauldronBlockEntity cauldron)) {
            return InteractionResult.PASS;
        }

        ItemStack held = player.getItemInHand(hand);
        boolean water = state.getValue(BrewingCauldronBlock.WATER);
        boolean heat = CauldronHeat.isHeat(level, pos.below());

        // 1) 潜行 + 空手 = 倒掉。没有这个出口，投错一剂材料就只能砸锅。
        if (held.isEmpty() && player.isShiftKeyDown()) {
            dump(player, level, pos, state, cauldron, water);
            return InteractionResult.SUCCESS;
        }

        // 2) 水桶 = 加水
        if (held.is(Items.WATER_BUCKET)) {
            fill(player, level, pos, state, hand, held, water, cauldron);
            return InteractionResult.SUCCESS;
        }

        // 3) 空手 = 查看状态
        if (held.isEmpty()) {
            status(player, cauldron, water, heat);
            return InteractionResult.SUCCESS;
        }

        // 4) 空玻璃瓶 = 装一瓶（锅还没成药时，这一下同时完成「起锅/锁定」）
        if (held.is(ModItems.CONCENTRATED_STABILIZER.get())) {
            if (water && !cauldron.stabilized() && !cauldron.hasPotion()) {
                cauldron.stabilize();
                if (!player.isCreative()) held.shrink(1);
                player.displayClientMessage(Component.literal("凝萃稳定剂已投入 · 本锅免稀释"),true);
            } else player.displayClientMessage(Component.literal("请在加水后、成锅前放入一份稳定剂"),true);
            return InteractionResult.SUCCESS;
        }
        if (held.is(Items.GUNPOWDER) || held.is(Items.DRAGON_BREATH)) {
            player.displayClientMessage(Component.literal("请用空炼金弹壳分装成锅药液"),true);
            return InteractionResult.SUCCESS;
        }
        if (held.is(ModItems.RING_BASE.get())) {
            if (ProfessionData.has(player,Profession.ALCHEMIST) && cauldron.stabilized() && water
                    && (cauldron.hasPotion() || lockBrew(player,level,pos,cauldron,heat))
                    && cauldron.servings()==cauldron.batch() && cauldron.brewedEffects().size()==1) {
                var fx=cauldron.brewedEffects().get(0).getEffect();
                var id=net.minecraftforge.registries.ForgeRegistries.MOB_EFFECTS.getKey(fx);
                var ring=new ItemStack(ModItems.ALCHEMY_RING.get());
                if (id!=null && id.getNamespace().equals("minecraft") && Set.of("speed","strength","regeneration",
                        "jump_boost","night_vision","fire_resistance","water_breathing").contains(id.getPath())
                        && cauldron.brewedEffects().get(0).getAmplifier()==0
                        && ItemAlchemyRing.setStoredEffect(ring,id.toString())) {
                    if (!player.isCreative()) held.shrink(1);
                    player.getInventory().placeItemBackInInventory(ring);
                    finishPot(player,level,pos,state,cauldron);
                    return InteractionResult.SUCCESS;
                }
            }
            player.displayClientMessage(Component.literal("灌注需要炼药师、稳定剂与完整单效 I 级药液，且效果须可灌注"),true);
            return InteractionResult.SUCCESS;
        }
        if (held.is(Items.GLASS_BOTTLE) || (held.is(ModItems.OIL_JAR.get()) || held.is(ModItems.ALCHEMY_FLASK.get())
                || held.is(ModItems.ELIXIR_VIAL.get())) && net.minecraft.world.item.alchemy.PotionUtils.getMobEffects(held).isEmpty()) {
            bottle(player, level, pos, state, cauldron, held, hand, water, heat);
            return InteractionResult.SUCCESS;
        }

        // 5) 魔药勺 = 批量装瓶（整锅一次装完，消耗等量空瓶）
        if (held.is(ModItems.POTION_LADLE.get())) {
            ladleOut(player, level, pos, state, cauldron, held, hand, water, heat);
            return InteractionResult.SUCCESS;
        }

        // 6) 材料
        BrewingCatalog.Kind kind = BrewingCatalog.kindOf(held);
        if (kind == BrewingCatalog.Kind.NONE) {
            // 方块物品放行，让「对着锅搭方块」和原版容器一致；其余杂物给一句解释
            if (held.getItem() instanceof BlockItem) {
                return InteractionResult.PASS;
            }
            player.displayClientMessage(Component.translatable("isekai.message.brewing.not_ingredient",
                    held.getHoverName()).withStyle(ChatFormatting.GRAY), true);
            return InteractionResult.SUCCESS;
        }

        insert(player, level, pos, cauldron, held, kind, water, heat);
        return InteractionResult.SUCCESS;
    }

    // ==================================================================
    // 加水 / 查看 / 倒掉
    // ==================================================================

    private static void fill(Player player, Level level, BlockPos pos, BlockState state,
                             InteractionHand hand, ItemStack held, boolean water,
                             BrewingCauldronBlockEntity cauldron) {
        if (cauldron.hasPotion()) {
            // 成锅之后加水会把药水冲淡：先装完或倒掉
            player.displayClientMessage(Component.translatable("isekai.message.brewing.pot_active"), true);
            return;
        }
        if (water) {
            player.displayClientMessage(Component.translatable("isekai.message.brewing.already_water"), true);
            return;
        }
        level.setBlock(pos, state.setValue(BrewingCauldronBlock.WATER, Boolean.TRUE), Block.UPDATE_ALL);
        level.playSound(null, pos, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 1.0F, 1.0F);
        if (!player.getAbilities().instabuild) {
            player.setItemInHand(hand, new ItemStack(Items.BUCKET));
        }
        player.displayClientMessage(Component.translatable("isekai.message.brewing.filled"), true);
    }

    private static void status(Player player, BrewingCauldronBlockEntity cauldron,
                               boolean water, boolean heat) {
        if (cauldron.stabilized()) player.displayClientMessage(Component.literal("凝萃稳定剂 · 已投入，本锅免稀释"),false);
        Component waterText = Component.translatable(water
                ? "isekai.message.brewing.status.water_yes"
                : "isekai.message.brewing.status.water_no");
        Component heatText = Component.translatable(heat
                ? "isekai.message.brewing.status.heat_yes"
                : "isekai.message.brewing.status.heat_no");

        if (cauldron.hasPotion()) {
            // 成锅状态：重点从「投料」切到「还剩几瓶」
            player.displayClientMessage(Component.translatable("isekai.message.brewing.status.pot",
                    waterText, cauldron.potionType().displayNameComponent(), cauldron.servings()), false);
            return;
        }

        int talentBonus = AlchemistTalentRules.capacityBonus(ProfessionTalentData.learned(player));
        player.displayClientMessage(Component.translatable("isekai.message.brewing.status",
                waterText, heatText, cauldron.used(), cauldron.capacity(talentBonus),
                cauldron.effectAgents(), cauldron.enhancerAgents(), cauldron.modifierAgents()), false);
        if (!cauldron.effects().isEmpty()) {
            player.displayClientMessage(Component.translatable("isekai.message.brewing.status.effects",
                    describeEffects(cauldron.effects())).withStyle(ChatFormatting.GRAY), false);
        }
    }

    private static void dump(Player player, Level level, BlockPos pos, BlockState state,
                             BrewingCauldronBlockEntity cauldron, boolean water) {
        List<ItemStack> contents = cauldron.contentsAsStacks();
        if (contents.isEmpty() && !water) {
            player.displayClientMessage(Component.translatable("isekai.message.brewing.nothing_to_dump"), true);
            return;
        }
        for (ItemStack stack : contents) {
            if (!player.getInventory().add(stack)) {
                player.drop(stack, false);
            }
        }
        cauldron.clearContents();
        cauldron.refreshColor();
        cauldron.syncToClient();
        if (water) {
            level.setBlock(pos, state.setValue(BrewingCauldronBlock.WATER, Boolean.FALSE), Block.UPDATE_ALL);
        }
        level.playSound(null, pos, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 0.8F, 0.7F);
        player.displayClientMessage(Component.translatable("isekai.message.brewing.dumped", contents.size()), true);
    }

    // ==================================================================
    // 投料
    // ==================================================================

    private static void insert(Player player, Level level, BlockPos pos, BrewingCauldronBlockEntity cauldron,
                               ItemStack held, BrewingCatalog.Kind kind, boolean water, boolean heat) {
        if (!water) {
            player.displayClientMessage(Component.translatable("isekai.message.brewing.no_water"), true);
            return;
        }
        if (cauldron.hasPotion()) {
            // 配方已冻结：再投料不会进到这一锅药里
            player.displayClientMessage(Component.translatable("isekai.message.brewing.pot_active"), true);
            return;
        }
        if (!heat) {
            player.displayClientMessage(Component.translatable("isekai.message.brewing.no_heat"), true);
            return;
        }

        Item item = held.getItem();
        BrewingStage stage = switch (kind) {
            case POWER -> BrewingStage.POWER;
            case EFFECT -> BrewingStage.EFFECT;
            case MODIFIER -> BrewingStage.MODIFIER;
            default -> BrewingStage.ENHANCE;
        };

        Set<String> talents = ProfessionTalentData.learned(player);
        int capacityBonus = AlchemistTalentRules.capacityBonus(talents);
        int effectLimit = BrewingRules.MAX_EFFECT_AGENTS + AlchemistTalentRules.effectLimitBonus(talents);

        // 重复投放：只有药力剂与药效剂限制「同种一次」，增强剂/修饰剂可以重复投。
        // 按需求这里**不弹任何提示**——重复投就是没反应，锅里的状态不变。
        if (stage != BrewingStage.ENHANCE && stage != BrewingStage.MODIFIER
                && cauldron.contains(stage, item)) {
            return;
        }
        if (!cauldron.canInsert(stage, item, capacityBonus, effectLimit)) {
            String key = BrewingRules.rejectKey(stage, cauldron.powerAgents(), cauldron.effectAgents(),
                    cauldron.enhancerAgents(), cauldron.modifierAgents(),
                    cauldron.capacity(capacityBonus), effectLimit);
            player.displayClientMessage(Component.translatable(
                    key == null ? "isekai.message.brewing.rejected" : key), true);
            return;
        }

        BrewingRules.ModifierKind modifierKind = kind == BrewingCatalog.Kind.MODIFIER
                ? BrewingCatalog.modifierKind(item) : null;
        if (kind == BrewingCatalog.Kind.MODIFIER && !BrewingRules.canApplyModifier(modifierKind)) {
            // 修饰剂表与物品表不一致（只可能出现在改动过注册表的整合包里）
            player.displayClientMessage(Component.translatable("isekai.message.brewing.rejected"), true);
            return;
        }

        // 增强剂与转化剂要真能作用在锅里的某条药效上，否则拒绝投入。
        // 原版「抗火 + 萤石」「抗火 + 发酵蜘蛛眼」都没有配方，以前是投进去、什么也不发生，
        // 材料白扣——「材料认得、但这一瓶用不上」必须当场说清楚。
        if (kind == BrewingCatalog.Kind.ENHANCE || modifierKind == BrewingRules.ModifierKind.CORRUPT) {
            if (!hasAnyTarget(cauldron, item)) {
                player.displayClientMessage(Component.translatable(
                        kind == BrewingCatalog.Kind.ENHANCE
                                ? "isekai.message.brewing.enhance_no_target"
                                : "isekai.message.brewing.corrupt_no_target",
                        held.getHoverName()), true);
                return;
            }
        }

        // ⚠ 先取名字再扣数量：held 只有 1 个时 shrink 会把它变成空栈，
        // 之后 getHoverName() 会返回「空气」，提示就变成「已投入药力剂：空气」。
        Component itemName = held.getHoverName();

        cauldron.insert(stage, item, capacityBonus, effectLimit);
        cauldron.refreshColor();
        cauldron.syncToClient();
        if (!player.getAbilities().instabuild) {
            held.shrink(1);
        }
        cauldron.rememberBrewer(player.getUUID().toString(), player.getGameProfile().getName(),
                level.getGameTime());
        level.playSound(null, pos, SoundEvents.BREWING_STAND_BREW, SoundSource.BLOCKS, 0.35F, 1.4F);

        Component detail = detailFor(kind, item);
        player.displayClientMessage(Component.translatable("isekai.message.brewing.inserted",
                Component.translatable(stage.labelKey()), itemName, detail,
                cauldron.used(), cauldron.capacity(capacityBonus)), true);
    }

    /**
     * 锅里是否至少有一条药效能被这剂材料加工。
     *
     * <p>判定完全走酿造配方：先把每条药效的基准药水过一遍转化链（与 {@link #buildEffects}
     * 同序），再问「这瓶 + 这剂」有没有配方。所以「力量 + 萤石」放行、「抗火 + 萤石」拒绝，
     * 不需要在代码里写任何效果白名单——模组加了新配方也自动跟着变。</p>
     */
    private static boolean hasAnyTarget(BrewingCauldronBlockEntity cauldron, Item item) {
        for (Item agent : cauldron.effects()) {
            Potion base = BrewingCatalog.basePotion(agent);
            if (base == null) {
                continue;
            }
            for (Item modifier : cauldron.modifiers()) {
                if (BrewingCatalog.modifierKind(modifier) == BrewingRules.ModifierKind.CORRUPT) {
                    Potion corrupted = BrewingCatalog.mixPotion(base, modifier);
                    if (corrupted != null) {
                        base = corrupted;
                    }
                }
            }
            if (BrewingCatalog.mixPotion(base, item) != null) {
                return true;
            }
        }
        return false;
    }

    /** 投料成功时那半句补充说明：药效剂给药效名，修饰剂给形态/转化，增强剂给「延长/强化」。 */
    private static Component detailFor(BrewingCatalog.Kind kind, Item item) {
        if (kind == BrewingCatalog.Kind.EFFECT) {
            Potion potion = BrewingCatalog.basePotion(item);
            if (potion != null && !potion.getEffects().isEmpty()) {
                return Component.translatable("isekai.message.brewing.detail.effect",
                        describePotion(potion));
            }
            return Component.empty();
        }
        if (kind == BrewingCatalog.Kind.MODIFIER) {
            BrewingRules.ModifierKind modifier = BrewingCatalog.modifierKind(item);
            return Component.translatable(switch (modifier) {
                case SPLASH -> "isekai.message.brewing.detail.splash";
                case LINGERING -> "isekai.message.brewing.detail.lingering";
                default -> "isekai.message.brewing.detail.corrupt";
            });
        }
        if (kind == BrewingCatalog.Kind.ENHANCE) {
            BrewingRules.EnhanceKind enhance = BrewingCatalog.enhanceKind(item);
            if (enhance == null) {
                // 认不出语义就不猜：默认写成「延长」会误导
                return Component.empty();
            }
            return Component.translatable(enhance == BrewingRules.EnhanceKind.AMPLIFY
                    ? "isekai.message.brewing.detail.amplify"
                    : "isekai.message.brewing.detail.extend");
        }
        return Component.translatable("isekai.message.brewing.detail.power",
                Config.BREWING_CAPACITY_PER_POWER.get());
    }

    // ==================================================================
    // 装瓶
    // ==================================================================

    private static void bottle(Player player, Level level, BlockPos pos, BlockState state,
                               BrewingCauldronBlockEntity cauldron, ItemStack held, InteractionHand hand,
                               boolean water, boolean heat) {
        if (!water) {
            player.displayClientMessage(Component.translatable("isekai.message.brewing.no_water"), true);
            return;
        }
        if (!cauldron.hasPotion() && !lockBrew(player, level, pos, cauldron, heat)) {
            // lockBrew 已经给出原因（没配方 / 没热源），这里不用再提示
            return;
        }

        BrewedPotionType type=held.is(ModItems.OIL_JAR.get())?BrewedPotionType.OIL:
                held.is(ModItems.ALCHEMY_FLASK.get())?BrewedPotionType.FLASK:
                held.is(ModItems.ELIXIR_VIAL.get())?BrewedPotionType.ELIXIR:cauldron.potionType();
        int remaining = cauldron.takeOneServing();
        if (!player.getAbilities().instabuild) {
            held.shrink(1);
        }
        giveBottle(player,cauldron,type);
        level.playSound(null, pos, SoundEvents.BOTTLE_FILL, SoundSource.BLOCKS, 1.0F, 1.0F);
        cauldron.syncToClient();

        if (remaining <= 0) {
            finishPot(player, level, pos, state, cauldron);
            player.displayClientMessage(Component.translatable("isekai.message.brewing.pot_finished"), true);
        } else {
            player.displayClientMessage(Component.translatable("isekai.message.brewing.bottled", remaining), true);
        }
    }

    private static void ladleOut(Player player, Level level, BlockPos pos, BlockState state,
                                 BrewingCauldronBlockEntity cauldron, ItemStack ladle, InteractionHand hand,
                                 boolean water, boolean heat) {
        if (!water) {
            player.displayClientMessage(Component.translatable("isekai.message.brewing.no_water"), true);
            return;
        }
        if (!cauldron.hasPotion() && !lockBrew(player, level, pos, cauldron, heat)) {
            return;
        }

        int toFill = cauldron.servings();
        int bottles = countBottles(player);
        if (!player.getAbilities().instabuild && bottles < toFill) {
            player.displayClientMessage(Component.translatable("isekai.message.brewing.need_bottles", toFill), true);
            return;
        }
        if (!player.getAbilities().instabuild) {
            consumeBottles(player, toFill);
        }
        for (int i = 0; i < toFill; i++) {
            cauldron.takeOneServing();
            giveBottle(player,cauldron,cauldron.potionType());
        }
        level.playSound(null, pos, SoundEvents.BOTTLE_FILL, SoundSource.BLOCKS, 1.0F, 1.2F);
        if (!player.getAbilities().instabuild && ladle.isDamageableItem()) {
            ladle.hurtAndBreak(1, player, p -> p.broadcastBreakEvent(hand));
        }
        finishPot(player, level, pos, state, cauldron);
        player.displayClientMessage(Component.translatable("isekai.message.brewing.ladled", toFill), true);
    }

    /**
     * 第一次装瓶 = 起锅：结算效果、容器类型、总瓶数并冻结。
     *
     * @return {@code false} 表示还不具备起锅条件（提示已经发过）
     */
    private static boolean lockBrew(Player player, Level level, BlockPos pos,
                                    BrewingCauldronBlockEntity cauldron, boolean heat) {
        if (!BrewingRules.canBrew(cauldron.powerAgents(), cauldron.effectAgents())) {
            player.displayClientMessage(Component.translatable("isekai.message.brewing.need_recipe"), true);
            return false;
        }
        if (!heat) {
            // 熬药要火；装瓶（锅已成型）不需要——所以这条只在锁定时判
            player.displayClientMessage(Component.translatable("isekai.message.brewing.no_heat"), true);
            return false;
        }

        Set<String> talents = ProfessionTalentData.learned(player);
        List<MobEffectInstance> effects = buildEffects(cauldron,
                AlchemistTalentRules.durationMultiplier(talents));
        if (effects.isEmpty()) {
            // 理论上到不了：能投进去的药效剂一定带效果。留一条防线，免得产出「空药水」。
            player.displayClientMessage(Component.translatable("isekai.message.brewing.need_recipe"), true);
            return false;
        }

        // 经验按复杂度结算：必须赶在 clearIngredients 之前把计数取出来
        int effectCount = cauldron.effectAgents();
        int enhancerCount = cauldron.enhancerAgents();

        Profession profession = ProfessionData.profession(player);
        int level0 = ProfessionData.level(player);
        int yieldBonus = profession == Profession.ALCHEMIST
                ? AlchemistTalentRules.yieldBonus(talents) : 0;
        int servings = BrewingRules.potionsPerBrew(
                profession == Profession.ALCHEMIST ? level0 : 1, yieldBonus);
        int batch = level.getRandom().nextInt(0x10000);
        BrewerStamp stamp = BrewerStamp.of(player, profession, level0, level.getGameTime(), batch);

        cauldron.beginBrew(effects, BrewedPotionType.NORMAL, servings, stamp.save());
        // 材料已经变成药水：清掉投料清单（颜色保留，锅里的水仍是药色）
        cauldron.clearIngredients();

        // 熟练度在起锅那一刻结算一次，之后逐瓶装不再给
        if (profession == Profession.ALCHEMIST) {
            int gain = (int) Math.round(AlchemistRules.xpForBrew(effectCount, enhancerCount)
                    * AlchemistTalentRules.xpMultiplier(talents));
            int levels = ProfessionData.addXp(player, gain);
            if (levels > 0) {
                player.displayClientMessage(Component.translatable("isekai.message.profession.level_up",
                        profession.displayName(), ProfessionData.level(player),
                        BrewingRules.potionsPerBrew(ProfessionData.level(player),
                                AlchemistTalentRules.yieldBonus(
                                        ProfessionTalentData.learned(player)))), false);
            }
            if (player instanceof ServerPlayer serverPlayer) {
                ProfessionHandler.syncNow(serverPlayer);
            }
        }

        player.displayClientMessage(Component.translatable("isekai.message.brewing.pot_ready",
                servings, cauldron.potionType().displayNameComponent(), describe(effects)), false);
        return true;
    }

    /** 发一瓶（从冻结的效果与档案复制）。 */
    private static void giveBottle(Player player, BrewingCauldronBlockEntity cauldron,BrewedPotionType type) {
        BrewerStamp stamp = cauldron.stamp();
        boolean alchemist=stamp!=null && stamp.profession()==Profession.ALCHEMIST;
        boolean stable=cauldron.stabilized() || type==BrewedPotionType.OIL &&
                ProfessionData.has(player,Profession.ALCHEMIST) && ProfessionTalentData.has(player,com.example.isekai_life.profession.AlchemistTalent.VENOM_TEMPER);
        int count=cauldron.brewedEffects().size();
        double scale=BrewingRules.potency(alchemist,count,stable)*(type==BrewedPotionType.FLASK?.75:type==BrewedPotionType.ELIXIR?.60:1);
        var dose=cauldron.brewedEffects().stream().map(f->new MobEffectInstance(f.getEffect(),
                Math.max(1,(int)Math.round(f.getDuration()*scale)),BrewingRules.amplifier(f.getAmplifier(),alchemist,count,stable),
                f.isAmbient(),f.isVisible(),f.showIcon())).toList();
        ItemStack potion=type.create(dose,stamp);
        if (player instanceof net.minecraft.server.level.ServerPlayer brewer) {
            com.example.isekai_life.guild.merchant.GuildMerchant.resonance(brewer, cauldron.getBlockPos(), potion);
        }
        if (!player.getInventory().add(potion)) {
            player.drop(potion, false);
        }
    }

    /** 装完最后一瓶：水倒干、颜色复位、锅回到初始状态。 */
    private static void finishPot(Player player, Level level, BlockPos pos, BlockState state,
                                  BrewingCauldronBlockEntity cauldron) {
        cauldron.clearBrew();
        level.setBlock(pos, state.setValue(BrewingCauldronBlock.WATER, Boolean.FALSE), Block.UPDATE_ALL);
        cauldron.syncToClient();
    }

    private static int countBottles(Player player) {
        int count = 0;
        for (ItemStack stack : player.getInventory().items) {
            if (stack.is(Items.GLASS_BOTTLE)) {
                count += stack.getCount();
            }
        }
        for (ItemStack stack : player.getInventory().offhand) {
            if (stack.is(Items.GLASS_BOTTLE)) {
                count += stack.getCount();
            }
        }
        return count;
    }

    private static void consumeBottles(Player player, int amount) {
        int left = amount;
        for (int pass = 0; pass < 2 && left > 0; pass++) {
            List<ItemStack> slots = pass == 0
                    ? player.getInventory().items
                    : player.getInventory().offhand;
            for (ItemStack stack : slots) {
                if (left <= 0) {
                    return;
                }
                if (!stack.is(Items.GLASS_BOTTLE)) {
                    continue;
                }
                int take = Math.min(left, stack.getCount());
                stack.shrink(take);
                left -= take;
            }
        }
    }

    // ==================================================================
    // 效果结算
    // ==================================================================

    /**
     * 把「投进去的材料」算成一组效果。
     *
     * <p>顺序很关键：<b>先取基准药水，再对这一瓶依次应用转化剂与增强剂</b>。
     * 转化在前、增强在后，正好对应原版的配方链（迅捷 → 火药无关 → 转化成缓慢 → 红石延长）。
     * 反过来的话会让原版的差异化时长失效——夜视的「延长」是 9600 刻、剧毒的「延长」是 1800 刻，
     * 原版是逐瓶写死的，不是统一 ×2。</p>
     */
    private static List<MobEffectInstance> buildEffects(BrewingCauldronBlockEntity cauldron,
                                                        double durationMultiplier) {
        Map<MobEffect, MobEffectInstance> merged = new LinkedHashMap<>();
        for (Item agent : cauldron.effects()) {
            Potion base = BrewingCatalog.basePotion(agent);
            if (base == null) {
                continue;
            }
            // 转化剂（发酵蜘蛛眼）：换掉整瓶基准药水（迅捷 → 缓慢）
            for (Item modifier : cauldron.modifiers()) {
                if (BrewingCatalog.modifierKind(modifier) == BrewingRules.ModifierKind.CORRUPT) {
                    Potion corrupted = BrewingCatalog.mixPotion(base, modifier);
                    if (corrupted != null) {
                        base = corrupted;
                    }
                }
            }
            List<MobEffectInstance> current = copyEffects(base.getEffects());
            // 增强剂按原版链式推进：红石把「力量」变成「力量·延长」之后，下一剂要问的是
            // 「力量·延长 + 这剂」有没有配方，而不是回头再问最初那瓶。
            Potion currentPotion = base;
            for (Item enhancer : cauldron.enhancers()) {
                EnhanceResult result = applyEnhancer(current, currentPotion, base, enhancer);
                current = result.effects();
                currentPotion = result.potion();
            }
            for (MobEffectInstance instance : current) {
                mergeStrongest(merged, scaleDuration(instance, durationMultiplier));
            }
        }
        return new ArrayList<>(merged.values());
    }

    /** 折叠容器修饰剂：火药 → 喷溅，龙息 → 滞留，以最后一次为准。 */
    public static BrewedPotionType potionTypeOf(BrewingCauldronBlockEntity cauldron) {
        BrewedPotionType type = BrewedPotionType.NORMAL;
        for (Item modifier : cauldron.modifiers()) {
            type = type.with(BrewingCatalog.modifierKind(modifier));
        }
        return type;
    }

    /**
     * 应用一剂增强剂。
     *
     * <p>规则只有两条，都以「原版有没有这条配方」为准：</p>
     * <ol>
     *   <li><b>这一瓶 + 这一剂有配方</b>（红石 → 力量·延长、萤石 → 力量 II）→ 直接照抄结果，
     *       时长与等级都是原版写的数，并把「当前药水」推进成结果瓶，下一剂从新那瓶继续问
     *       （这就是酿造台的链式行为）；</li>
     *   <li><b>没有配方</b> → 什么都不做。原版里「抗火 + 萤石」「夜视 + 萤石」「缓降 + 萤石」
     *       都不反应，以前按「强化 +1 级」外推会做出一瓶「抗火 II」——等级写了，效果一点没变，
     *       纯假信息。多效果药水本来就该逐条判：能强化的强化，不能的保持原样。</li>
     * </ol>
     */
    private static EnhanceResult applyEnhancer(List<MobEffectInstance> current, Potion currentPotion,
                                               Potion origin, Item enhancer) {
        BrewingRules.EnhanceKind kind = BrewingCatalog.enhanceKind(enhancer);
        if (kind == null) {
            // 认不出语义的材料不该进来（投料时已经拦过），真进来了也不猜
            return new EnhanceResult(current, currentPotion);
        }

        Potion direct = BrewingCatalog.mixPotion(currentPotion, enhancer);
        if (direct != null && matchesBase(current, currentPotion)
                && sameEffectIds(current, direct.getEffects())) {
            return new EnhanceResult(copyEffects(direct.getEffects()), direct);
        }

        // 当前这一瓶没配方：若「原始基准」那瓶有配方，说明这条效果线支持这剂增强剂，
        // 只是已经被前一剂改过（例如先萤石再红石）。这时按原版的倍率/增量外推，
        // 而不是硬编 ×2 / +1——夜视的延长是 9600/3600 ≈ 2.67 倍，剧毒是 2 倍。
        Potion reference = BrewingCatalog.mixPotion(origin, enhancer);
        if (reference == null) {
            return new EnhanceResult(current, currentPotion);
        }

        double factor = 2.0D;
        int delta = 1;
        if (!reference.getEffects().isEmpty() && !origin.getEffects().isEmpty()) {
            MobEffectInstance before = origin.getEffects().get(0);
            MobEffectInstance after = reference.getEffects().get(0);
            if (before.getEffect() == after.getEffect()) {
                if (after.getDuration() > before.getDuration()) {
                    factor = after.getDuration() / (double) before.getDuration();
                }
                delta = Math.max(1, after.getAmplifier() - before.getAmplifier());
            }
        }

        List<MobEffectInstance> next = new ArrayList<>();
        for (MobEffectInstance instance : current) {
            int duration = instance.getDuration();
            int amplifier = instance.getAmplifier();
            if (kind == BrewingRules.EnhanceKind.AMPLIFY) {
                amplifier = Math.min(MAX_AMPLIFIER, amplifier + delta);
            } else {
                duration = (int) Math.min(MAX_DURATION_TICKS, Math.round(duration * factor));
            }
            next.add(new MobEffectInstance(instance.getEffect(), duration, amplifier,
                    instance.isAmbient(), instance.isVisible(), instance.showIcon()));
        }
        return new EnhanceResult(next, currentPotion);
    }

    /** 增强剂作用后的「效果 + 当前药水」；当前药水决定下一剂该问哪条配方。 */
    private record EnhanceResult(List<MobEffectInstance> effects, Potion potion) {
    }

    private static List<MobEffectInstance> copyEffects(List<MobEffectInstance> source) {
        List<MobEffectInstance> copy = new ArrayList<>();
        for (MobEffectInstance instance : source) {
            copy.add(new MobEffectInstance(instance));
        }
        return copy;
    }

    /** 当前效果是否还是「基准药水原样」（没人动过）。 */
    private static boolean matchesBase(List<MobEffectInstance> current, Potion base) {
        List<MobEffectInstance> origin = base.getEffects();
        if (origin.size() != current.size()) {
            return false;
        }
        for (int i = 0; i < origin.size(); i++) {
            MobEffectInstance a = origin.get(i);
            MobEffectInstance b = current.get(i);
            if (a.getEffect() != b.getEffect()
                    || a.getAmplifier() != b.getAmplifier()
                    || a.getDuration() != b.getDuration()) {
                return false;
            }
        }
        return true;
    }

    private static boolean sameEffectIds(List<MobEffectInstance> a, List<MobEffectInstance> b) {
        if (a.size() != b.size()) {
            return false;
        }
        for (MobEffectInstance instance : a) {
            boolean found = false;
            for (MobEffectInstance other : b) {
                if (instance.getEffect() == other.getEffect()) {
                    found = true;
                    break;
                }
            }
            if (!found) {
                return false;
            }
        }
        return true;
    }

    /** 多效果合并：同一种效果取「等级更高；同级取时长更长」的那份。 */
    private static void mergeStrongest(Map<MobEffect, MobEffectInstance> merged, MobEffectInstance candidate) {
        MobEffectInstance existing = merged.get(candidate.getEffect());
        if (existing == null) {
            merged.put(candidate.getEffect(), candidate);
            return;
        }
        boolean better = candidate.getAmplifier() > existing.getAmplifier()
                || (candidate.getAmplifier() == existing.getAmplifier()
                && candidate.getDuration() > existing.getDuration());
        if (better) {
            merged.put(candidate.getEffect(), candidate);
        }
    }

    /**
     * 天赋给的时长加成。只放大时长，不动等级——等级由增强剂决定，
     * 天赋再动等级会让「强效」这门数值完全由副职业掌控，与主职业的边界就糊了。
     */
    private static MobEffectInstance scaleDuration(MobEffectInstance instance, double multiplier) {
        if (multiplier <= 1.0D) {
            return instance;
        }
        int duration = (int) Math.min(MAX_DURATION_TICKS, Math.round(instance.getDuration() * multiplier));
        return new MobEffectInstance(instance.getEffect(), duration, instance.getAmplifier(),
                instance.isAmbient(), instance.isVisible(), instance.showIcon());
    }

    // ==================================================================
    // 文案辅助
    // ==================================================================

    /** 「夜视、抗火」——效果名用原版翻译，界面与提示都读这一份。 */
    private static Component describePotion(Potion potion) {
        List<Component> names = new ArrayList<>();
        for (MobEffectInstance instance : potion.getEffects()) {
            names.add(instance.getEffect().getDisplayName());
        }
        return join(names);
    }

    private static Component describeEffects(List<Item> agents) {
        List<Component> names = new ArrayList<>();
        for (Item item : agents) {
            Potion potion = BrewingCatalog.basePotion(item);
            if (potion == null) {
                continue;
            }
            names.add(describePotion(potion));
        }
        return join(names);
    }

    private static Component describe(List<MobEffectInstance> effects) {
        List<Component> names = new ArrayList<>();
        for (MobEffectInstance instance : effects) {
            names.add(instance.getEffect().getDisplayName());
        }
        return join(names);
    }

    private static Component join(List<Component> parts) {
        if (parts.isEmpty()) {
            return Component.empty();
        }
        Component result = parts.get(0);
        for (int i = 1; i < parts.size(); i++) {
            result = Component.translatable("isekai.message.brewing.list_separator", result, parts.get(i));
        }
        return result;
    }

    /** 命令用：这一锅会产出什么（不消耗任何东西）。{@code durationMultiplier} 传玩家的天赋倍率。 */
    public static List<MobEffectInstance> preview(BrewingCauldronBlockEntity cauldron,
                                                  double durationMultiplier) {
        return buildEffects(cauldron, durationMultiplier);
    }
}
