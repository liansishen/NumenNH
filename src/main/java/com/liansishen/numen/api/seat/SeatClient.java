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
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.agent.inbox.EventQueue;
import com.liansishen.numen.api.agent.memory.NoteBook;
import com.liansishen.numen.api.agent.provider.Picture;
import com.liansishen.numen.api.contact.Reply;
import com.liansishen.numen.api.scene.SceneReply;
import com.liansishen.numen.api.scene.SceneRequest;
import com.liansishen.numen.api.sdk.ClientContext;
import com.liansishen.numen.api.sdk.Dispatcher;
import com.liansishen.numen.api.task.Schedule;
import com.liansishen.numen.mcp.rpc.RpcException;
import com.liansishen.numen.mcp.rpc.RpcMessage;
import com.liansishen.numen.mcp.rpc.RpcPeer;
import com.liansishen.numen.shaded.gson.JsonArray;
import com.liansishen.numen.shaded.gson.JsonElement;
import com.liansishen.numen.shaded.gson.JsonObject;
import com.liansishen.numen.shaded.gson.JsonParser;

public final class SeatClient {

    private final Executor main;
    private final RpcPeer peer;
    private final AtomicInteger quick = new AtomicInteger();
    private final RpcPeer.Outbound out;
    private final List<Consumer<SeatEvent>> onEvent = new CopyOnWriteArrayList<>();
    private final List<BiConsumer<UUID, String>> onCatalogChanged = new CopyOnWriteArrayList<>();
    private final List<BiConsumer<UUID, List<Long>>> onDropped = new CopyOnWriteArrayList<>();
    private final List<BiConsumer<UUID, Integer>> onUnread = new CopyOnWriteArrayList<>();
    private final List<WorkingListener> onWorking = new CopyOnWriteArrayList<>();
    private final List<BiConsumer<UUID, ProgramResult>> onProgramEnded = new CopyOnWriteArrayList<>();
    private final List<BiConsumer<UUID, String>> onSeatLost = new CopyOnWriteArrayList<>();
    private final List<RowsListener> onRows = new CopyOnWriteArrayList<>();
    private final Map<UUID, ClientContext> contexts = new ConcurrentHashMap<>();

    public SeatClient(Executor main, Executor handlers, RpcPeer.Outbound out) {
        this.main = main;
        this.out = out;
        this.peer = new RpcPeer(handlers);
        peer.onRequest(SeatMethods.CLIENT_CALL, this::clientCall);
        peer.onNotification(SeatMethods.EVENTS_NEW, this::eventArrived);
        peer.onNotification(SeatMethods.CATALOG_CHANGED, this::catalogChanged);
        peer.onNotification(SeatMethods.PROGRAM_ENDED, this::programEnded);
        peer.onNotification(SeatMethods.SEAT_LOST, this::seatLost);
        peer.onNotification(SeatMethods.EVENTS_DROPPED, this::eventsDropped);
        peer.onNotification(SeatMethods.CHATS_WORKING, this::chatWorking);
        peer.onNotification(SeatMethods.CONVERSATION_ROWS, this::rowsArrived);
    }

    public void receive(RpcMessage message) {
        peer.receive(message, out);
    }

    public void close() {
        peer.failPending(new IOException("the connection to the server closed"));
    }

    public Runnable onEvent(Consumer<SeatEvent> listener) {
        onEvent.add(listener);
        return () -> onEvent.remove(listener);
    }

    public Runnable onUnread(BiConsumer<UUID, Integer> listener) {
        onUnread.add(listener);
        return () -> onUnread.remove(listener);
    }

    public interface WorkingListener {

        void working(UUID companion, String chat, boolean working);
    }

    public void onWorking(WorkingListener listener) {
        onWorking.add(listener);
    }

    public Runnable onDropped(BiConsumer<UUID, List<Long>> listener) {
        onDropped.add(listener);
        return () -> onDropped.remove(listener);
    }

    public Runnable onProgramEnded(BiConsumer<UUID, ProgramResult> listener) {
        onProgramEnded.add(listener);
        return () -> onProgramEnded.remove(listener);
    }

