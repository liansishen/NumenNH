package com.liansishen.numen.api.seat;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

import com.liansishen.numen.api.CompanionEvent;
import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.agent.inbox.EventQueue;
import com.liansishen.numen.api.agent.inbox.EventTypes;
import com.liansishen.numen.api.agent.memory.NoteBook;
import com.liansishen.numen.api.contact.Reply;
import com.liansishen.numen.api.entity.CompanionEvents;
import com.liansishen.numen.api.program.ClientTransport;
import com.liansishen.numen.api.records.StreamBook;
import com.liansishen.numen.api.scene.SceneReply;
import com.liansishen.numen.api.scene.SceneRequest;
import com.liansishen.numen.api.sdk.ApiSearch;
import com.liansishen.numen.api.task.Schedule;
import com.liansishen.numen.mcp.rpc.RpcError;
import com.liansishen.numen.mcp.rpc.RpcException;
import com.liansishen.numen.mcp.rpc.RpcMessage;
import com.liansishen.numen.mcp.rpc.RpcPeer;
import com.liansishen.numen.shaded.gson.JsonArray;
import com.liansishen.numen.shaded.gson.JsonElement;
import com.liansishen.numen.shaded.gson.JsonObject;

final class SeatConnection {

    final UUID player;
    private final Seats seats;
    private final RpcPeer peer;
    private final RpcPeer.Outbound out;
    private final Map<UUID, Seat> opened = new ConcurrentHashMap<>();
    private volatile boolean closed;

    SeatConnection(Seats seats, UUID player, RpcPeer.Outbound wire) {
        this.seats = seats;
        this.player = player;
        this.out = message -> {
            if (closed) {
                throw new IOException("its owner's client disconnected");
            }
            wire.send(message);
        };
        this.peer = new RpcPeer(seats.handlers());
        peer.onRequest(SeatMethods.SEAT_OPEN, this::open);
        peer.onRequest(SeatMethods.CATALOG_GET, in -> seat(in).catalog());
        peer.onRequest(SeatMethods.PROGRAM_RUN, this::run);
        peer.onRequest(SeatMethods.PROGRAM_CUT, in -> {
            seat(in).cut(Params.string(in.params(), "program"), Params.bool(in.params(), "stop_body", false));
            return new JsonObject();
        });
        peer.onRequest(SeatMethods.BODY_STOP, in -> seat(in).stopBody().toJson());
        peer.onRequest(SeatMethods.STATE_GET, this::state);
        peer.onRequest(SeatMethods.API_SEARCH, this::searchApi);
        peer.onNotification(SeatMethods.CONVERSATION_APPEND, this::append);
        peer.onNotification(SeatMethods.CONVERSATION_NEW, this::startConversation);
        peer.onRequest(SeatMethods.CONVERSATION_READ, this::readConversation);
        peer.onRequest(SeatMethods.CONVERSATION_PAGE, this::page);
        peer.onRequest(SeatMethods.CONVERSATION_WATCH, this::watch);
        peer.onNotification(SeatMethods.RUN_STARTED, this::runStarted);
        peer.onNotification(SeatMethods.RUN_ENDED, this::runEnded);
        peer.onNotification(SeatMethods.QUEUE_CONSUME, this::consume);
        peer.onNotification(SeatMethods.MEMORY_PUT, params -> memory(params, "put a memory",
            (seat, p) -> seat.putMemory(this, HerMemory.noteOf(p.getAsJsonObject("memory")))));
        peer.onNotification(SeatMethods.MEMORY_FORGET, params -> memory(params, "forgot a memory of",
            (seat, p) -> seat.forgetMemory(this, p.get("name").getAsString())));
        peer.onNotification(SeatMethods.MEMORY_CLEAR, params -> memory(params, "cleared the memories of",
            (seat, p) -> seat.clearMemory(this)));
        peer.onRequest(SeatMethods.MEMORY_GET, this::getMemory);
        peer.onRequest(SeatMethods.MEMORY_ALL, this::allMemories);
        peer.onRequest(SeatMethods.MEMORY_HANDOVER, this::handoverMemories);
        peer.onRequest(SeatMethods.QUEUE_PUSH, this::pushQueue);
        peer.onRequest(SeatMethods.CONTACTS_LIST, in -> reply(seat(in).listContacts(this)));
        peer.onRequest(SeatMethods.CONTACTS_READ, in -> reply(seat(in).readMessages(
            this,
            Params.string(in.params(), "contact"),
            in.params().has("before") ? Params.requiredInteger(in.params(), "before") : null,
            (int) Params.requiredInteger(in.params(), "limit"))));
        peer.onRequest(SeatMethods.CONTACTS_SEND, in -> reply(seat(in).sendMessage(
            this,
            Params.string(in.params(), "to"),
            Params.string(in.params(), "message"),
            Params.bool(in.params(), "everyone", false))));
        peer.onRequest(SeatMethods.PICTURE_PUT, this::putPicture);
        peer.onRequest(SeatMethods.PICTURE_GET, this::getPicture);
        peer.onRequest(SeatMethods.SCENE_GET, this::getScene);
        peer.onRequest(SeatMethods.SCHEDULE_PUT, this::putSchedule);
        peer.onRequest(SeatMethods.SCHEDULE_DELETE, this::deleteSchedule);
        peer.onRequest(SeatMethods.SCHEDULE_HANDOVER, this::handoverSchedules);
        new People(seats, player).register(peer);
    }

