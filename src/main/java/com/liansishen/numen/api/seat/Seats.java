package com.liansishen.numen.api.seat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicLong;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.agent.inbox.EventQueue;
import com.liansishen.numen.api.agent.inbox.EventTypes;
import com.liansishen.numen.api.contact.Contacts;
import com.liansishen.numen.api.contact.Mail;
import com.liansishen.numen.api.contact.Notice;
import com.liansishen.numen.api.contact.Roster;
import com.liansishen.numen.api.db.Tx;
import com.liansishen.numen.api.program.ClientTransport;
import com.liansishen.numen.api.social.Chats;
import com.liansishen.numen.mcp.rpc.RpcException;
import com.liansishen.numen.mcp.rpc.RpcPeer;
import com.liansishen.numen.shaded.gson.JsonObject;

public final class Seats {

    private final SeatWorld world;
    private final Executor handlers;
    private final Map<UUID, Seat> seats = new ConcurrentHashMap<>();
    private final Map<UUID, SeatConnection> connections = new ConcurrentHashMap<>();
    private final Map<UUID, AtomicLong> generations = new ConcurrentHashMap<>();
    private final Map<UUID, Set<SeatConnection>> watchers = new ConcurrentHashMap<>();
    private final SeatTransport transport = new SeatTransport(this);

    public Seats(SeatWorld world, Executor handlers) {
        this.world = world;
        this.handlers = handlers;
    }

    SeatWorld world() {
        return world;
    }

    Executor handlers() {
        return handlers;
    }

    SeatConnection connectionOf(UUID player, RpcPeer.Outbound wire) {
        return connections.computeIfAbsent(player, id -> new SeatConnection(this, id, wire));
    }

    SeatConnection connected(UUID player) {
        return connections.get(player);
    }

    public void left(UUID player) {
        SeatConnection connection = connections.remove(player);
        if (connection != null) {
            watchers.values().forEach(watching -> watching.remove(connection));
            connection.close();
        }
    }

    public void clear() {
        connections.values().forEach(SeatConnection::drop);
        connections.clear();
        seats.clear();
        generations.clear();
        watchers.clear();
    }

    Seat seatFor(SeatConnection connection, UUID companion) throws Exception {
        if (!onMain(() -> world.mayOpen(connection.player, companion))) {
            throw SeatErrors.notYours(companion);
        }
        return seats.computeIfAbsent(companion, id -> new Seat(this, id, connection.player));
    }

    void occupancyChanged(UUID companion) {
        world.main().execute(() -> world.occupancyChanged(companion));
    }

    Seat seated(UUID companion) {
        Seat seat = seats.get(companion);
        return seat != null && seat.connection() != null ? seat : null;
    }

    public void dismissed(UUID companion) {
        Seat seat = seats.remove(companion);
        if (seat != null && seat.connection() != null) {
            seat.connection().release(companion);
            seat.detach(seat.connection());
        }
        generations.remove(companion);
        watchers.remove(companion);
    }

    void watch(UUID companion, SeatConnection connection) {
        watchers.computeIfAbsent(companion, id -> ConcurrentHashMap.newKeySet()).add(connection);
    }

    void rowsAppended(UUID companion, UUID conversation, List<JsonObject> rows) {
        Set<SeatConnection> watching = watchers.get(companion);
        if (watching != null) {
            watching.forEach(connection -> connection.rows(companion, conversation, rows));
        }
    }

    public void bodyEntered(UUID companion) {
        generations.computeIfAbsent(companion, id -> new AtomicLong()).incrementAndGet();
    }

    public long generation(UUID companion) {
        AtomicLong generation = generations.get(companion);
        return generation == null ? 0 : generation.get();
    }

    public void publish(UUID companion, EventQueue.Entry entry) {
        store(companion, List.of(SeatEvent.of(companion, generation(companion), entry, world.gameTime(), world.dayTime())));
    }