    public void onSeatLost(BiConsumer<UUID, String> listener) {
        onSeatLost.add(listener);
    }

    public void serveContext(UUID companion, ClientContext context) {
        contexts.put(companion, context);
    }

    public interface RowsListener {

        void rows(UUID companion, UUID conversation, List<JsonObject> rows);
    }

    public void onRows(RowsListener listener) {
        onRows.add(listener);
    }

    public void onCatalogChanged(BiConsumer<UUID, String> listener) {
        onCatalogChanged.add(listener);
    }

    public CompletableFuture<Opened> open(UUID companion) {
        return call(SeatMethods.SEAT_OPEN, companion, new JsonObject()).thenApply(Opened::fromJson);
    }

    public CompletableFuture<JsonObject> catalog(UUID companion) {
        return call(SeatMethods.CATALOG_GET, companion, new JsonObject());
    }

    public CompletableFuture<Optional<ProgramResult>> run(UUID companion, long generation, String program, String code,
        String description) {
        JsonObject extra = new JsonObject();
        extra.addProperty("generation", generation);
        extra.addProperty("program", program);
        extra.addProperty("code", code);
        extra.addProperty("description", description);
        return call(SeatMethods.PROGRAM_RUN, companion, extra)
            .thenApply(o -> o.get("accepted").getAsBoolean() ? Optional.empty() : Optional.of(ProgramResult.fromJson(o)));
    }

    public CompletableFuture<String> apiSearch(UUID companion, String query, int maxResults) {
        JsonObject extra = new JsonObject();
        extra.addProperty("query", query);
        extra.addProperty("max_results", maxResults);
        return call(SeatMethods.API_SEARCH, companion, extra).thenApply(o -> o.get("text").getAsString());
    }

    public CompletableFuture<Void> cut(UUID companion, String program, boolean stopBody) {
        JsonObject extra = new JsonObject();
        extra.addProperty("program", program);
        extra.addProperty("stop_body", stopBody);
        return call(SeatMethods.PROGRAM_CUT, companion, extra).thenApply(o -> null);
    }

    public CompletableFuture<SeatState> stopBody(UUID companion) {
        return call(SeatMethods.BODY_STOP, companion, new JsonObject()).thenApply(SeatState::fromJson);
    }

    public CompletableFuture<Sitting> state(UUID companion) {
        return call(SeatMethods.STATE_GET, companion, new JsonObject())
            .thenApply(o -> new Sitting(o.get("generation").getAsLong(), SeatState.fromJson(o)));
    }

    private static Reply replyOf(JsonObject o) {
        int unread = o.get("unread_contacts").getAsInt();
        return o.has("refused") ? new Reply(o.get("refused").getAsString(), true, unread)
            : new Reply(o.get("text").getAsString(), false, unread);
    }

    public CompletableFuture<Reply> listContacts(UUID companion) {
        return call(SeatMethods.CONTACTS_LIST, companion, new JsonObject()).thenApply(SeatClient::replyOf);
    }

    public CompletableFuture<Reply> readMessages(UUID companion, String contact, Long before, int limit) {
        JsonObject extra = new JsonObject();
        extra.addProperty("contact", contact);
        if (before != null) {
            extra.addProperty("before", before);
        }
        extra.addProperty("limit", limit);
        return call(SeatMethods.CONTACTS_READ, companion, extra).thenApply(SeatClient::replyOf);
    }

    public CompletableFuture<Reply> sendMessage(UUID companion, String to, String message, boolean everyone) {
        JsonObject extra = new JsonObject();
        extra.addProperty("to", to);
        extra.addProperty("message", message);
        extra.addProperty("everyone", everyone);
        return call(SeatMethods.CONTACTS_SEND, companion, extra).thenApply(SeatClient::replyOf);
    }

    public CompletableFuture<JsonObject> ask(String method, JsonObject params) {
        return call(method, null, params);
    }

    public void listen(String method, Consumer<JsonObject> listener) {
        peer.onNotification(method, listener::accept);
    }

