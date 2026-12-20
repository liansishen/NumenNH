package com.liansishen.numen.api.mc;

import net.minecraft.command.ICommandSender;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.util.IChatComponent;
import net.minecraft.world.World;

import com.liansishen.numen.api.compat.McText;
import com.liansishen.numen.api.config.Authority;
import com.liansishen.numen.api.entity.NumenPlayer;

/**
 * 1.7.10 执行服务端命令时的 {@link ICommandSender} 包装：捕获所有输出到 {@link Echo}，
 * 并可选择以服务器权威（level 4）或同伴主人权限执行。
 */
final class EchoSource implements ICommandSender {

    private final Echo echo;
    private final MinecraftServer server;
    private final NumenPlayer actor;
    private final boolean elevated;

    EchoSource(Echo echo, MinecraftServer server, NumenPlayer actor, boolean elevated) {
        this.echo = echo;
        this.server = server;
        this.actor = actor;
        this.elevated = elevated;
    }

    @Override
    public String getCommandSenderName() {
        return this.actor != null ? this.actor.getCommandSenderName() : this.server.getCommandSenderName();
    }

    @Override
    public IChatComponent func_145748_c_() {
        return this.actor != null ? this.actor.func_145748_c_() : McText.literal(getCommandSenderName());
    }

    @Override
    public void addChatMessage(IChatComponent message) {
        if (message != null) {
            this.echo.said(message);
        }
    }

    @Override
    public boolean canCommandSenderUseCommand(int permissionLevel, String command) {
        if (this.elevated) {
            return true;
        }
        if (this.actor != null) {
            return Authority.commandLevel(this.actor) >= permissionLevel;
        }
        return this.server.canCommandSenderUseCommand(permissionLevel, command);
    }

    @Override
    public ChunkCoordinates getPlayerCoordinates() {
        if (this.actor != null) {
            return this.actor.getPlayerCoordinates();
        }
        return this.server.getPlayerCoordinates();
    }

    @Override
    public World getEntityWorld() {
        if (this.actor != null) {
            return this.actor.getEntityWorld();
        }
        return this.server.getEntityWorld();
    }
}
