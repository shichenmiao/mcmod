package com.example.isekai_life.backpack;

import javax.annotation.Nullable;

/**
 * 行囊通用功能插件枚举（零 MC 依赖）。
 */
public enum BackpackPluginType {

    /** 磁吸插件：非潜行时吸引周围掉落物（基础 5 格，矿瞳激活期间矿工包 10 格）。 */
    MAGNET("plugin_magnet"),

    /** 过滤拾取插件：按行囊过滤模式优先将拾取物直入行囊。 */
    FILTER("plugin_filter"),

    /** 自动补给插件：主手消耗完方块/火把/食物或射箭时从行囊自动补货。 */
    REFILL("plugin_refill"),

    /** 扩容压缩插件：普通可堆叠物品在行囊单格上限翻倍（受网络协议有符号字节封顶 127）。 */
    STACK("plugin_stack"),

    /** 虚空溢出插件：行囊内某普通杂物已装满至少 1 格且无空余同款空间时，销毁多余拾取物。 */
    VOID("plugin_void");

    private final String id;

    BackpackPluginType(String id) {
        this.id = id;
    }

    public String id() {
        return this.id;
    }

    @Nullable
    public static BackpackPluginType byId(@Nullable String id) {
        if (id == null || id.isEmpty()) {
            return null;
        }
        for (BackpackPluginType type : values()) {
            if (type.id.equals(id)) {
                return type;
            }
        }
        return null;
    }
}