    public static Optional<String> refusal(Throwable failed) {
        for (Throwable cause = failed; cause != null; cause = cause.getCause()) {
            if (cause instanceof RpcException rpc && rpc.error().code() == SeatErrors.REFUSED) {
                return Optional.of(rpc.error().message());
            }
        }
        return Optional.empty();
    }

    public void appendRows(UUID companion, UUID conversation, List<JsonObject> rows, List<Long> consumed) {
        JsonObject params = new JsonObject();
        params.addProperty("companion", companion.toString());
        params.addProperty("conversation", conversation.toString());
        params.add("rows", ConversationOpened.array(rows));
        params.add("consumed", seqs(consumed));
        notifyServer(SeatMethods.CONVERSATION_APPEND, params);
    }

    public void newConversation(UUID companion, UUID conversation, List<Long> consumed) {
        JsonObject params = new JsonObject();
        params.addProperty("companion", companion.toString());
        params.addProperty("conversation", conversation.toString());
        params.add("consumed", seqs(consumed));
        notifyServer(SeatMethods.CONVERSATION_NEW, params);
    }

    public void consume(UUID companion, List<Long> consumed) {
        JsonObject params = new JsonObject();
        params.addProperty("companion", companion.toString());
        params.add("consumed", seqs(consumed));
        notifyServer(SeatMethods.QUEUE_CONSUME, params);
    }

    public CompletableFuture<List<Long>> pushQueue(UUID companion, List<EventQueue.Entry> entries) {
        JsonObject extra = new JsonObject();
        JsonArray array = new JsonArray();
        entries.forEach(entry -> array.add(entry.toJson()));
        extra.add("entries", array);
        return call(SeatMethods.QUEUE_PUSH, companion, extra).thenApply(o -> {
            List<Long> stored = new ArrayList<>();
            o.getAsJsonArray("seqs").forEach(seq -> stored.add(seq.getAsLong()));
            return stored;
        });
    }

    public void putMemory(UUID companion, NoteBook.Note note) {
        JsonObject params = new JsonObject();
        params.addProperty("companion", companion.toString());
        params.add("memory", HerMemory.toJson(note));
        notifyServer(SeatMethods.MEMORY_PUT, params);
    }

    public void forgetMemory(UUID companion, String name) {
        JsonObject params = new JsonObject();
        params.addProperty("companion", companion.toString());
        params.addProperty("name", name);
        notifyServer(SeatMethods.MEMORY_FORGET, params);
    }

    public void clearMemory(UUID companion) {
        JsonObject params = new JsonObject();
        params.addProperty("companion", companion.toString());
        notifyServer(SeatMethods.MEMORY_CLEAR, params);
    }

    public CompletableFuture<NoteBook.Note> getMemory(UUID companion, String name) {
        JsonObject extra = new JsonObject();
        extra.addProperty("name", name);
        return call(SeatMethods.MEMORY_GET, companion, extra)
            .thenApply(o -> o.has("memory") ? HerMemory.noteOf(o.getAsJsonObject("memory")) : null);
    }

    public CompletableFuture<List<NoteBook.Note>> allMemories(UUID companion) {
        return call(SeatMethods.MEMORY_ALL, companion, new JsonObject()).thenApply(o -> {
            List<NoteBook.Note> notes = new ArrayList<>();
            o.getAsJsonArray("memories").forEach(m -> notes.add(HerMemory.noteOf(m.getAsJsonObject())));
            return notes;
        });
    }

    public CompletableFuture<Integer> handoverMemories(UUID companion, List<NoteBook.Note> notes) {
        JsonObject extra = new JsonObject();
        JsonArray array = new JsonArray();
        notes.forEach(note -> array.add(HerMemory.toJson(note)));
        extra.add("memories", array);
        return call(SeatMethods.MEMORY_HANDOVER, companion, extra).thenApply(o -> o.get("taken").getAsInt());
    }

    public CompletableFuture<Void> putPicture(UUID companion, String id, Picture picture) {
        JsonObject extra = new JsonObject();
        extra.addProperty("id", id);
        extra.addProperty("media", picture.mediaType());
        extra.addProperty("data", Base64.getEncoder().encodeToString(picture.data()));
        return call(SeatMethods.PICTURE_PUT, companion, extra).thenApply(o -> null);
    }

