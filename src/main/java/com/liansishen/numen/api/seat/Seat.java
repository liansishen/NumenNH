package com.liansishen.numen.api.seat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.agent.inbox.EventQueue;
import com.liansishen.numen.api.agent.inbox.EventTypes;
import com.liansishen.numen.api.agent.llm.PictureGate;
import com.liansishen.numen.api.agent.llm.PictureRef;
import com.liansishen.numen.api.agent.llm.PictureRefs;
import com.liansishen.numen.api.agent.llm.Rows;
import com.liansishen.numen.api.agent.loop.Program;
import com.liansishen.numen.api.agent.memory.NoteBook;
import com.liansishen.numen.api.contact.Contacts;
import com.liansishen.numen.api.contact.Refusals;
import com.liansishen.numen.api.contact.Reply;
import com.liansishen.numen.api.contact.Roster;
import com.liansishen.numen.api.db.Database;
import com.liansishen.numen.api.db.Tx;
import com.liansishen.numen.api.event.NumenEvents;
import com.liansishen.numen.api.script.Modules;
import com.liansishen.numen.api.social.Chats;
import com.liansishen.numen.api.social.Member;
import com.liansishen.numen.api.social.MessageRef;
import com.liansishen.numen.api.social.Party;
import com.liansishen.numen.api.social.Refusal;
import com.liansishen.numen.api.task.Schedule;
import com.liansishen.numen.mcp.rpc.RpcError;
import com.liansishen.numen.mcp.rpc.RpcException;
import com.liansishen.numen.shaded.gson.JsonObject;

final class Seat {

    private static final class Run {

        final String program;
        final String description;
        final SeatConnection by;
        final CompletableFuture<Optional<ProgramResult>> answer = new CompletableFuture<>();
        boolean accepted;
        boolean detached;

        Run(String program, String description, SeatConnection by) {
            this.program = program;
            this.description = description;
            this.by = by;
        }
    }

    private final Seats seats;
    final UUID companion;
    final UUID owner;
    private final Map<String, Run> running = new HashMap<>();
    private final Set<String> arriving = ConcurrentHashMap.newKeySet();
    private SeatConnection attached;
    private String told = "";
    private Origin origin;

    private record Origin(MessageRef message, Set<UUID> told) {}

    Seat(Seats seats, UUID companion, UUID owner) {
        this.seats = seats;
        this.companion = companion;
        this.owner = owner;
    }

    synchronized SeatConnection connection() {
        return attached;
    }

    CompletableFuture<Opened> attach(SeatConnection connection) throws Exception {
        String version = version();
        Roster roster = rosterOfHerPeople();
        return seats.world().database().write(tx -> {
            ConversationOpened record = HerRecord.open(tx, companion, System.currentTimeMillis());
            List<SeatEvent> queue = HerQueue.snapshot(tx, companion);
            List<NoteBook.Header> memory = HerMemory.index(tx, companion);
            List<SeatEvent> unfolded = Expansion.unfold(tx, roster, companion, queue);
            int unread = Expansion.unreadChats(tx, companion, queue);
            tx.afterCommit(() -> take(connection, version));
            return new Opened(
                seats.generation(companion),
                version,
                record,
                unfolded,
                memory,
                seats.world().timers().schedules(companion),
                unread);
        });
    }

    private void take(SeatConnection connection, String version) {
        SeatConnection previous = connection();
        if (previous != null && previous != connection) {
            evict(previous, SeatErrors.DISPLACED);
        }
        synchronized (this) {
            attached = connection;
            told = version;
        }
        seats.occupancyChanged(companion);
    }

    void evict(SeatConnection connection, String reason) {
        connection.release(companion);
        detach(connection);
        connection.lost(companion, reason);
    }

    void detach(SeatConnection connection) {
        List<Run> cut = new ArrayList<>();
        synchronized (this) {
            if (attached != connection) {
                return;
            }
            attached = null;
            arriving.clear();
            seats.occupancyChanged(companion);
            for (Run run : running.values()) {
                if (run.by == connection && !run.detached) {
                    run.detached = true;
                    cut.add(run);
                }
            }
        }
        for (Run run : cut) {
            run.answer.cancel(true);
            seats.world().main().execute(() -> seats.world().programs().cutOff(companion, run.program, false));
        }
        turnBegan(null, Set.of());
    }

    synchronized void sent(HerQueue.Pushed pushed, int unreadContacts) {
        if (attached == null) {
            return;
        }
        if (!pushed.evicted().isEmpty()) {
            attached.dropped(companion, pushed.evicted());
        }
        pushed.stored().forEach(event -> attached.send(event, unreadContacts));
    }