    void receive(RpcMessage message) {
        peer.receive(message, out);
    }

    void close() {
        closed = true;
        peer.failPending(new IOException("its owner's client disconnected"));
        opened.values().forEach(seat -> seat.detach(this));
        opened.clear();
    }

    void drop() {
        closed = true;
        peer.failPending(new IOException("the server stopped"));
        opened.clear();
    }

    void release(UUID companion) {
        opened.remove(companion);
    }

    void send(SeatEvent event, int unreadContacts) {
        JsonObject params = event.toJson();
        params.addProperty("unread_contacts", unreadContacts);
        notify(SeatMethods.EVENTS_NEW, params);
    }

    boolean programEnded(UUID companion, ProgramResult result) {
        JsonObject params = result.toJson();
        params.addProperty("companion", companion.toString());
        try {
            peer.notify(SeatMethods.PROGRAM_ENDED, params, out);
            return true;
        } catch (IOException gone) {
            return false;
        }
    }

    void working(UUID companion, String chat, boolean on) {
        JsonObject params = new JsonObject();
        params.addProperty("companion", companion.toString());
        params.addProperty("chat", chat);
        params.addProperty("working", on);
        notify(SeatMethods.CHATS_WORKING, params);
    }

    void rows(UUID companion, UUID conversation, List<JsonObject> rows) {
        JsonObject params = new JsonObject();
        params.addProperty("companion", companion.toString());
        params.addProperty("conversation", conversation.toString());
        params.add("rows", ConversationOpened.array(rows));
        notify(SeatMethods.CONVERSATION_ROWS, params);
    }

    void lost(UUID companion, String reason) {
        JsonObject params = new JsonObject();
        params.addProperty("companion", companion.toString());
        params.addProperty("reason", reason);
        notify(SeatMethods.SEAT_LOST, params);
    }

    void dropped(UUID companion, List<Long> seqs) {
        JsonObject params = new JsonObject();
        params.addProperty("companion", companion.toString());
        JsonArray array = new JsonArray();
        seqs.forEach(array::add);
        params.add("seqs", array);
        notify(SeatMethods.EVENTS_DROPPED, params);
    }

    void catalogChanged(UUID companion, String version) {
        JsonObject params = new JsonObject();
        params.addProperty("companion", companion.toString());
        params.addProperty("catalog", version);
        notify(SeatMethods.CATALOG_CHANGED, params);
    }

    void notify(String method, JsonObject params) {
        try {
            peer.notify(method, params, out);
        } catch (IOException gone) {
            Constants.LOG.debug("[numen-seat] {} to {} not delivered: {}", method, player, gone.toString());
        }
    }

    RpcPeer.Outgoing callClient(ClientTransport.Request request) {
        JsonObject params = new JsonObject();
        params.addProperty("companion", request.companion().toString());
        params.addProperty("function", request.function());
        params.add("args", request.arguments());
        return peer.request(SeatMethods.CLIENT_CALL, params, out);
    }

