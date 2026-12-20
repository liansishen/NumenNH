package com.liansishen.numen.api.task;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BiConsumer;
import java.util.function.Predicate;

import net.minecraft.server.MinecraftServer;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.agent.inbox.EventQueue;
import com.liansishen.numen.api.agent.inbox.EventTypes;
import com.liansishen.numen.api.database.WorldDatabase;
import com.liansishen.numen.api.db.Database;
import com.liansishen.numen.api.entity.CompanionRegistry;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.event.NumenEvents;
import com.liansishen.numen.api.platform.ServerLifecycle;
import com.liansishen.numen.api.records.TimerBook;
import com.liansishen.numen.api.sdk.EntityLabel;

/**
 * 这个世界里全部的定时：她的提醒（一次性）和主人的日程（重复）。
 */
public final class Timers {

    public static final int MAX_PER_COMPANION = 8;
    public static final int MIN_SECONDS = 1;
    public static final int MAX_SECONDS = 1200;

    public static final String BY_HER = "her";
    public static final String BY_OWNER = "owner";

    private static final long SWEEP_INTERVAL_TICKS = 20L;
    private static final String REMINDER_PREFIX = "tm";
    private static final int REMINDER_DIGITS = 6;
    private static final int SCHEDULE_DIGITS = 8;

    public interface Hands {

        boolean remind(UUID companion, TimerBook.Timer reminder);

        boolean seated(UUID companion);

        void say(UUID companion, Schedule schedule);
    }

    private record Loaded(MinecraftServer server, Timers timers) {}

    private static volatile Loaded current;
    private static volatile Predicate<UUID> seatedCheck = id -> false;
    private static volatile BiConsumer<UUID, EventQueue.Entry> scheduleSaySink = (id, entry) -> {};

    private final Database database;
    private final Map<UUID, Map<String, TimerBook.Timer>> timers = new HashMap<>();
    private long nextSweepGameTime = Long.MIN_VALUE;

    private Timers(Database database) {
        this.database = database;
    }

    /** 延迟接入 1.3B {@code ServerSeats.occupied}。 */
    public static void setSeatedCheck(Predicate<UUID> check) {
        seatedCheck = check != null ? check : id -> false;
    }

    /** 延迟接入 1.3B {@code ServerSeats.hear}。 */
    public static void setScheduleSaySink(BiConsumer<UUID, EventQueue.Entry> sink) {
        scheduleSaySink = sink != null ? sink : (id, entry) -> {};
    }

    public static void register() {
        ServerLifecycle.onStarting(server -> current = new Loaded(server, load(WorldDatabase.of(server))));
        ServerLifecycle.onStopped(() -> current = null);
    }

    public static Timers load(Database database) {
        List<TimerBook.Owned> all;
        try {
            all = database.read(TimerBook::all).join();
        } catch (CompletionException e) {
            throw new IllegalStateException("Cannot load the timers from the world database", e.getCause());
        }
        Timers loaded = new Timers(database);
        for (TimerBook.Owned owned : all) {
            loaded.timers.computeIfAbsent(UUID.fromString(owned.companion()), c -> new LinkedHashMap<>())
                .put(owned.timer().id(), owned.timer());
        }
        return loaded;
    }

    public static Timers of(MinecraftServer server) {
        Loaded loaded = current;
        if (loaded == null || loaded.server() != server) {
            throw new IllegalStateException("The timers are not loaded for this server");
        }
        return loaded.timers();
    }

    public static void dismissed(MinecraftServer server, UUID companion) {
        of(server).forget(companion);
    }

    public synchronized void forget(UUID companion) {
        this.timers.remove(companion);
    }

    public static int clampSeconds(int requested) {
        return Math.max(MIN_SECONDS, Math.min(MAX_SECONDS, requested));
    }

    public synchronized TimerBook.Timer set(UUID companion, long nowGameTime, int seconds, String reason) {
        if (list(companion).size() >= MAX_PER_COMPANION) {
            return null;
        }
        TimerBook.Timer reminder = new TimerBook.Timer(
            freshId(companion, REMINDER_PREFIX, REMINDER_DIGITS),
            nowGameTime + seconds * 20L,
            OptionalLong.empty(),
            reason,
            BY_HER);
        keep(companion, reminder);
        return reminder;
    }

