package com.example.isekai_life.guild.mainline;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.fml.ModList;

/**
 * FTB Quests 可选兼容层：本类不 import 任何 ftbquests 包，未安装该模组时依然可以编译运行。
 * 仅通过 Forge 的 {@link ModList#isLoaded(String)} 做存在性判断，再以原版命令调度器执行其命令。
 */
public final class FtbQuestsCompat {

    private static final String FTB_QUESTS_MOD_ID = "ftbquests";
    private static final int EDITING_PERMISSION = 2;

    private FtbQuestsCompat() {
    }

    public static boolean isLoaded() {
        ModList modList = ModList.get();
        return modList != null && modList.isLoaded(FTB_QUESTS_MOD_ID);
    }

    /**
     * 已安装 FTB Quests 且玩家权限等级达到 2 时，以玩家身份执行 {@code ftbquests editing_mode}。
     *
     * @return 命令是否被成功调度并有非零结果；未装模组、权限不足或执行异常均为 false
     */
    public static boolean openFtbEditingMode(ServerPlayer p) {
        if (p == null || p.server == null) {
            return false;
        }
        if (!isLoaded() || !p.hasPermissions(EDITING_PERMISSION)) {
            return false;
        }
        try {
            CommandSourceStack source = p.createCommandSourceStack().withPermission(EDITING_PERMISSION);
            return p.server.getCommands().performPrefixedCommand(source, "ftbquests editing_mode") > 0;
        } catch (RuntimeException ex) {
            return false;
        }
    }
}
