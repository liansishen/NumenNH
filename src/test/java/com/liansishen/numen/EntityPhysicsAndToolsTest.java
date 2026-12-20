package com.liansishen.numen;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.Test;

import com.liansishen.numen.api.area.Cells;
import com.liansishen.numen.api.combat.Aim;
import com.liansishen.numen.api.combat.Handling;
import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.Vec3d;
import com.liansishen.numen.api.database.WorldDatabase;
import com.liansishen.numen.api.db.Database;
import com.liansishen.numen.api.entity.Attendance;
import com.liansishen.numen.api.entity.CompanionHurtWatch;
import com.liansishen.numen.api.entity.CompanionOption;
import com.liansishen.numen.api.entity.CompanionRegistry;
import com.liansishen.numen.api.entity.CompanionRoster;
import com.liansishen.numen.api.entity.Controls;
import com.liansishen.numen.api.entity.Look;
import com.liansishen.numen.api.entity.MojangSkins;
import com.liansishen.numen.api.entity.Neck;
import com.liansishen.numen.api.entity.OwnerHurtWatch;
import com.liansishen.numen.api.entity.Reach;
import com.liansishen.numen.api.entity.ServerMessages;

public class EntityPhysicsAndToolsTest {

    @Test
    public void neckConvergesAcrossWrapBoundary() {
        Neck neck = Neck.at(170.0F, 0.0F);
        for (int i = 0; i < 60; i++) {
            neck = neck.toward(-170.0F, 15.0F);
        }
        // 170 -> -170 走近路 (+20°)，累加偏航应落在 190° 附近而非绕大半圈到 -170°
        assertEquals(190.0F, neck.yaw(), 0.01F);
        assertEquals(15.0F, neck.pitch(), 0.01F);
        assertEquals(0.0F, neck.yawSpeed(), 0.001F);
        assertEquals(0.0F, neck.pitchSpeed(), 0.001F);
    }

    @Test
    public void lookAndReachGeometry() {
        assertEquals(0.0F, Look.yawOf(0.0, 1.0), 0.01F);
        assertEquals(-90.0F, Look.yawOf(1.0, 0.0), 0.01F);
        assertEquals(0.0F, Look.pitchOf(0.0, 0.0, 1.0), 0.01F);
        assertEquals(-45.0F, Look.pitchOf(0.0, 1.0, 1.0), 0.01F);

        Vec3d eye = new Vec3d(0.5, 1.62, 0.5);
        assertTrue(Reach.reaches(eye, new BlockPos(3, 1, 0), 4.5));
        assertFalse(Reach.reaches(eye, new BlockPos(10, 1, 0), 4.5));
    }

    @Test
    public void controlsStateMachineAndStopPreservesSneak() {
        Controls controls = new Controls();
        controls.press(Controls.Key.FORWARD);
        controls.press(Controls.Key.JUMP);
        controls.press(Controls.Key.SNEAK);
        controls.press(Controls.Key.SPRINT);
        assertTrue(controls.held(Controls.Key.FORWARD));
        assertFalse(controls.jumpWouldToggleFlight());

        controls.stop();
        assertFalse(controls.held(Controls.Key.FORWARD));
        assertFalse(controls.held(Controls.Key.JUMP));
        assertFalse(controls.held(Controls.Key.SPRINT));
        assertTrue(controls.held(Controls.Key.SNEAK));

        controls.releaseAll();
        assertFalse(controls.held(Controls.Key.SNEAK));
    }

    @Test
    public void attendanceOwnerAndCompanionHurtWatches() {
        assertEquals(Attendance.Move.STAY, Attendance.move(Attendance.Outside.NONE, true, true));
        assertEquals(Attendance.Move.BRING, Attendance.move(Attendance.Outside.NONE, true, false));
        assertEquals(Attendance.Move.LOG_OUT, Attendance.move(Attendance.Outside.byOwner(), true, true));
        assertEquals(Attendance.Move.STAY, Attendance.move(Attendance.Outside.byServer("kick"), true, false));

        UUID owner = UUID.randomUUID();
        OwnerHurtWatch ownerWatch = new OwnerHurtWatch();
        assertEquals(OwnerHurtWatch.Verdict.NONE, ownerWatch.poll(owner, 20.0F, false, 0));
        assertEquals(OwnerHurtWatch.Verdict.HURT, ownerWatch.poll(owner, 18.0F, true, 1));
        assertEquals(OwnerHurtWatch.Verdict.NONE, ownerWatch.poll(owner, 16.0F, true, 2));
        // 跌破危险线无视冷却立即报 DANGER
        assertEquals(OwnerHurtWatch.Verdict.DANGER, ownerWatch.poll(owner, 5.0F, true, 3));
        assertEquals(OwnerHurtWatch.Verdict.NONE, ownerWatch.poll(owner, 4.0F, true, 200));
        // 恢复至迟滞线以上重新武装
        assertEquals(OwnerHurtWatch.Verdict.NONE, ownerWatch.poll(owner, 16.0F, false, 201));
        assertEquals(OwnerHurtWatch.Verdict.DANGER, ownerWatch.poll(owner, 5.0F, true, 202));

        CompanionHurtWatch selfWatch = new CompanionHurtWatch();
        assertNull(selfWatch.poll("zombie", 3.0F, 17.0F, 20.0F, true, 10));
        assertNotNull(selfWatch.poll("zombie", 3.0F, 14.0F, 20.0F, false, 11));
        assertNull(selfWatch.poll("zombie", 3.0F, 11.0F, 20.0F, false, 20));
        assertNotNull(selfWatch.poll("skeleton", 2.0F, 9.0F, 20.0F, false, 120));
    }

