package com.liansishen.numen.api.mc;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.command.ICommandSender;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.IChatComponent;

import com.liansishen.numen.api.entity.NumenPlayer;

/**
 * 1.7.10 执行一行指令并收集全部回话（来源回话 + 执行期间直接发送给假人的消息）。
 */
public final class Echo {

    private static final String ADMIN_AUDIT = "chat.type.admin";

    private final boolean informAdmins;
    private final List<String> lines = new ArrayList<>();
    private boolean ran;
    private boolean anySuccess;
    private int result;

    public Echo(boolean informAdmins) {
        this.informAdmins = informAdmins;
    }

    public record Outcome(List<String> lines, int result, boolean succeeded) {}

    public static Outcome asHer(NumenPlayer her, String line) {
        Echo echo = new Echo(true);
        MinecraftServer server = her.mcServer;
        ICommandSender source = echo.source(server, her, false);
        String command = stripLeadingSlash(line);
        her.fakeClient().runCommand(echo::toHer, () -> {
            int value = server.getCommandManager().executeCommand(source, command);
            echo.onResult(value > 0, value);
        });
        return new Outcome(echo.lines(), echo.result(), echo.succeeded());
    }

    public ICommandSender source(MinecraftServer server) {
        return new EchoSource(this, server, null, true);
    }

    public ICommandSender source(MinecraftServer server, NumenPlayer actor, boolean elevated) {
        return new EchoSource(this, server, actor, elevated);
    }

    public boolean succeeded() {
        return this.ran && this.anySuccess;
    }

    public int result() {
        return this.result;
    }

    public List<String> lines() {
        return List.copyOf(this.lines);
    }

    public boolean informAdmins() {
        return this.informAdmins;
    }

    void said(IChatComponent message) {
        this.lines.add(message.getUnformattedText());
    }

    public void toHer(IChatComponent message) {
        if (message instanceof ChatComponentTranslation translated && ADMIN_AUDIT.equals(translated.getKey())) {
            return;
        }
        this.lines.add(message.getUnformattedText());
    }

    public void onResult(boolean success, int value) {
        this.ran = true;
        this.anySuccess |= success;
        this.result += value;
    }

    private static String stripLeadingSlash(String line) {
        String s = line == null ? "" : line.strip();
        return s.startsWith("/") ? s.substring(1) : s;
    }
}
