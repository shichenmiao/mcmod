package com.example.isekai_life.skill;

import java.util.Locale;

/**
 * 三根技能树的「武器门禁」规则——<b>纯逻辑，不引用任何 Minecraft / EpicFight 类</b>。
 *
 * <h2>为什么单独抽一个类</h2>
 * 与 {@link BerserkerWeaponRules} 同一个理由：规则要同时被服务端施放入口、客户端按键预判
 * 和 {@code gradlew selfCheck} 断言三处使用，而断言跑在零 MC 依赖的 classpath 上。
 * 这里只回答「这两只手拿的东西，这个流派收不收」，把「怎么读出双手拿的是什么」
 * 留给 {@code compat.WeaponGate}。
 *
 * <h2>两层模型：武器种类 → 流派档位</h2>
 * <ol>
 *   <li>{@link WeaponKind} 是<b>客观事实</b>：主手是弓、副手是箭，与任何职业无关；</li>
 *   <li>{@link WeaponProfile} 是<b>主观门禁</b>：某个流派「只允许什么配置」，与具体武器无关。</li>
 * </ol>
 * 拆成两层的好处：{@code WeaponGate} 读一次物品，就能对任意多流派复用同一份 {@code Kind}；
 * 以后加流派只加 {@link WeaponProfile} 与一条 {@code switch} 分支，不用碰反射层。
 *
 * <h2>为什么门禁要看「副手」而不只看主手</h2>
 * 本模组的武器限制来自「流派设定」而不是「武器属性」：盾卫流派的核心是盾、魔剑士的核心是
 * 剑 + 法术书、双持刺客的核心是两把剑。只看主手会把「拿弓还举着盾」「拿剑却夹着法术书」这类
 * 明显不符合设定的配置放进来，那等于没做门禁。所以判定签名统一带 {@code offEmpty} 与 {@code off}。
 *
 * <h2>镰刀为什么靠名字认</h2>
 * EpicFight 1.20.1（EF 20.14）的 {@code WeaponCategories} 里没有 {@code SCYTHE}，
 * 整合包里的镰刀被注册成 {@code LONGSWORD} 或各自的能力预设。按类别判会把 EpicFight 本体的
 * 长剑一起放行，所以镰刀这一档按物品自身线索（类名 / 注册名里带 {@code scythe}）认，
 * 与 {@link BerserkerWeaponRules} 的既有口径完全一致。
 */
public final class WeaponRules {

    /**
     * 主手 / 副手的武器种类。
     *
     * <p>{@link #EMPTY} 与 {@link #OTHER} 必须分开：前者是「这只手空着」（合法的配置，
     * 例如双手武器本来就该空副手），后者是「有东西但认不出来」（服务端应保守拒绝）。
     * 混成一个值会让「空副手」和「拿着不明物品」得到同一判定。</p>
     */
    public enum WeaponKind {
        /** 大剑（EpicFight {@code GREATSWORD}）。 */
        GREATSWORD,
        /** 单手剑（{@code SWORD}），双持档位的主手。 */
        SWORD,
        /** 长剑（{@code LONGSWORD}），EpicFight 里是独立武器，<b>不是</b>镰刀。 */
        LONGSWORD,
        /** 太刀（{@code TACHI}）。 */
        TACHI,
        /** 打刀（{@code UCHIGATANA} / 物品线索含 katana）。 */
        UCHIGATANA,
        /** 刺剑（{@code RAPIER}）。 */
        RAPIER,
        /** 匕首（{@code DAGGER}）。 */
        DAGGER,
        /** 单手斧（{@code AXE}）。 */
        AXE,
        /** 镰刀：名字约定（见类注释），与 EpicFight 类别无关。 */
        SCYTHE,
        /** 弓（{@code RANGED} 且不是弩，或物品线索含 bow）。 */
        BOW,
        /** 弩：物品线索含 crossbow，或原版 {@code CrossbowItem}。 */
        CROSSBOW,
        /** 法术书：物品线索含 spell_book / spellbook。 */
        SPELL_BOOK,
        /** 法杖 / 魔杖：物品线索含 staff / wand。 */
        STAFF,
        /** 盾牌。 */
        SHIELD,
        /** 箭（远程档位的副手合法物）。 */
        ARROW,
        /** 有东西但认不出来（非武器、别的模组的奇特物品、读不到类别）。 */
        OTHER,
        /** 这只手是空的。 */
        EMPTY
    }