    public CompletableFuture<Picture> picture(UUID companion, String id) {
        JsonObject extra = new JsonObject();
        extra.addProperty("id", id);
        return call(SeatMethods.PICTURE_GET, companion, extra).thenApply(o -> o.has("data")
            ? new Picture(o.get("media").getAsString(), Base64.getDecoder().decode(o.get("data").getAsString()))
            : null);
    }

    public CompletableFuture<SceneReply> scene(UUID companion, SceneRequest request) {
        JsonObject extra = new JsonObject();
        request.target().ifPresent(target -> extra.addProperty("target", target.wire()));
        extra.addProperty("view", request.view().wire());
        extra.addProperty("range", request.range());
        return call(SeatMethods.SCENE_GET, companion, extra).thenApply(SceneReply::fromJson);
    }

    public record SchedulePut(Schedule stored, String refused) {}

    public CompletableFuture<SchedulePut> putSchedule(UUID companion, String id, String words, long every) {
        JsonObject extra = new JsonObject();
        if (id != null) {
            extra.addProperty("id", id);
        }
        extra.addProperty("words", words);
        extra.addProperty("every", every);
        return call(SeatMethods.SCHEDULE_PUT, companion, extra).thenApply(o -> o.has("refused")
            ? new SchedulePut(null, o.get("refused").getAsString())
            : new SchedulePut(HerSchedules.fromJson(o.getAsJsonObject("schedule")), null));
    }

    public CompletableFuture<Boolean> deleteSchedule(UUID companion, String id) {
        JsonObject extra = new JsonObject();
        extra.addProperty("id", id);
        return call(SeatMethods.SCHEDULE_DELETE, companion, extra).thenApply(o -> o.get("existed").getAsBoolean());
    }

    public CompletableFuture<ScheduleHandover> handoverSchedules(UUID companion, List<Schedule> old) {
        JsonObject extra = new JsonObject();
        extra.add("schedules", HerSchedules.toJson(old));
        return call(SeatMethods.SCHEDULE_HANDOVER, companion, extra).thenApply(o -> new ScheduleHandover(
            o.get("taken").getAsInt(),
            HerSchedules.listFrom(o.getAsJsonArray("schedules"))));
    }

    public record ScheduleHandover(int taken, List<Schedule> schedules) {}

    private static JsonArray seqs(List<Long> seqs) {
        JsonArray array = new JsonArray();
        seqs.forEach(array::add);
        return array;
    }

    public CompletableFuture<String> readConversation(UUID companion) {
        return call(SeatMethods.CONVERSATION_READ, companion, new JsonObject())
            .thenApply(o -> o.get("text").getAsString());
    }

    public CompletableFuture<History.Page> page(UUID companion, String cursor, int limit) {
        JsonObject extra = new JsonObject();
        extra.addProperty("cursor", cursor);
        extra.addProperty("limit", limit);
        return call(SeatMethods.CONVERSATION_PAGE, companion, extra).thenApply(History.Page::fromJson);
    }

    public CompletableFuture<Void> watch(UUID companion) {
        return call(SeatMethods.CONVERSATION_WATCH, companion, new JsonObject()).thenApply(o -> null);
    }

    public int pending() {
        return quick.get();
    }

    public void runStarted(UUID companion, long run) {
        JsonObject params = new JsonObject();
        params.addProperty("companion", companion.toString());
        params.addProperty("run", run);
        notifyServer(SeatMethods.RUN_STARTED, params);
    }

    public void runEnded(UUID companion, long run, String outcome, String reason) {
        JsonObject params = new JsonObject();
        params.addProperty("companion", companion.toString());
        params.addProperty("run", run);
        params.addProperty("outcome", outcome);
        params.addProperty("reason", reason);
        notifyServer(SeatMethods.RUN_ENDED, params);
    }

    private void notifyServer(String method, JsonObject params) {
        try {
            peer.notify(method, params, out);
        } catch (IOException gone) {
            Constants.LOG.debug("[numen-seat] {} not delivered: {}", method, gone.toString());
        }
    }

    public record Sitting(long generation, SeatState state) {}

