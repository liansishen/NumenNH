package com.liansishen.numen.api.program;

import java.util.UUID;
import java.util.function.Consumer;

import com.liansishen.numen.shaded.gson.JsonObject;

/**
 * 反向请求的传输：服务端上的程序调了客户端函数时如何发往主人客户端。
 */
public interface ClientTransport {

    record Request(UUID companion, String callId, String function, JsonObject arguments) {}

    void request(Request request, Consumer<String> done);

    void cancel(String callId);
}