    public synchronized List<TimerBook.Timer> list(UUID companion) {
        return setBy(companion, BY_HER);
    }

    public synchronized boolean cancel(UUID companion, String id) {
        TimerBook.Timer found = this.timers.getOrDefault(companion, Map.of()).get(id);
        if (found == null || !BY_HER.equals(found.setBy())) {
            return false;
        }
        drop(companion, id);
        return true;
    }

    public static long remainingSeconds(TimerBook.Timer timer, long nowGameTime) {
        return (Math.max(0L, timer.due() - nowGameTime) + 19L) / 20L;
    }

    public synchronized List<Schedule> schedules(UUID companion) {
        return setBy(companion, BY_OWNER).stream().map(Timers::schedule).toList();
    }

    public synchronized Schedule putSchedule(UUID companion, String id, String words, long every, long now) {
        String said = checked(words, every);
        List<TimerBook.Timer> mine = setBy(companion, BY_OWNER);
        String made;
        if (id == null) {
            if (mine.size() >= Schedule.MAX) {
                throw new IllegalArgumentException("at most " + Schedule.MAX + " schedules per companion");
            }
            made = freshId(companion, "", SCHEDULE_DIGITS);
        } else {
            if (mine.stream().noneMatch(t -> t.id().equals(id))) {
                throw new IllegalArgumentException("no such schedule");
            }
            made = id;
        }
        TimerBook.Timer stored = new TimerBook.Timer(made, now + every, OptionalLong.of(every), said, BY_OWNER);
        keep(companion, stored);
        return schedule(stored);
    }

    public synchronized boolean deleteSchedule(UUID companion, String id) {
        TimerBook.Timer found = this.timers.getOrDefault(companion, Map.of()).get(id);
        if (found == null || !BY_OWNER.equals(found.setBy())) {
            return false;
        }
        drop(companion, id);
        return true;
    }

    public synchronized int handOver(UUID companion, List<Schedule> old) {
        if (!setBy(companion, BY_OWNER).isEmpty()) {
            return 0;
        }
        int taken = 0;
        for (Schedule schedule : old) {
            try {
                if (taken >= Schedule.MAX) {
                    throw new IllegalArgumentException("at most " + Schedule.MAX + " schedules per companion");
                }
                String said = checked(schedule.words(), schedule.every());
                keep(
                    companion,
                    new TimerBook.Timer(
                        schedule.id(),
                        schedule.due(),
                        OptionalLong.of(schedule.every()),
                        said,
                        BY_OWNER));
                taken++;
            } catch (IllegalArgumentException refused) {
                Constants.LOG.warn(
                    "[numen-task] an old schedule of {} is not taken over: {}",
                    companion,
                    refused.getMessage());
            }
        }
        return taken;
    }

    private static String checked(String words, long every) {
        String said = words == null ? "" : words.strip();
        if (said.isEmpty()) {
            throw new IllegalArgumentException("a schedule needs words to say");
        }
        if (said.length() > Schedule.MAX_TEXT) {
            throw new IllegalArgumentException("a schedule's words are at most " + Schedule.MAX_TEXT + " characters");
        }
        if (every < Schedule.MIN_EVERY_TICKS || every > Schedule.MAX_EVERY_TICKS) {
            throw new IllegalArgumentException(
                "a schedule repeats every " + Schedule.MIN_EVERY_TICKS + " to "
                    + Schedule.MAX_EVERY_TICKS + " ticks");
        }
        return said;
    }

    private static Schedule schedule(TimerBook.Timer timer) {
        return new Schedule(timer.id(), timer.words(), timer.every().getAsLong(), timer.due());
    }

    public static void tick(MinecraftServer server) {
        // 单调游戏刻使用 getTotalWorldTime()（对应 1.21 getGameTime()）。
        of(server).sweep(server.worldServerForDimension(0).getTotalWorldTime(), new ServerHands(server));
    }

