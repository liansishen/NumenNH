package com.liansishen.numen.plugins.minecraft.pathing.drive;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.AxisAlignedBB;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.Direction;
import com.liansishen.numen.api.compat.Vec3d;
import com.liansishen.numen.api.entity.BodyAction;
import com.liansishen.numen.api.entity.Controls;
import com.liansishen.numen.api.entity.Hotbar;
import com.liansishen.numen.api.entity.Look;
import com.liansishen.numen.api.entity.Mouse;
import com.liansishen.numen.api.entity.Neck;
import com.liansishen.numen.plugins.minecraft.pathing.api.Snapshots;
import com.liansishen.numen.plugins.minecraft.pathing.api.Travel;
import com.liansishen.numen.plugins.minecraft.pathing.body.Body;
import com.liansishen.numen.plugins.minecraft.pathing.plan.BodySnapshot;
import com.liansishen.numen.plugins.minecraft.pathing.plan.Materials;
import com.liansishen.numen.plugins.minecraft.pathing.plan.Mobility;
import com.liansishen.numen.plugins.minecraft.pathing.plan.TerrainPolicy;
import com.liansishen.numen.plugins.minecraft.pathing.plan.Threats;
import com.liansishen.numen.plugins.minecraft.pathing.util.Entities17;

/**
 * 执行的一套家伙（1.7.10 适配版，无鞘翅/烟花）。
 */
final class Rig implements Craft {

    final Body body;
    final Travel travel;
    final EntityPlayerMP entity;
    final Controls keys;
    final Look look;
    final Hotbar hotbar;
    final Mouse mouse;
    final Materials materials;
    final TerrainPolicy terrain;
    final Threats threats;
    final EditLedger ledger = new EditLedger();
    final Journal journal = new Journal();
    final DiveLog dives = new DiveLog();
    final String who;
    final TickTally tally = new TickTally();
    private final List<BodyAction> actions = new ArrayList<>();
    private LiveWorld world;

    Rig(Body body, Travel travel, TerrainPolicy terrain, Materials materials, Threats threats) {
        this.body = body;
        this.travel = travel;
        this.entity = body.entity();
        this.keys = body.controls();
        this.look = body.look();
        this.hotbar = body.hotbar();
        this.mouse = body.mouse();
        this.terrain = terrain;
        this.materials = materials;
        this.threats = threats;
        this.who = PathLog.who(entity);
    }

    Mouse.Strike dig(BlockPos pos) {
        long t0 = System.nanoTime();
        try {
            return mouse.dig(pos);
        } finally {
            tally.acted(System.nanoTime() - t0);
        }
    }

    Mouse.Use use(BlockPos pos, Direction face) {
        long t0 = System.nanoTime();
        try {
            return mouse.use(pos, face, true);
        } finally {
            tally.acted(System.nanoTime() - t0);
        }
    }

    @Override
    public LiveWorld world() {
        if (world == null || world.level() != entity.getServerForPlayer()) {
            world = new LiveWorld(entity.getServerForPlayer());
        }
        return world;
    }

    @Override
    public BodySnapshot snapshot() {
        return travel == Travel.FLY ? body.snapshot() : body.snapshot().afoot();
    }

    @Override
    public String who() {
        return who;
    }

    @Override
    public String describe() {
        return PathLog.body(entity);
    }

    @Override
    public Mobility mobility() {
        return Snapshots.mobility(entity);
    }

    @Override
    public Vec3d position() {
        return Entities17.position(entity);
    }

    @Override
    public Vec3d velocity() {
        return Entities17.velocity(entity);
    }

    @Override
    public BlockPos cell() {
        return Entities17.cell(entity);
    }

    @Override
    public AxisAlignedBB box() {
        return entity.boundingBox;
    }

    @Override
    public boolean onGround() {
        return entity.onGround;
    }

    @Override
    public boolean gliding() {
        return false;
    }

    @Override
    public float yaw() {
        return entity.rotationYaw;
    }

    @Override
    public float pitch() {
        return entity.rotationPitch;
    }

    @Override
    public double eyeHeight() {
        return entity.getEyeHeight();
    }

    @Override
    public double gravity() {
        return Entities17.DEFAULT_GRAVITY;
    }

    @Override
    public double fallen() {
        return entity.fallDistance;
    }

    @Override
    public float health() {
        return entity.getHealth();
    }

    @Override
    public int wear() {
        return 0;
    }

    @Override
    public Controls keys() {
        return keys;
    }

    @Override
    public void steer(float yaw, float pitch) {
        look.steer(yaw, pitch);
    }

    @Override
    public Neck neck() {
        return look.neck();
    }

    @Override
    public boolean holdRocket() {
        return false;
    }

    @Override
    public boolean launchRocket() {
        return false;
    }

    @Override
    public EditLedger ledger() {
        return ledger;
    }

    void act(BodyAction action) {
        if (action == null) {
            return;
        }
        actions.add(action);
        PathLog.debug("{} body action {}", who, action);
    }

    List<BodyAction> actions() {
        return Collections.unmodifiableList(actions);
    }
}
