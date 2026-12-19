package com.dwinovo.numen.api.network;

import java.util.function.Consumer;

import com.dwinovo.numen.api.network.payload.HelloAckPayload;
import com.dwinovo.numen.api.network.payload.ServerHelloPayload;

/**
 * 下行(S2C)载荷的客户端处理挂点（随阶段 1 后续节点逐步扩展）。
 */
public final class ClientPayloadSink {

    private ClientPayloadSink() {}

    public static volatile Consumer<ServerHelloPayload> serverHello = p -> {};
    public static volatile Consumer<HelloAckPayload> helloAck = p -> {};
}
