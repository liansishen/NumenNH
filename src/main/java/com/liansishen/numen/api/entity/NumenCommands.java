package com.liansishen.numen.api.entity;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.command.CommandBase;
import net.minecraft.command.ICommandSender;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.IChatComponent;

import com.liansishen.numen.api.NumenApi;
import com.liansishen.numen.api.NumenPlugins;
import com.liansishen.numen.api.compat.McText;
import com.liansishen.numen.api.compat.ServerMainThread;
import com.liansishen.numen.api.data.ModLanguageData.Keys;
import com.liansishen.numen.api.network.NumenNetwork;
import com.liansishen.numen.api.network.payload.ClientUiActionPayload;
import com.liansishen.numen.api.network.payload.TokenOrderPayload;
import com.liansishen.numen.api.platform.Services;
import com.liansishen.numen.api.program.ServerPrograms;
import com.liansishen.numen.api.seat.ServerSeats;
import com.liansishen.numen.mcp.server.McpToken;
import com.liansishen.numen.shaded.gson.JsonObject;
import com.liansishen.numen.shaded.gson.JsonParser;

/**
 * 服务端 {@code /numen} 命令树（1.7.10 {@link CommandBase} 实现）。
 * 拒绝 {@link NumenPlayer} 调用；支持引号分词（含中文/空格）与反斜杠转义，{@code drive} 原样保留 Lua 程序正文。
 */
@com.liansishen.numen.api.Internal
public final class NumenCommands extends CommandBase {

    public static final String ROOT = "numen";
    private static final String ALL = "all";
    private static final Set<UUID> DEBUG_TEXT = ConcurrentHashMap.newKeySet();

    private record Span(String value, int end) {}

    public NumenCommands() {}

    /** 1.7.10 无客户端指令树推送通道，保留同名空方法以兼容插件登记契约。 */
    public static void resend(MinecraftServer server) {}

    @Override
    public String getCommandName() {
        return ROOT;
    }

    @Override
    public String getCommandUsage(ICommandSender sender) {
        return "/numen <settings|debug|token|drive>";
    }

    @Override
    public int getRequiredPermissionLevel() {
        return 0;
    }

    @Override
    public boolean canCommandSenderUseCommand(ICommandSender sender) {
        return !(sender instanceof NumenPlayer);
    }

    @Override
    public void processCommand(ICommandSender sender, String[] args) {
        if (sender instanceof NumenPlayer) {
            return;
        }
        String raw = args == null || args.length == 0 ? "" : String.join(" ", args);
        List<Span> spans = parseRaw(raw);
        if (spans.isEmpty()) {
            fail(sender, McText.literal("Usage: " + getCommandUsage(sender)));
            return;
        }
        String verb = spans.get(0).value();
        MinecraftServer server = MinecraftServer.getServer();
        switch (verb) {
            case "settings" -> clientAction(sender, ClientUiActionPayload.Action.OPEN_SETTINGS);
            case "debug" -> toggleDebugText(sender);
            case "token" -> handleToken(server, sender, spans);
            case "drive" -> handleDrive(server, sender, raw, spans);
            default -> {
                for (NumenApi.SubCommand sub : NumenPlugins.pluginCommands()) {
                    if (sub.name().equals(verb)) {
                        String[] rest = spans.stream().skip(1).map(Span::value).toArray(String[]::new);
                        sub.execute(server, sender, rest);
                        return;
                    }
                }
                fail(sender, McText.literal("Unknown /numen subcommand: " + verb));
            }
        }
    }

    /**
     * 将 1.7.10 空格拆分的参数重组后按词法解析：支持单双引号（保留空格/中文）与反斜杠转义。
     */
    public static List<String> tokenize(String[] args) {
        if (args == null || args.length == 0) {
            return List.of();
        }
        List<Span> spans = parseRaw(String.join(" ", args));
        List<String> out = new ArrayList<>(spans.size());
        for (Span span : spans) {
            out.add(span.value());
        }
        return out;
    }

    private static List<Span> parseRaw(String raw) {
        List<Span> out = new ArrayList<>();
        int len = raw.length();
        int i = 0;
        while (i < len) {
            while (i < len && Character.isWhitespace(raw.charAt(i))) {
                i++;
            }
            if (i >= len) {
                break;
            }
            StringBuilder buf = new StringBuilder();
            char quote = 0;
            while (i < len) {
                char ch = raw.charAt(i);
                if (quote == 0 && Character.isWhitespace(ch)) {
                    break;
                }
                if (ch == '\\' && i + 1 < len) {
                    buf.append(raw.charAt(i + 1));
                    i += 2;
                    continue;
                }
                if (quote == 0 && (ch == '"' || ch == '\'')) {
                    quote = ch;
                    i++;
                    continue;
                }
                if (quote != 0 && ch == quote) {
                    quote = 0;
                    i++;
                    continue;
                }
                buf.append(ch);
                i++;
            }
            out.add(new Span(buf.toString(), i));
        }
        return out;
    }