    /**
     * 技能树流派的武器门禁档位。
     *
     * <p>{@link #NONE} = 不限武器。其余 12 个档位与技能树节点一一对应，映射见
     * {@link #profileOf(SkillNode)}；一个节点只映射到一个档位，避免「学了 A 却按 B 判定」。</p>
     */
    public enum WeaponProfile {
        /** 不限武器（绝大多数节点）。 */
        NONE,
        /** 狂战士 · 承伤流（无惧痛苦）：大剑 / 镰刀 / 单手斧 / 剑，副手空或盾。 */
        BERSERKER_TANK,
        /**
         * 狂战士 · 血魔流（血魔之怒 / 血液沸腾）：大剑 / 镰刀 / 双持剑 / 单手斧（副手空）。
         *
         * <p>口径与 {@link BerserkerWeaponRules#allowsBloodBoiling} 完全一致：大剑与镰刀不判副手，
         * 双持剑要求双手各一把剑，单手斧要求副手空。</p>
         */
        BERSERKER_BLOOD,
        /** 刺客 · 潜行（暗杀专家）：主手匕首，副手空或匕首。 */
        ASSASSIN_STEALTH,
        /** 刺客 · 双持连击：双手各一把单手剑。 */
        ASSASSIN_COMBO,
        /** 剑士 · 盾卫：剑 / 长剑 + 盾，缺一不可。 */
        SWORDSMAN_SHIELD,
        /** 剑士 · 纯刃：单手或双手的刃类，禁盾。 */
        SWORDSMAN_BLADE,
        /** 游侠 · 极限：弓 / 弩，副手空或箭。 */
        RANGER_EXTREME,
        /** 游侠 · 迅捷：弓 / 弩，副手空或箭，禁盾与重型武器。 */
        RANGER_SWIFT,
        /** 牧师 · 治愈：法术书 / 法杖，禁盾。 */
        PRIEST_HEALING,
        /** 牧师 · 伤害：法术书 / 法杖，或剑 / 镰刀 + 法术书，禁盾。 */
        PRIEST_DAMAGE,
        /** 魔法师 · 魔符：法术书 / 法杖，禁盾。 */
        MAGICIAN_GLYPH,
        /** 魔法师 · 魔剑士：刃类 + 法术书，副手必须是法术书。 */
        MAGICIAN_SPELLBLADE
    }

    private WeaponRules() {
    }