    void cancelCall(RpcPeer.Outgoing call, String why) {
        peer.cancel(call, why, out);
    }

    private Seat seat(RpcPeer.Incoming in) throws RpcException {
        UUID companion = Params.uuid(in.params(), "companion");
        Seat seat = opened.get(companion);
        if (seat == null) {
            throw SeatErrors.noSeat(companion);
        }
        return seat;
    }

    private JsonElement open(RpcPeer.Incoming in) throws Exception {
        UUID companion = Params.uuid(in.params(), "companion");
        Seat seat = seats.seatFor(this, companion);
        opened.put(companion, seat);
        Opened answer = seat.attach(this).get();
        if (closed) {
            seat.detach(this);
            throw new IOException("its owner's client disconnected");
        }
        return answer.toJson();
    }

    private void append(JsonObject params) {
        UUID companion = seatedCompanion(params, "wrote rows of");
        if (companion == null) {
            return;
        }
        try {
            opened.get(companion).append(
                this,
                Params.uuid(params, "conversation"),
                ConversationOpened.objects(params.getAsJsonArray("rows")),
                consumed(params));
        } catch (RpcException | RuntimeException unreadable) {
            Constants.LOG.warn("[numen-seat] dropped an unreadable append from {}: {}", player, unreadable.toString());
        }
    }

    private void startConversation(JsonObject params) {
        UUID companion = seatedCompanion(params, "started a conversation of");
        if (companion == null) {
            return;
        }
        try {
            opened.get(companion).startConversation(this, Params.uuid(params, "conversation"), consumed(params));
        } catch (RpcException | RuntimeException unreadable) {
            Constants.LOG.warn(
                "[numen-seat] dropped an unreadable conversation start from {}: {}",
                player,
                unreadable.toString());
        }
    }

    private void consume(JsonObject params) {
        UUID companion = seatedCompanion(params, "consumed queue entries of");
        if (companion == null) {
            return;
        }
        try {
            opened.get(companion).consume(this, consumed(params));
        } catch (RuntimeException unreadable) {
            Constants.LOG.warn(
                "[numen-seat] dropped an unreadable queue consumption from {}: {}",
                player,
                unreadable.toString());
        }
    }

    private void memory(JsonObject params, String what, BiConsumer<Seat, JsonObject> change) {
        UUID companion = seatedCompanion(params, what);
        if (companion == null) {
            return;
        }
        try {
            change.accept(opened.get(companion), params);
        } catch (RuntimeException unreadable) {
            Constants.LOG.warn(
                "[numen-seat] dropped an unreadable memory change from {}: {}",
                player,
                unreadable.toString());
        }
    }

    private JsonElement getMemory(RpcPeer.Incoming in) throws Exception {
        NoteBook.Note note = seat(in).getMemory(Params.string(in.params(), "name")).get();
        JsonObject answer = new JsonObject();
        if (note != null) {
            answer.add("memory", HerMemory.toJson(note));
        }
        return answer;
    }

    private JsonElement allMemories(RpcPeer.Incoming in) throws Exception {
        JsonArray all = new JsonArray();
        seat(in).allMemories().get().forEach(note -> all.add(HerMemory.toJson(note)));
        JsonObject answer = new JsonObject();
        answer.add("memories", all);
        return answer;
    }

    private JsonElement handoverMemories(RpcPeer.Incoming in) throws Exception {
        List<NoteBook.Note> notes = new ArrayList<>();
        in.params().getAsJsonArray("memories").forEach(m -> notes.add(HerMemory.noteOf(m.getAsJsonObject())));
        JsonObject answer = new JsonObject();
        answer.addProperty("taken", seat(in).handoverMemories(this, notes).get());
        return answer;
    }

    private JsonElement putPicture(RpcPeer.Incoming in) throws Exception {
        Seat seat = seat(in);
        byte[] data;
        try {
            data = Base64.getDecoder().decode(Params.text(in.params(), "data"));
        } catch (IllegalArgumentException notBase64) {
            throw new RpcException(RpcError.INVALID_PARAMS, "params.data must be base64");
        }
        seat.putPicture(this, Params.string(in.params(), "id"), Params.string(in.params(), "media"), data).get();
        return new JsonObject();
    }

