package com.liansishen.numen.api.skin;

import java.net.InetSocketAddress;
import java.net.ProxySelector;
import java.net.http.HttpClient;
import java.time.Duration;

import com.liansishen.numen.api.platform.Services;

final class ProxiedHttp {

    private ProxiedHttp() {}

    static HttpClient client() {
        HttpClient.Builder b = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL);
        String proxy = Services.config().getProxy();
        if (proxy != null && !proxy.isBlank()) {
            int colon = proxy.lastIndexOf(':');
            if (colon > 0) {
                try {
                    b.proxy(ProxySelector.of(new InetSocketAddress(
                        proxy.substring(0, colon),
                        Integer.parseInt(proxy.substring(colon + 1).trim()))));
                } catch (RuntimeException ignored) {
                    // 端口不是数字之类——按直连走
                }
            }
        }
        return b.build();
    }
}
