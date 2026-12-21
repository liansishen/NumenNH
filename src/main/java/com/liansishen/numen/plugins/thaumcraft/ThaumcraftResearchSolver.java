package com.liansishen.numen.plugins.thaumcraft;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.TreeSet;

/**
 * 神秘时代（Thaumcraft 4）Phase 2 纯 Java 核心算法（零 MC / TC4 依赖，便于纯 JUnit 覆盖）：
 * <ul>
 *   <li>研究台六角网格连通求解器：仅使用已发现要素与真实研究点数预算，支持多锚点与绕障；</li>
 *   <li>注魔祭坛对称度与稳定度评估器：按中心对称计算基座/物品/稳定物对稳定度的影响。</li>
 * </ul>
 */
final class ThaumcraftResearchSolver {

    static final int[][] HEX_NEIGHBOURS = {
        {0, 1}, {1, 0}, {1, -1}, {0, -1}, {-1, 0}, {-1, 1}
    };

    private static final int MAX_ATTEMPTS = 6;
    private static final int MAX_QUEUE_EXPANSIONS = 120_000;
    private static final int MAX_DECOUPLED_PATHS = 24;
    private static final int MAX_DECOUPLED_EXTRA_STEPS = 4;

    private ThaumcraftResearchSolver() {}

    record HexCoord(int q, int r) {
        String key() {
            return q + ":" + r;
        }
    }

    record Cell(int q, int r, int type, String aspect) {
        boolean hasAspect() {
            return aspect != null && !aspect.isBlank();
        }
    }

    record Placement(int q, int r, String aspect) {}

    record SolveResult(
        boolean solved,
        List<Placement> placements,
        Map<String, Integer> spentAspects,
        String reason) {}

    record InfusionStabilityEstimate(
        int symmetry,
        int stabilizerPairs,
        int unmatchedStabilizers,
        int unmatchedPedestals,
        int unmatchedPedestalItems,
        int effectiveInstability,
        List<String> asymmetricCoords) {}

    private record SearchState(
        int id,
        int q,
        int r,
        String aspect,
        int cost,
        int fCost,
        int parentId,
        boolean placeable) {}

    static String coordKey(int x, int y, int z) {
        return x + "," + y + "," + z;
    }

    /**
     * 求解研究台六角网格：用同伴已发现要素与可用点数将所有 {@code type == 1} 的初始锚点连通。
     */
    static SolveResult solve(
        List<Cell> cells,
        Map<String, Set<String>> aspectGraph,
        Map<String, Integer> availablePoints) {
        if (cells == null || cells.isEmpty()) {
            return new SolveResult(false, List.of(), Map.of(), "research grid is empty");
        }

        Map<String, Cell> baseGrid = new LinkedHashMap<>();
        List<HexCoord> anchors = new ArrayList<>();
        for (Cell c : cells) {
            HexCoord hc = new HexCoord(c.q(), c.r());
            String normAsp = c.hasAspect() ? c.aspect().trim().toLowerCase() : null;
            baseGrid.put(hc.key(), new Cell(c.q(), c.r(), c.type(), normAsp));
            if (c.type() == 1) {
                anchors.add(hc);
            }
        }

        if (anchors.size() <= 1) {
            return new SolveResult(true, List.of(), Map.of(), "already connected");
        }

        // 校验锚点本身是否全部存在合法要素且已存在于同伴已知图中
        List<String> unknownAnchors = new ArrayList<>();
        for (HexCoord hc : anchors) {
            Cell c = baseGrid.get(hc.key());
            if (c == null || !c.hasAspect()) {
                return new SolveResult(false, List.of(), Map.of(), "anchor at " + hc.key() + " has no aspect");
            }
            if (!aspectGraph.containsKey(c.aspect())) {
                unknownAnchors.add(c.aspect());
            }
        }

        // 先检测初始网格是否已经全部连通（允许经由已存在且连通的未知锚点判断）
        Map<String, Set<String>> normGraph = normalizeGraph(aspectGraph);
        if (allAnchorsConnected(baseGrid, anchors, normGraph)) {
            return new SolveResult(true, List.of(), Map.of(), "already connected");
        }
        if (!unknownAnchors.isEmpty()) {
            Set<String> uniq = new TreeSet<>(unknownAnchors);
            return new SolveResult(
                false,
                List.of(),
                Map.of(),
                "cannot solve: anchor aspect(s) not yet discovered: " + uniq + "; scan or combine_aspects first");
        }

        Map<String, Integer> normBudget = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> e : availablePoints.entrySet()) {
            if (e.getKey() != null && !e.getKey().isBlank() && e.getValue() != null && e.getValue() > 0) {
                normBudget.put(e.getKey().trim().toLowerCase(), e.getValue());
            }
        }

