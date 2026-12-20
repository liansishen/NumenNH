package com.liansishen.numen.plugins.minecraft.pathing.api;

import java.util.Optional;

import net.minecraft.entity.player.EntityPlayerMP;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.BlockState17;
import com.liansishen.numen.plugins.minecraft.pathing.body.Body;
import com.liansishen.numen.plugins.minecraft.pathing.drive.Admission;
import com.liansishen.numen.plugins.minecraft.pathing.drive.LiveWorld;
import com.liansishen.numen.plugins.minecraft.pathing.drive.PathLog;
import com.liansishen.numen.plugins.minecraft.pathing.drive.Voyage;
import com.liansishen.numen.plugins.minecraft.pathing.plan.BodySnapshot;
import com.liansishen.numen.plugins.minecraft.pathing.plan.CostModel;
import com.liansishen.numen.plugins.minecraft.pathing.search.Favoring;
import com.liansishen.numen.plugins.minecraft.pathing.search.Goal;
import com.liansishen.numen.plugins.minecraft.pathing.search.Origin;
import com.liansishen.numen.plugins.minecraft.pathing.search.Search;
import com.liansishen.numen.plugins.minecraft.pathing.search.Searches;
import com.liansishen.numen.plugins.minecraft.pathing.search.WorldSnapshot;
import com.liansishen.numen.plugins.minecraft.pathing.util.Entities17;

/**
 * 寻路门面（1.7.10 适配版）。
 */
public final class Navigator {

    private final Body body;
    private final Ports ports;

    private Navigator(Body body, Ports ports) {
        this.body = body;
        this.ports = ports;
    }

    public static Navigator of(Body body, Ports ports) {
        return new Navigator(body, ports);
    }

    public Planning plan(PlanQuery query) {
        EntityPlayerMP entity = body.entity();
        BodySnapshot snapshot = body.snapshot().afoot();
        String who = PathLog.who(entity);
        BlockPos from;
        if (query.after() != null) {
            from = query.after().end();
        } else {
            LiveWorld world = new LiveWorld(entity.getServerForPlayer());
            double fy = Entities17.feetY(entity);
            Optional<BlockPos> start = Snapshots.flying(entity)
                ? Origin.alighting(world, snapshot.stats(), entity.posX, fy, entity.posZ)
                : Origin.of(world, snapshot.stats(), entity.posX, fy, entity.posZ);
            if (start.isEmpty()) {
                BlockPos at = Entities17.cell(entity);
                PathLog.info("{} plan to {}: the start cannot be stood on {}", who, query.goal(), PathLog.body(entity));
                return new Planning(new PlanResult(null,
                    new Outcome.Stranded(at, BlockState17.of(entity.worldObj, at)), null));
            }
            from = start.get();
        }
        long t0 = System.nanoTime();
        WorldSnapshot view = WorldSnapshot.around(entity.getServerForPlayer(), from,
            WorldSnapshot.radiusFor(from, query.goal()));
        CostModel model = CostModel.of(query.spec(), snapshot, ports.terrain(), ports.materials(), ports.threats());
        PathLog.mainThread(who, "copying the snapshot and building the cost model for planning", System.nanoTime() - t0);
        Search search = new Search(view, model, from, query.goal(), query.budget(), Favoring.NONE).after(query.after(), 0);
        return new Planning(Searches.submit(search, Searches.Urgency.NOW), search, who);
    }

    public Admission admit(Travel travel, Goal goal) {
        return Voyage.admit(body, travel, ports.terrain(), ports.materials(), ports.threats(), goal);
    }

    public Navigation drive(NavRequest request) {
        EntityPlayerMP entity = body.entity();
        PathLog.debug("{} setting out to {} {} budget {}{} tps {} {}", PathLog.who(entity), request.goal(),
            PathLog.spec(request.spec()), request.budget(),
            request.route() != null ? " first along " + PathLog.route(request.route()) : "",
            PathLog.num(20.0F), PathLog.body(entity));
        return new Navigation(new Voyage(body, request.travel(), request.admission(), ports.terrain(), ports.materials(),
            ports.threats(), request.goal(), request.spec(), request.budget(), request.route(), request.through(),
            ports.clock()), entity, ports.trace());
    }
}
