package com.example.isekai_life.guild;

public final class GuildLabels {
    private GuildLabels(){}
    public static String label(String key){
        return switch(key){
            case "iron" -> "粗铁";
            case "diamond","minecraft:diamond" -> "钻石";
            case "clear" -> "区域清剿";
            case "minecraft:wither" -> "凋灵";
            case "minecraft:elder_guardian" -> "远古守卫者";
            case "minecraft:ender_dragon" -> "末影龙";
            case "twilightforest:naga" -> "娜迦";
            case "berserker" -> "狂战士";
            case "assassin" -> "刺客";
            case "swordsman" -> "剑士";
            case "magician" -> "魔法师";
            case "priest" -> "牧师";
            case "ranger" -> "游侠";
            case "lancer" -> "长矛使";
            case "forgesmith" -> "锻造师";
            case "alchemist" -> "炼金师";
            case "none" -> "冒险者";
            case "gather_coal" -> "煤炭采集";
            case "gather_raw_copper" -> "粗铜采集";
            case "gather_wheat" -> "小麦采集";
            case "hunt_spider" -> "讨伐蜘蛛";
            case "hunt_creeper" -> "讨伐苦力怕";
            case "gather_raw_gold" -> "粗金采集";
            case "gather_lapis_lazuli" -> "青金石采集";
            case "gather_redstone" -> "红石采集";
            case "gather_amethyst_shard" -> "紫水晶碎片采集";
            case "hunt_witch" -> "讨伐女巫";
            case "hunt_enderman" -> "讨伐末影人";
            case "gather_quartz" -> "下界石英采集";
            case "hunt_blaze" -> "讨伐烈焰人";
            case "hunt_ghast" -> "讨伐恶魂";
            case "gather_ancient_debris" -> "远古残骸采集";
            case "hunt_wither_skeleton" -> "讨伐凋灵骷髅";
            case "hunt_guardian" -> "讨伐守卫者";
            case "hunt_shulker" -> "讨伐潜影贝";
            case "runesmith" -> "铭文师";
            case "hunt_zombies" -> "讨伐僵尸";
            case "hunt_skeletons" -> "讨伐骷髅";
            case "gather_diamond" -> "钻石采集";
            case "gather_raw_iron" -> "粗铁采集";
            case "ch1_01_guild_foundation" -> "协会奠基";
            case "ch1_02_diamond_awakening" -> "钻石觉醒";
            case "rank_f_to_e" -> "晋升考核";
            case "OPEN" -> "招募中";
            case "READY" -> "备战中";
            case "AWAY" -> "远征中";
            case "farm" -> "农田照料";
            case "repair" -> "后勤整理";
            case "assist" -> "工坊助手";
            case "patrol" -> "家园巡逻";
            case "mikasaoka" -> "三笠丘";
            case "qishuang" -> "柒霜";
            case "noah" -> "萨尔·诺亚";
            case "lan_xinghai" -> "阑星海";
            case "shichen_clone" -> "时辰·分身";
            default -> key;
        };
    }
}