    private CompletableFuture<JsonObject> call(String method, UUID companion, JsonObject params) {
        if (companion != null) {
            params.addProperty("companion", companion.toString());
        }
        CompletableFuture<JsonObject> answer = peer.request(method, params, out).result()
            .thenApply(JsonElement::getAsJsonObject);
        quick.incrementAndGet();
        answer.whenComplete((done, failed) -> quick.decrementAndGet());
        return answer;
    }

    private void eventArrived(JsonObject params) {
        SeatEvent event;
        try {
            event = SeatEvent.fromJson(params);
        } catch (RuntimeException unreadable) {
            Constants.LOG.warn("[numen-seat] dropped an unreadable event: {}", unreadable.toString());
            return;
        }
        onUnread.forEach(listener -> listener.accept(event.companion(), params.get("unread_contacts").getAsInt()));
        onEvent.forEach(listener -> listener.accept(event));
    }

    private void rowsArrived(JsonObject params) {
        try {
            UUID companion = Params.uuid(params, "companion");
            UUID conversation = Params.uuid(params, "conversation");
            List<JsonObject> rows = ConversationOpened.objects(params.getAsJsonArray("rows"));
            onRows.forEach(listener -> listener.rows(companion, conversation, rows));
        } catch (RpcException | RuntimeException unreadable) {
            Constants.LOG.warn("[numen-seat] dropped unreadable conversation rows: {}", unreadable.toString());
        }
    }

    private void chatWorking(JsonObject params) {
        try {
            UUID companion = Params.uuid(params, "companion");
            String chat = Params.string(params, "chat");
            boolean working = Params.bool(params, "working", false);
            onWorking.forEach(listener -> listener.working(companion, chat, working));
        } catch (RpcException | RuntimeException unreadable) {
            Constants.LOG.warn("[numen-seat] dropped an unreadable working notice: {}", unreadable.toString());
        }
    }

    private void eventsDropped(JsonObject params) {
        try {
            UUID companion = Params.uuid(params, "companion");
            List<Long> seqs = new ArrayList<>();
            params.getAsJsonArray("seqs").forEach(seq -> seqs.add(seq.getAsLong()));
            onDropped.forEach(listener -> listener.accept(companion, seqs));
        } catch (RpcException | RuntimeException unreadable) {
            Constants.LOG.warn("[numen-seat] dropped an unreadable dropped-entries notice: {}", unreadable.toString());
        }
    }

    private void programEnded(JsonObject params) {
        try {
            UUID companion = Params.uuid(params, "companion");
            ProgramResult result = ProgramResult.fromJson(params);
            onProgramEnded.forEach(listener -> listener.accept(companion, result));
        } catch (RpcException | RuntimeException unreadable) {
            Constants.LOG.warn("[numen-seat] dropped an unreadable program-ended notice: {}", unreadable.toString());
        }
    }

    private void seatLost(JsonObject params) {
        try {
            UUID companion = Params.uuid(params, "companion");
            String reason = Params.string(params, "reason");
            onSeatLost.forEach(listener -> listener.accept(companion, reason));
        } catch (RpcException unreadable) {
            Constants.LOG.warn("[numen-seat] dropped an unreadable seat-lost notice: {}", unreadable.getMessage());
        }
    }

    private void catalogChanged(JsonObject params) {
        try {
            UUID companion = Params.uuid(params, "companion");
            String version = Params.string(params, "catalog");
            onCatalogChanged.forEach(listener -> listener.accept(companion, version));
        } catch (RpcException unreadable) {
            Constants.LOG.warn("[numen-seat] dropped an unreadable catalog notice: {}", unreadable.getMessage());
        }
    }

    private JsonElement clientCall(RpcPeer.Incoming in) throws Exception {
        UUID companion = Params.uuid(in.params(), "companion");
        String function = Params.string(in.params(), "function");
        JsonObject args = Params.object(in.params(), "args");
        CompletableFuture<String> reply = new CompletableFuture<>();
        ClientContext context = contexts.get(companion);
        main.execute(() -> Dispatcher.client(function, args, companion, context, reply::complete));
        return JsonParser.parseString(reply.get());
    }
}