    void sweep(long now, Hands hands) {
        List<TimerBook.Owned> due;
        synchronized (this) {
            if (this.nextSweepGameTime != Long.MIN_VALUE && now < this.nextSweepGameTime) {
                return;
            }
            this.nextSweepGameTime = now + SWEEP_INTERVAL_TICKS;
            due = dueAt(now);
        }
        int up = 0;
        for (TimerBook.Owned owned : due) {
            UUID companion = UUID.fromString(owned.companion());
            TimerBook.Timer timer = owned.timer();
            if (timer.every().isPresent()) {
                Schedule fired = hands.seated(companion) ? advance(companion, timer.id(), now) : null;
                if (fired != null) {
                    hands.say(companion, fired);
                }
            } else if (hands.remind(companion, timer)) {
                synchronized (this) {
                    drop(companion, timer.id());
                }
                up++;
            }
        }
        if (up > 0) {
            Constants.LOG.info("[numen-task] {} timer(s) up", up);
        }
    }

    private List<TimerBook.Owned> dueAt(long now) {
        List<TimerBook.Owned> due = new ArrayList<>();
        this.timers.forEach((companion, mine) -> mine.values().stream()
            .filter(t -> t.due() <= now)
            .forEach(t -> due.add(new TimerBook.Owned(companion.toString(), t))));
        due.sort(Comparator.comparingLong((TimerBook.Owned o) -> o.timer().due()).thenComparing(o -> o.timer().id()));
        return due;
    }

    private synchronized Schedule advance(UUID companion, String id, long now) {
        TimerBook.Timer found = this.timers.getOrDefault(companion, Map.of()).get(id);
        if (found == null || found.every().isEmpty() || found.due() > now) {
            return null;
        }
        keep(
            companion,
            new TimerBook.Timer(id, now + found.every().getAsLong(), found.every(), found.words(), BY_OWNER));
        return schedule(found);
    }

    private List<TimerBook.Timer> setBy(UUID companion, String by) {
        return this.timers.getOrDefault(companion, Map.of()).values().stream()
            .filter(t -> by.equals(t.setBy()))
            .sorted(Comparator.comparingLong(TimerBook.Timer::due).thenComparing(TimerBook.Timer::id))
            .toList();
    }

    private String freshId(UUID companion, String prefix, int digits) {
        Map<String, TimerBook.Timer> mine = this.timers.getOrDefault(companion, Map.of());
        String id;
        do {
            id = prefix + String.format("%0" + digits + "x", ThreadLocalRandom.current().nextLong(1L << (4 * digits)));
        } while (mine.containsKey(id));
        return id;
    }

    private void keep(UUID companion, TimerBook.Timer timer) {
        this.timers.computeIfAbsent(companion, c -> new LinkedHashMap<>()).put(timer.id(), timer);
        WorldDatabase.keep(
            this.database,
            "saving the timer " + timer.id() + " of companion " + companion,
            tx -> TimerBook.put(tx, companion.toString(), timer));
    }

    private void drop(UUID companion, String id) {
        Map<String, TimerBook.Timer> mine = this.timers.get(companion);
        if (mine != null && mine.remove(id) != null) {
            WorldDatabase.keep(
                this.database,
                "removing the timer " + id + " of companion " + companion,
                tx -> TimerBook.remove(tx, companion.toString(), id));
        }
    }

    private record ServerHands(MinecraftServer server) implements Hands {

        @Override
        public boolean remind(UUID companion, TimerBook.Timer reminder) {
            NumenPlayer body = NumenPlayer.findByUuid(this.server, companion);
            if (body == null) {
                return CompanionRegistry.get(this.server).find(companion) == null;
            }
            NumenEvents.emit(
                body,
                EventTypes.TIMER,
                Map.of("id", reminder.id()),
                "The timer you set is up: " + reminder.words()
                    + ". A timer only reminds you; it does not mean the thing is done — look at how things stand now before you decide what to do.",
                true);
            return true;
        }

        @Override
        public boolean seated(UUID companion) {
            return seatedCheck.test(companion);
        }

        @Override
        public void say(UUID companion, Schedule schedule) {
            CompanionRegistry.Entry reg = CompanionRegistry.get(this.server).find(companion);
            if (reg == null) {
                return;
            }
            UUID owner = reg.owner();
            String who = EntityLabel.shown(owner, NumenPlayer.playerName(this.server, owner));
            // 事件戳记使用日循环时间 getWorldTime()（对应 1.21 getDayTime()）。
            long dayTime = this.server.worldServerForDimension(0).getWorldTime();
            scheduleSaySink.accept(
                companion,
                EventQueue.saidOnSchedule(schedule.words(), dayTime, who, System.currentTimeMillis()));
        }
    }
}
