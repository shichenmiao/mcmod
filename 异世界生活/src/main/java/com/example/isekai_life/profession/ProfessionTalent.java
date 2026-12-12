package com.example.isekai_life.profession;

/**
 * 副职业天赋节点的<b>公共视图</b>。
 *
 * <h2>为什么不共用一个大枚举</h2>
 * 炼药师与锻造师的加成字段完全不一样（前者是容量/时长/产量，后者是燃料/冷却/印记），
 * 塞进一个枚举会出现「一半字段对当前职业永远为 0」的枚举，读代码时无法判断哪个字段是活的。
 * 所以<b>加成留在各自的枚举里</b>，只把「界面和通用规则需要的形状」抽到这里：
 * id、费用、树上的位置、前置、显示名、图标。
 *
 * <p>{@link TalentRules} 只依赖这个接口，因此新增副职业不需要再写一套点数/前置/遗忘逻辑。</p>
 */
public interface ProfessionTalent {

    /** 稳定 id：存档里存它，同时也是翻译键与图标文件名后缀。 */
    String id();

    /** 学习花费的天赋点。 */
    int cost();

    /** 树上的列（0 起）。 */
    int column();

    /** 树上的行（0 起，根节点在中间行）。 */
    int row();

    /** 前置节点 id；根节点返回 {@code null}。 */
    String requiredId();

    /** 显示名（翻译键）。 */
    String nameKey();

    /** 描述（翻译键）。 */
    String descKey();

    /** 图标路径（相对 {@code assets/isekai_life}）。 */
    String iconPath();
}