    /**
     * 把「EpicFight 武器类别名 + 物品自身线索」翻译成 {@link WeaponKind}。
     *
     * <h2>判定顺序不可调</h2>
     * <p>先按 {@code itemHint} 认特例，再按 {@code efCategory} 认大类。原因是最长的线索必须最先消费：</p>
     * <ul>
     *   <li>{@code crossbow} 含 {@code bow}，弩必须先判，否则所有弩都会变成弓；</li>
     *   <li>{@code bowl} 含 {@code bow}，碗必须显式排除，否则拿碗会被当成远程武器；</li>
     *   <li>镰刀在 EpicFight 里注册成 {@code LONGSWORD}，名字线索必须先于类别，否则镰刀被判成长剑。</li>
     * </ul>
     *
     * @param efCategory EpicFight {@code CapabilityItem#getWeaponCategory()} 的枚举名
     *                   （例如 {@code "GREATSWORD"}）；{@code null}/空串表示读不到
     * @param itemHint   物品的类名 + 注册名拼接（大小写不限）；{@code null} 视为没有线索
     * @return 武器种类；既无线索也无类别时返回 {@link WeaponKind#EMPTY}
     */
    public static WeaponKind kindOf(String efCategory, String itemHint) {
        String hint = itemHint == null ? "" : itemHint.toLowerCase(Locale.ROOT);

        // ---- 第一层：物品自身线索（顺序见上面的「判定顺序不可调」）----
        if (hint.contains("scythe")) {
            return WeaponKind.SCYTHE;
        }
        if (hint.contains("spell_book") || hint.contains("spellbook")) {
            return WeaponKind.SPELL_BOOK;
        }
        // casting_wand 也含 wand，不需要单独一条
        if (hint.contains("wand") || hint.contains("staff")) {
            return WeaponKind.STAFF;
        }
        if (hint.contains("shield")) {
            return WeaponKind.SHIELD;
        }
        if (hint.contains("crossbow")) {
            return WeaponKind.CROSSBOW;
        }
        // bowl（碗）不是武器：原版 minecraft:bowl 的注册名里就带 bow
        if (hint.contains("bow") && !hint.contains("bowl")) {
            return WeaponKind.BOW;
        }
        if (hint.contains("arrow")) {
            return WeaponKind.ARROW;
        }
        if (hint.contains("rapier")) {
            return WeaponKind.RAPIER;
        }
        if (hint.contains("tachi")) {
            return WeaponKind.TACHI;
        }
        if (hint.contains("uchigatana") || hint.contains("katana")) {
            return WeaponKind.UCHIGATANA;
        }
        if (hint.contains("dagger")) {
            return WeaponKind.DAGGER;
        }

        // ---- 第二层：EpicFight 武器类别 ----
        if (efCategory == null || efCategory.isBlank()) {
            return WeaponKind.EMPTY;
        }
        return switch (efCategory.trim().toUpperCase(Locale.ROOT)) {
            case "GREATSWORD" -> WeaponKind.GREATSWORD;
            case "SWORD" -> WeaponKind.SWORD;
            case "LONGSWORD" -> WeaponKind.LONGSWORD;
            case "TACHI" -> WeaponKind.TACHI;
            case "UCHIGATANA" -> WeaponKind.UCHIGATANA;
            case "RAPIER" -> WeaponKind.RAPIER;
            case "DAGGER" -> WeaponKind.DAGGER;
            case "AXE" -> WeaponKind.AXE;
            case "SHIELD" -> WeaponKind.SHIELD;
            // RANGED 只区分弓与弩：EpicFight 把两者放在同一个大类里，
            // 具体是哪一种只能靠物品线索（这里 hint 已经排除了 crossbow 的情况之外都是 BOW）
            case "RANGED" -> hint.contains("crossbow") ? WeaponKind.CROSSBOW : WeaponKind.BOW;
            case "EMPTY" -> WeaponKind.EMPTY;
            default -> WeaponKind.OTHER;
        };
    }

