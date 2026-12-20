package com.liansishen.numen.api.network;

import java.util.function.Consumer;

import com.liansishen.numen.api.network.payload.BackpackOpenPayload;
import com.liansishen.numen.api.network.payload.ClientUiActionPayload;
import com.liansishen.numen.api.network.payload.CompanionListPayload;
import com.liansishen.numen.api.network.payload.ConsentRequestPayload;
import com.liansishen.numen.api.network.payload.HelloAckPayload;
import com.liansishen.numen.api.network.payload.LibraryPayload;
import com.liansishen.numen.api.network.payload.NumenLocationsPayload;
import com.liansishen.numen.api.network.payload.NumenStatePayload;
import com.liansishen.numen.api.network.payload.SeatPayload;
import com.liansishen.numen.api.network.payload.ServerHelloPayload;
import com.liansishen.numen.api.network.payload.TokenOrderPayload;

/**
 * 下行(S2C)载荷的客户端处理挂点（1.3B2 / 1.4 逐项接入真实客户端处理器）。
 */
public final class ClientPayloadSink {

    private ClientPayloadSink() {}

    public static volatile Consumer<ServerHelloPayload> serverHello = p -> {};
    public static volatile Consumer<HelloAckPayload> helloAck = p -> {};
    public static volatile Consumer<NumenStatePayload> state = p -> {};
    public static volatile Consumer<ConsentRequestPayload> consent = p -> {};
    public static volatile Consumer<LibraryPayload> library = p -> {};
    public static volatile Consumer<CompanionListPayload> companionList = p -> {};
    public static volatile Consumer<ClientUiActionPayload> uiAction = p -> {};
    public static volatile Consumer<TokenOrderPayload> tokenOrder = p -> {};
    public static volatile Consumer<NumenLocationsPayload> locations = p -> {};
    public static volatile Consumer<BackpackOpenPayload> backpack = p -> {};
    public static volatile Consumer<SeatPayload> seat = p -> {};
}
