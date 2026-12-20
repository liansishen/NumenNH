package com.liansishen.numen.plugins.minecraft.pathing.drive;

import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.BlockState17;
import com.liansishen.numen.api.compat.McRegistries;
import com.liansishen.numen.api.compat.Vec3d;
import com.liansishen.numen.api.entity.Controls;
import com.liansishen.numen.api.entity.Mouse;
import com.liansishen.numen.api.entity.Stacks;
import com.liansishen.numen.plugins.minecraft.pathing.plan.Edit;
import com.liansishen.numen.plugins.minecraft.pathing.plan.Maneuver;
import com.liansishen.numen.plugins.minecraft.pathing.plan.MoveKind;
import com.liansishen.numen.plugins.minecraft.pathing.search.Pending;
import com.liansishen.numen.plugins.minecraft.pathing.search.Route;
import com.liansishen.numen.plugins.minecraft.pathing.search.SearchResult;
import com.liansishen.numen.plugins.minecraft.pathing.search.Searches;
import com.liansishen.numen.plugins.minecraft.pathing.spec.RouteSpec;
import com.liansishen.numen.plugins.minecraft.pathing.util.Entities17;

/**
 * 1.7.10 寻路日志：使用 Log4j2 {@code NumenPathing} 记录器（与 MC 1.7.10/Forge 运行时一致）。
 */
public final class PathLog {

    private static final Logger LOG = LogManager.getLogger("NumenPathing");
    private static final String PREFIX = "[numen-path] ";

    static final long MAIN_THREAD_WARN_NANOS = 5_000_000L;

    private PathLog() {}

    public static void info(String format, Object... args) {
        LOG.info(PREFIX + format, args);
    }

    public static void debug(String format, Object... args) {
        if (LOG.isDebugEnabled()) {
            LOG.debug(PREFIX + format, args);
        }
    }

    public static void warn(String format, Object... args) {
        LOG.warn(PREFIX + format, args);
    }

    public static boolean debugging() {
        return LOG.isDebugEnabled();
    }

    public static void mainThread(String who, String what, long nanos) {
        if (nanos > MAIN_THREAD_WARN_NANOS) {
            warn("{} main thread: {} took {} (threshold {})", who, what, ms(nanos), ms(MAIN_THREAD_WARN_NANOS));
        }
    }

    public static String who(EntityPlayerMP body) {
        String id = body.getUniqueID().toString();
        return body.getCommandSenderName() + "#" + id.substring(0, Math.min(6, id.length()));
    }

    public static String pos(BlockPos pos) {
        return pos == null ? "-" : pos.getX() + "," + pos.getY() + "," + pos.getZ();
    }

    public static String at(Vec3d v) {
        return String.format(Locale.ROOT, "%.2f,%.2f,%.2f", v.x(), v.y(), v.z());
    }

    public static String block(BlockState17 state) {
        return state == null ? "air" : state.key();
    }

    public static String ms(long nanos) {
        return String.format(Locale.ROOT, "%.1fms", nanos / 1.0e6);
    }

    public static String load(Pending<?> done, int expanded) {
        String cpu = done.cpuNanos() < 0 ? "n/a"
            : String.format(Locale.ROOT, "%.0f%%", 100.0 * done.cpuNanos() / Math.max(1, done.ranNanos()));
        String jit = done.jitMillis() < 0 ? "n/a" : "+" + done.jitMillis() + "ms";
        String perNode = expanded <= 0 ? "-" : String.format(Locale.ROOT, "%.0fμs", done.ranNanos() / 1.0e3 / expanded);
        return String.format(Locale.ROOT, "CPU/wall %s JIT %s GC +%dms per node %s pool %d threads/%d cores", cpu, jit,
            done.gcMillis(), perNode, Searches.poolSize(), Runtime.getRuntime().availableProcessors());
    }

    public static String seconds(long nanos) {
        return String.format(Locale.ROOT, "%.1fs", nanos / 1.0e9);
    }

    public static String num(double value) {
        return String.format(Locale.ROOT, "%.1f", value);
    }

    public static String spec(RouteSpec spec) {
        StringBuilder out = new StringBuilder("dig=").append(spec.dig()).append(" place=").append(spec.place())
            .append(" consent=").append(spec.consent() ? num(spec.consentMultiplier()) : "false");
        out.append(" maxFallDamage=").append(spec.maxFallDamage());
        if (spec.budgeted()) {
            out.append(" alterBudget=").append(spec.alterBudget());
        }
        if (spec.parkour()) {
            out.append(" parkour");
        }
        return out.toString();
    }