    private static void handleDrive(MinecraftServer server, ICommandSender sender, String raw, List<Span> spans) {
        if (!Services.permissions().isGameMaster(sender)) {
            fail(sender, McText.literal("You do not have permission to use /numen drive"));
            return;
        }
        if (spans.size() < 3) {
            fail(sender, McText.literal("Usage: /numen drive <companion> <program>"));
            return;
        }
        String name = spans.get(1).value();
        String program = raw.substring(spans.get(1).end()).stripLeading();
        if (program.isEmpty()) {
            fail(sender, McText.literal("Usage: /numen drive <companion> <program>"));
            return;
        }
        List<NumenPlayer> named = companionsHere(server).stream()
            .filter(body -> body.getCommandSenderName().equals(name))
            .toList();
        if (named.size() != 1) {
            fail(
                sender,
                named.isEmpty() ? McText.translatable(Keys.COMMAND_NO_COMPANION_HERE, name)
                    : McText.translatable(Keys.COMMAND_SEVERAL_NAMED, named.size(), name));
            return;
        }
        NumenPlayer her = named.get(0);
        ServerMainThread.enqueue(
            () -> ServerPrograms.launch(
                her,
                "drive",
                program,
                ServerSeats.transport(),
                receipt -> report(sender, her, receipt)));
    }

    private static void report(ICommandSender caller, NumenPlayer her, String resultJson) {
        JsonObject result = JsonParser.parseString(resultJson).getAsJsonObject();
        String msg = her.getCommandSenderName() + ": " + result.get("message").getAsString();
        if (result.get("success").getAsBoolean()) {
            caller.addChatMessage(McText.literal(msg));
        } else {
            fail(caller, McText.literal(msg));
        }
    }

    private static void toggleDebugText(ICommandSender sender) {
        EntityPlayerMP caller = requirePlayer(sender);
        if (caller == null) {
            return;
        }
        boolean on = DEBUG_TEXT.add(caller.getUniqueID());
        if (!on) {
            DEBUG_TEXT.remove(caller.getUniqueID());
        }
        NumenNetwork.sendToPlayer(
            caller,
            new ClientUiActionPayload(
                on ? ClientUiActionPayload.Action.DEBUG_TEXT_ON : ClientUiActionPayload.Action.DEBUG_TEXT_OFF));
        sender.addChatMessage(McText.translatable(on ? Keys.DEBUG_ON : Keys.DEBUG_OFF));
    }

    private static void clientAction(ICommandSender sender, ClientUiActionPayload.Action action) {
        EntityPlayerMP caller = requirePlayer(sender);
        if (caller != null) {
            NumenNetwork.sendToPlayer(caller, new ClientUiActionPayload(action));
        }
    }

    private static void handleToken(MinecraftServer server, ICommandSender sender, List<Span> spans) {
        EntityPlayerMP owner = requirePlayer(sender);
        if (owner == null) {
            return;
        }
        if (spans.size() < 2) {
            fail(sender, McText.literal("Usage: /numen token <create|list|revoke>"));
            return;
        }
        String action = spans.get(1).value();
        switch (action) {
            case "list" -> NumenNetwork.sendToPlayer(owner, new TokenOrderPayload(new TokenOrderPayload.Order.Mine()));
            case "revoke" -> {
                if (spans.size() < 3) {
                    fail(sender, McText.literal("Usage: /numen token revoke <id>"));
                    return;
                }
                NumenNetwork.sendToPlayer(
                    owner,
                    new TokenOrderPayload(new TokenOrderPayload.Order.Revoke(spans.get(2).value())));
            }
            case "create" -> handleTokenCreate(server, owner, spans);
            default -> fail(sender, McText.literal("Usage: /numen token <create|list|revoke>"));
        }
    }