    void append(SeatConnection by, UUID target, List<JsonObject> rows, List<Long> consumed) {
        if (!holds(by, "wrote rows of")) {
            return;
        }
        database().write(tx -> {
            boolean written = HerRecord.append(tx, companion, target, rows);
            if (written) {
                consumeIn(tx, consumed);
                tx.afterCommit(() -> picturesOf(rows).forEach(arriving::remove));
                if (rows.stream().anyMatch(row -> Rows.MARK_BOUNDARY.equals(Rows.markOf(row)))) {
                    prunePictures(tx);
                }
                tx.afterCommit(() -> seats.rowsAppended(companion, target, rows));
            }
            return written;
        }).whenComplete((written, failed) -> {
            if (failed != null) {
                lose(by, "append rows to the conversation " + target, failed);
            } else if (!written) {
                Constants.LOG.warn(
                    "[numen-seat] dropped {} row(s) from {} for the conversation {} of {}: it is not the one she is writing",
                    rows.size(),
                    by.player,
                    target,
                    companion);
            }
        });
    }

    void startConversation(SeatConnection by, UUID next, List<Long> consumed) {
        if (!holds(by, "started a conversation of")) {
            return;
        }
        database().write(tx -> {
            HerRecord.begin(tx, companion, next, System.currentTimeMillis());
            consumeIn(tx, consumed);
            prunePictures(tx);
            tx.afterCommit(() -> seats.rowsAppended(companion, next, List.of()));
            return null;
        }).whenComplete((done, failed) -> {
            if (failed != null) {
                lose(by, "start the conversation " + next, failed);
            }
        });
    }

    private void prunePictures(Tx tx) {
        Set<String> inUse = new HashSet<>(HerQueue.pictureIds(tx, companion));
        inUse.addAll(arriving);
        HerRecord.context(tx, companion).ifPresent(context -> inUse.addAll(picturesOf(context.opening().rows())));
        HerRecord.deletePicturesExcept(tx, companion, inUse);
    }

    private static Set<String> picturesOf(List<JsonObject> rows) {
        return PictureRefs.in(Rows.replay(rows, null).context()).stream().map(PictureRef::id)
            .collect(Collectors.toSet());
    }

    void consume(SeatConnection by, List<Long> consumed) {
        if (!holds(by, "consumed queue entries of")) {
            return;
        }
        database().write(tx -> {
            consumeIn(tx, consumed);
            return null;
        }).whenComplete((done, failed) -> {
            if (failed != null) {
                lose(by, "remove the consumed entries from the queue", failed);
            }
        });
    }

    CompletableFuture<List<Long>> push(SeatConnection by, List<EventQueue.Entry> entries) throws Exception {
        if (!holds(by, "pushed queue entries of")) {
            throw SeatErrors.noSeat(companion);
        }
        List<SeatEvent> events = seats.onMain(() -> entries.stream()
            .map(entry -> SeatEvent.of(companion, seats.generation(companion), entry, seats.world().gameTime(),
                seats.world().dayTime()))
            .toList());
        return seats.store(companion, events).thenApply(pushed -> {
            entries.forEach(entry -> entry.pictures().forEach(ref -> arriving.remove(ref.id())));
            return pushed.stream().flatMap(p -> p.stored().stream()).map(SeatEvent::seq).toList();
        });
    }

    private void consumeIn(Tx tx, List<Long> consumed) {
        Party her = her();
        List<SeatEvent> gone = HerQueue.entries(tx, companion, consumed);
        for (SeatEvent event : gone) {
            if (event.message() != null && Chats.isMember(tx, event.message().chat(), her)) {
                Contacts.markRead(tx, seats.notices(), event.message().chat(), her, event.message().seq());
            }
        }
        Optional<SeatEvent> waking = gone.stream()
            .filter(event -> EventTypes.get(event.type()).delivery().wakes())
            .findFirst();
        HerQueue.consume(tx, companion, consumed);
        if (waking.isPresent()) {
            MessageRef message = waking.get().message() == null ? null : waking.get().message().ref();
            Set<UUID> members = message == null ? Set.of()
                : Chats.members(tx, message.chat()).stream()
                    .map(Member::party)
                    .filter(party -> !party.isCompanion())
                    .map(party -> UUID.fromString(party.id()))
                    .collect(Collectors.toSet());
            tx.afterCommit(() -> turnBegan(message, members));
        }
    }

    void turnEnded() {
        turnBegan(null, Set.of());
    }

    private void turnBegan(MessageRef message, Set<UUID> members) {
        Origin before;
        Origin now;
        synchronized (this) {
            before = origin;
            boolean same = before != null && message != null && before.message().chat().equals(message.chat());
            now = message == null ? null
                : new Origin(
                    message,
                    same ? before.told()
                        : members.stream().filter(person -> seats.connected(person) != null).collect(Collectors.toSet()));
            origin = now;
            if (same) {
                return;
            }
        }
        if (before != null) {
            working(before, false);
        }
        if (now != null) {
            working(now, true);
        }
    }

