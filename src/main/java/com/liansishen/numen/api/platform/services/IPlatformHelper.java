package com.liansishen.numen.api.platform.services;

import java.nio.file.Path;
import java.util.List;

public interface IPlatformHelper {

    String getPlatformName();

    Path getConfigDir();

    boolean isModLoaded(String modId);

    boolean isDevelopmentEnvironment();

    String modVersion(String modId);

    String modName(String modId);

    List<String> modAuthors(String modId);

    Path modResource(String modId, String path);

    default String getEnvironmentName() {
        return isDevelopmentEnvironment() ? "development" : "production";
    }
}
