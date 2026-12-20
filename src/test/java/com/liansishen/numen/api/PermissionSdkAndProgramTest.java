package com.liansishen.numen.api;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import org.junit.Test;

import com.liansishen.numen.api.agent.loop.Program;
import com.liansishen.numen.api.agent.scope.Handle;
import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.McText;
import com.liansishen.numen.api.database.WorldDatabase;
import com.liansishen.numen.api.db.Database;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.permission.Action;
import com.liansishen.numen.api.permission.Actor;
import com.liansishen.numen.api.permission.Answer;
import com.liansishen.numen.api.permission.Answerer;
import com.liansishen.numen.api.permission.ConsentAnswer;
import com.liansishen.numen.api.permission.ConsentDesk;
import com.liansishen.numen.api.permission.ConsentItem;
import com.liansishen.numen.api.permission.Gate;
import com.liansishen.numen.api.permission.Owners;
import com.liansishen.numen.api.permission.PermissionStore;
import com.liansishen.numen.api.permission.Verdict;
import com.liansishen.numen.api.program.CallObserver;
import com.liansishen.numen.api.program.ClientTransport;
import com.liansishen.numen.api.program.ServerPrograms;
import com.liansishen.numen.api.records.TimerBook;
import com.liansishen.numen.api.script.BuiltinModules;
import com.liansishen.numen.api.script.Modules;
import com.liansishen.numen.api.sdk.ApiDocs;
import com.liansishen.numen.api.sdk.ApiRegistry;
import com.liansishen.numen.api.sdk.ApiTester;
import com.liansishen.numen.api.sdk.Binder;
import com.liansishen.numen.api.sdk.Doc;
import com.liansishen.numen.api.sdk.EntityLabel;
import com.liansishen.numen.api.sdk.Example;
import com.liansishen.numen.api.sdk.Fn;
import com.liansishen.numen.api.sdk.LuaCodecs;
import com.liansishen.numen.api.sdk.Positions;
import com.liansishen.numen.api.sdk.ServerCall;
import com.liansishen.numen.api.task.Schedule;
import com.liansishen.numen.api.task.Task;
import com.liansishen.numen.api.task.TaskRecord;
import com.liansishen.numen.api.task.TaskResult;
import com.liansishen.numen.api.task.TaskSelector;
import com.liansishen.numen.api.task.TaskState;
import com.liansishen.numen.api.task.TimerLegacy;
import com.liansishen.numen.api.task.Timers;
import com.liansishen.numen.permission.Edit;
import com.liansishen.numen.permission.Settings;
import com.liansishen.numen.permission.Tier;
import com.liansishen.numen.permission.Verb;
import com.liansishen.numen.script.ApiReply;
import com.liansishen.numen.script.ErrorKind;
import com.liansishen.numen.script.ScriptCall;

public class PermissionSdkAndProgramTest {

    public static final class SampleMathApi {

        public record Pair(
            @Doc("First number.") int a,
            @Doc("Second number.") int b) {}

        @Fn("Add two integers.")
        @Example("poctest.add(2, 3)")
        public static int add(ServerCall call, Pair pair) {
            return pair.a() + pair.b();
        }
    }

    private static final class DummyTask implements Task {

        private final String name;
        private final boolean runnable;

        DummyTask(String name, boolean runnable) {
            this.name = name;
            this.runnable = runnable;
        }

        @Override
        public boolean canRun(NumenPlayer companion) {
            return this.runnable;
        }

        @Override
        public TaskState tick(NumenPlayer companion) {
            return TaskState.RUNNING;
        }

        @Override
        public void stop(NumenPlayer companion, StopReason why) {}

        @Override
        public TaskResult result(TaskState terminal) {
            return terminal == TaskState.CANCELLED
                ? TaskResult.cancelled("stopped")
                : TaskResult.ok("done");
        }

        @Override
        public String name() {
            return this.name;
        }
    }

    private static final class DummyRecord extends TaskRecord<Void> {

        DummyRecord(String name, long deadline) {
            super(name, "call-" + name, deadline);
        }
    }

