package com.liansishen.numen.api.platform.services;

import java.util.UUID;

import net.minecraft.command.ICommandSender;
import net.minecraft.server.MinecraftServer;

public interface IPermissions {

    boolean isAdmin(ICommandSender source);

    boolean isGameMaster(ICommandSender source);

    int commandLevel(MinecraftServer server, UUID owner);
}