    private JsonElement getPicture(RpcPeer.Incoming in) throws Exception {
        UUID companion = Params.uuid(in.params(), "companion");
        String id = Params.string(in.params(), "id");
        requireOwner(companion);
        Optional<StreamBook.Picture> picture = seats.world().database()
            .read(reads -> HerRecord.picture(reads, companion, id)).get();
        JsonObject answer = new JsonObject();
        picture.ifPresent(found -> {
            answer.addProperty("media", found.media());
            answer.addProperty("data", Base64.getEncoder().encodeToString(found.data()));
        });
        return answer;
    }

    private JsonElement getScene(RpcPeer.Incoming in) throws Exception {
        Seat seat = seat(in);
        JsonObject params = in.params();
        SceneRequest request;
        try {
            request = SceneRequest.parse(
                Params.optionalString(params, "target"),
                Params.optionalString(params, "view"),
                params.has("range") && !params.get("range").isJsonNull()
                    ? Math.clamp(Params.requiredInteger(params, "range"), Integer.MIN_VALUE, Integer.MAX_VALUE)
                    : null);
        } catch (IllegalArgumentException invalid) {
            return new SceneReply.Refused(invalid.getMessage()).toJson();
        }
        return seats.onMain(() -> seats.world().scene(seat.companion, request)).toJson();
    }

    private JsonElement putSchedule(RpcPeer.Incoming in) throws Exception {
        JsonObject answer = new JsonObject();
        try {
            Schedule stored = seat(in).putSchedule(
                this,
                Params.optionalString(in.params(), "id"),
                Params.optionalString(in.params(), "words"),
                Params.requiredInteger(in.params(), "every"));
            answer.add("schedule", HerSchedules.toJson(stored));
        } catch (IllegalArgumentException refused) {
            answer.addProperty("refused", refused.getMessage());
        }
        return answer;
    }

    private JsonElement deleteSchedule(RpcPeer.Incoming in) throws Exception {
        JsonObject answer = new JsonObject();
        answer.addProperty("existed", seat(in).deleteSchedule(this, Params.string(in.params(), "id")));
        return answer;
    }

    private JsonElement handoverSchedules(RpcPeer.Incoming in) throws Exception {
        Seat seat = seat(in);
        JsonObject answer = new JsonObject();
        answer.addProperty(
            "taken",
            seat.handoverSchedules(this, HerSchedules.listFrom(in.params().getAsJsonArray("schedules"))));
        answer.add("schedules", HerSchedules.toJson(seat.schedules()));
        return answer;
    }

    private static List<Long> consumed(JsonObject params) {
        List<Long> seqs = new ArrayList<>();
        if (params.get("consumed") instanceof JsonArray array) {
            array.forEach(seq -> seqs.add(seq.getAsLong()));
        }
        return seqs;
    }

    private JsonElement pushQueue(RpcPeer.Incoming in) throws Exception {
        Seat seat = seat(in);
        List<EventQueue.Entry> entries = new ArrayList<>();
        for (JsonElement element : in.params().getAsJsonArray("entries")) {
            JsonObject json = element.getAsJsonObject();
            EventQueue.Entry entry = EventQueue.Entry.fromJson(json);
            if (!EventTypes.isRegistered(entry.type())) {
                throw new RpcException(RpcError.INVALID_PARAMS, "event kind is not registered: " + entry.type());
            }
            if (entry.text().isBlank()) {
                throw new RpcException(RpcError.INVALID_PARAMS, "an entry needs text");
            }
            entries.add(entry);
        }
        JsonArray seqs = new JsonArray();
        seat.push(this, entries).get().forEach(seqs::add);
        JsonObject answer = new JsonObject();
        answer.add("seqs", seqs);
        return answer;
    }

    private static JsonElement reply(CompletableFuture<Reply> done) throws Exception {
        Reply reply = done.get();
        JsonObject answer = new JsonObject();
        answer.addProperty(reply.refused() ? "refused" : "text", reply.text());
        answer.addProperty("unread_contacts", reply.unread());
        return answer;
    }

    private JsonElement readConversation(RpcPeer.Incoming in) throws Exception {
        JsonObject o = new JsonObject();
        o.addProperty("text", seat(in).readConversation().get());
        return o;
    }