    /**
     * 这个流派档位收不收当前的双手持武器配置。
     *
     * @param profile 流派档位；{@code null} 与 {@link WeaponProfile#NONE} 都视为不限
     * @param main    主手种类
     * @param offEmpty 副手是否为空
     * @param off     副手种类（副手为空时可传 {@link WeaponKind#EMPTY}，传 {@code null} 按 OTHER 处理）
     * @return {@code true} = 允许
     */
    public static boolean allows(WeaponProfile profile, WeaponKind main, boolean offEmpty, WeaponKind off) {
        if (profile == null || profile == WeaponProfile.NONE) {
            return true;
        }
        if (main == null) {
            return false;
        }
        // 归一：副手为空就是 EMPTY（不是「读不到」）；读不到时按 OTHER 保守处理
        WeaponKind offHand = offEmpty ? WeaponKind.EMPTY : (off == null ? WeaponKind.OTHER : off);
        return switch (profile) {
            case NONE -> true;

            // 承伤流：重型武器或剑，副手空 / 盾 / （剑时）双持都行，其它副手拒
            case BERSERKER_TANK -> switch (main) {
                case GREATSWORD, SCYTHE, AXE -> offHand == WeaponKind.EMPTY || offHand == WeaponKind.SHIELD;
                case SWORD -> offHand == WeaponKind.EMPTY || offHand == WeaponKind.SHIELD
                        || offHand == WeaponKind.SWORD;
                default -> false;
            };

            // 血魔流：与 BerserkerWeaponRules.allowsBloodBoiling 逐条对齐（同一口径的唯一真值源在
            // 那里，本档只是把它翻译成 WeaponKind；两处实现由 P0FoundationChecks 交叉钉住）：
            //   大剑 / 镰刀 → 允许（双手武器，不判副手）；
            //   双持剑     → 主副手都得是 SWORD（单剑 + 空副手不再算，这是 P0-1 修正点）；
            //   单手斧     → 副手必须空（拿盾 / 拿任何东西都拒）。
            // ⚠ 盾在这里不单独判：大剑 + 盾会落到「允许」，由 isShieldForbidden(BERSERKER_BLOOD)
            //   在 WeaponGate 层兜底拒绝。两处都判会让「禁盾」出现两个真值源，改一处忘另一处就漏。
            case BERSERKER_BLOOD -> main == WeaponKind.GREATSWORD
                    || main == WeaponKind.SCYTHE
                    || (main == WeaponKind.SWORD && offHand == WeaponKind.SWORD)
                    || (main == WeaponKind.AXE && offHand == WeaponKind.EMPTY);

            // 潜行：主手匕首，副手空或匕首（双持匕首）
            case ASSASSIN_STEALTH -> main == WeaponKind.DAGGER
                    && (offHand == WeaponKind.EMPTY || offHand == WeaponKind.DAGGER);

            // 双持连击：只认「双手各一把单手剑」，长剑/太刀不算
            case ASSASSIN_COMBO -> main == WeaponKind.SWORD && offHand == WeaponKind.SWORD;

            // 盾卫：剑或长剑 + 盾，缺一不可
            case SWORDSMAN_SHIELD -> (main == WeaponKind.SWORD || main == WeaponKind.LONGSWORD)
                    && offHand == WeaponKind.SHIELD;

            // 纯刃：任何刃类，副手不能是盾
            case SWORDSMAN_BLADE -> isBlade(main) && offHand != WeaponKind.SHIELD;

            // 游侠两派：弓/弩 + 空手或箭；盾与重型武器天然被排除
            case RANGER_EXTREME, RANGER_SWIFT -> (main == WeaponKind.BOW || main == WeaponKind.CROSSBOW)
                    && (offHand == WeaponKind.EMPTY || offHand == WeaponKind.ARROW);

            // 治愈：法术书/法杖，禁盾
            case PRIEST_HEALING -> isCaster(main) && offHand != WeaponKind.SHIELD;

            // 伤害：法术书/法杖，或「剑/镰刀 + 法术书」的近战施法配置，禁盾
            case PRIEST_DAMAGE -> (isCaster(main) || isSpellbladePair(main, offHand))
                    && offHand != WeaponKind.SHIELD;

            // 魔符：法术书/法杖，禁盾
            case MAGICIAN_GLYPH -> isCaster(main) && offHand != WeaponKind.SHIELD;

            // 魔剑士：刃类 + 法术书，副手必须是法术书
            case MAGICIAN_SPELLBLADE -> isSpellbladeMain(main) && offHand == WeaponKind.SPELL_BOOK;
        };
    }

    /**
     * 这个流派档位是否<b>整体禁盾</b>（不依赖主手怎么配）。
     *
     * <p>用途：{@code WeaponGate} 在读不到完整配置、或规则表被后续改动时的兜底拦截。
     * 与 {@link #allows} 不重复：那边是逐档判定，这里是「这个流派和盾牌天生冲突」的声明，
     * 例如游侠带盾会破坏闪避窗口、牧师带盾会挡住施法手。</p>
     */
    public static boolean isShieldForbidden(WeaponProfile profile) {
        if (profile == null) {
            return false;
        }
        return switch (profile) {
            case BERSERKER_BLOOD, SWORDSMAN_BLADE,
                    RANGER_EXTREME, RANGER_SWIFT,
                    PRIEST_HEALING, PRIEST_DAMAGE,
                    MAGICIAN_GLYPH, MAGICIAN_SPELLBLADE -> true;
            // 盾卫流派靠盾吃饭；承伤流允许持盾；刺客 / 双持刺客没有盾也没有「必须空副手」
            case NONE, BERSERKER_TANK, ASSASSIN_STEALTH, ASSASSIN_COMBO, SWORDSMAN_SHIELD -> false;
        };
    }