        String lastReason = "no connecting path found within available aspect points";
        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            SolveResult res = trySolveOrder(baseGrid, anchors, normGraph, normBudget, attempt);
            if (res.solved()) {
                return res;
            }
            lastReason = res.reason();
        }
        return new SolveResult(false, List.of(), Map.of(), lastReason);
    }

    private static SolveResult trySolveOrder(
        Map<String, Cell> baseGrid,
        List<HexCoord> anchors,
        Map<String, Set<String>> graph,
        Map<String, Integer> originalBudget,
        int attempt) {

        Map<String, Cell> grid = new LinkedHashMap<>(baseGrid);
        Map<String, Integer> budget = new LinkedHashMap<>(originalBudget);
        List<Placement> placements = new ArrayList<>();
        Map<String, Integer> spent = new LinkedHashMap<>();

        List<Set<String>> anchorComps = findAnchorComponents(grid, anchors, graph);
        if (anchorComps.size() <= 1) {
            return new SolveResult(true, List.of(), Map.of(), "already connected");
        }

        // 选择起始锚点分量顺序（0: 最近锚点对贪心, 1: 反序, 2..5: 轮换起点）
        int startIdx;
        if (attempt == 0) {
            startIdx = nearestPairAnchorComp(anchorComps, grid);
        } else if (attempt == 1) {
            startIdx = anchorComps.size() - 1;
        } else {
            startIdx = (attempt - 2) % anchorComps.size();
        }

        Set<String> mainComp = new LinkedHashSet<>(anchorComps.get(startIdx));
        List<Set<String>> remaining = new ArrayList<>();
        for (int i = 0; i < anchorComps.size(); i++) {
            if (i != startIdx) {
                remaining.add(new LinkedHashSet<>(anchorComps.get(i)));
            }
        }

        while (!remaining.isEmpty()) {
            // 汇总所有未并入主分量的锚点分量格及其归属
            Map<String, Integer> targetOwner = new HashMap<>();
            for (int ti = 0; ti < remaining.size(); ti++) {
                for (String key : remaining.get(ti)) {
                    targetOwner.put(key, ti);
                }
            }

            ChainSearch search = findShortestChain(grid, mainComp, targetOwner, graph, budget, attempt >= 2);
            List<SearchState> chain = search.chain();
            if (chain == null) {
                chain = findDecoupledChain(grid, mainComp, targetOwner, graph, budget);
            }
            if (chain == null) {
                if (search.hitLimit()) {
                    return new SolveResult(
                        false,
                        List.of(),
                        Map.of(),
                        "search limit reached before connecting anchors (expanded " + MAX_QUEUE_EXPANSIONS + " states)");
                }
                String scarce = summarizeScarceAspects(budget, graph);
                return new SolveResult(
                    false,
                    List.of(),
                    Map.of(),
                    "no valid aspect chain found from current points (" + scarce + "); scan or combine_aspects first");
            }

            int reachedIdx = -1;
            for (SearchState st : chain) {
                HexCoord hc = new HexCoord(st.q(), st.r());
                String k = hc.key();
                if (st.placeable()) {
                    Cell existing = grid.get(k);
                    if (existing != null && existing.type() == 0) {
                        int left = budget.getOrDefault(st.aspect(), 0);
                        if (left <= 0) {
                            return new SolveResult(
                                false, List.of(), Map.of(),
                                "insufficient aspect points for " + st.aspect());
                        }
                        budget.put(st.aspect(), left - 1);
                        spent.merge(st.aspect(), 1, Integer::sum);
                        grid.put(k, new Cell(st.q(), st.r(), 2, st.aspect()));
                        placements.add(new Placement(st.q(), st.r(), st.aspect()));
                    }
                }
                mainComp.add(k);
                for (int[] d : HEX_NEIGHBOURS) {
                    String nk = (st.q() + d[0]) + ":" + (st.r() + d[1]);
                    if (targetOwner.containsKey(nk)) {
                        Cell nc = grid.get(nk);
                        if (nc != null && nc.hasAspect() && areConnected(graph, st.aspect(), nc.aspect())) {
                            reachedIdx = targetOwner.get(nk);
                        }
                    }
                }
            }

            if (reachedIdx < 0) {
                return new SolveResult(false, List.of(), Map.of(), "solver failed to attach target anchor component");
            }
            mainComp.addAll(remaining.remove(reachedIdx));
            expandComponent(grid, mainComp, graph);
            // 同步移除可能因桥接顺带连通的其他锚点分量
            for (int ti = remaining.size() - 1; ti >= 0; ti--) {
                boolean overlaps = false;
                for (String tk : remaining.get(ti)) {
                    if (mainComp.contains(tk)) {
                        overlaps = true;
                        break;
                    }
                }
                if (overlaps) {
                    mainComp.addAll(remaining.remove(ti));
                }
            }
            expandComponent(grid, mainComp, graph);
        }

        // 独立终态 BFS 核验所有锚点确实连通，且所有消耗未超预算
        if (!allAnchorsConnected(grid, anchors, graph)) {
            return new SolveResult(false, List.of(), Map.of(), "final verification failed: anchors remain disconnected");
        }
        for (Map.Entry<String, Integer> e : spent.entrySet()) {
            if (e.getValue() > originalBudget.getOrDefault(e.getKey(), 0)) {
                return new SolveResult(false, List.of(), Map.of(), "final verification failed: overspent " + e.getKey());
            }
        }
        return new SolveResult(true, placements, spent, "solved in " + placements.size() + " placement(s)");
    }

    private record ChainSearch(List<SearchState> chain, boolean hitLimit) {}

    private static int minHexDist(int q, int r, List<HexCoord> targets) {
        int best = Integer.MAX_VALUE;
        for (HexCoord t : targets) {
            int d = hexDistance(q, r, t.q(), t.r());
            if (d < best) {
                best = d;
            }
        }
        return best == Integer.MAX_VALUE ? 0 : best;
    }

    private static ChainSearch findShortestChain(
        Map<String, Cell> grid,
        Set<String> mainComp,
        Map<String, Integer> targetOwner,
        Map<String, Set<String>> graph,
        Map<String, Integer> budget,
        boolean minimizeSpendBias) {

        List<HexCoord> targetCoords = new ArrayList<>();
        for (String tk : targetOwner.keySet()) {
            Cell tc = grid.get(tk);
            if (tc != null) {
                targetCoords.add(new HexCoord(tc.q(), tc.r()));
            }
        }

        List<SearchState> allStates = new ArrayList<>();
        PriorityQueue<SearchState> pq = new PriorityQueue<>(
            Comparator.comparingInt(SearchState::fCost).thenComparingInt(SearchState::cost));
        Map<String, Integer> bestG = new HashMap<>();

        for (String key : mainComp) {
            Cell c = grid.get(key);
            if (c == null || !c.hasAspect()) {
                continue;
            }
            int h = Math.max(0, minHexDist(c.q(), c.r(), targetCoords) - 1) * 10;
            String vk = c.q() + ":" + c.r() + ":" + c.aspect();
            bestG.put(vk, 0);
            SearchState root = new SearchState(allStates.size(), c.q(), c.r(), c.aspect(), 0, h, -1, false);
            allStates.add(root);
            pq.add(root);
        }

        int expansions = 0;
        while (!pq.isEmpty() && expansions < MAX_QUEUE_EXPANSIONS) {
            SearchState cur = pq.poll();
            String visitKey = cur.q() + ":" + cur.r() + ":" + cur.aspect();
            if (cur.cost() > bestG.getOrDefault(visitKey, Integer.MAX_VALUE)) {
                continue;
            }
            expansions++;
            // 若当前状态（包括刚走过的中继格）已邻接目标锚点分量且要素合法相连，直接返回路径
            if (cur.parentId() >= 0) {
                for (int[] d : HEX_NEIGHBOURS) {
                    String nk = (cur.q() + d[0]) + ":" + (cur.r() + d[1]);
                    if (targetOwner.containsKey(nk)) {
                        Cell target = grid.get(nk);
                        if (target != null && target.hasAspect() && areConnected(graph, cur.aspect(), target.aspect())) {
                            return new ChainSearch(reconstruct(allStates, cur), false);
                        }
                    }
                }
            }

            for (int[] d : HEX_NEIGHBOURS) {
                int nq = cur.q() + d[0];
                int nr = cur.r() + d[1];
                String nk = nq + ":" + nr;
                Cell nextCell = grid.get(nk);
                if (nextCell == null || mainComp.contains(nk) || targetOwner.containsKey(nk)) {
                    continue;
                }
                if (inPath(allStates, cur, nq, nr)) {
                    continue;
                }
                int h = Math.max(0, minHexDist(nq, nr, targetCoords) - 1) * 10;
                if (nextCell.type() == 0) {
                    Set<String> neighbors = graph.get(cur.aspect());
                    if (neighbors == null || neighbors.isEmpty()) {
                        continue;
                    }
                    for (String nextAsp : neighbors) {
                        int avail = budget.getOrDefault(nextAsp, 0);
                        if (avail <= 0) {
                            continue;
                        }
                        int alreadyUsed = countAspectInPath(allStates, cur, nextAsp);
                        int left = avail - alreadyUsed;
                        if (left <= 0) {
                            continue;
                        }
                        int penalty = minimizeSpendBias
                            ? (left == 1 ? 40 : (left == 2 ? 16 : (left <= 4 ? 6 : 0)))
                            : (left == 1 ? 20 : (left == 2 ? 8 : (left <= 4 ? 3 : 0)));
                        int nextCost = cur.cost() + 10 + penalty;
                        String nvk = nq + ":" + nr + ":" + nextAsp;
                        if (nextCost >= bestG.getOrDefault(nvk, Integer.MAX_VALUE)) {
                            continue;
                        }
                        bestG.put(nvk, nextCost);
                        SearchState next = new SearchState(
                            allStates.size(), nq, nr, nextAsp, nextCost, nextCost + h, cur.id(), true);
                        allStates.add(next);
                        pq.add(next);
                    }
                } else if (nextCell.type() == 2 && nextCell.hasAspect() && areConnected(graph, cur.aspect(), nextCell.aspect())) {
                    int nextCost = cur.cost() + 1;
                    String nvk = nq + ":" + nr + ":" + nextCell.aspect();
                    if (nextCost >= bestG.getOrDefault(nvk, Integer.MAX_VALUE)) {
                        continue;
                    }
                    bestG.put(nvk, nextCost);
                    SearchState next = new SearchState(
                        allStates.size(), nq, nr, nextCell.aspect(), nextCost, nextCost + h, cur.id(), false);
                    allStates.add(next);
                    pq.add(next);
                }
            }
        }
        return new ChainSearch(null, expansions >= MAX_QUEUE_EXPANSIONS);
    }

    /**
     * 解耦回退求解：先在六角网格上 BFS 搜索若干条短空路径，再在 ~50 节点的要素图上求恰好 L 步、预算合法的要素链。
     */
    private static List<SearchState> findDecoupledChain(
        Map<String, Cell> grid,
        Set<String> mainComp,
        Map<String, Integer> targetOwner,
        Map<String, Set<String>> graph,
        Map<String, Integer> budget) {

        record GeoNode(int id, int q, int r, int parentId, int len, String startAspect) {}
        List<GeoNode> geoAll = new ArrayList<>();
        Deque<GeoNode> geoQueue = new ArrayDeque<>();
        Set<String> geoVisited = new HashSet<>();

        for (String mk : mainComp) {
            Cell mc = grid.get(mk);
            if (mc == null || !mc.hasAspect()) {
                continue;
            }
            GeoNode root = new GeoNode(geoAll.size(), mc.q(), mc.r(), -1, 0, mc.aspect());
            geoAll.add(root);
            geoQueue.add(root);
        }

        List<List<HexCoord>> candidatePaths = new ArrayList<>();
        List<String> candidateStarts = new ArrayList<>();
        List<String> candidateEnds = new ArrayList<>();
        int shortestLen = Integer.MAX_VALUE;

        while (!geoQueue.isEmpty() && candidatePaths.size() < MAX_DECOUPLED_PATHS) {
            GeoNode cur = geoQueue.poll();
            if (cur.len() > shortestLen + MAX_DECOUPLED_EXTRA_STEPS) {
                break;
            }
            for (int[] d : HEX_NEIGHBOURS) {
                int nq = cur.q() + d[0];
                int nr = cur.r() + d[1];
                String nk = nq + ":" + nr;
                if (targetOwner.containsKey(nk)) {
                    Cell tc = grid.get(nk);
                    if (tc != null && tc.hasAspect() && cur.len() >= 1) {
                        List<HexCoord> path = new ArrayList<>();
                        int cid = cur.id();
                        while (cid >= 0) {
                            GeoNode g = geoAll.get(cid);
                            if (g.parentId() >= 0) {
                                path.add(new HexCoord(g.q(), g.r()));
                            }
                            cid = g.parentId();
                        }
                        Collections.reverse(path);
                        if (path.size() <= shortestLen) {
                            shortestLen = path.size();
                        }
                        candidatePaths.add(path);
                        candidateStarts.add(cur.startAspect());
                        candidateEnds.add(tc.aspect());
                        if (candidatePaths.size() >= MAX_DECOUPLED_PATHS) {
                            break;
                        }
                    }
                    continue;
                }
                Cell nextCell = grid.get(nk);
                if (nextCell == null || nextCell.type() != 0 || mainComp.contains(nk)) {
                    continue;
                }
                String gvk = nq + ":" + nr + ":" + (cur.len() + 1) + ":" + cur.startAspect();
                if (!geoVisited.add(gvk)) {
                    continue;
                }
                // 防环：不重复踩入本路径已访问格子
                boolean dup = false;
                int pid = cur.id();
                while (pid >= 0) {
                    GeoNode p = geoAll.get(pid);
                    if (p.q() == nq && p.r() == nr) {
                        dup = true;
                        break;
                    }
                    pid = p.parentId();
                }
                if (dup) {
                    continue;
                }
                GeoNode next = new GeoNode(geoAll.size(), nq, nr, cur.id(), cur.len() + 1, cur.startAspect());
                geoAll.add(next);
                geoQueue.add(next);
            }
        }

        for (int i = 0; i < candidatePaths.size(); i++) {
            List<HexCoord> path = candidatePaths.get(i);
            String startAsp = candidateStarts.get(i);
            String endAsp = candidateEnds.get(i);
            List<String> aspects = findAspectChainOfLength(graph, budget, startAsp, endAsp, path.size());
            if (aspects != null && aspects.size() == path.size()) {
                List<SearchState> result = new ArrayList<>(path.size());
                int prevId = -1;
                for (int s = 0; s < path.size(); s++) {
                    HexCoord hc = path.get(s);
                    SearchState st = new SearchState(s, hc.q(), hc.r(), aspects.get(s), (s + 1) * 10, (s + 1) * 10, prevId, true);
                    result.add(st);
                    prevId = s;
                }
                return result;
            }
        }
        return null;
    }

    private static List<String> findAspectChainOfLength(
        Map<String, Set<String>> graph,
        Map<String, Integer> budget,
        String startAspect,
        String endAspect,
        int length) {

        record AspNode(int id, int step, String aspect, int parentId) {}
        List<AspNode> all = new ArrayList<>();
        Deque<AspNode> queue = new ArrayDeque<>();
        Set<String> seen = new HashSet<>();

        AspNode root = new AspNode(0, 0, startAspect, -1);
        all.add(root);
        queue.add(root);
        int expanded = 0;
        while (!queue.isEmpty() && expanded++ < 15_000) {
            AspNode cur = queue.poll();
            if (cur.step() == length) {
                if (areConnected(graph, cur.aspect(), endAspect)) {
                    List<String> chain = new ArrayList<>(length);
                    int cid = cur.id();
                    while (cid >= 0) {
                        AspNode n = all.get(cid);
                        if (n.parentId() >= 0) {
                            chain.add(n.aspect());
                        }
                        cid = n.parentId();
                    }
                    Collections.reverse(chain);
                    return chain;
                }
                continue;
            }
            Set<String> nbs = graph.get(cur.aspect());
            if (nbs == null || nbs.isEmpty()) {
                continue;
            }
            for (String nb : nbs) {
                int avail = budget.getOrDefault(nb, 0);
                if (avail <= 0) {
                    continue;
                }
                int used = 0;
                int cid = cur.id();
                while (cid >= 0) {
                    AspNode n = all.get(cid);
                    if (n.parentId() >= 0 && nb.equals(n.aspect())) {
                        used++;
                    }
                    cid = n.parentId();
                }
                if (used >= avail) {
                    continue;
                }
                String key = (cur.step() + 1) + ":" + nb;
                if (avail >= length && !seen.add(key)) {
                    continue;
                }
                AspNode next = new AspNode(all.size(), cur.step() + 1, nb, cur.id());
                all.add(next);
                queue.add(next);
            }
        }
        return null;
    }

    private static List<SearchState> reconstruct(List<SearchState> allStates, SearchState end) {
        List<SearchState> path = new ArrayList<>();
        int curId = end.id();
        while (curId >= 0) {
            SearchState s = allStates.get(curId);
            if (s.parentId() >= 0) {
                path.add(s);
            }
            curId = s.parentId();
        }
        Collections.reverse(path);
        return path;
    }

    private static boolean inPath(List<SearchState> allStates, SearchState tail, int q, int r) {
        int curId = tail.id();
        while (curId >= 0) {
            SearchState s = allStates.get(curId);
            if (s.q() == q && s.r() == r) {
                return true;
            }
            curId = s.parentId();
        }
        return false;
    }

    private static int countAspectInPath(List<SearchState> allStates, SearchState tail, String aspect) {
        int count = 0;
        int curId = tail.id();
        while (curId >= 0) {
            SearchState s = allStates.get(curId);
            if (s.placeable() && aspect.equals(s.aspect())) {
                count++;
            }
            curId = s.parentId();
        }
        return count;
    }

    private static List<Set<String>> findAnchorComponents(
        Map<String, Cell> grid, List<HexCoord> anchors, Map<String, Set<String>> graph) {
        List<Set<String>> comps = new ArrayList<>();
        Set<String> visited = new HashSet<>();
        for (HexCoord anchor : anchors) {
            String ak = anchor.key();
            if (visited.contains(ak)) {
                continue;
            }
            Set<String> comp = new LinkedHashSet<>();
            comp.add(ak);
            expandComponent(grid, comp, graph);
            visited.addAll(comp);
            comps.add(comp);
        }
        return comps;
    }

    private static void expandComponent(Map<String, Cell> grid, Set<String> comp, Map<String, Set<String>> graph) {
        Deque<String> queue = new ArrayDeque<>(comp);
        while (!queue.isEmpty()) {
            String key = queue.poll();
            Cell c = grid.get(key);
            if (c == null || c.type() < 1 || !c.hasAspect()) {
                continue;
            }
            for (int[] d : HEX_NEIGHBOURS) {
                String nk = (c.q() + d[0]) + ":" + (c.r() + d[1]);
                if (comp.contains(nk)) {
                    continue;
                }
                Cell nc = grid.get(nk);
                if (nc != null && nc.type() >= 1 && nc.hasAspect() && areConnected(graph, c.aspect(), nc.aspect())) {
                    comp.add(nk);
                    queue.add(nk);
                }
            }
        }
    }

    private static boolean allAnchorsConnected(
        Map<String, Cell> grid, List<HexCoord> anchors, Map<String, Set<String>> graph) {
        if (anchors.size() <= 1) {
            return true;
        }
        Set<String> reached = new LinkedHashSet<>();
        reached.add(anchors.get(0).key());
        expandComponent(grid, reached, graph);
        for (HexCoord a : anchors) {
            if (!reached.contains(a.key())) {
                return false;
            }
        }
        return true;
    }

    private static int nearestPairAnchorComp(List<Set<String>> comps, Map<String, Cell> grid) {
        int bestIdx = 0;
        int bestDist = Integer.MAX_VALUE;
        for (int i = 0; i < comps.size(); i++) {
            for (int j = i + 1; j < comps.size(); j++) {
                for (String ka : comps.get(i)) {
                    Cell a = grid.get(ka);
                    if (a == null) {
                        continue;
                    }
                    for (String kb : comps.get(j)) {
                        Cell b = grid.get(kb);
                        if (b == null) {
                            continue;
                        }
                        int d = hexDistance(a.q(), a.r(), b.q(), b.r());
                        if (d < bestDist) {
                            bestDist = d;
                            bestIdx = i;
                        }
                    }
                }
            }
        }
        return bestIdx;
    }

    static int hexDistance(int q1, int r1, int q2, int r2) {
        return (Math.abs(q1 - q2) + Math.abs(r1 - r2) + Math.abs((q1 + r1) - (q2 + r2))) / 2;
    }

    private static Map<String, Set<String>> normalizeGraph(Map<String, Set<String>> raw) {
        Map<String, Set<String>> out = new LinkedHashMap<>();
        if (raw == null) {
            return out;
        }
        for (Map.Entry<String, Set<String>> e : raw.entrySet()) {
            if (e.getKey() == null || e.getKey().isBlank()) {
                continue;
            }
            String k = e.getKey().trim().toLowerCase();
            Set<String> set = out.computeIfAbsent(k, ignored -> new LinkedHashSet<>());
            if (e.getValue() != null) {
                for (String nb : e.getValue()) {
                    if (nb != null && !nb.isBlank()) {
                        String n = nb.trim().toLowerCase();
                        set.add(n);
                        out.computeIfAbsent(n, ignored -> new LinkedHashSet<>()).add(k);
                    }
                }
            }
        }
        return out;
    }

    private static boolean areConnected(Map<String, Set<String>> graph, String a, String b) {
        if (a == null || b == null) {
            return false;
        }
        Set<String> n = graph.get(a);
        return n != null && n.contains(b);
    }

    private static String summarizeScarceAspects(Map<String, Integer> budget, Map<String, Set<String>> graph) {
        if (budget.isEmpty()) {
            return "0 available aspect points";
        }
        List<String> zeros = new ArrayList<>();
        for (String k : graph.keySet()) {
            if (budget.getOrDefault(k, 0) <= 0) {
                zeros.add(k);
            }
            if (zeros.size() >= 6) {
                break;
            }
        }
        return zeros.isEmpty()
            ? "available aspect types=" + budget.size()
            : "empty aspects include " + zeros;
    }

    /**
     * 按 TC4 / Salis-Arcana 对称规则评估注魔祭坛稳定度与有效不稳定性。
     *
     * <p>规则：以矩阵正下方为中心 {@code (centerX, centerZ)}，对称点为 {@code (2*centerX - x, y, 2*centerZ - z)}：
     * <ul>
     *   <li>未配对外围基座：{@code +2} 对称度（增加不稳定）；</li>
     *   <li>未配对有物品基座：{@code +1} 对称度；</li>
     *   <li>稳定物：每存在一个稳定物计数 {@code +1}，其对称点若也有稳定物则计数 {@code -2}；最终 {@code stabilizerDelta / 10} 整除加入 {@code symmetry}。</li>
     * </ul>
     */
    static InfusionStabilityEstimate evaluateInfusionStability(
        int centerX,
        int centerY,
        int centerZ,
        Set<String> pedestalCoords,
        Set<String> filledPedestalCoords,
        Set<String> stabilizerCoords,
        int recipeInstability) {

        int symmetry = 0;
        int unmatchedPedestals = 0;
        int unmatchedPedestalItems = 0;
        int stabilizerPairs = 0;
        int unmatchedStabilizers = 0;
        int stabilizerDelta = 0;
        Set<String> asymmetric = new TreeSet<>();

        Set<String> peds = pedestalCoords == null ? Set.of() : pedestalCoords;
        Set<String> filled = filledPedestalCoords == null ? Set.of() : filledPedestalCoords;
        Set<String> stabs = stabilizerCoords == null ? Set.of() : stabilizerCoords;

        for (String key : peds) {
            int[] xyz = parseCoord(key);
            if (xyz == null) {
                continue;
            }
            String mirror = coordKey(2 * centerX - xyz[0], xyz[1], 2 * centerZ - xyz[2]);
            if (!peds.contains(mirror)) {
                symmetry += 2;
                unmatchedPedestals++;
                asymmetric.add(key);
            }
            if (filled.contains(key) && !filled.contains(mirror)) {
                symmetry += 1;
                unmatchedPedestalItems++;
                asymmetric.add(key);
            }
        }

        int pairedCounter = 0;
        for (String key : stabs) {
            int[] xyz = parseCoord(key);
            if (xyz == null) {
                continue;
            }
            String mirror = coordKey(2 * centerX - xyz[0], xyz[1], 2 * centerZ - xyz[2]);
            stabilizerDelta += 1;
            if (stabs.contains(mirror) && !mirror.equals(key)) {
                stabilizerDelta -= 2;
                pairedCounter++;
            } else {
                unmatchedStabilizers++;
                asymmetric.add(key);
            }
        }
        stabilizerPairs = pairedCounter / 2;
        symmetry += stabilizerDelta / 10;

        int effectiveInstability = Math.max(0, recipeInstability + symmetry);
        return new InfusionStabilityEstimate(
            symmetry,
            stabilizerPairs,
            unmatchedStabilizers,
            unmatchedPedestals,
            unmatchedPedestalItems,
            effectiveInstability,
            new ArrayList<>(asymmetric));
    }

    private static int[] parseCoord(String key) {
        if (key == null) {
            return null;
        }
        String[] parts = key.split(",");
        if (parts.length != 3) {
            return null;
        }
        try {
            return new int[] {
                Integer.parseInt(parts[0].trim()),
                Integer.parseInt(parts[1].trim()),
                Integer.parseInt(parts[2].trim())
            };
        } catch (NumberFormatException ignored) {
            return null;
        }
    }
}