    @Test
    public void serverMessagesFoldingAndActionBarOverride() {
        List<String> out = new ArrayList<>();
        ServerMessages messages = new ServerMessages(
            (text, overlay, repeats) -> out.add((overlay ? "BAR:" : "CHAT:") + text + "#" + repeats));

        messages.heard("hello", false, 0);
        messages.heard("hello", false, 10);
        messages.heard("hello", false, 20);
        messages.tick(ServerMessages.WINDOW_TICKS);

        messages.heard("status 1", true, 100);
        messages.heard("status 2", true, 110);
        messages.heard("status 3", true, 120);
        messages.tick(100 + ServerMessages.WINDOW_TICKS);

        assertEquals(List.of("CHAT:hello#0", "CHAT:hello#2", "BAR:status 1#0", "BAR:status 3#0"), out);
    }

    @Test
    public void rosterOptionsAndSkinValidation() {
        UUID a = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID b = UUID.fromString("00000000-0000-0000-0000-000000000002");
        List<CompanionRoster.Row> rows = List.of(
            new CompanionRoster.Row(b, "Alice"),
            new CompanionRoster.Row(a, "alice"));
        assertEquals(a, CompanionRoster.findByName(rows, "ALICE"));
        assertEquals("Alice", CompanionRoster.build(rows).get(0).name());

        CompanionOption option = new CompanionOption(
            "numen.combat_mode",
            "opt.name",
            "sword",
            List.of(new CompanionOption.Choice("defend", "opt.defend"), new CompanionOption.Choice("passive", "opt.passive")),
            "defend");
        assertTrue(option.offers("defend"));
        assertFalse(option.offers("unknown"));
        assertTrue(MojangSkins.validName("Numen_01"));
        assertFalse(MojangSkins.validName("a"));
    }

    @Test
    public void companionRegistryPersistsAcrossReload() throws Exception {
        Path root = Files.createTempDirectory("numen-roster-test");
        ExecutorService executor = Executors.newSingleThreadExecutor();
        Database db = null;
        try {
            db = WorldDatabase.openAt(root.resolve("numen.db"), root.resolve("natives"), executor)
                .get(15, TimeUnit.SECONDS);
            CompanionRegistry first = CompanionRegistry.load(db);
            assertNotNull(first.worldId());

            UUID cid = UUID.randomUUID();
            UUID oid = UUID.randomUUID();
            CompanionRegistry.Entry entry = new CompanionRegistry.Entry("Luna", oid, 0, new BlockPos(10, 64, -5));
            first.put(cid, entry);
            first.setOption(cid, "numen.follow", "near");
            first.markOutside(cid, Attendance.Outside.byOwner());
            db.settle().get(10, TimeUnit.SECONDS);

            CompanionRegistry reloaded = CompanionRegistry.load(db);
            assertEquals(first.worldId(), reloaded.worldId());
            CompanionRegistry.Entry found = reloaded.find(cid);
            assertNotNull(found);
            assertEquals("Luna", found.name());
            assertEquals(oid, found.owner());
            assertEquals(0, found.dimensionId());
            assertEquals(new BlockPos(10, 64, -5), found.pos());
            assertTrue(found.outside().isOutside());
            assertEquals("near", reloaded.optionOf(cid, "numen.follow"));

            reloaded.markReturned(cid);
            assertFalse(reloaded.find(cid).outside().isOutside());
            reloaded.remove(cid);
            assertNull(reloaded.find(cid));
            db.settle().get(10, TimeUnit.SECONDS);
        } finally {
            if (db != null) {
                db.close().get(10, TimeUnit.SECONDS);
            }
            executor.shutdownNow();
            deleteTree(root);
        }
    }

    @Test
    public void cellsSetOperationsAndCombatRecords() {
        Cells a = Cells.box(new BlockPos(0, 0, 0), new BlockPos(2, 0, 2));
        Cells b = Cells.box(new BlockPos(1, 0, 0), new BlockPos(3, 0, 2));
        assertEquals(9, a.size());
        assertEquals(12, a.union(b).size());
        assertEquals(6, a.intersect(b).size());
        assertEquals(3, a.minus(b).size());
        assertEquals(27, Cells.point(new BlockPos(15, 15, 15)).grow(1).size());
        assertTrue(Cells.point(new BlockPos(1, 2, 3)).translate(10, -2, 5).contains(11, 0, 8));
        assertEquals(new BlockPos(1, 0, 1), a.center());
        assertEquals(new Cells.Box(0, 0, 0, 2, 0, 2), a.bounds());

        int[] visited = { 0 };
        Cells.point(new BlockPos(5, 6, 7)).forEach((x, y, z, seen) -> visited[0]++);
        assertEquals(1, visited[0]);

        Aim aim = new Aim(new Vec3d(10, 0, 0), new Vec3d(1, 0, 0), 5.0);
        assertTrue(aim.aligned(new Vec3d(1, 0.01, 0)));
        assertFalse(aim.aligned(new Vec3d(0, 1, 0)));
        Handling h = new Handling(4.0, 10.0, 20.0);
        assertEquals(20.0, h.maxRange(), 0.001);
    }

    private static void deleteTree(Path root) {
        try (var stream = Files.walk(root)) {
            stream.sorted((x, y) -> y.compareTo(x)).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (Exception ignored) {}
            });
        } catch (Exception ignored) {}
    }
}