    /**
     * 技能节点 → 武器门禁档位。
     *
     * <p>只有「改写了战斗形态」的节点才有门禁；同一条线上的中间节点（铁皮、鲜血代偿、
     * 暗影天性……）继承所在流派的档位由调用方决定，这里对它们返回 {@link WeaponProfile#NONE}
     * ——即「这个节点本身不额外限制武器」，不会出现「学了铁皮反而不能用大剑」这种倒退。</p>
     *
     * <p>{@code null} 返回 {@link WeaponProfile#NONE}。</p>
     */
    public static WeaponProfile profileOf(SkillNode node) {
        if (node == null) {
            return WeaponProfile.NONE;
        }
        return switch (node) {
            // 狂战士 · 承伤流：无惧痛苦（根）+ P1 的痛觉壁垒 / 血爆 / 暴食之血。
            // 后端三个节点都改写了战斗形态（壁垒、爆发、吸血终结技），所以不是「只有根才限武器」——
            // 否则会出现「学了痛觉壁垒反而能用匕首」的倒退。
            case UNBREAKABLE, PAIN_BARRIER, BLOOD_BURST, GLUTTONOUS_BLOOD -> WeaponProfile.BERSERKER_TANK;
            // 狂战士 · 血魔流：血魔之怒（并列根）/ 血液沸腾（B1 终端）/ 猩红冲击波（B2 终端，P1）。
            // 沸腾与猩红共鸣同属互斥组 berserker_blood_branch，两条分支的终端必须挂同一档，
            // 否则「选了 B2 分支的人武器门禁突然放开」——这是最容易漏的一处。
            case BLOOD_DEMON_WRATH, BLOOD_BOILING, CRIMSON_SHOCKWAVE -> WeaponProfile.BERSERKER_BLOOD;
            // 刺客 · 潜行：暗杀专家（根）
            case ASSASSINATION_EXPERT -> WeaponProfile.ASSASSIN_STEALTH;
            // 刺客 · 双持连击（P1）：影子大师是连击流并列根，另三个是改写攻击形态的核心节点
            // （弱点割裂、影舞、影步处决），四者都要求「双手各一把单手剑」。
            // 只列这 4 个：技巧大师 / 完美主义 / 影流 / 背水影阵等中间节点仍返回 NONE，
            // 理由是它们不改变持械姿态（与铁皮、鲜血代偿同一条口径）。
            case SHADOW_MASTER, WEAKNESS_CLEAVE, SHADOW_DANCE, SHADOW_STEP_EXECUTION ->
                    WeaponProfile.ASSASSIN_COMBO;
            // 剑士 · 盾卫档：盾卫流派与盾牌反击（原有两个）+ P2-1 的两个盾卫流终端。
            // 终端也要挂档，否则「学了不灭堡垒之后武器门禁突然放开」——与血魔流 B2 终端同一个坑。
            // 中间节点（重盾冲锋 / 盾誓 / 荆棘盾击）保持 NONE：它们不改变持械姿态（始终是剑 + 盾）。
            case SWORDSMAN_SHIELD_GUARD, SWORDSMAN_SHIELD_COUNTER, BULWARK_VOW, IMMOVABLE_FORTRESS ->
                    WeaponProfile.SWORDSMAN_SHIELD;
            // 剑士 · 纯刃档（P2-1）：剑意是剑势流并列根，另外两个是改写攻击形态的终端
            // （破势突刺 / 刃之余震）。中间节点（精准招架 / 剑心通明 / 断钢决斗 / 压迫优势）返回 NONE，
            // 与「铁皮、鲜血代偿」同一条口径：不改变持械姿态就不额外限武器。
            case SWORDSMAN_BLADE_INTENT, STANCE_BREAKER_THRUST, BLADE_AFTERSHOCK ->
                    WeaponProfile.SWORDSMAN_BLADE;
            // 游侠 / 牧师：两个互斥流派各自一档
            //
            // P2-2 游侠后端：极限流的两个终端（致命一箭 / 疾风连射）必须挂同一档，
            // 否则「选了疾风连射的人武器门禁突然放开」——与血魔流 B2 终端（猩红冲击波）
            // 完全同一个坑，是本 switch 里最容易漏的一处。
            // 迅捷流的两个终端（过载狩猎 / 风暴共鸣）按用户口径<b>不</b>单独挂档：
            // 它们仍由根节点 RANGER_SWIFT 的档位覆盖，中间节点不重复限武器。
            // 通用树（箭袋节约 / 杂技闪避 / 稳定瞄准 / 后跳射击 / 陷阱大师 / 野兽契约）
            // 一律落到 default → NONE：「人与自然」是两条流派都能点的中立强化，
            // 挂档会造成「学了个陷阱反而不能用弓」的倒退（与铁皮、鲜血代偿同一条口径）。
            case RANGER_EXTREME, DEADEYE_SHOT, GALE_VOLLEY -> WeaponProfile.RANGER_EXTREME;
            case RANGER_SWIFT -> WeaponProfile.RANGER_SWIFT;
            // 牧师（P2-3 起补后端）：治愈流的根与两个终端（神圣干预 / 圣洗礼），
            // 伤害流的根与两个终端（绝望领域 / 狂热献祭）。
            // 终端必须与根挂同一档，否则「学了神圣干预的人武器门禁突然放开」——
            // 与血魔流 B2 终端、游侠极限流终端完全同一个坑，是本 switch 里最容易漏的一处。
            // 中间节点（圣恩 / 圣盾 / 光辉祝福 / 狂信之血 / 痛苦诅咒 / 亵渎烙印 / 异端审判 /
            // 殉道决心 / 共鸣咏唱 / 法力虔诚）一律落到 default → NONE：
            // 它们不改变持械姿态（始终是法术书 / 法杖），与铁皮、鲜血代偿同一条口径，
            // 否则会出现「学了圣恩反而不能用法术书」这种倒退。
            case PRIEST_HEALING, DIVINE_INTERVENTION, HOLY_BAPTISM -> WeaponProfile.PRIEST_HEALING;
            case PRIEST_DAMAGE, DOMAIN_OF_DESPAIR, FANATIC_SACRIFICE -> WeaponProfile.PRIEST_DAMAGE;
            // 魔法师 · 魔符档：铭刻（根）+ 定位魔符（魔符流后端入口）+ P2-3 的两个后端终端
            // （奥术法阵 / 奇点坍缩）。中间节点（连锁铭文 / 过载铭文）返回 NONE。
            case MAGICIAN_GLYPH_INSCRIPTION, MAGICIAN_GLYPH_LOCATE,
                    ARCANE_MATRIX, SINGULARITY_COLLAPSE -> WeaponProfile.MAGICIAN_GLYPH;
            // 魔法师 · 魔剑士档（P2-3）：元素涌流是并列根，剑刃风暴 / 咒剑裁决是改写攻击形态的终端。
            // 中间节点（符文共鸣 / 符文疾风 / 符文过载）保持 NONE：不改变持械姿态就不额外限武器。
            // 通用树（奥术流转 / 法力屏障 / 快速咏唱）同样是 default → NONE：
            // 「奥术流转」是两条流派都能点的中立强化，挂档会造成「学了个屏障反而不能用剑」的倒退。
            case MAGICIAN_ELEMENTAL_SURGE, ARCANE_SWORD_STORM, SPELLBLADE_JUDGMENT ->
                    WeaponProfile.MAGICIAN_SPELLBLADE;
            default -> WeaponProfile.NONE;
        };
    }

