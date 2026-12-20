package com.liansishen.numen.api.compat.net;

/**
 * 自定义网络载荷统一接口，替代 1.20.5+ {@code CustomPacketPayload}。
 */
public interface Payload {

    PayloadType<? extends Payload> type();
}