    private static void handleTokenCreate(MinecraftServer server, EntityPlayerMP owner, List<Span> spans) {
        if (spans.size() < 3) {
            fail(owner, McText.literal("Usage: /numen token create <brain|channel> [all|<companion>] [<days>]"));
            return;
        }
        McpToken.Role role = parseRole(spans.get(2).value());
        if (role == null) {
            fail(owner, McText.literal("Unknown token role: " + spans.get(2).value()));
            return;
        }
        List<UUID> only = List.of();
        int days = 0;
        if (spans.size() >= 4) {
            String scope = spans.get(3).value();
            if (!ALL.equals(scope)) {
                only = Companions.idsByName(server, owner.getUniqueID(), scope);
                if (only.isEmpty()) {
                    fail(owner, McText.translatable(Keys.COMMAND_NO_SUCH_COMPANION, scope));
                    return;
                }
            }
        }
        if (spans.size() >= 5) {
            try {
                days = Integer.parseInt(spans.get(4).value());
            } catch (NumberFormatException bad) {
                days = 0;
            }
            if (days < 1) {
                fail(owner, McText.literal("Days must be a positive integer"));
                return;
            }
        }
        NumenNetwork.sendToPlayer(owner, new TokenOrderPayload(new TokenOrderPayload.Order.Create(role, only, days)));
    }

    private static McpToken.Role parseRole(String text) {
        for (McpToken.Role role : McpToken.Role.values()) {
            if (role.name().equalsIgnoreCase(text)) {
                return role;
            }
        }
        return null;
    }

    private static EntityPlayerMP requirePlayer(ICommandSender sender) {
        if (sender instanceof EntityPlayerMP player && !(player instanceof NumenPlayer)) {
            return player;
        }
        fail(sender, McText.literal("This command must be run by a player"));
        return null;
    }

    private static void fail(ICommandSender sender, IChatComponent message) {
        ChatComponentText colored = new ChatComponentText(EnumChatFormatting.RED + message.getUnformattedText());
        sender.addChatMessage(colored);
    }

    private static List<NumenPlayer> companionsHere(MinecraftServer server) {
        if (server == null || server.getConfigurationManager() == null) {
            return List.of();
        }
        List<NumenPlayer> out = new ArrayList<>();
        for (EntityPlayerMP player : server.getConfigurationManager().playerEntityList) {
            if (player instanceof NumenPlayer np) {
                out.add(np);
            }
        }
        return out;
    }

    private static List<String> companionsOf(MinecraftServer server, ICommandSender sender) {
        if (!(sender instanceof EntityPlayerMP owner) || server == null) {
            return List.of();
        }
        return CompanionRegistry.get(server).ownedBy(owner.getUniqueID()).stream()
            .map(entry -> entry.getValue().name())
            .toList();
    }

    @Override
    @SuppressWarnings("rawtypes")
    public List addTabCompletionOptions(ICommandSender sender, String[] args) {
        if (sender instanceof NumenPlayer || args == null || args.length == 0) {
            return List.of();
        }
        MinecraftServer server = MinecraftServer.getServer();
        String current = args[args.length - 1];
        if (args.length == 1) {
            List<String> roots = new ArrayList<>(List.of("settings", "debug", "token", "drive"));
            for (NumenApi.SubCommand sub : NumenPlugins.pluginCommands()) {
                roots.add(sub.name());
            }
            return CommandBase.getListOfStringsFromIterableMatchingLastWord(args, roots);
        }
        String verb = args[0];
        if ("token".equals(verb)) {
            if (args.length == 2) {
                return CommandBase.getListOfStringsMatchingLastWord(args, "create", "list", "revoke");
            }
            if ("create".equals(args[1]) && args.length == 3) {
                List<String> roles = Arrays.stream(McpToken.Role.values())
                    .map(r -> r.name().toLowerCase(Locale.ROOT))
                    .toList();
                return CommandBase.getListOfStringsFromIterableMatchingLastWord(args, roles);
            }
            if ("create".equals(args[1]) && args.length == 4) {
                List<String> targets = new ArrayList<>();
                targets.add(ALL);
                targets.addAll(companionsOf(server, sender));
                return CommandBase.getListOfStringsFromIterableMatchingLastWord(args, targets);
            }
        }
        if ("drive".equals(verb) && args.length == 2) {
            List<String> names = companionsHere(server).stream().map(NumenPlayer::getCommandSenderName).toList();
            return CommandBase.getListOfStringsFromIterableMatchingLastWord(args, names);
        }
        for (NumenApi.SubCommand sub : NumenPlugins.pluginCommands()) {
            if (sub.name().equals(verb)) {
                String[] rest = Arrays.copyOfRange(args, 1, args.length);
                return sub.tabComplete(server, sender, rest);
            }
        }
        return current.isEmpty() ? List.of() : List.of();
    }
}
