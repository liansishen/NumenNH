package com.liansishen.numen.api.sdk;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.command.ICommandSender;
import net.minecraft.server.MinecraftServer;

import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.mc.Completions;
import com.liansishen.numen.api.mc.Echo;

public final class OnHer {

    private final NumenPlayer her;

    OnHer(NumenPlayer her) {
        this.her = her;
    }

    public List<String> run(String command, String... values) {
        MinecraftServer server = this.her.mcServer;
        Echo echo = new Echo(true);
        ICommandSender source = echo.source(server);
        String line = line(name(), command, values);
        this.her.fakeClient().runCommand(echo::toHer, () -> {
            int result = server.getCommandManager().executeCommand(source, line);
            echo.onResult(result > 0, result);
        });
        return echo.lines();
    }

    public List<String> next(String command, String... values) {
        MinecraftServer server = this.her.mcServer;
        String typed = line(name(), command, values) + " ";
        List<String> out = new ArrayList<>();
        for (String text : Completions.texts(server, server, typed)) {
            out.add(value(text));
        }
        return out;
    }

    private String name() {
        return this.her.getCommandSenderName();
    }

    static String line(String her, String command, String... values) {
        StringBuilder sb = new StringBuilder(command).append(' ').append(escapeIfRequired(her));
        for (String value : values) {
            sb.append(' ').append(escapeIfRequired(value));
        }
        return sb.toString();
    }

    static String escapeIfRequired(String input) {
        if (input == null || input.isEmpty()) {
            return "\"\"";
        }
        boolean simple = true;
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (!((c >= '0' && c <= '9') || (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')
                || c == '_' || c == '-' || c == '.' || c == '+')) {
                simple = false;
                break;
            }
        }
        if (simple) {
            return input;
        }
        StringBuilder out = new StringBuilder("\"");
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (c == '\\' || c == '"') {
                out.append('\\');
            }
            out.append(c);
        }
        return out.append('"').toString();
    }

    static String value(String written) {
        if (written.length() < 2 || !written.startsWith("\"") || !written.endsWith("\"")) {
            return written;
        }
        return written.substring(1, written.length() - 1).replace("\\\"", "\"").replace("\\\\", "\\");
    }
}