    private void working(Origin of, boolean on) {
        for (UUID person : of.told()) {
            SeatConnection connection = seats.connected(person);
            if (connection != null) {
                connection.working(companion, of.message().chat(), on);
            }
        }
    }

    private synchronized MessageRef origin() {
        return origin == null ? null : origin.message();
    }

    CompletableFuture<Reply> listContacts(SeatConnection by) throws Exception {
        requireHold(by, "listed the contacts of");
        Roster roster = rosterOfHerPeople();
        return answer(Contacts.list(database(), roster, her()), "");
    }

    CompletableFuture<Reply> readMessages(SeatConnection by, String contact, Long before, int limit) throws Exception {
        requireHold(by, "read messages of");
        Roster roster = rosterOfHerPeople();
        return answer(Contacts.read(database(), roster, seats.notices(), her(), contact, before, limit), contact);
    }

    CompletableFuture<Reply> sendMessage(SeatConnection by, String to, String text, boolean everyone) throws Exception {
        requireHold(by, "sent a message for");
        Roster roster = rosterOfHerPeople();
        Seats.Stamp stamp = seats.stamp(roster);
        return answer(
            Contacts.send(database(), stamp.roster(), seats.notices(), her(), origin(), to, text, everyone,
                seats.mail(stamp)),
            to);
    }

    private Roster rosterOfHerPeople() throws Exception {
        Map<UUID, String> people = database().read(reads -> Contacts.namesOf(reads, Contacts.people(reads, her())))
            .get();
        return seats.onMain(() -> seats.world().roster(people));
    }

    private Party her() {
        return Party.companion(companion.toString());
    }

    private void requireHold(SeatConnection by, String what) throws Exception {
        if (!holds(by, what)) {
            throw SeatErrors.noSeat(companion);
        }
    }

    private CompletableFuture<Reply> answer(CompletableFuture<String> done, String typed) {
        return done.handle((text, failed) -> {
            if (failed == null) {
                return new Reply(text, false, 0);
            }
            Optional<Refusal> refusal = Refusals.in(failed);
            if (refusal.isEmpty()) {
                throw new CompletionException(failed);
            }
            return new Reply(Refusals.say(refusal.get(), typed), true, 0);
        }).thenCompose(reply -> database().read(reads -> new Reply(
            reply.text(),
            reply.refused(),
            Expansion.unreadChats(reads, companion, HerQueue.snapshot(reads, companion)))));
    }

    CompletableFuture<Void> putPicture(SeatConnection by, String id, String media, byte[] data) throws Exception {
        requireHold(by, "stored a picture of");
        if (data.length > PictureGate.MAX_BYTES) {
            throw new RpcException(
                RpcError.INVALID_PARAMS,
                "picture " + id + " is " + data.length + " bytes, over the limit of " + PictureGate.MAX_BYTES);
        }
        arriving.add(id);
        return database().<Void>write(tx -> {
            HerRecord.putPicture(tx, companion, id, media, data, System.currentTimeMillis());
            return null;
        }).whenComplete((done, failed) -> {
            if (failed != null) {
                arriving.remove(id);
            }
        });
    }

    void putMemory(SeatConnection by, NoteBook.Note note) {
        writeMemory(by, "put a memory", tx -> HerMemory.put(tx, companion, note, System.currentTimeMillis()));
    }

    void forgetMemory(SeatConnection by, String name) {
        writeMemory(by, "forget a memory", tx -> HerMemory.forget(tx, companion, name));
    }

    void clearMemory(SeatConnection by) {
        writeMemory(by, "clear her memories", tx -> HerMemory.clear(tx, companion));
    }

    private void writeMemory(SeatConnection by, String what, Consumer<Tx> change) {
        if (!holds(by, "changed the memories of")) {
            return;
        }
        database().write(tx -> {
            change.accept(tx);
            return null;
        }).whenComplete((done, failed) -> {
            if (failed != null) {
                lose(by, what, failed);
            }
        });
    }

    CompletableFuture<NoteBook.Note> getMemory(String name) {
        return database().read(reads -> HerMemory.get(reads, companion, name).orElse(null));
    }

    CompletableFuture<List<NoteBook.Note>> allMemories() {
        return database().read(reads -> HerMemory.all(reads, companion));
    }

    CompletableFuture<Integer> handoverMemories(SeatConnection by, List<NoteBook.Note> notes) {
        if (!holds(by, "handed over memories of")) {
            return CompletableFuture.failedFuture(SeatErrors.noSeat(companion));
        }
        return database().write(tx -> HerMemory.handover(tx, companion, notes, System.currentTimeMillis()));
    }