    /** 刃类（纯刃档与魔剑士档共用）。 */
    private static boolean isBlade(WeaponKind kind) {
        return kind == WeaponKind.SWORD || kind == WeaponKind.LONGSWORD
                || kind == WeaponKind.TACHI || kind == WeaponKind.UCHIGATANA
                || kind == WeaponKind.RAPIER || kind == WeaponKind.GREATSWORD;
    }

    /** 施法主手（法术书 / 法杖）。 */
    private static boolean isCaster(WeaponKind kind) {
        return kind == WeaponKind.SPELL_BOOK || kind == WeaponKind.STAFF;
    }

    /** 魔剑士主手（单手刃类，不含大剑与刺剑——它们没有「剑 + 法术书」的姿态）。 */
    private static boolean isSpellbladeMain(WeaponKind kind) {
        return kind == WeaponKind.SWORD || kind == WeaponKind.LONGSWORD
                || kind == WeaponKind.TACHI || kind == WeaponKind.UCHIGATANA;
    }

    /** 牧师的「近战施法」配置：剑 / 镰刀 + 法术书。 */
    private static boolean isSpellbladePair(WeaponKind main, WeaponKind offHand) {
        return (main == WeaponKind.SWORD || main == WeaponKind.SCYTHE)
                && offHand == WeaponKind.SPELL_BOOK;
    }
}
