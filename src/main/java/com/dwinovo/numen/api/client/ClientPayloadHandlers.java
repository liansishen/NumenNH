package com.dwinovo.numen.api.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.dwinovo.numen.api.agent.request.BodySnapshot;
import com.dwinovo.numen.api.agent.tool.LookTool;
import com.dwinovo.numen.api.agent.tool.ToolRegistry;
import com.dwinovo.numen.api.client.agent.ClientCompanions;
import com.dwinovo.numen.api.client.agent.NumenRoster;
import com.dwinovo.numen.api.client.chat.ChatDisplayModes;
import com.dwinovo.numen.api.client.chat.RawMessageMode;
import com.dwinovo.numen.api.client.consent.ConsentCards;
import com.dwinovo.numen.api.client.data.ClientNumenLocations;
import com.dwinovo.numen.api.client.data.ClientNumenState;
import com.dwinovo.numen.api.client.scene.ClientScenePainter;
import com.dwinovo.numen.api.client.screen.BackpackScreen;
import com.dwinovo.numen.api.client.screen.NumenScreen;
import com.dwinovo.numen.api.client.seat.ClientSeats;
import com.dwinovo.numen.api.mind.LoopHost;
import com.dwinovo.numen.api.network.ClientPayloadSink;
import com.dwinovo.numen.api.network.payload.ClientUiActionPayload;
import com.dwinovo.numen.api.network.payload.CompanionListPayload;
import com.dwinovo.numen.api.network.payload.NumenLocationsPayload;

/**
 * 下行(S2C)载荷的客户端处理体安装入口（1.7.10）。
 */
public final class ClientPayloadHandlers {

    private ClientPayloadHandlers() {}

    public static void install() {
        ClientPayloadSink.companionList = ClientPayloadHandlers::handleCompanionList;
        ClientPayloadSink.consent = ConsentCards::accept;
        ClientPayloadSink.state = p -> {
            ClientNumenState.update(p.uuid(), BodySnapshot.of(p, System.currentTimeMillis()));
            LoopHost brain = ClientSeats.brain(p.uuid());
            if (brain != null) {
                brain.held(p.hold());
            }
        };
        ClientPayloadSink.locations = ClientPayloadHandlers::handleLocations;
        ClientPayloadSink.uiAction = ClientPayloadHandlers::handleUiAction;
        ClientPayloadSink.tokenOrder = ClientTokens::carryOut;
        ClientPayloadSink.seat = ClientSeats::received;
        ClientPayloadSink.backpack = BackpackScreen::open;
        ClientCompanions.install();
        ToolRegistry.register(new LookTool(new ClientScenePainter()));
    }

    private static void handleCompanionList(CompanionListPayload p) {
        Map<UUID, String> before = new HashMap<>();
        for (NumenRoster.Entry e : NumenRoster.instance().entries()) {
            before.put(e.uuid(), e.name());
        }
        List<NumenRoster.Entry> snapshot = new ArrayList<>();
        Set<UUID> onRoster = new LinkedHashSet<>();
        for (CompanionListPayload.Entry e : p.companions()) {
            snapshot.add(new NumenRoster.Entry(e.uuid(), e.name(), e.creative(), e.outside(), e.options()));
            onRoster.add(e.uuid());
        }
        NumenRoster.instance().replaceAll(p.worldId(), snapshot, p.options());
        ClientSeats.sit(NumenRoster.instance());

        for (UUID gone : before.keySet()) {
            if (!onRoster.contains(gone)) {
                ClientCompanions.forget(gone);
            }
        }
    }

    private static void handleLocations(NumenLocationsPayload p) {
        long now = System.currentTimeMillis();
        for (NumenLocationsPayload.Snapshot s : p.snapshots()) {
            ClientNumenLocations.update(s.uuid(), new ClientNumenLocations.Snapshot(
                s.found(), s.loaded(), s.x(), s.y(), s.z(), s.dimension(), s.hp(), s.maxHp(), now));
        }
    }

    private static void handleUiAction(ClientUiActionPayload p) {
        switch (p.action()) {
            case OPEN_SETTINGS -> NumenScreen.openSettings();
            case DEBUG_TEXT_ON -> ChatDisplayModes.set(new RawMessageMode());
            case DEBUG_TEXT_OFF -> ChatDisplayModes.set(null);
        }
    }
}
