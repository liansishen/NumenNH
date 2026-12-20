package com.liansishen.numen.api.sdk;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

import net.minecraft.entity.Entity;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.permission.Action;
import com.liansishen.numen.api.permission.ConsentItem;
import com.liansishen.numen.api.permission.GatedAct;
import com.liansishen.numen.api.task.TaskDispatch;
import com.liansishen.numen.api.task.TaskRecord;
import com.liansishen.numen.api.task.TaskResult;
import com.liansishen.numen.script.ApiError;
import com.liansishen.numen.script.ErrorKind;

public final class ServerCall {

    @FunctionalInterface
    public interface Reach {

        boolean reaches(NumenPlayer her, Entity target);

        static Reach hand() {
            return hand(0.0);
        }

        static Reach hand(double extra) {
            return (her, target) -> {
                double range = (her.theItemInWorldManager.isCreative() ? 6.0 : 4.0) + extra;
                return com.liansishen.numen.api.entity.Reach
                    .reaches(NumenPlayer.eyePosition(her), target.boundingBox, range);
            };
        }
    }

    private final NumenPlayer her;
    private final UUID companion;
    private final ApiFunction function;
    private final FnArgs args;
    private final String callId;

    ServerCall(NumenPlayer her, UUID companion, ApiFunction function, FnArgs args, String callId) {
        this.her = her;
        this.companion = companion;
        this.function = function;
        this.args = args;
        this.callId = callId;
    }

    public NumenPlayer her() {
        return this.her;
    }

    public UUID companion() {
        return this.companion;
    }

    public String callId() {
        return this.callId;
    }

    public String fn() {
        return this.function.fullName();
    }

    public String lua() {
        return Call.of(this.function, this.args);
    }

    public Pending<Void> authorize(Action action) {
        GatedAct.Judgement judged = GatedAct.judge(this.her, List.of(action));
        GatedAct.Permit permit = judged.permits().get(0);
        return switch (permit.state()) {
            case ALLOWED -> Pending.of(null);
            case REFUSED -> Pending.failed(refused(lua(), permit.refusal()));
            case WAITING -> Consents.of(this.her).await(lua(), judged.asks());
        };
    }

    public Pending<Void> consent(ConsentItem item) {
        return Consents.of(this.her).await(lua(), List.of(item));
    }

    static ApiError refused(String what, String why) {
        return new ApiError(ErrorKind.DENIED, "did not run " + what + ": " + why, null);
    }

    public Entity entity(EntityRef ref) {
        Entity e = ref.in(this.her.getServerForPlayer());
        if (e == null || e == this.her) {
            throw notNear(ref);
        }
        return e;
    }

    static ApiError notNear(EntityRef ref) {
        return new ApiError(
            ErrorKind.NOT_FOUND,
            ref + " is not near you — it died, left, or is in an unloaded chunk or another dimension; "
                + "look at what is near you again",
            null);
    }

    public void reach(Entity target, Reach reach) {
        if (!reach.reaches(this.her, target)) {
            throw new ApiError(
                ErrorKind.OUT_OF_REACH,
                target.getCommandSenderName() + " is "
                    + String.format(Locale.ROOT, "%.1f", this.her.getDistanceToEntity(target))
                    + " blocks away — out of reach from where you stand; walk to it first, then call this again",
                null,
                Map.of("pos", BlockPos.of(target.posX, target.posY, target.posZ)));
        }
    }

    public <R> Pending<R> use(Entity target, Reach reach, Function<Entity, R> deed) {
        reach(target, reach);
        EntityRef same = EntityRef.of(target);
        return authorize(Action.useEntity(target)).then(allowed -> {
            Entity still = entity(same);
            reach(still, reach);
            return deed.apply(still);
        });
    }

    public <R> Pending<R> sync(TaskRecord<? extends R> record) {
        Pending<R> out = Pending.create();
        TaskDispatch.runSync(this.her, record, result -> settle(out, record, result));
        return out;
    }

    private static <R> void settle(Pending<R> out, TaskRecord<? extends R> record, TaskResult result) {
        if (result.success()) {
            out.report(result.message());
            out.complete(record.valueOf(result));
        } else {
            out.fail(new ApiError(result.kind(), result.message(), result.hint(), result.value()));
        }
    }

    public OnHer onHer() {
        return new OnHer(this.her);
    }
}
