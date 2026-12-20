package com.liansishen.numen.api.compat.client;

import java.nio.charset.StandardCharsets;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executor;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.GuiPlayerInfo;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.resources.I18n;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.IChatComponent;
import net.minecraft.util.MovingObjectPosition;

import com.liansishen.numen.api.client.agent.NumenRoster;
import com.mojang.authlib.GameProfile;

/**
 * 1.7.10 客户端环境统一适配入口：收敛 {@code Minecraft} 实例、主线程调度、缩放、剪贴板、
 * 多语言（带无头回退表）、聊天输出、在线玩家与准星同伴探测。
 */
public final class ClientMc {

    private static final Executor MAIN_EXECUTOR = task -> {
        if (task == null) {
            return;
        }
        Runnable guarded = () -> {
            try {
                task.run();
            } catch (Throwable t) {
                com.liansishen.numen.api.Constants.LOG.error("[numen-client] task scheduled on client main thread threw", t);
            }
        };
        Minecraft mc = mc();
        if (mc != null) {
            mc.func_152344_a(guarded);
        } else {
            guarded.run();
        }
    };

    private static volatile Map<String, String> fallbackEn;

    private ClientMc() {}

    public static Minecraft mc() {
        try {
            return Minecraft.getMinecraft();
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static FontRenderer font() {
        Minecraft mc = mc();
        return mc == null ? null : mc.fontRenderer;
    }

    public static Executor mainExecutor() {
        return MAIN_EXECUTOR;
    }

    public static void execute(Runnable task) {
        MAIN_EXECUTOR.execute(task);
    }

    public static boolean isSameThread() {
        Minecraft mc = mc();
        if (mc == null) {
            return true;
        }
        try {
            return mc.func_152345_ab();
        } catch (Throwable ignored) {
            return true;
        }
    }

    public static int displayWidth() {
        Minecraft mc = mc();
        return mc == null ? 0 : mc.displayWidth;
    }

    public static int displayHeight() {
        Minecraft mc = mc();
        return mc == null ? 0 : mc.displayHeight;
    }

    public static int guiScale() {
        Minecraft mc = mc();
        if (mc == null || mc.displayWidth <= 0 || mc.displayHeight <= 0) {
            return 1;
        }
        return Math.max(1, new ScaledResolution(mc, mc.displayWidth, mc.displayHeight).getScaleFactor());
    }

    public static int scaledWidth() {
        Minecraft mc = mc();
        if (mc == null || mc.displayWidth <= 0 || mc.displayHeight <= 0) {
            return 0;
        }
        return new ScaledResolution(mc, mc.displayWidth, mc.displayHeight).getScaledWidth();
    }

    public static int scaledHeight() {
        Minecraft mc = mc();
        if (mc == null || mc.displayWidth <= 0 || mc.displayHeight <= 0) {
            return 0;
        }
        return new ScaledResolution(mc, mc.displayWidth, mc.displayHeight).getScaledHeight();
    }

    public static UUID playerUuid() {
        Minecraft mc = mc();
        return mc != null && mc.thePlayer != null ? mc.thePlayer.getUniqueID() : null;
    }

    public static UUID sessionUuid() {
        Minecraft mc = mc();
        if (mc == null || mc.getSession() == null) {
            return null;
        }
        GameProfile profile = mc.getSession().func_148256_e();
        return profile == null ? null : profile.getId();
    }

    public static String sessionName() {
        Minecraft mc = mc();
        if (mc == null || mc.getSession() == null) {
            return "";
        }
        GameProfile profile = mc.getSession().func_148256_e();
        return profile != null && profile.getName() != null ? profile.getName() : "";
    }

    public static boolean isConnected() {
        Minecraft mc = mc();
        return mc != null && mc.getNetHandler() != null;
    }

    public static boolean isSingleplayer() {
        Minecraft mc = mc();
        return mc != null && mc.isSingleplayer();
    }

    public static String clipboard() {
        try {
            String value = GuiScreen.getClipboardString();
            return value == null ? "" : value;
        } catch (Throwable ignored) {
            return "";
        }
    }

    public static void setClipboard(String text) {
        try {
            GuiScreen.setClipboardString(text == null ? "" : text);
        } catch (Throwable ignored) {
        }
    }

    public static String i18n(String key, Object... args) {
        String raw = null;
        try {
            Minecraft mc = mc();
            if (mc != null && mc.getResourceManager() != null) {
                raw = I18n.format(key, args);
            }
        } catch (Throwable ignored) {
            raw = null;
        }
        if (raw == null || raw.equals(key)) {
            Map<String, String> table = fallbackEn();
            String template = table.get(key);
            if (template != null) {
                raw = args == null || args.length == 0 ? template : formatSafe(template, args);
            } else if (raw == null) {
                raw = key;
            }
        }
        return raw.replace("\\n", "\n");
    }

    public static boolean hasTranslation(String key) {
        try {
            Minecraft mc = mc();
            if (mc != null && mc.getResourceManager() != null) {
                String value = I18n.format(key);
                if (value != null && !value.equals(key)) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return fallbackEn().containsKey(key);
    }

    private static String formatSafe(String template, Object... args) {
        try {
            return String.format(template, args);
        } catch (RuntimeException ignored) {
            return template;
        }
    }

    private static Map<String, String> fallbackEn() {
        Map<String, String> loaded = fallbackEn;
        if (loaded != null) {
            return loaded;
        }
        Map<String, String> map = new HashMap<>();
        try (InputStream in = ClientMc.class.getResourceAsStream("/assets/numennh/lang/en_US.lang")) {
            if (in != null) {
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        if (line.isEmpty() || line.startsWith("#")) {
                            continue;
                        }
                        int eq = line.indexOf('=');
                        if (eq > 0) {
                            map.put(line.substring(0, eq), line.substring(eq + 1));
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        loaded = Collections.unmodifiableMap(map);
        fallbackEn = loaded;
        return loaded;
    }

    public static void sendChat(IChatComponent line) {
        Minecraft mc = mc();
        if (line != null && mc != null && mc.ingameGUI != null && mc.ingameGUI.getChatGUI() != null) {
            mc.ingameGUI.getChatGUI().printChatMessage(line);
        }
    }

    public static String playerName(UUID who) {
        if (who == null) {
            return "";
        }
        if (who.equals(sessionUuid())) {
            return sessionName();
        }
        for (EntityPlayer p : onlinePlayers()) {
            if (who.equals(p.getUniqueID())) {
                return p.getCommandSenderName();
            }
        }
        return "";
    }

    @SuppressWarnings("unchecked")
    public static List<EntityPlayer> onlinePlayers() {
        Minecraft mc = mc();
        if (mc == null || mc.theWorld == null || mc.theWorld.playerEntities == null) {
            return List.of();
        }
        return (List<EntityPlayer>) mc.theWorld.playerEntities;
    }

    @SuppressWarnings("unchecked")
    public static boolean isPlayerOnline(UUID id) {
        if (id == null) {
            return false;
        }
        String matchedName = null;
        for (EntityPlayer p : onlinePlayers()) {
            if (id.equals(p.getUniqueID())) {
                return true;
            }
        }
        Minecraft mc = mc();
        if (mc != null && mc.getNetHandler() != null && mc.getNetHandler().playerInfoList != null) {
            String known = NumenRoster.instance().name(id);
            if (known != null && !known.isBlank()) {
                matchedName = known;
            }
            if (matchedName != null) {
                for (GuiPlayerInfo info : (List<GuiPlayerInfo>) mc.getNetHandler().playerInfoList) {
                    if (matchedName.equals(info.name)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    public static AbstractClientPlayer findClientPlayer(UUID id) {
        if (id == null) {
            return null;
        }
        for (EntityPlayer p : onlinePlayers()) {
            if (p instanceof AbstractClientPlayer acp && id.equals(p.getUniqueID())) {
                return acp;
            }
        }
        return null;
    }

    public static AbstractClientPlayer crosshairCompanion() {
        Minecraft mc = mc();
        if (mc == null) {
            return null;
        }
        MovingObjectPosition mop = mc.objectMouseOver;
        if (mop != null && mop.entityHit instanceof AbstractClientPlayer p
            && NumenRoster.instance().entry(p.getUniqueID()) != null) {
            return p;
        }
        return null;
    }
}
