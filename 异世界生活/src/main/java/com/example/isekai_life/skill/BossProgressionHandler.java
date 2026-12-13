package com.example.isekai_life.skill;

import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.data.PlayerData;
import com.example.isekai_life.item.ItemMasteryCodex;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Boss 流程印记的<b>唯一</b>读写与发放入口。
 *
 * <h2>数据落在哪</h2>
 * 印记存进玩家持久化 NBT 的 {@code isekai:boss_marks}（{@code ListTag<StringTag>}），
 * 与技能点、职业等级同一层（{@link PlayerData#tag}），死亡克隆走 {@code PlayerData#copyFrom}
 * 的既有规则——所以「换物品栏/死亡重进」都不会把 Boss 进度洗掉。
 *
 * <h2>为什么需要「内存记伤害参与者」</h2>
 * 终极技能是<b>团队进度</b>：整合包里打 Boss 往往是几个人一起上，甚至有人只负责扛。
 * 如果只认「最后一击」的击杀者，奶位和坦克打完整场什么也拿不到——这是多人档最典型的坑。
 * 所以：
 * <ul>
 *   <li>{@link #onBossHurt} 在 Boss <b>每次</b>受伤时登记「谁参与了」（含投掷物、契约兽的主人）；</li>
 *   <li>{@link #onBossDeath} 结算时，把死亡点 <b>32 格内</b>的玩家分两类收进来：
 *       参与过伤害的，以及和击杀者同队（{@code isAlliedTo}）的；</li>
 *   <li>32 格是必须的过滤条件——否则「某人一年前打过一次凋灵」的印记会在他早已回主城时被补发，
 *       看起来像平白无故跳了个成就。</li>
 * </ul>
 *
 * <h2>映射从哪来</h2>
 * {@code entityId -> bossTag} 默认只认原版四个 Boss（末影龙 / 凋灵 / 监守者 / 远古守卫者），
 * 各自授权本模组的两条终局分支；整合包可以在配置里追加自己的 Boss。
 * 配置由主类通过 {@link #setEntityTagMapSupplier} 注入，格式见该方法注释。
 *
 * <p>⚠ 本类是<b>唯一</b>允许 import Minecraft 的 Boss 流程类：{@link BossProgressionGate}
 * 与 {@link SkillUnlockRequirement} 必须保持零 MC 依赖（裸 JVM 自检），改动时不要把
 * {@code ModList} / {@code Config} 漏进那两个类。</p>
 */
@Mod.EventBusSubscriber(modid = IsekaiLife.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class BossProgressionHandler {

    /** 印记列表的 NBT 键（{@code ListTag<StringTag>}）。 */
    public static final String NBT_BOSS_MARKS = "isekai:boss_marks";

    /** 结算时认可的横向半径（格）。超出这个范围的玩家不补发印记，理由见类注释。 */
    private static final double PARTICIPATION_RADIUS = 32.0D;

    /** 短暂内存表：bossEntityUUID -> 对它造成过伤害的 playerUUID。{@code ServerStoppedEvent} 清空。 */
    private static final Map<UUID, Set<UUID>> BOSS_DAMAGERS = new ConcurrentHashMap<>();

    /**
     * 原版 Boss 兜底映射：整合包没配任何东西时也能跑通。
     *
     * <p>每个 Boss 授权两条终局分支（同一条流派的 A/B 终端，玩家只会走其中一条），
     * 与 {@link SkillUnlockRequirement} 里的 bossTag 一一对应；四个 Boss 覆盖全部 6 组终端
     * 中的 4 组，剩下两组（刀锋主权者 / 铁巨像之外的分支）由整合包自定义 Boss 提供。</p>
     */
    private static final Map<String, List<String>> DEFAULT_ENTITY_TAGS = new LinkedHashMap<>();

    static {
        DEFAULT_ENTITY_TAGS.put("minecraft:ender_dragon", List.of("boss_astral_archon", "boss_fallen_seraph"));
        DEFAULT_ENTITY_TAGS.put("minecraft:wither", List.of("boss_crimson_lord", "boss_shadow_stalker"));
        DEFAULT_ENTITY_TAGS.put("minecraft:warden", List.of("boss_iron_colossus", "boss_blade_sovereign"));
        DEFAULT_ENTITY_TAGS.put("minecraft:elder_guardian", List.of("boss_apex_hunter"));
    }

    /** 技能树同步回调。默认直接推一遍，Wave 2 可以用 {@link #setSyncCallback} 换掉。 */
    private static volatile Consumer<ServerPlayer> syncCallback = SkillTreeHandler::sync;

    /** 配置里追加的 {@code entityId=bossTag[,bossTag]} 行；默认空（只用原版兜底）。 */
    private static volatile Supplier<List<String>> entityTagMapSupplier = List::of;

    private BossProgressionHandler() {
    }

    // ------------------------------------------------------------------
    // 配置注入
    // ------------------------------------------------------------------

    /** 换掉技能树同步实现（Wave 2 集成时调用；传 {@code null} 恢复默认）。 */
    public static void setSyncCallback(Consumer<ServerPlayer> callback) {
        syncCallback = callback == null ? SkillTreeHandler::sync : callback;
    }

    /**
     * 注入整合包自定义的 Boss 映射。
     *
     * <p>格式：每行 {@code "entityId=bossTag"}，多个 tag 用逗号分隔，例如</p>
     * <pre>
     *   "mymod:abyss_tyrant=boss_blade_sovereign,boss_iron_colossus"
     * </pre>
     *
     * <p>行内空串 / 缺 {@code =} / 两侧为空的行会被静默跳过——配置写错不该让整个监听器抛异常。</p>
     */
    public static void setEntityTagMapSupplier(Supplier<List<String>> supplier) {
        entityTagMapSupplier = supplier == null ? List::of : supplier;
    }

    // ------------------------------------------------------------------
    // 印记读写（供技能树 / 物品 / 命令使用）
    // ------------------------------------------------------------------

    /** 读全部印记（返回新的可变集合，调用方随便改不会影响 NBT）。 */
    public static Set<String> getUnlockedMarks(ServerPlayer player) {
        Set<String> marks = new HashSet<>();
        if (player == null) {
            return marks;
        }
        ListTag list = PlayerData.tag(player).getList(NBT_BOSS_MARKS, Tag.TAG_STRING);
        for (int i = 0; i < list.size(); i++) {
            marks.add(list.getString(i));
        }
        return marks;
    }

    /**
     * 写入一枚印记。
     *
     * @return {@code true} = 这次是新写入的；{@code false} = 已经有了（或参数非法），什么都没改
     */
    public static boolean grantMark(ServerPlayer player, String mark) {
        if (player == null || mark == null || mark.isEmpty()) {
            return false;
        }
        CompoundTag data = PlayerData.tag(player);
        ListTag list = data.getList(NBT_BOSS_MARKS, Tag.TAG_STRING);
        for (int i = 0; i < list.size(); i++) {
            if (mark.equals(list.getString(i))) {
                return false;
            }
        }
        list.add(StringTag.valueOf(mark));
        data.put(NBT_BOSS_MARKS, list);
        syncTo(player);
        return true;
    }

    /**
     * 学习终极节点时的「缺印记自动补票」。
     *
     * <p>训练点够了、前置也满足，但缺印记 → 看背包里有没有匹配的 {@link ItemMasteryCodex}
     * （对应职业秘典，或万能秘典），有就消耗 1 本、写入印记并放行。这条路径<b>只应该</b>
     * 由「学习技能」的服务端入口调用：它带副作用（销毁物品），不能放进任何纯判断里。</p>
     *
     * @return {@code true} = 允许学习（本来就有印记 / 门禁关闭 / 已消耗秘典）；
     *         {@code false} = 缺印记且没有可用秘典
     */
    public static boolean tryConsumeCodexForNode(ServerPlayer player, SkillNode node) {
        if (player == null || node == null) {
            return false;
        }
        SkillUnlockRequirement.Requirement req = SkillUnlockRequirement.of(node);
        if (req == null) {
            return true;
        }
        if (SkillUnlockRequirement.isUnlocked(node, getUnlockedMarks(player))) {
            return true;
        }

        ItemStack codex = findUsableCodex(player, req.codexId());
        if (codex.isEmpty()) {
            return false;
        }
        // 先读 id 再 shrink：shrink 到 0 之后 stack.isEmpty() 为真，读不到原来的 NBT。
        String usedId = ItemMasteryCodex.getCodexId(codex);
        // 创造模式不消耗：与 ItemMasteryCodex#use 保持同一个口径。
        if (!player.getAbilities().instabuild) {
            codex.shrink(1);
        }
        // 写职业秘典的 id（万能秘典也只解锁这一条职业线，不写 codex_universal）。
        grantMark(player, req.codexId());
        player.displayClientMessage(
                Component.translatable("isekai.codex.auto_consumed", usedId)
                        .withStyle(ChatFormatting.LIGHT_PURPLE),
                false);
        return true;
    }

    // ------------------------------------------------------------------
    // 事件：参与者登记 / 死亡结算 / 停服清理
    // ------------------------------------------------------------------

    @SubscribeEvent
    public static void onBossHurt(LivingHurtEvent event) {
        LivingEntity target = event.getEntity();
        if (target == null || target.level().isClientSide()) {
            return;
        }
        if (!isBossEntity(target)) {
            return;
        }
        ServerPlayer attacker = resolvePlayer(event.getSource());
        if (attacker == null) {
            return;
        }
        BOSS_DAMAGERS.computeIfAbsent(target.getUUID(), key -> ConcurrentHashMap.newKeySet())
                .add(attacker.getUUID());
    }

    @SubscribeEvent
    public static void onBossDeath(LivingDeathEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity == null || entity.level().isClientSide()) {
            return;
        }
        List<String> tags = bossTagsFor(entity);
        if (tags.isEmpty()) {
            // 高血量怪可能被 AssassinHandler.isBoss 判成 boss 而登记过参与者，
            // 但它没有映射 tag、发不出印记——这里也要清表，否则那条记录会留到停服。
            BOSS_DAMAGERS.remove(entity.getUUID());
            return;
        }
        if (!(entity.level() instanceof ServerLevel serverLevel)) {
            return;
        }

        UUID bossId = entity.getUUID();
        Set<UUID> damaging = BOSS_DAMAGERS.get(bossId);
        ServerPlayer killer = resolvePlayer(event.getSource());

        List<ServerPlayer> recipients = new ArrayList<>();
        for (ServerPlayer candidate : serverLevel.players()) {
            // 32 格过滤必须先做：跨维度/远距离的「历史参与者」不补发。
            if (candidate.distanceToSqr(entity) > PARTICIPATION_RADIUS * PARTICIPATION_RADIUS) {
                continue;
            }
            boolean participated = damaging != null && damaging.contains(candidate.getUUID());
            boolean killCredit = killer != null && (candidate == killer || candidate.isAlliedTo(killer));
            if (participated || killCredit) {
                recipients.add(candidate);
            }
        }

        // 无论有没有人符合条件都要清掉这张表：boss 已死，UUID 不会再用，留着只是泄漏。
        BOSS_DAMAGERS.remove(bossId);

        if (recipients.isEmpty()) {
            return;
        }

        Component hint = Component.translatable("isekai.boss.mark.granted",
                String.join(" / ", tags)).withStyle(ChatFormatting.LIGHT_PURPLE);
        for (ServerPlayer recipient : recipients) {
            boolean anyNew = false;
            for (String tag : tags) {
                if (grantMark(recipient, tag)) {
                    anyNew = true;
                }
            }
            if (anyNew) {
                // ActionBar 立刻可见，聊天里留一条记录（输出被刷掉后还能翻回去看）。
                recipient.displayClientMessage(hint, true);
                recipient.displayClientMessage(hint, false);
            }
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        // 内存索引跨存档无意义，而且 UUID 可能被复用：停服一次性清干净。
        BOSS_DAMAGERS.clear();
    }

    // ------------------------------------------------------------------
    // 内部工具
    // ------------------------------------------------------------------

    /** 是否算「Boss」：既有刺客口径（末影龙 / 凋灵 / 高血量）或命中配置/兜底映射。 */
    private static boolean isBossEntity(LivingEntity entity) {
        return AssassinHandler.isBoss(entity) || !bossTagsFor(entity).isEmpty();
    }

    /**
     * 解析这个实体对应的全部 bossTag。
     *
     * <p>配置命中优先：整合包显式写了 {@code minecraft:wither=boss_something}，就不能再被
     * 原版兜底补上两个默认 tag（那等于配置改不动行为）。配置没写时才用 {@link #DEFAULT_ENTITY_TAGS}。</p>
     */
    private static List<String> bossTagsFor(LivingEntity entity) {
        if (entity == null) {
            return List.of();
        }
        ResourceLocation key = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
        if (key == null) {
            return List.of();
        }
        String entityId = key.toString();

        Set<String> configured = parseConfiguredTags(entityId);
        if (!configured.isEmpty()) {
            return new ArrayList<>(configured);
        }
        List<String> fallback = DEFAULT_ENTITY_TAGS.get(entityId);
        return fallback == null ? List.of() : fallback;
    }

    /** 从配置 Supplier 里挑出与 {@code entityId} 匹配的行，拆成 tag 集合。 */
    private static Set<String> parseConfiguredTags(String entityId) {
        Set<String> tags = new LinkedHashSet<>();
        Supplier<List<String>> supplier = entityTagMapSupplier;
        if (supplier == null) {
            return tags;
        }
        List<String> lines = supplier.get();
        if (lines == null || lines.isEmpty()) {
            return tags;
        }
        for (String line : lines) {
            if (line == null) {
                continue;
            }
            int eq = line.indexOf('=');
            if (eq <= 0 || eq >= line.length() - 1) {
                continue;
            }
            String id = line.substring(0, eq).trim();
            if (!entityId.equals(id)) {
                continue;
            }
            for (String tag : line.substring(eq + 1).split(",")) {
                String trimmed = tag.trim();
                if (!trimmed.isEmpty()) {
                    tags.add(trimmed);
                }
            }
        }
        return tags;
    }

    /**
     * 从伤害源里挖出「该算谁头上」的服务端玩家。
     *
     * <p>三种来源都要接：直接玩家、玩家投掷物（飞刀 / 箭）、契约兽（{@link TamableAnimal} 的 owner）。
     * 只认 {@code getEntity()} 的话，游侠射死 Boss、或野兽契约打死 Boss，都不会记到玩家名下。</p>
     */
    private static ServerPlayer resolvePlayer(DamageSource source) {
        if (source == null) {
            return null;
        }
        ServerPlayer direct = asPlayer(source.getEntity());
        if (direct != null) {
            return direct;
        }
        return asPlayer(source.getDirectEntity());
    }

    private static ServerPlayer asPlayer(Entity entity) {
        if (entity instanceof ServerPlayer player) {
            return player;
        }
        if (entity instanceof Projectile projectile) {
            ServerPlayer owner = asPlayer(projectile.getOwner());
            if (owner != null) {
                return owner;
            }
        }
        if (entity instanceof TamableAnimal pet && pet.getOwner() instanceof ServerPlayer owner) {
            return owner;
        }
        return null;
    }

    /** 在背包（含副手）里找一本能用在这个节点上的秘典；找不到返回 {@link ItemStack#EMPTY}。 */
    private static ItemStack findUsableCodex(ServerPlayer player, String requiredCodexId) {
        for (ItemStack stack : player.getInventory().items) {
            if (matchesCodex(stack, requiredCodexId)) {
                return stack;
            }
        }
        for (ItemStack stack : player.getInventory().offhand) {
            if (matchesCodex(stack, requiredCodexId)) {
                return stack;
            }
        }
        return ItemStack.EMPTY;
    }

    private static boolean matchesCodex(ItemStack stack, String requiredCodexId) {
        if (stack == null || stack.isEmpty() || !(stack.getItem() instanceof ItemMasteryCodex)) {
            return false;
        }
        String id = ItemMasteryCodex.getCodexId(stack);
        return id.equals(requiredCodexId) || id.equals(SkillUnlockRequirement.UNIVERSAL_CODEX);
    }

    private static void syncTo(ServerPlayer player) {
        Consumer<ServerPlayer> callback = syncCallback;
        if (callback != null) {
            callback.accept(player);
        }
    }
}
