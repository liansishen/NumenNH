package com.liansishen.numen.plugins.minecraft.debug;

import net.minecraft.command.ICommandSender;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.EnumChatFormatting;

import com.liansishen.numen.api.NumenApi;
import com.liansishen.numen.api.compat.McText;
import com.liansishen.numen.api.entity.NumenPlayer;

/**
 * {@code /numen path} 子命令：翻转调用者自己的寻路调试渲染开关。
 */
public final class PathCommands implements NumenApi.SubCommand {

    static final String ON = "numen_minecraft.debug.path_on";
    static final String OFF = "numen_minecraft.debug.path_off";

    private static final PathCommands INSTANCE = new PathCommands();

    private PathCommands() {}

    public static NumenApi.SubCommand verb() {
        return INSTANCE;
    }

    @Override
    public String name() {
        return "path";
    }

    @Override
    public String usage(ICommandSender sender) {
        return "/numen path";
    }

    @Override
    public void execute(MinecraftServer server, ICommandSender sender, String[] args) {
        if (!(sender instanceof EntityPlayerMP caller) || caller instanceof NumenPlayer) {
            sender.addChatMessage(new ChatComponentText(EnumChatFormatting.RED + "This command must be run by a player"));
            return;
        }
        boolean on = PathDebug.toggle(caller.getUniqueID());
        caller.addChatMessage(McText.translatable(on ? ON : OFF));
    }
}