    Schedule putSchedule(SeatConnection by, String id, String words, long every) throws Exception {
        if (!holds(by, "put a schedule of")) {
            throw SeatErrors.noSeat(companion);
        }
        long now = seats.onMain(() -> seats.world().gameTime());
        return seats.world().timers().putSchedule(companion, id, words, every, now);
    }

    boolean deleteSchedule(SeatConnection by, String id) throws Exception {
        if (!holds(by, "deleted a schedule of")) {
            throw SeatErrors.noSeat(companion);
        }
        return seats.world().timers().deleteSchedule(companion, id);
    }

    int handoverSchedules(SeatConnection by, List<Schedule> old) throws Exception {
        if (!holds(by, "handed over schedules of")) {
            throw SeatErrors.noSeat(companion);
        }
        return seats.world().timers().handOver(companion, old);
    }

    List<Schedule> schedules() {
        return seats.world().timers().schedules(companion);
    }

    CompletableFuture<String> readConversation() {
        return database().read(reads -> HerRecord.text(reads, companion));
    }

    private Database database() {
        return seats.world().database();
    }

    private synchronized boolean holds(SeatConnection by, String what) {
        if (attached == by) {
            return true;
        }
        Constants.LOG.warn("[numen-seat] {} {} {} without holding her seat; dropped", by.player, what, companion);
        return false;
    }

    private void lose(SeatConnection by, String what, Throwable failed) {
        Constants.LOG.error(
            "[numen-seat] cannot {} for {}; her seat is taken from {} so that it reads the record again",
            what,
            companion,
            by.player,
            failed);
        evict(by, SeatErrors.WRITE_FAILED);
    }

    JsonObject catalog() {
        JsonObject catalog = seats.world().catalog(companion);
        synchronized (this) {
            told = catalog.get("version").getAsString();
        }
        return catalog;
    }

    private String version() {
        return seats.world().catalog(companion).get("version").getAsString();
    }

    void catalogMayHaveChanged() {
        String version = version();
        SeatConnection to;
        synchronized (this) {
            if (attached == null || version.equals(told)) {
                return;
            }
            told = version;
            to = attached;
        }
        to.catalogChanged(companion, version);
    }

    Optional<ProgramResult> run(SeatConnection by, String program, long believed, String code, String description)
        throws Exception {
        Run run = new Run(program, description, by);
        synchronized (this) {
            if (attached != by) {
                throw SeatErrors.noSeat(companion);
            }
            if (running.putIfAbsent(program, run) != null) {
                throw new RpcException(
                    RpcError.INVALID_PARAMS,
                    "a program named " + program + " is already running on this seat");
            }
        }
        seats.world().main().execute(() -> start(run, believed, code));
        try {
            return run.answer.get();
        } catch (ExecutionException failed) {
            if (failed.getCause() instanceof Exception e) {
                throw e;
            }
            throw failed;
        }
    }

    private void start(Run run, long believed, String code) {
        long actual = seats.generation(companion);
        synchronized (this) {
            if (run.detached) {
                running.remove(run.program, run);
                return;
            }
            if (believed != actual) {
                running.remove(run.program, run);
                run.answer.completeExceptionally(SeatErrors.staleGeneration(believed, actual));
                return;
            }
        }
        seats.world().programs().run(
            companion,
            run.program,
            code,
            run.description,
            Modules.of(companion),
            () -> accepted(run),
            outcome -> finished(run, outcome));
    }

    private void accepted(Run run) {
        synchronized (this) {
            run.accepted = true;
        }
        run.answer.complete(Optional.empty());
    }

    private void finished(Run run, Program.Outcome outcome) {
        SeatWorld world = seats.world();
        SeatState state = world.state(companion);
        long generation = seats.generation(companion);
        ProgramResult result = new ProgramResult(run.program, outcome, generation, state);
        synchronized (this) {
            running.remove(run.program, run);
            if (!run.accepted && !run.detached) {
                run.answer.complete(Optional.of(result));
                return;
            }
            if (!run.detached && run.by.programEnded(companion, result)) {
                return;
            }
            EventQueue.Entry entry = NumenEvents.programEnded(
                world.dayTime(),
                run.program,
                run.description,
                outcome,
                System.currentTimeMillis());
            seats.store(
                companion,
                List.of(SeatEvent.ofOutcome(companion, generation, entry, outcome, state.gameTime(), state.dayTime())));
        }
    }

    void cut(String program, boolean stopBody) {
        seats.world().main().execute(() -> seats.world().programs().cutOff(companion, program, stopBody));
    }

    SeatState stopBody() throws Exception {
        return seats.onMain(() -> {
            seats.world().programs().stopBody(companion);
            return seats.world().state(companion);
        });
    }
}