    public static String unchanged(SearchResult.Unchanged first) {
        if (first == null) {
            return "";
        }
        return first.answered() ? " found without changing terrain"
            : " after " + first.expanded() + " nodes without changing terrain stopped " + first.stop();
    }

    public static String route(Route route) {
        String dives = "";
        double held = 0;
        double left = Double.POSITIVE_INFINITY;
        List<Route.Dive> under = route.dives();
        for (Route.Dive dive : under) {
            held = Math.max(held, dive.held());
            left = Math.min(left, dive.left());
        }
        if (!under.isEmpty()) {
            dives = " underwater " + under.size() + " stretch(es) longest breath " + num(held) + " ticks least left "
                + num(left) + " ticks";
        }
        return steps(route) + dives;
    }

    private static String steps(Route route) {
        Map<MoveKind, Integer> kinds = new EnumMap<>(MoveKind.class);
        for (Route.Leg leg : route.legs()) {
            kinds.merge(leg.maneuver().kind(), 1, Integer::sum);
        }
        StringBuilder out = new StringBuilder().append(route.legs().size()).append(" steps [");
        boolean first = true;
        for (Map.Entry<MoveKind, Integer> e : kinds.entrySet()) {
            out.append(first ? "" : " ").append(e.getKey()).append('×').append(e.getValue());
            first = false;
        }
        return out.append("] cost ").append(num(route.cost())).append(" alters ").append(route.alterations())
            .append(" cells ").append(pos(route.start())).append("→").append(pos(route.end())).toString();
    }

    public static String legs(Route route) {
        StringBuilder out = new StringBuilder(pos(route.start()));
        for (Route.Leg leg : route.legs()) {
            Maneuver m = leg.maneuver();
            out.append(' ').append(m.kind()).append('>').append(pos(m.to()));
        }
        return out.toString();
    }

    public static String step(Maneuver m) {
        return m.kind() + " " + pos(m.from()) + "→" + pos(m.to());
    }

    public static String blocking(SearchResult.Blocking b) {
        return b.move() + " from " + pos(b.from()) + " blocked at " + pos(b.fails().cell()) + " premise="
            + b.fails().reason();
    }

    public static String blockage(Blockage b) {
        return b.move() + " blocked at " + pos(b.cell()) + " " + block(b.block()) + " "
            + (b.reason() != null ? "premise=" + b.reason() : "execution=" + b.hitch());
    }

    public static String replans(Journal journal) {
        StringBuilder out = new StringBuilder();
        journal.replans().forEach((why, n) -> out.append(out.isEmpty() ? "" : " ").append(why.label).append(' ').append(n));
        return out.isEmpty() ? "-" : out.toString();
    }

    public static String body(EntityPlayerMP body) {
        return "body " + at(Entities17.position(body)) + (body.onGround ? " ground" : " air")
            + (body.isInWater() ? " water" : "")
            + (Entities17.isEyeInWater(body) ? " eyes-under" : "")
            + " air " + body.getAir() + "/300 hp " + num(body.getHealth());
    }

    public static String hands(EntityPlayerMP body, Controls keys, Mouse mouse, Edit working) {
        StringBuilder pressed = new StringBuilder();
        for (Controls.Key key : Controls.Key.values()) {
            if (keys.held(key)) {
                pressed.append(pressed.isEmpty() ? "" : "+").append(key);
            }
        }
        BlockPos digging = mouse.pressing();
        return "keys " + (pressed.isEmpty() ? "-" : pressed) + " main hand " + stack(body.getCurrentEquippedItem())
            + " mouse " + (digging == null ? "not digging" : "digging " + pos(digging) + " progress " + num(mouse.progress()))
            + " doing " + (working == null ? "-" : edit(working));
    }

    private static String stack(ItemStack stack) {
        return Stacks.isEmpty(stack) ? "empty" : McRegistries.itemKey(stack) + "×" + stack.stackSize;
    }

    private static String edit(Edit edit) {
        return switch (edit) {
            case Edit.Dig dig -> "dig " + pos(dig.pos()) + " " + block(dig.state());
            case Edit.Place place -> "place " + pos(place.pos()) + " " + McRegistries.blockKey(place.block(), 0);
            case Edit.Door door -> "door " + pos(door.pos()) + " " + block(door.state());
            case Edit.Catch caught -> "pour water " + pos(caught.pos());
        };
    }
}