    @Test
    public void permissionStoreGateAndConsentDeskWork() throws Exception {
        Path root = Files.createTempDirectory("numen-perm-test");
        ExecutorService executor = Executors.newSingleThreadExecutor();
        Database db = null;
        try {
            db = WorldDatabase.openAt(root.resolve("numen.db"), root.resolve("natives"), executor)
                .get(15, TimeUnit.SECONDS);
            UUID owner = UUID.randomUUID();
            UUID companion = UUID.randomUUID();

            PermissionStore store = new PermissionStore(owner, db, Map.of());
            store.edit(companion, new Edit.SetTier(Verb.COMMAND, Tier.DENY));
            store.edit(companion, new Edit.Add(Verb.BREAK, "minecraft:wheat"));
            db.settle().get(10, TimeUnit.SECONDS);

            Method readStores = PermissionStore.class.getDeclaredMethod("readStores", Database.class);
            readStores.setAccessible(true);
            @SuppressWarnings("unchecked")
            Map<UUID, PermissionStore> reloaded = (Map<UUID, PermissionStore>) readStores.invoke(null, db);
            Settings loadedSettings = reloaded.get(owner).settingsOf(companion);
            assertEquals(Tier.DENY, loadedSettings.tier(Verb.COMMAND));
            assertTrue(loadedSettings.listed(Verb.BREAK, "minecraft:wheat"));

            store.edit(companion, new Edit.Remove(Verb.BREAK, "minecraft:wheat"));
            assertFalse(store.settingsOf(companion).listed(Verb.BREAK, "minecraft:wheat"));

            Actor actor = new Actor(companion, "Alice", owner, Set.of());
            Owners.Blocks emptyOwners = Owners.Blocks.NONE;
            Action cmd = Action.command("/say hi", Map.of());

            Gate denyGate = new Gate(actor, loadedSettings, emptyOwners, List.of(), Map.of());
            Verdict denied = denyGate.judge(cmd, null);
            assertTrue(denied.denies());

            Settings askSettings = loadedSettings.withTier(Verb.COMMAND, Tier.ASK);
            Gate askGate = new Gate(actor, askSettings, emptyOwners, List.of(), Map.of());
            Verdict asked = askGate.judge(cmd, null);
            assertTrue(asked.asks());

            ConsentItem editItem = ConsentItem.settingsEdit(Verb.COMMAND, "tier change", McText.literal("allow"));
            Gate grantedGate = new Gate(
                actor,
                askSettings,
                emptyOwners,
                List.of(),
                Map.of("tester", (Answerer) (a, f) -> Answer.ALLOW));
            assertTrue(grantedGate.judge(cmd, null).allowed());

            // 反射测试 ConsentDesk：批准、拒绝、超时撤回
            Class<?> lineClass = Class.forName("com.liansishen.numen.api.permission.ConsentDesk$Line");
            AtomicLong clock = new AtomicLong(100L);
            AtomicBoolean ownerPresent = new AtomicBoolean(true);
            List<String> cleared = new ArrayList<>();
            Object line = Proxy.newProxyInstance(
                lineClass.getClassLoader(),
                new Class<?>[] { lineClass },
                (proxy, method, args) -> switch (method.getName()) {
                    case "name" -> "Alice";
                    case "gameTime" -> clock.get();
                    case "ownerPresent" -> ownerPresent.get();
                    case "cleared", "clear" -> {
                        cleared.add(String.valueOf(args[1]));
                        yield null;
                    }
                    default -> null;
                });
            Constructor<ConsentDesk> ctor = ConsentDesk.class
                .getDeclaredConstructor(UUID.class, lineClass);
            ctor.setAccessible(true);
            ConsentDesk desk = ctor.newInstance(companion, line);

            Object scope = new Object();
            ConsentDesk.Ticket allowedTicket = desk.ask(scope, List.of(editItem));
            assertNotNull(desk.pending());
            assertTrue(desk.answer(allowedTicket.request().id(), ConsentAnswer.Decision.ALLOW_ONCE, "ok"));
            assertEquals(ConsentAnswer.Decision.ALLOW_ONCE, allowedTicket.poll().decision());
            assertEquals(1, desk.granted().size());

            ConsentDesk.Ticket deniedTicket = desk.ask(scope, List.of(editItem));
            assertTrue(desk.answer(deniedTicket.request().id(), ConsentAnswer.Decision.DENY, "no"));
            assertEquals(ConsentAnswer.Decision.DENY, deniedTicket.poll().decision());

            ConsentDesk.Ticket timeoutTicket = desk.ask(scope, List.of(editItem));
            clock.set(100L + ConsentDesk.TIMEOUT_TICKS + 1L);
            desk.tick();
            assertEquals(ConsentAnswer.Decision.DENY, timeoutTicket.poll().decision());
            assertNull(desk.pending());
            assertFalse(cleared.isEmpty());
        } finally {
            if (db != null) {
                db.close().get(10, TimeUnit.SECONDS);
            }
            executor.shutdownNow();
        }
    }

