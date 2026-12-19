package com.dwinovo.numen.api;

import java.nio.file.Path;

import com.dwinovo.numen.api.platform.Services;

/**
 * Numen 配置文件在磁盘上的统一根目录：{@code config/numen/}。
 */
public final class NumenPaths {

    private NumenPaths() {}

    public static Path config() {
        return Services.platform().getConfigDir().resolve(Constants.CONFIG_ROOT);
    }

    public static Path skins() {
        return config().resolve("skins");
    }
}
