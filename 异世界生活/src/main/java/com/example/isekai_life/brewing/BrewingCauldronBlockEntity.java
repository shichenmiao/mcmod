package com.example.isekai_life.brewing;

import com.example.isekai_life.Config;
import com.example.isekai_life.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * 炼药锅的全部状态：投料清单、成锅的药水（效果 / 容器类型 / 剩余瓶数）、炼药人档案。
 *
 * <h2>为什么存 Item 而不是 ItemStack</h2>
 * 投进去的材料<b>不会带 NBT 出来</b>（它们是炼药的燃料，不是可回收的容器），
 * 所以只需要「哪种材料、投了几个」。存 ItemStack 反而会让「一瓶带附魔名的下界疣」
 * 被原样吐回来，等于给了玩家一个刷 NBT 的口子。
 *
 * <h2>为什么成锅的效果要冻结存下来</h2>
 * 起锅之后药水留在锅里，玩家<b>用空玻璃瓶一瓶一瓶装</b>。如果每装一瓶都重新算效果，
 * 就会用到「当前玩家」的炼药师天赋——而这一锅可能是别人炼的，同锅不同瓶还会不一致。
 * 所以起锅那一刻把效果、容器类型、总瓶数、炼药人快照一起冻结，之后每次装瓶只是复制同一份数据。
 *
 * <h2>水在方块状态里，不在 BlockEntity 里</h2>
 * 「有没有水」要影响模型/渲染与交互，做成 blockstate 之后加水/起锅/倒掉都只是一次 setBlock，
 * 客户端必然跟着同步。水面高度由 {@code servings / batch} 推出，交给渲染器每帧现画。
 *
 * <h2>水色必须同步到客户端</h2>
 * 颜色是渲染器按坐标查 BlockEntity 得到的，所以客户端必须知道这口锅现在是什么颜色——
 * 靠 {@link #getUpdateTag()} / {@link #getUpdatePacket()} 跟着数据包走，颜色在服务端算好。
 */
public class BrewingCauldronBlockEntity extends BlockEntity {

    private static final String KEY_POWER = "power";
    private static final String KEY_EFFECTS = "effects";
    private static final String KEY_ENHANCERS = "enhancers";
    private static final String KEY_MODIFIERS = "modifiers";
    private static final String KEY_BREWER = "brewer";
    private static final String KEY_BREWER_NAME = "brewer_name";
    private static final String KEY_STARTED = "started";
    private static final String KEY_COLOR = "brew_color";

    private static final String KEY_BREWED_EFFECTS = "brewed_effects";
    private static final String KEY_POTION_TYPE = "potion_type";
    private static final String KEY_SERVINGS = "servings";
    private static final String KEY_BATCH = "batch";
    private static final String KEY_STAMP = "stamp";

    private final List<Item> powerAgents = new ArrayList<>();
    private final List<Item> effectAgents = new ArrayList<>();
    private final List<Item> enhancerAgents = new ArrayList<>();
    private final List<Item> modifierAgents = new ArrayList<>();

    private String brewerId = "";
    private String brewerName = "";
    private long startedAt;

    /** 药水颜色（0 = 还没投药效剂，水面按原版水色渲染）。 */
    private int brewColor;

    /** 成锅后的效果（冻结副本）。 */
    private final List<MobEffectInstance> brewedEffects = new ArrayList<>();
    private BrewedPotionType potionType = BrewedPotionType.NORMAL;
    private boolean stabilized;
    public boolean stabilized() { return stabilized; }
    public void stabilize() { stabilized=true; setChanged(); syncToClient(); }
    private int servings;
    private int batch;
    /** 起锅时冻结的炼药人快照（{@link BrewerStamp#save()} 的结果）。 */
    private CompoundTag stampTag;

    public BrewingCauldronBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.BREWING_CAULDRON.get(), pos, state);
    }

    // ------------------------------------------------------------------
    // 容量与投料
    // ------------------------------------------------------------------

    public int powerAgents() {
        return this.powerAgents.size();
    }

    public int effectAgents() {
        return this.effectAgents.size();
    }

    public int enhancerAgents() {
        return this.enhancerAgents.size();
    }

    public int modifierAgents() {
        return this.modifierAgents.size();
    }

    public List<Item> effects() {
        return this.effectAgents;
    }

    public List<Item> enhancers() {
        return this.enhancerAgents;
    }

    public List<Item> modifiers() {
        return this.modifierAgents;
    }

    /** 当前容量：药力剂种类数 × 每剂容量 + 天赋加成。 */
    public int capacity(int talentBonus) {
        return BrewingRules.capacity(this.powerAgents.size(),
                Config.BREWING_CAPACITY_PER_POWER.get(), talentBonus);
    }

    /** 兼容调用：不带天赋加成。 */
    public int capacity() {
        return capacity(0);
    }

    /** 已占用的容量（药效 + 增强 + 修饰）。 */
    public int used() {
        return BrewingRules.used(effectAgents.size(), enhancerAgents.size(), modifierAgents.size());
    }

    /** 药水颜色（0 = 无）。客户端着色与状态提示都读它。 */
    public int brewColor() {
        return this.brewColor;
    }

    public boolean contains(BrewingStage stage, Item item) {
        if (stage == null || item == null) {
            return false;
        }
        return switch (stage) {
            case POWER -> this.powerAgents.contains(item);
            case EFFECT -> this.effectAgents.contains(item);
            case ENHANCE -> this.enhancerAgents.contains(item);
            case MODIFIER -> this.modifierAgents.contains(item);
        };
    }

    public boolean canInsert(BrewingStage stage, Item item) {
        return canInsert(stage, item, 0, BrewingRules.MAX_EFFECT_AGENTS);
    }

    /**
     * 还能不能投 {@code stage} 的这一种材料。
     *
     * <p>只有药力剂与药效剂限「同种一次」；增强剂与修饰剂允许重复投
     * （红石叠时长、萤石叠等级；两份火药没有额外效果，但也不拦），唯一的硬限制是容量。</p>
     *
     * @param talentBonus 炼药师天赋给的容量加成
     * @param effectLimit 药效条数上限（4 + 天赋）
     */
    public boolean canInsert(BrewingStage stage, Item item, int talentBonus, int effectLimit) {
        if (item==net.minecraft.world.item.Items.GUNPOWDER || item==net.minecraft.world.item.Items.DRAGON_BREATH) return false;
        if (item == null) {
            return false;
        }
        if (!BrewingRules.canInsert(stage, this.powerAgents.size(), effectAgents.size(),
                enhancerAgents.size(), modifierAgents.size(), capacity(talentBonus), effectLimit)) {
            return false;
        }
        return switch (stage) {
            case POWER -> !this.powerAgents.contains(item);
            case EFFECT -> !this.effectAgents.contains(item);
            case ENHANCE, MODIFIER -> true;
        };
    }

    /** 真投进去。返回 {@code false} 表示被规则拒绝（调用方据此给提示）。 */
    public boolean insert(BrewingStage stage, Item item, int talentBonus, int effectLimit) {
        if (!canInsert(stage, item, talentBonus, effectLimit)) {
            return false;
        }
        switch (stage) {
            case POWER -> this.powerAgents.add(item);
            case EFFECT -> this.effectAgents.add(item);
            case ENHANCE -> this.enhancerAgents.add(item);
            case MODIFIER -> this.modifierAgents.add(item);
        }
        this.setChanged();
        return true;
    }

    // ------------------------------------------------------------------
    // 成锅与装瓶
    // ------------------------------------------------------------------

    public int servings() {
        return this.servings;
    }

    public int batch() {
        return this.batch;
    }

    public BrewedPotionType potionType() {
        return this.potionType;
    }

    public List<MobEffectInstance> brewedEffects() {
        return this.brewedEffects;
    }

    @Nullable
    public BrewerStamp stamp() {
        return this.stampTag == null ? null : BrewerStamp.fromTag(this.stampTag);
    }

    /** 锅里是不是有还没装完的药水。 */
    public boolean hasPotion() {
        return this.servings > 0;
    }

    /** 锁定这一锅的产物：效果、容器类型、总瓶数、炼药人快照。 */
    public void beginBrew(List<MobEffectInstance> effects, BrewedPotionType type, int servings,
                          @Nullable CompoundTag stamp) {
        this.brewedEffects.clear();
        for (MobEffectInstance effect : effects) {
            this.brewedEffects.add(new MobEffectInstance(effect));
        }
        this.potionType = type == null ? BrewedPotionType.NORMAL : type;
        this.batch = Math.max(1, servings);
        this.servings = this.batch;
        this.stampTag = stamp == null ? null : stamp.copy();
        this.setChanged();
    }

    /** 装走一瓶；返回装完之后还剩几瓶。 */
    public int takeOneServing() {
        if (this.servings > 0) {
            this.servings--;
            this.setChanged();
        }
        return this.servings;
    }

    /** 清掉投料清单（起锅后调用：材料已经变成药水了）。 */
    public void clearIngredients() {
        this.powerAgents.clear();
        this.effectAgents.clear();
        this.enhancerAgents.clear();
        this.modifierAgents.clear();
        this.setChanged();
    }

    /** 清掉成锅状态（水倒掉、装完最后一瓶、锅被破坏时调用）。 */
    public void clearBrew() {
        this.stabilized=false;
        this.brewedEffects.clear();
        this.potionType = BrewedPotionType.NORMAL;
        this.servings = 0;
        this.batch = 0;
        this.stampTag = null;
        this.brewColor = 0;
        this.brewerId = "";
        this.brewerName = "";
        this.startedAt = 0L;
        this.setChanged();
    }

    /** 清空一切（倒掉、破坏）。 */
    public void clearContents() {
        clearIngredients();
        clearBrew();
    }

    /** 记下这一锅是谁在炼（投第一剂时写入）。 */
    public void rememberBrewer(String id, String name, long gameTime) {
        if (this.brewerId == null || this.brewerId.isEmpty()) {
            this.brewerId = id == null ? "" : id;
            this.brewerName = name == null ? "" : name;
            this.startedAt = gameTime;
            this.setChanged();
        }
    }

    public String brewerId() {
        return this.brewerId;
    }

    public String brewerName() {
        return this.brewerName;
    }

    public long startedAt() {
        return this.startedAt;
    }

    /** 破坏方块时要吐出来的材料（按 Item 还原成一个个 ItemStack）。 */
    public List<ItemStack> contentsAsStacks() {
        List<ItemStack> drops = new ArrayList<>();
        for (Item item : this.powerAgents) {
            drops.add(new ItemStack(item));
        }
        for (Item item : this.effectAgents) {
            drops.add(new ItemStack(item));
        }
        for (Item item : this.enhancerAgents) {
            drops.add(new ItemStack(item));
        }
        for (Item item : this.modifierAgents) {
            drops.add(new ItemStack(item));
        }
        return drops;
    }

    /**
     * 重算药水颜色。
     *
     * <p>颜色 = 已投药效剂对应基准药水颜色的平均。多效果时是一锅「混色」，
     * 与药水瓶子的颜色逻辑一致（原版也是把多条效果的颜色按权重平均）。</p>
     *
     * <p>只在服务端调用：它要查 {@link BrewingCatalog}，而那张表是服务端首次投料时扫出来的。</p>
     */
    public void refreshColor() {
        int r = 0;
        int g = 0;
        int b = 0;
        int count = 0;
        for (Item item : this.effectAgents) {
            Potion potion = BrewingCatalog.basePotion(item);
            if (potion == null) {
                continue;
            }
            // 转化剂（发酵蛛眼）换掉整瓶基准药水，颜色要按转化后的算
            for (Item modifier : this.modifierAgents) {
                if (BrewingCatalog.modifierKind(modifier) == BrewingRules.ModifierKind.CORRUPT) {
                    Potion corrupted = BrewingCatalog.mixPotion(potion, modifier);
                    if (corrupted != null) {
                        potion = corrupted;
                    }
                }
            }
            int color = PotionUtils.getColor(potion);
            r += (color >> 16) & 0xFF;
            g += (color >> 8) & 0xFF;
            b += color & 0xFF;
            count++;
        }
        int next = count == 0 ? 0 : ((r / count) << 16) | ((g / count) << 8) | (b / count);
        if (next != this.brewColor) {
            this.brewColor = next;
            this.setChanged();
        }
    }

    /** 把颜色/瓶数推给附近客户端：水面染色与高度都靠这份数据。 */
    public void syncToClient() {
        if (!(this.level instanceof net.minecraft.server.level.ServerLevel server)) {
            return;
        }
        Packet<ClientGamePacketListener> packet = getUpdatePacket();
        if (packet == null) {
            return;
        }
        double x = this.worldPosition.getX() + 0.5D;
        double y = this.worldPosition.getY() + 0.5D;
        double z = this.worldPosition.getZ() + 0.5D;
        for (net.minecraft.server.level.ServerPlayer player : server.players()) {
            if (player.level() == server && player.distanceToSqr(x, y, z) <= 64.0D * 64.0D) {
                player.connection.send(packet);
            }
        }
    }

    /**
     * 客户端进区块时拿到的数据：只带「颜色 + 剩余瓶数 + 总瓶数」。
     *
     * <p>完整投料清单客户端用不到（颜色已经在服务端算好），少发一点就少一次无谓的字符串解析。</p>
     */
    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag tag = new CompoundTag();
        tag.putInt(KEY_COLOR, this.brewColor);
        tag.putInt(KEY_SERVINGS, this.servings);
        tag.putInt(KEY_BATCH, this.batch);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    /**
     * ⚠ 必须覆写：默认实现是 {@code load(tag)}，而同步包里的字段是「数量」而不是列表，
     * 直接 load 会把客户端的内容清空。同步包只认颜色与瓶数，其余字段一律忽略。
     */
    @Override
    public void onDataPacket(net.minecraft.network.Connection connection,
                             ClientboundBlockEntityDataPacket packet) {
        CompoundTag tag = packet.getTag();
        if (tag == null) {
            return;
        }
        if (tag.contains(KEY_COLOR)) {
            this.brewColor = tag.getInt(KEY_COLOR);
        }
        if (tag.contains(KEY_SERVINGS)) {
            this.servings = tag.getInt(KEY_SERVINGS);
        }
        if (tag.contains(KEY_BATCH)) {
            this.batch = tag.getInt(KEY_BATCH);
        }
    }

    // ------------------------------------------------------------------
    // 存档
    // ------------------------------------------------------------------

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putBoolean("Concentrated",stabilized);
        tag.put(KEY_POWER, writeItems(this.powerAgents));
        tag.put(KEY_EFFECTS, writeItems(this.effectAgents));
        tag.put(KEY_ENHANCERS, writeItems(this.enhancerAgents));
        tag.put(KEY_MODIFIERS, writeItems(this.modifierAgents));
        tag.putString(KEY_BREWER, this.brewerId == null ? "" : this.brewerId);
        tag.putString(KEY_BREWER_NAME, this.brewerName == null ? "" : this.brewerName);
        tag.putLong(KEY_STARTED, this.startedAt);
        tag.putInt(KEY_COLOR, this.brewColor);

        tag.put(KEY_BREWED_EFFECTS, writeEffects(this.brewedEffects));
        tag.putByte(KEY_POTION_TYPE, (byte) this.potionType.ordinal());
        tag.putInt(KEY_SERVINGS, this.servings);
        tag.putInt(KEY_BATCH, this.batch);
        if (this.stampTag != null) {
            tag.put(KEY_STAMP, this.stampTag.copy());
        }
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        stabilized=tag.getBoolean("Concentrated");
        this.powerAgents.clear();
        readItems(tag.getList(KEY_POWER, Tag.TAG_STRING), this.powerAgents);
        this.effectAgents.clear();
        readItems(tag.getList(KEY_EFFECTS, Tag.TAG_STRING), this.effectAgents);
        this.enhancerAgents.clear();
        readItems(tag.getList(KEY_ENHANCERS, Tag.TAG_STRING), this.enhancerAgents);
        this.modifierAgents.clear();
        readItems(tag.getList(KEY_MODIFIERS, Tag.TAG_STRING), this.modifierAgents);
        this.modifierAgents.removeIf(item->item==net.minecraft.world.item.Items.GUNPOWDER || item==net.minecraft.world.item.Items.DRAGON_BREATH);
        this.brewerId = tag.getString(KEY_BREWER);
        this.brewerName = tag.getString(KEY_BREWER_NAME);
        this.startedAt = tag.getLong(KEY_STARTED);
        this.brewColor = tag.getInt(KEY_COLOR);

        this.brewedEffects.clear();
        readEffects(tag.getList(KEY_BREWED_EFFECTS, Tag.TAG_COMPOUND), this.brewedEffects);
        this.potionType = BrewedPotionType.byOrdinal(tag.getByte(KEY_POTION_TYPE));
        this.servings = Math.max(0, tag.getInt(KEY_SERVINGS));
        this.batch = Math.max(0, tag.getInt(KEY_BATCH));
        this.stampTag = tag.contains(KEY_STAMP) ? tag.getCompound(KEY_STAMP).copy() : null;

        // 老档（上一版允许同种药力剂投多次）里可能有重复项。新版按「种类」算容量，
        // 不在这里去重的话，一口旧锅会凭空多出几格容量。
        dedupeInPlace(this.powerAgents);
        dedupeInPlace(this.effectAgents);
    }

    private static void dedupeInPlace(List<Item> items) {
        if (items.size() < 2) {
            return;
        }
        List<Item> unique = new ArrayList<>(new LinkedHashSet<>(items));
        items.clear();
        items.addAll(unique);
    }

    private static ListTag writeItems(List<Item> items) {
        ListTag list = new ListTag();
        for (Item item : items) {
            ResourceLocation id = ForgeRegistries.ITEMS.getKey(item);
            if (id != null) {
                list.add(StringTag.valueOf(id.toString()));
            }
        }
        return list;
    }

    private static void readItems(ListTag list, List<Item> out) {
        for (int i = 0; i < list.size(); i++) {
            ResourceLocation id = ResourceLocation.tryParse(list.getString(i));
            if (id == null) {
                continue;
            }
            Item item = ForgeRegistries.ITEMS.getValue(id);
            // 认不出来的 id（模组被移除）直接跳过：不能让一个删掉的模组把整锅卡死
            if (item != null) {
                out.add(item);
            }
        }
    }

    private static ListTag writeEffects(List<MobEffectInstance> effects) {
        ListTag list = new ListTag();
        for (MobEffectInstance effect : effects) {
            list.add(effect.save(new CompoundTag()));
        }
        return list;
    }

    private static void readEffects(ListTag list, List<MobEffectInstance> out) {
        for (int i = 0; i < list.size(); i++) {
            MobEffectInstance effect = MobEffectInstance.load(list.getCompound(i));
            if (effect != null) {
                out.add(effect);
            }
        }
    }
}