    @Test
    public void entityLabelSdkAndBinderLintWork() {
        assertEquals("creeper", EntityLabel.normalizeKind("Creeper"));
        assertEquals("pigzombie", EntityLabel.normalizeKind("minecraft:PigZombie"));
        assertEquals("alice", EntityLabel.named("zombie@123456 (Bob)", id -> id.equals("zombie@123456") ? "alice" : null));
        assertEquals("Bob", EntityLabel.named("zombie@123456 (Bob)", id -> null));

        BlockPos pos = Positions.cell(Map.of("x", 3.2, "y", 64.9, "z", -5.1));
        assertEquals(new BlockPos(3, 64, -6), pos);
        assertEquals(Integer.valueOf(7), LuaCodecs.of(int.class, "poctest").decode(7L));
        assertFalse(Binder.bind("poctest", null, SampleMathApi.class).isEmpty());

        Handle handle = ApiRegistry.register("poctest", SampleMathApi.class);
        try {
            assertNotNull(ApiRegistry.function("poctest.add"));
            assertTrue(ApiDocs.usage(ApiRegistry.function("poctest.add")).contains("poctest.add"));
            List<ApiTester.Lint> myLints = ApiTester.lint().stream()
                .filter(l -> l.where().startsWith("poctest"))
                .toList();
            assertTrue("unexpected lint errors: " + myLints, myLints.isEmpty());
        } finally {
            handle.close();
        }
        assertNull(ApiRegistry.function("poctest.add"));
    }

    @Test
    public void serverProgramsRunsGeometryLuaAndCustomFn() throws Exception {
        String geometryCode = BuiltinModules.classpath("numen/modules/numen/geometry.lua");
        assertTrue(geometryCode.contains("function M.pos"));

        Handle geomHandle = BuiltinModules.register("numen.geometry", geometryCode);
        Handle apiHandle = ApiRegistry.register("poctest", SampleMathApi.class);
        try {
            UUID companion = UUID.randomUUID();
            UUID owner = UUID.randomUUID();
            AtomicBoolean accepted = new AtomicBoolean(false);
            AtomicReference<Program.Outcome> outcomeRef = new AtomicReference<>();

            String lua = """
                local p = numen.geometry.pos(1, 2, 3)
                local q = p:offset(1, 0, -1)
                local sum = poctest.add(p.x, p.y)
                assert(q.x == 2 and q.y == 2 and q.z == 2, "offset mismatch")
                return sum + p.z
                """;
            ClientTransport noop = new ClientTransport() {

                @Override
                public void request(Request request, Consumer<String> done) {
                    done.accept(ApiReply.error(ErrorKind.FAILED, "no client", null, null).toString());
                }

                @Override
                public void cancel(String callId) {}
            };

            ServerPrograms.run(
                null,
                companion,
                owner,
                new ServerPrograms.Request(Program.newId(), lua, "unit-test", Modules.of(companion), false),
                noop,
                CallObserver.NONE,
                () -> accepted.set(true),
                outcomeRef::set);

            long deadline = System.currentTimeMillis() + 5000L;
            while (outcomeRef.get() == null && System.currentTimeMillis() < deadline) {
                ServerPrograms.pump();
                Thread.sleep(2);
            }
            assertTrue("program should be accepted", accepted.get());
            Program.Outcome outcome = outcomeRef.get();
            assertNotNull("program timed out", outcome);
            assertEquals(outcome.receipt(), ScriptCall.Status.OK, outcome.ending().status());
            assertEquals(Long.valueOf(6L), outcome.returned());
        } finally {
            apiHandle.close();
            geomHandle.close();
        }
    }

