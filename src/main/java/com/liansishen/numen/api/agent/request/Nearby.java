package com.liansishen.numen.api.agent.request;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLiving;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.monster.IMob;

import com.liansishen.numen.api.compat.McRegistries;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.permission.Owners;
import com.liansishen.numen.api.sdk.CompassUtil;
import com.liansishen.numen.api.sdk.EntityLabel;
import com.liansishen.numen.api.sdk.NearbyEntities;
import com.liansishen.numen.api.task.CompanionTickDispatcher;

/**
 * 她四周此刻的样子（{@code <runtime_state>} 里的 {@code <nearby>}）。
 */
public record Nearby(List<Line> lines, List<Count> counts) {

    public static final int MAX_LINES = 12;
    static final int MAX_KINDS = 10;

    public static final Nearby NONE = new Nearby(List.of(), List.of());

    enum Rank {
        RELATED,
        HOSTILE,
        SOMEONE,
        OTHER
    }

    record Candidate(String id, String kind, String health, double distance, String bearing, Rank rank,
        boolean targetsHer, String owner) {}

    public record Line(String id, String health, long distance, String bearing, boolean targetsHer, String owner) {}

    public record Count(String kind, int n) {}

    public boolean isEmpty() {
        return lines.isEmpty() && counts.isEmpty();
    }

    public static Nearby of(NumenPlayer her) {
        Set<UUID> engaged = new HashSet<>();
        CompanionTickDispatcher.engagedBy(her).forEach(e -> engaged.add(e.getUniqueID()));
        List<Candidate> candidates = new ArrayList<>();
        for (Entity e : NearbyEntities.within(her, NearbyEntities.RADIUS, Entity.class, ent -> !ent.isDead)) {
            boolean targetsHer = e instanceof EntityLiving mob && mob.getAttackTarget() == her;
            List<UUID> owners = Owners.of(e);
            String name = EntityLabel.name(e);
            boolean related = targetsHer || engaged.contains(e.getUniqueID()) || owners.contains(her.getUniqueID());
            Rank rank = related ? Rank.RELATED
                : e instanceof IMob ? Rank.HOSTILE
                : !name.isEmpty() || !owners.isEmpty() ? Rank.SOMEONE
                : Rank.OTHER;
            String owner = Owners.toldTo(her, owners);
            String health = e instanceof EntityLivingBase living
                ? Math.round(living.getHealth()) + "/" + Math.round(living.getMaxHealth())
                : "";
            candidates.add(new Candidate(
                EntityLabel.written(EntityLabel.of(e), name),
                EntityLabel.normalizeKind(McRegistries.entityId(e)),
                health,
                her.getDistanceToEntity(e),
                CompassUtil.compass(her, e),
                rank,
                targetsHer,
                owner == null ? "" : owner));
        }
        return compose(candidates);
    }

    static Nearby compose(List<Candidate> candidates) {
        List<Candidate> ranked = candidates.stream()
            .filter(c -> c.rank() != Rank.OTHER)
            .sorted(Comparator.comparing(Candidate::rank).thenComparingDouble(Candidate::distance))
            .toList();
        int shown = Math.min(MAX_LINES, ranked.size());
        List<Line> lines = new ArrayList<>(shown);
        for (Candidate c : ranked.subList(0, shown)) {
            lines.add(new Line(c.id(), c.health(), Math.round(c.distance()), c.bearing(), c.targetsHer(), c.owner()));
        }
        Map<String, Integer> tally = new TreeMap<>();
        ranked.subList(shown, ranked.size()).forEach(c -> tally.merge(c.kind(), 1, Integer::sum));
        candidates.stream().filter(c -> c.rank() == Rank.OTHER).forEach(c -> tally.merge(c.kind(), 1, Integer::sum));
        List<Count> counts = new ArrayList<>(tally.entrySet().stream()
            .map(e -> new Count(e.getKey(), e.getValue()))
            .sorted(Comparator.comparingInt(Count::n).reversed().thenComparing(Count::kind))
            .toList());
        if (counts.size() > MAX_KINDS) {
            int rest = counts.subList(MAX_KINDS, counts.size()).stream().mapToInt(Count::n).sum();
            counts = new ArrayList<>(counts.subList(0, MAX_KINDS));
            counts.add(new Count("other", rest));
        }
        return new Nearby(List.copyOf(lines), List.copyOf(counts));
    }

    public String xml() {
        if (isEmpty()) {
            return "";
        }
        StringBuilder out = new StringBuilder("<nearby radius=\"").append((int) NearbyEntities.RADIUS).append("\">");
        for (Line line : lines) {
            out.append('\n').append(line.id());
            if (!line.health().isEmpty()) {
                out.append(' ').append(line.health()).append(" HP");
            }
            out.append(", ").append(line.distance() == 0 && line.bearing().equals("here")
                ? "on you" : line.distance() + " blocks " + line.bearing());
            if (line.targetsHer()) {
                out.append(", targeting you");
            }
            if (!line.owner().isEmpty()) {
                out.append(", owned by ").append(line.owner());
            }
        }
        if (!counts.isEmpty()) {
            out.append('\n');
            for (int i = 0; i < counts.size(); i++) {
                out.append(i == 0 ? "" : ", ").append(counts.get(i).kind()).append('×').append(counts.get(i).n());
            }
        }
        return out.append("\n</nearby>").toString();
    }
}