    private JsonElement watch(RpcPeer.Incoming in) throws Exception {
        UUID companion = Params.uuid(in.params(), "companion");
        requireOwner(companion);
        seats.watch(companion, this);
        return new JsonObject();
    }

    private JsonElement page(RpcPeer.Incoming in) throws Exception {
        UUID companion = Params.uuid(in.params(), "companion");
        String cursor = Params.optionalString(in.params(), "cursor");
        int limit = (int) Math.max(1, Math.min(History.PAGE, Params.integer(in.params(), "limit", History.PAGE)));
        requireOwner(companion);
        return seats.world().database().read(reads -> History.page(reads, companion, cursor, limit)).get().toJson();
    }

    private void requireOwner(UUID companion) throws Exception {
        if (!seats.onMain(() -> seats.world().owns(companion, player))) {
            throw new RpcException(RpcError.INVALID_PARAMS, "you are not the owner of " + companion);
        }
    }

    private JsonElement run(RpcPeer.Incoming in) throws Exception {
        Seat seat = seat(in);
        Optional<ProgramResult> refused = seat.run(
            this,
            Params.string(in.params(), "program"),
            Params.requiredInteger(in.params(), "generation"),
            Params.string(in.params(), "code"),
            Params.string(in.params(), "description"));
        JsonObject o = refused.map(ProgramResult::toJson).orElseGet(JsonObject::new);
        o.addProperty("accepted", refused.isEmpty());
        return o;
    }

    private JsonElement searchApi(RpcPeer.Incoming in) throws Exception {
        Seat seat = seat(in);
        String query = Params.string(in.params(), "query");
        int max = (int) Params.integer(in.params(), "max_results", 0);
        JsonObject o = new JsonObject();
        try {
            o.addProperty("text", ApiSearch.search(query, max, seat.companion));
        } catch (IllegalArgumentException refused) {
            throw new RpcException(RpcError.INVALID_PARAMS, refused.getMessage());
        }
        return o;
    }

    private JsonElement state(RpcPeer.Incoming in) throws Exception {
        Seat seat = seat(in);
        JsonObject o = new JsonObject();
        seats.onMain(() -> {
            o.addProperty("generation", seats.generation(seat.companion));
            seats.world().state(seat.companion).toJson().asMap().forEach(o::add);
            return null;
        });
        return o;
    }

    private void runStarted(JsonObject params) {
        UUID companion = seatedCompanion(params);
        if (companion != null) {
            long run = params.get("run").getAsLong();
            seats.world().main().execute(() -> CompanionEvents.fire(
                CompanionEvent.RUN_STARTED,
                new CompanionEvent.RunStarted(companion, run)));
        }
    }

    private void runEnded(JsonObject params) {
        UUID companion = seatedCompanion(params);
        if (companion != null) {
            long run = params.get("run").getAsLong();
            CompanionEvent.Outcome outcome;
            try {
                outcome = CompanionEvent.Outcome.valueOf(params.get("outcome").getAsString());
            } catch (IllegalArgumentException unknown) {
                Constants.LOG.warn("[numen-seat] {} reported an unknown run outcome {}", player, params.get("outcome"));
                return;
            }
            String reason = params.has("reason") ? params.get("reason").getAsString() : "";
            opened.get(companion).turnEnded();
            seats.world().main().execute(() -> CompanionEvents.fire(
                CompanionEvent.RUN_ENDED,
                new CompanionEvent.RunEnded(companion, run, outcome, reason)));
        }
    }

    private UUID seatedCompanion(JsonObject params) {
        return seatedCompanion(params, "reported a run of");
    }

    private UUID seatedCompanion(JsonObject params, String what) {
        try {
            UUID companion = UUID.fromString(params.get("companion").getAsString());
            if (opened.containsKey(companion)) {
                return companion;
            }
            Constants.LOG.debug("[numen-seat] {} {} {}, whose seat it does not sit at", player, what, companion);
        } catch (RuntimeException unreadable) {
            Constants.LOG.warn("[numen-seat] dropped an unreadable run report from {}: {}", player, unreadable.toString());
        }
        return null;
    }
}