    @Test
    public void taskSelectorSlotTimersAndLegacyNbtWork() throws Exception {
        Task reflex = new DummyTask("reflex", true);
        Task sync = new DummyTask("sync", true);
        Task current = new DummyTask("current", true);
        Task idle = new DummyTask("idle", true);
        assertSame(reflex, TaskSelector.select(List.of(reflex), sync, current, List.of(idle), null));
        assertSame(sync, TaskSelector.select(List.of(), sync, current, List.of(idle), null));
        assertSame(current, TaskSelector.select(List.of(), null, current, List.of(idle), null));
        assertSame(idle, TaskSelector.select(List.of(), null, null, List.of(idle), null));

        // 反射验证 TaskSlot 抢占 freeze() 与 REPLACED 结算
        Class<?> slotClass = Class.forName("com.liansishen.numen.api.task.TaskSlot");
        Deque<TaskRecord<?>> outbox = new ArrayDeque<>();
        Constructor<?> slotCtor = slotClass.getDeclaredConstructor(Consumer.class, Consumer.class);
        slotCtor.setAccessible(true);
        Object slot = slotCtor.newInstance(
            (Consumer<TaskRecord<?>>) outbox::addLast,
            (Consumer<NumenPlayer>) p -> {});
        Method put = slotClass.getDeclaredMethod("put", NumenPlayer.class, TaskRecord.class, Task.class);
        Method freeze = slotClass.getDeclaredMethod("freeze");
        put.setAccessible(true);
        freeze.setAccessible(true);

        DummyRecord r1 = new DummyRecord("first", 100L);
        put.invoke(slot, null, r1, new DummyTask("first", true));
        freeze.invoke(slot);
        assertEquals(101L, r1.getDeadlineGameTime());

        DummyRecord r2 = new DummyRecord("second", 200L);
        put.invoke(slot, null, r2, new DummyTask("second", true));
        assertEquals(1, outbox.size());
        assertSame(r1, outbox.peekFirst());
        assertEquals(TaskState.CANCELLED, r1.getState());
        assertEquals(TaskRecord.StopCause.REPLACED, r1.getStopCause());

        // 验证 Timers 持久化与 sweep 触发
        Path root = Files.createTempDirectory("numen-timers-test");
        ExecutorService executor = Executors.newSingleThreadExecutor();
        Database db = null;
        try {
            db = WorldDatabase.openAt(root.resolve("numen.db"), root.resolve("natives"), executor)
                .get(15, TimeUnit.SECONDS);
            Timers timers = Timers.load(db);
            UUID companion = UUID.randomUUID();
            TimerBook.Timer reminder = timers.set(companion, 100L, 2, "check furnace");
            assertNotNull(reminder);
            assertEquals(1, timers.list(companion).size());
            assertTrue(timers.cancel(companion, reminder.id()));
            assertTrue(timers.list(companion).isEmpty());

            TimerBook.Timer dueTimer = timers.set(companion, 100L, 1, "harvest wheat");
            Schedule sched = timers.putSchedule(companion, null, "ping", Schedule.MIN_EVERY_TICKS, 100L);
            assertEquals(1, timers.schedules(companion).size());

            List<String> firedReminders = new ArrayList<>();
            List<String> firedSchedules = new ArrayList<>();
            Timers.Hands hands = new Timers.Hands() {

                @Override
                public boolean remind(UUID c, TimerBook.Timer r) {
                    firedReminders.add(r.id());
                    return true;
                }

                @Override
                public boolean seated(UUID c) {
                    return true;
                }

                @Override
                public void say(UUID c, Schedule s) {
                    firedSchedules.add(s.id());
                }
            };
            Method sweep = Timers.class.getDeclaredMethod("sweep", long.class, Timers.Hands.class);
            sweep.setAccessible(true);
            sweep.invoke(timers, 100L + Schedule.MIN_EVERY_TICKS + 20L, hands);
            assertEquals(List.of(dueTimer.id()), firedReminders);
            assertEquals(List.of(sched.id()), firedSchedules);
            assertTrue(timers.list(companion).isEmpty());
            assertTrue(timers.deleteSchedule(companion, sched.id()));
            db.settle().get(10, TimeUnit.SECONDS);
        } finally {
            if (db != null) {
                db.close().get(10, TimeUnit.SECONDS);
            }
            executor.shutdownNow();
        }

        // 验证 TimerLegacy 手写 NBT 解析（跳过非法项，保留合法项）
        NBTTagCompound rootTag = new NBTTagCompound();
        NBTTagList list = new NBTTagList();
        UUID validUuid = UUID.randomUUID();
        NBTTagCompound valid = new NBTTagCompound();
        valid.setString("id", "tm000001");
        valid.setString("companion", validUuid.toString());
        valid.setLong("due", 1234L);
        valid.setString("reason", "oven");
        list.appendTag(valid);

        NBTTagCompound missingDue = new NBTTagCompound();
        missingDue.setString("id", "tm000002");
        missingDue.setString("companion", validUuid.toString());
        missingDue.setString("reason", "bad");
        list.appendTag(missingDue);

        NBTTagCompound badUuid = new NBTTagCompound();
        badUuid.setString("id", "tm000003");
        badUuid.setString("companion", "not-a-uuid");
        badUuid.setLong("due", 555L);
        badUuid.setString("reason", "bad");
        list.appendTag(badUuid);

        rootTag.setTag("timers", list);
        Method decode = TimerLegacy.class.getDeclaredMethod("decode", NBTTagCompound.class);
        decode.setAccessible(true);
        @SuppressWarnings("unchecked")
        List<?> decoded = (List<?>) decode.invoke(null, rootTag);
        assertEquals(1, decoded.size());
    }
}