    CompletableFuture<List<HerQueue.Pushed>> store(UUID companion, List<SeatEvent> events) {
        CompletableFuture<List<HerQueue.Pushed>> stored = world.database()
            .write(tx -> storeIn(tx, companion, events, null));
        stored.whenComplete((done, failed) -> {
            if (failed != null) {
                Constants.LOG.error("[numen-seat] cannot store {} event(s) for {}", events.size(), companion, failed);
            }
        });
        return stored;
    }

    List<HerQueue.Pushed> storeIn(Tx tx, UUID companion, List<SeatEvent> events, Roster roster) {
        List<HerQueue.Pushed> pushed = new ArrayList<>();
        for (SeatEvent event : events) {
            pushed.add(HerQueue.push(tx, companion, event));
        }
        List<SeatEvent> queue = HerQueue.snapshot(tx, companion);
        int unread = Expansion.unreadChats(tx, companion, queue);
        List<HerQueue.Pushed> sent = pushed.stream()
            .map(one -> new HerQueue.Pushed(
                one.stored().stream()
                    .map(event -> event.message() == null ? event
                        : Expansion.unfold(
                            tx,
                            Objects.requireNonNull(roster, "an event that points at a message needs the roster"),
                            companion,
                            queue,
                            event))
                    .toList(),
                one.evicted()))
            .toList();
        tx.afterCommit(() -> {
            Seat seat = seats.get(companion);
            if (seat != null) {
                sent.forEach(one -> seat.sent(one, unread));
            }
        });
        return sent;
    }

    public void catalogChanged() {
        handlers.execute(() -> seats.values().forEach(Seat::catalogMayHaveChanged));
    }

    Notice.Sink notices() {
        return this::announce;
    }

    private void announce(Notice notice) {
        if (connections.isEmpty()) {
            return;
        }
        world.main().execute(() -> announce(notice, world.roster(Map.of())));
    }

    private void announce(Notice notice, Roster owners) {
        world.database().read(reads -> Contacts.namesOf(reads, PeopleJson.ids(owners, notice)))
            .whenComplete((names, failed) -> {
                if (failed != null) {
                    Constants.LOG.warn("[numen-seat] could not read the names for {}", notice, failed);
                    return;
                }
                world.main().execute(() -> {
                    try {
                        Roster roster = world.roster(names);
                        PeopleJson.Wire wire = null;
                        for (String person : Chats.viewers(notice.concerned(), roster)) {
                            SeatConnection connection = connections.get(UUID.fromString(person));
                            if (connection != null) {
                                wire = wire == null ? PeopleJson.wire(roster, notice) : wire;
                                connection.notify(wire.method(), wire.params());
                            }
                        }
                    } catch (RuntimeException unsent) {
                        Constants.LOG.warn("[numen-seat] could not announce {}", notice, unsent);
                    }
                });
            });
    }

    record Stamp(Roster roster, long gameTime, long dayTime) {}

    Stamp stamp(Roster roster) throws Exception {
        return onMain(() -> new Stamp(roster, world.gameTime(), world.dayTime()));
    }

    Mail mail(Stamp stamp) {
        return (tx, woken, message) -> storeIn(
            tx,
            woken,
            List.of(SeatEvent.ofMessage(
                woken,
                generation(woken),
                new EventQueue.Entry(EventTypes.MESSAGE, "", System.currentTimeMillis(), true),
                message,
                stamp.gameTime(),
                stamp.dayTime())),
            stamp.roster());
    }

    public ClientTransport transport() {
        return transport;
    }

    <T> T onMain(Callable<T> work) throws Exception {
        CompletableFuture<T> done = new CompletableFuture<>();
        world.main().execute(() -> {
            try {
                done.complete(work.call());
            } catch (Exception | Error failed) {
                done.completeExceptionally(failed);
            }
        });
        try {
            return done.get();
        } catch (ExecutionException failed) {
            if (failed.getCause() instanceof Exception e) {
                throw e;
            }
            throw failed;
        }
    }
}
