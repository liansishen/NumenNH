package com.liansishen.numen.poc;

import java.util.List;
import java.util.UUID;

import net.minecraft.command.CommandBase;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.world.WorldServer;

import com.liansishen.numen.api.entity.CompanionFactory;
import com.liansishen.numen.api.entity.Controls;
import com.liansishen.numen.api.entity.NumenPlayer;

/**
 * 阶段 0 手工调试命令：{@code /numenpoc <spawn|move|respawn|despawn|check>}。
 */
public final class NumenPocCommand extends CommandBase {

    private static final UUID DEFAULT_OWNER = new UUID(0L, 1L);
    private UUID currentUuid;

    @Override
    public String getCommandName() {
        return "numenpoc";
    }

    @Override
    public String getCommandUsage(ICommandSender sender) {
        return "/numenpoc <spawn|move|respawn|despawn|check>";
    }

    @Override
    public int getRequiredPermissionLevel() {
        return 2;
    }

    @Override
    public void processCommand(ICommandSender sender, String[] args) {
        if (args.length < 1) {
            throw new WrongUsageException(getCommandUsage(sender));
        }
        MinecraftServer server = MinecraftServer.getServer();
        String action = args[0];

        switch (action) {
            case "spawn" -> {
                if (this.currentUuid != null && NumenPlayer.findByUuid(server, this.currentUuid) != null) {
                    reply(sender, "[numenpoc] 已有活跃假人: " + this.currentUuid);
                    return;
                }
                ChunkCoordinates coords = sender.getPlayerCoordinates();
                WorldServer world = (WorldServer) sender.getEntityWorld();
                this.currentUuid = UUID.randomUUID();
                UUID owner = sender instanceof EntityPlayerMP mp ? mp.getUniqueID() : DEFAULT_OWNER;
                NumenPlayer body = CompanionFactory.spawn(
                    server,
                    this.currentUuid,
                    "NumenPoc",
                    owner,
                    world,
                    coords.posX + 0.5D,
                    (double) coords.posY,
                    coords.posZ + 0.5D);
                reply(sender, "[numenpoc] 已召唤 " + body.getUniqueID() + " 于 (" + body.posX + ", " + body.posY + ", " + body.posZ + ")");
            }
            case "move" -> {
                NumenPlayer body = NumenPlayer.findByUuid(server, this.currentUuid);
                if (body == null) {
                    reply(sender, "[numenpoc] 未找到活跃假人，请先 spawn");
                    return;
                }
                boolean stop = args.length >= 2 && "stop".equalsIgnoreCase(args[1]);
                if (stop) {
                    body.controls().releaseAll();
                    reply(sender, "[numenpoc] 已停止移动");
                } else {
                    body.controls().press(Controls.Key.FORWARD);
                    reply(sender, "[numenpoc] 开始前进（使用 /numenpoc move stop 停止）");
                }
            }
            case "respawn" -> {
                NumenPlayer body = NumenPlayer.findByUuid(server, this.currentUuid);
                if (body == null) {
                    reply(sender, "[numenpoc] 未找到活跃假人，请先 spawn");
                    return;
                }
                EntityPlayerMP respawned = server.getConfigurationManager().respawnPlayer(body, body.dimension, false);
                reply(
                    sender,
                    "[numenpoc] 重生返回类型=" + respawned.getClass().getName()
                        + ", 新实例=" + (respawned != body));
            }
            case "despawn" -> {
                NumenPlayer body = NumenPlayer.findByUuid(server, this.currentUuid);
                if (body == null) {
                    reply(sender, "[numenpoc] 当前无活跃假人");
                    return;
                }
                CompanionFactory.despawn(server, body);
                reply(sender, "[numenpoc] 已下线 " + this.currentUuid);
            }
            case "check" -> {
                try {
                    WorldServer world = (WorldServer) sender.getEntityWorld();
                    NumenPocRunner.checkGsonAndLogging();
                    NumenPocRunner.checkSqliteAndRecords(world);
                    NumenPocRunner.checkLuaVirtualThread();
                    reply(sender, "[numenpoc] Gson/SLF4J/SQLite/Lua 检查全部通过");
                } catch (Exception ex) {
                    reply(sender, "[numenpoc] 检查失败: " + ex.getMessage());
                }
            }
            default -> throw new WrongUsageException(getCommandUsage(sender));
        }
    }

    @Override
    public List addTabCompletionOptions(ICommandSender sender, String[] args) {
        if (args.length == 1) {
            return getListOfStringsMatchingLastWord(args, "spawn", "move", "respawn", "despawn", "check");
        }
        if (args.length == 2 && "move".equals(args[0])) {
            return getListOfStringsMatchingLastWord(args, "stop");
        }
        return null;
    }

    private static void reply(ICommandSender sender, String message) {
        sender.addChatMessage(new ChatComponentText(message));
    }
}
