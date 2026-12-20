package com.liansishen.numen.api.client.agent;

import java.io.IOException;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

import com.liansishen.numen.api.Constants;

/**
 * 接进来的 MCP 服务器需要 OAuth 授权时由触发连接的那台客户端打开浏览器（1.7.10）。
 */
public final class McpAuthPrompt {

    private static final Set<String> EXPECTING = new HashSet<>();

    private McpAuthPrompt() {}

    public static void expect(String server) {
        EXPECTING.add(server);
    }

    static void onServers() {
        EXPECTING.removeIf(name -> {
            ClientLibraries.McpClientRow row = ClientLibraries.mcpClients().stream()
                .filter(r -> r.name().equals(name)).findFirst().orElse(null);
            if (row == null) {
                return true;
            }
            if (row.authUrl() != null) {
                openBrowser(row.authUrl());
                return true;
            }
            return switch (row.status()) {
                case CONNECTED, FAILED, DISABLED -> true;
                case CONNECTING, AUTHORIZING -> false;
            };
        });
    }

    private static void openBrowser(String url) {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        try {
            if (os.contains("win")) {
                new ProcessBuilder("rundll32", "url.dll,FileProtocolHandler", url).start();
            } else if (os.contains("mac")) {
                new ProcessBuilder("open", url).start();
            } else {
                new ProcessBuilder("xdg-open", url).start();
            }
        } catch (IOException e) {
            Constants.LOG.warn("[numen-mcp] could not open auth url {}: {}", url, e.toString());
        }
    }

    static void clear() {
        EXPECTING.clear();
    }
}
