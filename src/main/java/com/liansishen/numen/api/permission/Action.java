package com.liansishen.numen.api.permission;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import net.minecraft.command.ICommand;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.Item;
import net.minecraft.server.MinecraftServer;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.BlockState17;
import com.liansishen.numen.api.compat.McRegistries;
import com.liansishen.numen.permission.Verb;

/**
 * 身体要对世界做的一件具体的事及其目标。
 */
public record Action(Verb kind, BlockPos pos, BlockState17 state, Entity entity, Item item, CommandLine command,
    int count) {

    public record CommandLine(String line, String root, Set<String> names) {

        public CommandLine {
            names = Set.copyOf(names);
        }
    }

    public Action {
        pos = pos == null ? null : pos.immutable();
    }

    public static Action breakBlock(BlockPos pos, BlockState17 state) {
        return new Action(Verb.BREAK, pos, state, null, null, null, 1);
    }

    public static Action place(BlockPos pos, BlockState17 current, Item item) {
        return new Action(Verb.PLACE, pos, current, null, item, null, 1);
    }

    public static Action attack(Entity target) {
        return new Action(Verb.ATTACK, null, null, target, null, null, 1);
    }

    public static Action useBlock(BlockPos pos, BlockState17 state) {
        return new Action(Verb.USE_BLOCK, pos, state, null, null, null, 1);
    }

    public static Action useEntity(Entity target) {
        return new Action(Verb.USE_ENTITY, null, null, target, null, null, 1);
    }

    public static Action drop(Item item, int count) {
        return new Action(Verb.DROP, null, null, null, item, null, count);
    }

    public static Action useItem(Item item) {
        return new Action(Verb.USE_ITEM, null, null, null, item, null, 1);
    }

    public static Action command(String line, MinecraftServer server) {
        Map<String, ICommand> commands = server == null || server.getCommandManager() == null ? Map.of()
            : server.getCommandManager().getCommands();
        return command(line, commands);
    }

    public static Action command(String line, Map<String, ICommand> commands) {
        String text = line == null ? "" : line.strip();
        if (text.startsWith("/")) {
            text = text.substring(1).strip();
        }
        int space = text.indexOf(' ');
        String root = space < 0 ? text : text.substring(0, space);
        Set<String> names = new TreeSet<>();
        names.add(root);
        if (commands != null) {
            ICommand target = commands.get(root);
            if (target != null) {
                if (target.getCommandName() != null && !target.getCommandName().isEmpty()) {
                    names.add(target.getCommandName());
                }
                List<?> aliases = target.getCommandAliases();
                if (aliases != null) {
                    for (Object alias : aliases) {
                        if (alias instanceof String s && !s.isEmpty()) {
                            names.add(s);
                        }
                    }
                }
                for (Map.Entry<String, ICommand> entry : commands.entrySet()) {
                    if (entry.getValue() == target && entry.getKey() != null && !entry.getKey().isEmpty()) {
                        names.add(entry.getKey());
                    }
                }
            }
        }
        return new Action(Verb.COMMAND, null, null, null, null, new CommandLine(text, root, names), 1);
    }

    public String key() {
        return switch (this.kind) {
            case BREAK, USE_BLOCK -> this.state == null ? "" : McRegistries.blockId(this.state.block());
            case PLACE, DROP, USE_ITEM -> this.item == null ? "" : McRegistries.itemId(this.item);
            case ATTACK, USE_ENTITY -> this.entity instanceof EntityPlayerMP || !Owners.of(this.entity).isEmpty()
                ? this.entity.getUniqueID().toString()
                : McRegistries.entityId(this.entity);
            case COMMAND -> this.command.root();
        };
    }

    public Set<String> names() {
        if (this.command != null) {
            return this.command.names();
        }
        String key = key();
        return key.isEmpty() ? Set.of() : Set.of(key);
    }

    public String describe() {
        StringBuilder sb = new StringBuilder(this.kind.word());
        if (this.command != null) {
            sb.append(" /").append(this.command.line());
        } else if (this.state != null) {
            sb.append(' ').append(pathOf(McRegistries.blockId(this.state.block())));
        } else if (this.item != null) {
            sb.append(' ').append(pathOf(McRegistries.itemId(this.item)));
        }
        if (this.entity != null) {
            sb.append(' ').append(this.entity.getCommandSenderName());
        }
        if (this.pos != null) {
            sb.append(" at ").append(this.pos.x()).append(',').append(this.pos.y()).append(',').append(this.pos.z());
        }
        return sb.toString();
    }

    static String pathOf(String id) {
        if (id == null) {
            return "";
        }
        int colon = id.indexOf(':');
        return colon >= 0 ? id.substring(colon + 1) : id;
    }
}
