package com.example.isekai_life.item;

import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.data.PlayerData;
import com.example.isekai_life.oath.BloodOath;
import com.example.isekai_life.skill.BeastRules;
import com.example.isekai_life.skill.BeastStableHandler;
import com.example.isekai_life.skill.BeastStableState;
import com.example.isekai_life.skill.SkillNode;
import com.example.isekai_life.skill.SkillTreeData;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * 「灵魂契约」：游侠把野兽收进兽栏的入口物品。
 *
 * <h2>收服条件（服务端全部重判）</h2>
 * <ol>
 *   <li>持有者是游侠，且已学会 {@link SkillNode#BEAST_PACT}；</li>
 *   <li>目标是数据包标签 {@code isekai_life:soul_beast_targets}（Boss 魂兽，占 2 格）
 *       或 {@code isekai_life:tameable_beasts}（普通可契约动物）；</li>
 *   <li>已经是目标自己驯服的 {@link TamableAnimal} 时跳过血量门槛（自己的伙伴直接签约）；</li>
 *   <li>野生 / Boss 目标必须被压制到最大生命 25% 以下
 *       （{@link BeastRules#SOUL_PACT_HP_THRESHOLD}）；</li>
 *   <li>兽栏放得下（{@link BeastStableState#canFit(boolean)}）。</li>
 * </ol>
 *
 * <h2>为什么用实体类型标签而不是写死 if (entity instanceof Wolf)</h2>
 * <p>写死 instanceof 有三宗罪：整合包里他模组的变种收不了、加物种要改 Java、
 * 数据包作者没法给自家生物开权限。用 {@code tags/entity_types/*.json} 后，
 * 「哪些能收」是纯数据，服务端重载数据包就能改。</p>
 *
 * <h2>为什么收服前要 stripSpatialTags</h2>
 * <p>见 {@link BeastStableState#stripSpatialTags(CompoundTag)}：位置/速度/朝向/维度/UUID
 * 留着会让兽在出战时被刷回旧坐标，或者两个同 UUID 实体互相顶掉。</p>
 */
public class ItemSoulPactContract extends Item {

    private static final TagKey<EntityType<?>> SOUL_BEAST_TARGETS = TagKey.create(
            Registries.ENTITY_TYPE, new ResourceLocation(IsekaiLife.MOD_ID, "soul_beast_targets"));
    private static final TagKey<EntityType<?>> TAMEABLE_BEASTS = TagKey.create(
            Registries.ENTITY_TYPE, new ResourceLocation(IsekaiLife.MOD_ID, "tameable_beasts"));

    /** 实体 ForgeData 上的主人标记（与 {@code BeastStableHandler} 共用同一个键）。 */
    public static final String KEY_BEAST_OWNER = "isekai:beast_owner";

    public ItemSoulPactContract(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target,
                                                  InteractionHand hand) {
        Level level = player.level();
        if (level.isClientSide) {
            // 客户端只负责挥手；真正的判定全在服务端
            return InteractionResult.SUCCESS;
        }
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResult.PASS;
        }

        // 1) 职业门禁：游侠 + 已学「野兽契约」节点
        if (PlayerData.getOath(player) != BloodOath.RANGER) {
            notify(player, "只有游侠能使用灵魂契约");
            return InteractionResult.FAIL;
        }
        if (!SkillTreeData.has(player, SkillNode.BEAST_PACT)) {
            notify(player, "需要先学会游侠的「野兽契约」");
            return InteractionResult.FAIL;
        }

        // 2) 目标合法性：Boss 标签 / 可契约动物标签 / 自己已驯服的伙伴
        boolean isBossSoul = target.getType().is(SOUL_BEAST_TARGETS);
        boolean taggedTameable = target.getType().is(TAMEABLE_BEASTS);
        boolean ownedByPlayer = target instanceof TamableAnimal tamable
                && tamable.isTame()
                && tamable.getOwnerUUID() != null
                && tamable.getOwnerUUID().equals(player.getUUID());

        if (!isBossSoul && !taggedTameable && !ownedByPlayer) {
            // 不是契约对象时返回 PASS：玩家手里拿着契约也能对箱子/村民正常右键
            return InteractionResult.PASS;
        }
        if (target instanceof TamableAnimal tamable && tamable.isTame()
                && tamable.getOwnerUUID() != null && !tamable.getOwnerUUID().equals(player.getUUID())) {
            notify(player, "这只生物已经是别人的伙伴");
            return InteractionResult.FAIL;
        }
        if (target.getPersistentData().contains(KEY_BEAST_OWNER)) {
            notify(player, "这只生物已被契约，无法再次收服");
            return InteractionResult.FAIL;
        }

        // 3) 血量门槛：野生 / Boss 必须先压制；自己的伙伴直接签约
        if (!ownedByPlayer) {
            float maxHealth = target.getMaxHealth();
            if (maxHealth <= 0.0F
                    || target.getHealth() / maxHealth > BeastRules.SOUL_PACT_HP_THRESHOLD) {
                notify(player, "目标还有余力，需压制到 25% 生命以下才能收服");
                return InteractionResult.FAIL;
            }
        }

        // 4) 兽栏空位（Boss 魂兽占 2 格）
        BeastStableState state = BeastStableState.load(serverPlayer);
        if (!state.canFit(isBossSoul)) {
            notify(player, isBossSoul
                    ? "兽栏空间不足：Boss 魂兽占 2 格"
                    : "兽栏已满，先放生一只或扩展容量");
            return InteractionResult.FAIL;
        }

        // 5) 抓取灵魂快照（先剥空间字段，再写入档案）
        CompoundTag snapshot = new CompoundTag();
        target.saveWithoutId(snapshot);
        BeastStableState.stripSpatialTags(snapshot);

        String entityType = EntityType.getKey(target.getType()).toString();
        String customName = target.hasCustomName() ? target.getCustomName().getString() : "";
        BeastStableState.BeastEntry entry = new BeastStableState.BeastEntry(
                target.getUUID(), entityType, customName, snapshot, isBossSoul);
        state.addEntry(entry);
        BeastStableState.save(serverPlayer, state);

        if (!player.getAbilities().instabuild) {
            stack.shrink(1);
        }
        String displayName = target.getDisplayName().getString();
        target.discard();

        notify(player, "已与「" + displayName + "」签订灵魂契约"
                + (isBossSoul ? "（Boss 魂兽 · 占 2 格）" : ""));
        // 立即推一次兽栏状态：玩家多半会马上打开界面确认
        BeastStableHandler.sync(serverPlayer);
        return InteractionResult.CONSUME;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.literal("游侠专用：对血量低于 25% 的野兽右键收服")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.literal("Boss 魂兽占 2 格，普通契约兽占 1 格")
                .withStyle(ChatFormatting.DARK_AQUA));
        tooltip.add(Component.literal("需要学会「野兽契约」节点")
                .withStyle(ChatFormatting.DARK_PURPLE));
    }

    private static void notify(Player player, String message) {
        player.displayClientMessage(Component.literal(message), true);
    }

    /** 供其它模块判断「这个实体类型是不是 Boss 魂兽」（避免标签 Key 重复创建）。 */
    public static boolean isSoulBeastType(EntityType<?> type) {
        return type != null && type.is(SOUL_BEAST_TARGETS);
    }

    /** 供其它模块判断「这个实体类型是不是普通可契约动物」。 */
    public static boolean isTameableBeastType(EntityType<?> type) {
        return type != null && type.is(TAMEABLE_BEASTS);
    }
}
