package com.liansishen.numen.plugins.minecraft.tools.command;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

import net.minecraft.command.ICommand;
import net.minecraft.server.MinecraftServer;

import com.liansishen.numen.api.NumenApi;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.mc.Echo;
import com.liansishen.numen.api.permission.Action;
import com.liansishen.numen.api.sdk.Call;
import com.liansishen.numen.api.sdk.Doc;
import com.liansishen.numen.api.sdk.Example;
import com.liansishen.numen.api.sdk.Fn;
import com.liansishen.numen.api.sdk.Note;
import com.liansishen.numen.api.sdk.Pending;
import com.liansishen.numen.api.sdk.ServerCall;
import com.liansishen.numen.script.ApiError;
import com.liansishen.numen.script.ErrorKind;

/**
 * 1.7.10 服务器指令执行工具（基于 {@link ICommand} 与 {@link Echo}，无 Brigadier）。
 */
public final class CommandApi {

    private static final String HELP = "help";

    private CommandApi() {}

    public static void install(NumenApi numen) {
        numen.api(CommandApi.class);
    }

    public record Run(@Doc("A Minecraft or mod command as a player types it; leading / is optional.") String command) {}

    public record Ran(
        @Doc("The command as it ran, with its /.") String command,
        @Doc("What it said, line by line.") List<String> output,
        @Doc("The numeric result returned.") int result) {}

    @Fn("Run one Minecraft or mod command and return what it said.")
    @Example("minecraft.run_command(\"help\")")
    @Example("minecraft.run_command(\"time query daytime\")")
    @Note("A command may need your owner's consent first; the call waits for the answer.")
    public static Pending<Ran> runCommand(ServerCall call, Run args) {
        String line = args.command().strip();
        if (line.startsWith("/")) {
            line = line.substring(1).strip();
        }
        if (line.isEmpty()) {
            throw new ApiError(ErrorKind.BAD_ARGUMENT, "there is no command to run.", Call.of("minecraft.run_command", HELP));
        }
        NumenPlayer her = call.her();
        MinecraftServer server = her.mcServer;
        if (server == null || server.getCommandManager() == null) {
            throw new ApiError(ErrorKind.FAILED, "server command manager is unavailable", null);
        }
        String root = line.split("\\s+", 2)[0];
        if (!HELP.equals(root)) {
            @SuppressWarnings("unchecked")
            Map<String, ICommand> commands = server.getCommandManager().getCommands();
            ICommand cmd = commands.get(root);
            if (cmd == null) {
                throw new ApiError(
                    ErrorKind.BAD_ARGUMENT,
                    Problem.of("there is no /" + root + " command on this server", null,
                        "`" + Call.of("minecraft.run_command", HELP) + "` lists the commands you can run."),
                    null);
            }
            if (!cmd.canCommandSenderUseCommand(her)) {
                throw new ApiError(
                    ErrorKind.BAD_ARGUMENT,
                    Problem.of("the server does not let you use /" + root, null,
                        "`" + Call.of("minecraft.run_command", HELP) + "` lists the commands you can run."),
                    null);
            }
        }
        String ran = line;
        return call.authorize(Action.command(line, server)).then(allowed -> perform(her, server, ran));
    }

    private static Ran perform(NumenPlayer her, MinecraftServer server, String line) {
        String[] words = line.split("\\s+", 2);
        if (HELP.equals(words[0])) {
            return help(her, server, line, words.length == 2 ? words[1].trim() : "");
        }
        Echo.Outcome done = Echo.asHer(her, line);
        List<String> output = new ArrayList<>(done.lines());
        Ran ran = new Ran("/" + line, output, done.result());
        if (!done.succeeded()) {
            throw new ApiError(
                ErrorKind.FAILED,
                "/" + line + " failed: " + (output.isEmpty() ? "(no output)" : String.join("\n", output)),
                null,
                ran);
        }
        return ran;
    }

    @SuppressWarnings("unchecked")
    private static Ran help(NumenPlayer her, MinecraftServer server, String line, String target) {
        Map<String, ICommand> commands = server.getCommandManager().getCommands();
        List<String> output = new ArrayList<>();
        if (target.isEmpty()) {
            TreeSet<String> names = new TreeSet<>();
            for (Map.Entry<String, ICommand> e : commands.entrySet()) {
                if (e.getValue().canCommandSenderUseCommand(her)) {
                    names.add("/" + e.getKey());
                }
            }
            output.addAll(names);
            return new Ran("/" + line, output, output.size());
        }
        ICommand cmd = commands.get(target.startsWith("/") ? target.substring(1) : target);
        if (cmd == null) {
            throw new ApiError(ErrorKind.FAILED, "unknown command: /" + target, null);
        }
        output.add(cmd.getCommandUsage(her));
        return new Ran("/" + line, output, 1);
    }
}
