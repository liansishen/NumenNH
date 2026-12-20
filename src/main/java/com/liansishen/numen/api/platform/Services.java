package com.liansishen.numen.api.platform;

import java.util.ServiceLoader;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.platform.services.IBlockCapabilityReader;
import com.liansishen.numen.api.platform.services.IBoatPhysics;
import com.liansishen.numen.api.platform.services.IEntityPairing;
import com.liansishen.numen.api.platform.services.INetworkChannel;
import com.liansishen.numen.api.platform.services.INumenConfig;
import com.liansishen.numen.api.platform.services.IPermissions;
import com.liansishen.numen.api.platform.services.IPlatformHelper;

/**
 * 平台服务注册表（经 Java {@link ServiceLoader} 按需懒加载）。
 */
public class Services {

    private static final Lazy<IPlatformHelper> PLATFORM = new Lazy<>(IPlatformHelper.class);
    private static final Lazy<INetworkChannel> NETWORK = new Lazy<>(INetworkChannel.class);
    private static final Lazy<INumenConfig> CONFIG = new Lazy<>(INumenConfig.class);
    private static final Lazy<IBlockCapabilityReader> CAPS = new Lazy<>(IBlockCapabilityReader.class);
    private static final Lazy<IBoatPhysics> BOATS = new Lazy<>(IBoatPhysics.class);
    private static final Lazy<IPermissions> PERMISSIONS = new Lazy<>(IPermissions.class);
    private static final Lazy<IEntityPairing> PAIRING = new Lazy<>(IEntityPairing.class);

    public static IPlatformHelper platform() {
        return PLATFORM.get();
    }

    public static INetworkChannel network() {
        return NETWORK.get();
    }

    public static INumenConfig config() {
        return CONFIG.get();
    }

    public static IBlockCapabilityReader caps() {
        return CAPS.get();
    }

    public static IBoatPhysics boats() {
        return BOATS.get();
    }

    public static IPermissions permissions() {
        return PERMISSIONS.get();
    }

    public static IEntityPairing pairing() {
        return PAIRING.get();
    }

    private static final class Lazy<T> {

        private final Class<T> type;
        private T service;

        Lazy(Class<T> type) {
            this.type = type;
        }

        synchronized T get() {
            if (this.service == null) {
                this.service = load(this.type);
            }
            return this.service;
        }
    }

    public static <T> T load(Class<T> clazz) {
        final T loadedService = ServiceLoader.load(clazz, Services.class.getClassLoader())
            .findFirst()
            .orElseThrow(() -> new NullPointerException("Failed to load service for " + clazz.getName()));
        Constants.LOG.debug("Loaded {} for service {}", loadedService, clazz);
        return loadedService;
    }
}
