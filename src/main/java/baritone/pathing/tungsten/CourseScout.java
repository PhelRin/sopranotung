/*
 * This file is part of Baritone.
 *
 * Baritone is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Baritone is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with Baritone.  If not, see <https://www.gnu.org/licenses/>.
 */

package baritone.pathing.tungsten;

import baritone.api.pathing.goals.Goal;
import baritone.api.pathing.movement.ActionCosts;
import baritone.api.utils.BetterBlockPos;
import baritone.pathing.movement.CalculationContext;
import baritone.pathing.movement.MovementHelper;
import baritone.pathing.movement.Moves;
import baritone.pathing.sim.PlayerSim;
import baritone.utils.pathing.MutableMoveResult;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.BooleanSupplier;

/**
 * The way through a parkour course nobody has shown us: from where the bot stands to the goal, the whole of it, before it
 * takes a step.
 *
 * <p>A* works out every jump it might take from a block before it goes on to the next one, which on a course is hundreds of
 * jumps it won't want, seconds each for the hard ones; it runs out of time a few blocks out and hands back whatever got
 * nearest the goal in a straight line. Courses wind, so that's usually a dead end. This goes the other way about it: every
 * jump whose shape says it could be one is taken to work, at a price, the cheapest whole way to the goal is found on that
 * promise, and only the jumps on it are worked out. One that doesn't work is dropped (or, not found by a quick look, made
 * dear), and the way is found again. The jumps nobody needs are never worked out at all.
 */
public final class CourseScout {

    // how sure we are of a step
    private static final int GUESS = 0, NOT_BY_RULE = 1, NOT_AT_A_GLANCE = 2, HARD = 3, SURE = 4, NO = 5;
    // what not being sure yet costs, in ticks: tried once by the rule and it said no, then by a quick search and nothing,
    // then by the full one for a while
    private static final double[] DOUBT = {6, 120, 500, 1500, 0, 0};
    // a step by way of slime is only ever taken when there's nothing plainer
    private static final double BOUNCE_DOUBT = 60;
    static final int JUMP = 1, BOUNCE = 2, LEAP = 3, MOVE = 0;
    // a jump that doesn't go from standing on a block may go carrying the speed of the one onto it: how many of the ways onto
    // it are tried, how far off straight on they may come from, how far the two may be together, and what it costs to try
    private static final int LEAP_FROM = 10;
    private static final double LEAP_COS = 0.4, LEAP_DOUBT = 90;
    // from the slime on: how far across a landing can be
    static final double OFF_SLIME = 9.5;
    static final int SLIME_AROUND = 10;

    /** One step of the way. plan is the searched flight, if it took a search. */
    public record Step(BetterBlockPos from, BetterBlockPos to, int kind, double cost, TungstenJumps.Jump jump) {
        public TungstenSearch.Plan plan() {
            return jump == null ? null : jump.plan();
        }
    }

    /** What came of it. steps null: no way found (exhausted: there is none, with the jumps we know). */
    public record Result(List<Step> steps, boolean exhausted, int nodes, int rule, int quick, int deep, long ms, boolean relaxed) {}

    private static final class Node {
        final int x, y, z;
        List<Edge> out;
        final List<Edge> in = new ArrayList<>(); // (the ways onto it, of the kind that comes in at speed)
        double g;
        Edge by;
        int run; // the pass g is from
        boolean closed;
        Node(int x, int y, int z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }

        BetterBlockPos pos() {
            return new BetterBlockPos(x, y, z);
        }
    }

    private static final class Edge {
        final Node from, to;
        final int kind;
        double cost;
        int stage;
        double[] slime;
        TungstenJumps.Jump jump;
        double doubt;
        boolean rehearsed;
        // ticks played out the last time it was looked into (for the log)
        volatile long worked;
        // what it costs for having been missed in the game before (RouteMemory)
        double missed;
        // how many like it have been looked into and found nothing: from about there to about here
        final int[] like;

        Edge(Node from, Node to, int kind, double cost, int stage, int[] like) {
            this.from = from;
            this.to = to;
            this.kind = kind;
            this.cost = cost;
            this.stage = stage;
            this.like = like;
            int never = baritone.behavior.RouteMemory.neverLanded(from.x, from.y, from.z, to.x, to.y, to.z);
            this.missed = never > 0 ? NEVER[Math.min(never, NEVER.length) - 1]
                    : Math.min(MISSED_MOST, MISSED * baritone.behavior.RouteMemory.penalty(from.x, from.y, from.z, to.x, to.y, to.z));
        }

        double price() {
            return cost + missed + (stage == SURE ? 0 : DOUBT[stage] + doubt + (stage == GUESS ? 0 : MISS_LIKE * Math.min(like[0], MISS_MOST)));
        }
    }

    private final CalculationContext context;
    private final Goal goal;
    private final BetterBlockPos start;
    private final BooleanSupplier cancelled;
    private final int threads;
    private final SafeCollision world;
    private final Map<Long, Node> nodes = new HashMap<>();
    private final it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap standable = new it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap();
    private final Moves[] moves;
    private int pass, rule, quick, deep;
    // nothing gets there that keeps off all of what has put us back: some of that must be wrong then (a put back doesn't say
    // what for). through it if need be, as little as there's a way with
    private boolean relaxed;
    private static final double BAD = 1500;
    // what's course and what's scenery, by the look of it
    private final SceneryLook look;
    static final boolean LOG = System.getenv("SOPRANO_SCOUT_LOG") != null;

    // what came of looking into a jump, for the next time through the same course: after a fall, or with more ruled out. the
    // searches are most of the time it takes, and the blocks haven't changed (gen, see ChunkGens)
    private record Key(BetterBlockPos from, BetterBlockPos to, int kind, double slimeX, double slimeZ) {}

    private record Looked(int stage, TungstenJumps.Jump jump, long gen) {}

    private static final Map<Key, Looked> LOOKED = new java.util.concurrent.ConcurrentHashMap<>();

    private static Key key(Edge e) {
        return new Key(e.from.pos(), e.to.pos(), e.kind, e.slime == null ? 0 : e.slime[0], e.slime == null ? 0 : e.slime[1]);
    }

    private static long gen(Edge e) {
        return baritone.utils.ChunkGens.of(Math.min(e.from.x, e.to.x) - 4, Math.min(e.from.z, e.to.z) - 4, Math.max(e.from.x, e.to.x) + 4, Math.max(e.from.z, e.to.z) + 4);
    }

    // the bot stood at the start of this jump and couldn't get it to go as it was worked out: looked into deeper the first time
    // (another way to do it), and not taken after that
    public static void refused(BetterBlockPos from, BetterBlockPos to) {
        TungstenJumps.unscout(from, to);
        LOOKED.replaceAll((k, l) -> !k.from().equals(from) || !k.to().equals(to) || l.stage() != SURE ? l
                : new Looked(k.kind() == JUMP && REFUSED.add(k) ? NOT_AT_A_GLANCE : NO, null, l.gen()));
    }

    private static final java.util.Set<Key> REFUSED = java.util.concurrent.ConcurrentHashMap.newKeySet();

    // the last goes at a goal that came to nothing: not tried over and over from the same spot, standing there
    private record Tried(Goal goal, BetterBlockPos from, int floors, int times) {}

    private static volatile Tried failed;
    private static final int TRIES = 2;
    // the longest it may take, and how near a goal has to be to be sure all of the way there is loaded
    static final long SCOUT_MS = 120_000;
    static final int SCOUT_RANGE = 256;

    /** Whether the way to goal is one to scout: an exact spot, not far, no digging to it, and nothing says it's no use. */
    public static boolean wanted(CalculationContext context, BetterBlockPos from, Goal goal) {
        if (!baritone.Baritone.settings().scoutCourses.value || !context.allowTungstenJumps || context.allowBreak
                || !(goal instanceof baritone.api.pathing.goals.GoalBlock b)) {
            return false;
        }
        if (Math.abs(b.x - from.x) > SCOUT_RANGE || Math.abs(b.z - from.z) > SCOUT_RANGE || !context.isLoaded(b.x, b.z)) {
            return false;
        }
        if (MovementHelper.fullyPassable(context, from.x, from.y - 1, from.z) && !MovementHelper.isClimbable(context.get(from).getBlock())
                && !TungstenJumps.waterCell(context, from.x, from.y, from.z) && !TungstenJumps.rimNode(context, from.x, from.y, from.z)) {
            return false; // (in the air: about to be somewhere else)
        }
        Tried t = failed;
        return t == null || !t.goal().equals(goal) || !t.from().equals(from) || t.floors() != baritone.behavior.FallFloor.generation() || t.times() < TRIES;
    }

    private static volatile int working;

    /** Whether a way is being worked out right now: stood still for a reason. */
    public static boolean working() {
        return working > 0;
    }

    /** The way through to goal, worked out here and now (a search's own thread), its jumps kept for the bot to do. */
    public static Result scout(CalculationContext context, BetterBlockPos from, Goal goal, BooleanSupplier cancelled) {
        // (by what the blocks are and what has put us back, not by what we've stood on so far: nobody has shown us the way)
        java.util.Set<net.minecraft.world.level.block.Block> floors = context.trailFloors;
        baritone.behavior.RouteMemory.Guide guide = context.routeGuide;
        context.trailFloors = null;
        context.routeGuide = null;
        int threads = Math.max(2, Math.min(6, Runtime.getRuntime().availableProcessors() - 2));
        baritone.api.utils.Helper.HELPER.logDirect("Working out the whole way through first...");
        synchronized (CourseScout.class) {
            working++;
        }
        NeoSearches.dropQueued();
        try {
            Result r = new CourseScout(context, from, goal, threads, cancelled).search(SCOUT_MS);
            String took = String.format(java.util.Locale.ROOT, "%.1f s", r.ms() / 1000.0);
            if (r.relaxed()) {
                System.out.println("[scout] nothing keeps off all that has put us back: through some of it");
            }
            if (r.steps() != null) {
                List<TungstenJumps.Jump> jumps = new ArrayList<>();
                StringBuilder way = new StringBuilder("[scout] ").append(from).append(" in ").append(took).append(':');
                for (Step s : r.steps()) {
                    if (s.jump() != null) {
                        jumps.add(s.jump());
                    }
                    way.append(s.kind() == MOVE ? " " : s.kind() == JUMP ? " jump " : s.kind() == BOUNCE ? " bounce " : " leap ").append(s.to().x).append(',').append(s.to().y).append(',').append(s.to().z);
                }
                System.out.println(way);
                TungstenJumps.scouted(jumps);
                failed = null;
                baritone.api.utils.Helper.HELPER.logDirect("Found a way: " + jumps.size() + " jumps (" + took + ")");
            } else if (!cancelled.getAsBoolean()) {
                Tried t = failed;
                int gen = baritone.behavior.FallFloor.generation();
                failed = new Tried(goal, from, gen, t != null && t.goal().equals(goal) && t.from().equals(from) && t.floors() == gen ? t.times() + (r.exhausted() ? TRIES : 1) : r.exhausted() ? TRIES : 1);
                baritone.api.utils.Helper.HELPER.logDirect((r.exhausted() ? "No way through that I know how to jump" : "No way through found yet") + " (" + took + "), going as far as I can");
            }
            return r;
        } finally {
            synchronized (CourseScout.class) {
                working--;
            }
            context.trailFloors = floors;
            context.routeGuide = guide;
        }
    }

    public CourseScout(CalculationContext context, BetterBlockPos start, Goal goal, int threads, BooleanSupplier cancelled) {
        this.context = context;
        this.goal = goal;
        this.start = start;
        this.look = new SceneryLook(context, start, goal);
        this.threads = threads;
        this.cancelled = cancelled;
        this.world = new SafeCollision(context.bsi);
        List<Moves> grid = new ArrayList<>();
        for (Moves m : Moves.live(context)) {
            if (!m.tungsten) {
                grid.add(m);
            }
        }
        this.moves = grid.toArray(new Moves[0]);
    }

    public Result search(long ms) {
        long t0 = System.currentTimeMillis();
        ExecutorService pool = Executors.newFixedThreadPool(threads, r -> {
            Thread t = new Thread(r, "Soprano course scout");
            t.setDaemon(true);
            t.setPriority(Thread.MIN_PRIORITY);
            return t;
        });
        boolean exhausted = false;
        List<Step> steps = null;
        context.claimSearchCaches();
        context.notGround = (x, y, z) -> look.notGround(x, y, z) || baritone.behavior.FallFloor.deadly(context.get(x, y - 1, z).getBlock(), x, y, z);
        try {
            while (System.currentTimeMillis() - t0 < ms && !cancelled.getAsBoolean()) {
                List<Edge> way = way();
                if (way == null) {
                    if (cancelled.getAsBoolean()) {
                        break;
                    }
                    if (!relaxed) {
                        relaxed = true;
                        nodes.clear();
                        standable.clear();
                        continue;
                    }
                    exhausted = true;
                    break;
                }
                if (work(way, pool, t0 + ms)) {
                    steps = new ArrayList<>();
                    for (Edge e : way) {
                        steps.add(new Step(e.from.pos(), e.to.pos(), e.kind, e.cost, e.jump));
                    }
                    break;
                }
            }
        } finally {
            context.notGround = null;
            context.releaseSearchCaches();
            pool.shutdownNow();
        }
        return new Result(steps, exhausted, nodes.size(), rule, quick, deep, System.currentTimeMillis() - t0, relaxed);
    }

    // a jump that doesn't go says something about the ones beside it: from the next block along, to the one next to it, it
    // mostly doesn't either. (a roof of thirty blocks over a path of ten is three hundred leaps down that all miss, and each
    // looked cheaper than the way in through the tunnel)
    private final Map<Long, int[]> likes = new HashMap<>();
    private static final double MISS_LIKE = 40;
    private static final int MISS_MOST = 30;
    // a miss on a course is all the way back again: more than what it's worth to A* (RouteMemory.penalty)
    // (but never as bad as stepping on what puts us back: a jump that only goes one time in three is still the way)
    private static final double MISSED = 4, MISSED_MOST = 900;
    // missed once, twice, three times and never landed yet: worked out the same way it goes the same way, and by then what it
    // costs is more than anything that only looks wrong (River: the same jump off the same slime for five minutes)
    private static final double[] NEVER = {400, 1500, 4000};

    private Edge edge(Node from, Node to, int kind, double cost, int stage) {
        long k = BlockPos.asLong(from.x >> 2, from.y >> 2, from.z >> 2) * 31 + BlockPos.asLong(to.x >> 2, to.y >> 2, to.z >> 2);
        Edge e = new Edge(from, to, kind, cost, stage, likes.computeIfAbsent(k, q -> new int[1]));
        // (and one the executor has just given up on, on the ground: nothing fell, and the same step again won't go either)
        e.missed += context.failedMoves.penalty(from.x, from.y, from.z, to.x, to.y, to.z);
        return e;
    }

    private Node node(int x, int y, int z) {
        return nodes.computeIfAbsent(BlockPos.asLong(x, y, z), k -> new Node(x, y, z));
    }

    private record Open(Node node, double g, double f) {}

    // the cheapest way to the goal, on what's known and guessed now
    private List<Edge> way() {
        pass++;
        PriorityQueue<Open> open = new PriorityQueue<>((a, b) -> Double.compare(a.f, b.f));
        Node s = node(start.x, start.y, start.z);
        s.g = 0;
        s.by = null;
        s.run = pass;
        s.closed = false;
        open.add(new Open(s, 0, 0));
        int n = 0;
        while (!open.isEmpty()) {
            Open o = open.poll();
            Node at = o.node;
            if (at.closed || o.g > at.g) {
                continue;
            }
            at.closed = true;
            if ((++n & 63) == 0 && cancelled.getAsBoolean()) {
                return null;
            }
            if (goal.isInGoal(at.x, at.y, at.z)) {
                List<Edge> way = new ArrayList<>();
                for (Edge e = at.by; e != null; e = e.from.by) {
                    way.add(0, e);
                }
                return way;
            }
            if (at.out == null) {
                at.out = expand(at);
            }
            for (Edge e : at.out) {
                if (e.stage == NO) {
                    continue;
                }
                double g = at.g + e.price();
                Node to = e.to;
                if (to.run != pass) {
                    to.run = pass;
                    to.closed = false;
                    to.g = Double.MAX_VALUE;
                }
                if (g < to.g && !to.closed) {
                    to.g = g;
                    to.by = e;
                    open.add(new Open(to, g, g + ahead(to)));
                }
            }
        }
        return null;
    }

    private double ahead(Node n) {
        return goal instanceof baritone.api.pathing.goals.GoalBlock b ? Math.hypot(b.x - n.x, b.z - n.z) * 3.0 : 0;
    }

    private boolean bad(int x, int y, int z) {
        return !relaxed && putsBack(x, y, z);
    }

    // extra, for where a step ends
    private double ground(Node from, int x, int y, int z) {
        double more = relaxed && putsBack(x, y, z) ? BAD : 0;
        return more + look.price(from.x, from.y, from.z, x, y, z);
    }

    private boolean putsBack(int x, int y, int z) {
        return y < context.avoidBelowY && y < start.y && !goal.isInGoal(x, y, z)
                || baritone.behavior.FallFloor.deadly(context.get(x, y - 1, z).getBlock(), x, y, z)
                || baritone.api.utils.IPlayerContext.smallFloor(context.get(x, y, z).getBlock());
    }

    private boolean stand(int x, int y, int z) {
        long k = BlockPos.asLong(x, y, z);
        byte b = standable.getOrDefault(k, (byte) -1);
        if (b < 0) {
            b = (byte) (context.isLoaded(x, z) && TungstenJumps.destOk(context, x, y, z) && !bad(x, y, z) ? 1 : 0);
            standable.put(k, b);
        }
        return b == 1;
    }

    // every step there might be from n: what the grid moves do (sure), and every jump of a shape that could work
    private List<Edge> expand(Node n) {
        List<Edge> out = new ArrayList<>();
        int x = n.x, y = n.y, z = n.z;
        boolean water = TungstenJumps.waterCell(context, x, y, z);
        boolean offGrid = TungstenJumps.rimNode(context, x, y, z) || water && !MovementHelper.canWalkOn(context, x, y - 1, z);
        boolean slime = TungstenJumps.bouncy(context.get(x, y - 1, z));
        java.util.Set<Node> sure = new java.util.HashSet<>();
        if (!offGrid) {
            MutableMoveResult res = new MutableMoveResult();
            for (Moves m : moves) {
                int nx = x + m.xOffset, nz = z + m.zOffset;
                if (!context.isLoaded(nx, nz) || y + m.yOffset > context.maxY || y + m.yOffset < context.minY) {
                    continue;
                }
                res.reset();
                m.apply(context, x, y, z, res);
                if (res.cost >= ActionCosts.COST_INF || bad(res.x, res.y, res.z)) {
                    continue;
                }
                Node to = node(res.x, res.y, res.z);
                Edge e = edge(n, to, MOVE, res.cost, SURE);
                double missed = e.missed;
                e.missed += ground(n, res.x, res.y, res.z);
                out.add(e);
                if (res.x != x && res.z != z && context.get(x, y - 1, z).getBlock().getFriction() > 0.6F) {
                    e.missed += TURN_ON_ICE; // (it goes on the way it was going: off the side, at the end of a strip of it)
                }
                if (Math.max(Math.abs(res.x - x), Math.abs(res.z - z)) >= 2) {
                    // a hop: the grid goes by how far it is, and flies it by feel. one worked out with the sim if there's one,
                    // and the grid's own if not (Endurance's 1543 96 1155 to 1543 97 1153, off a single block just stepped up
                    // onto, was missed the first time in every run)
                    e.missed += slime ? OFF_SLIME_HOP : BY_FEEL;
                    Edge j = edge(n, to, JUMP, res.cost, GUESS);
                    j.missed = missed / 2 + ground(n, res.x, res.y, res.z);
                    out.add(j);
                }
                to.in.add(e);
                sure.add(to);
            }
        }
        if (!TungstenJumps.takeoff(context, x, y, z)) {
            return out;
        }
        int up = water ? TungstenJumps.WATER_TOP : TungstenJumps.MAX_UP + 1;
        int down = Math.min(TungstenJumps.maxDown(context), context.maxFallHeightNoWater);
        for (int dy = up; dy >= -down; dy--) {
            for (int dx = -TungstenJumps.RANGE; dx <= TungstenJumps.RANGE; dx++) {
                for (int dz = -TungstenJumps.RANGE; dz <= TungstenJumps.RANGE; dz++) {
                    if (dx == 0 && dz == 0 || !TungstenJumps.plainCandidate(context, x, y, z, dx, dy, dz, false)
                            && !TungstenJumps.samePillar(context, x, y, z, dx, dy, dz) || bad(x + dx, y + dy, z + dz)) {
                        continue;
                    }
                    Node to = node(x + dx, y + dy, z + dz);
                    if (sure.contains(to)) {
                        continue;
                    }
                    double dist = Math.sqrt(dx * dx + dz * dz), reach = TungstenJumps.reach(context, dy);
                    Edge e = edge(n, to, JUMP, 8 + dist * ActionCosts.SPRINT_ONE_BLOCK_COST, GUESS);
                    e.doubt = 40 * Math.max(0, dist / reach - 0.7);
                    e.missed += ground(n, x + dx, y + dy, z + dz);
                    out.add(e);
                    to.in.add(e);
                }
            }
        }
        twoUp(n, out);
        roundAndUp(n, out);
        squeezes(n, out);
        bounces(n, out);
        recorded(n, out);
        return out;
    }

    // the block one up on the far side of a pillar that's right in the way: round it, there's no going over. (straight across it's
    // a neo and has to be on the level, and the rule for the rest wants a hole to leave over. Dam's last wool but three)
    private void roundAndUp(Node n, List<Edge> out) {
        for (int d = 0; d < 4; d++) {
            int ox = d == 0 ? 1 : d == 1 ? -1 : 0, oz = d == 2 ? 1 : d == 3 ? -1 : 0;
            int x = n.x + 2 * ox, y = n.y + 1, z = n.z + 2 * oz;
            if (MovementHelper.fullyPassable(context, n.x + ox, n.y + 1, n.z + oz) || !stand(x, y, z) || TungstenJumps.rimNode(context, x, y, z)
                    || !MovementHelper.fullyPassable(context, n.x + ox + oz, n.y + 1, n.z + oz + ox) && !MovementHelper.fullyPassable(context, n.x + ox - oz, n.y + 1, n.z + oz - ox)) {
                continue;
            }
            Edge e = edge(n, node(x, y, z), JUMP, 8 + 4 * ActionCosts.SPRINT_ONE_BLOCK_COST, NOT_BY_RULE);
            e.doubt = ROUND_DOUBT;
            e.missed += ground(n, x, y, z);
            out.add(e);
            e.to.in.add(e);
        }
    }

    private static final double ROUND_DOUBT = 200;

    // two up, which no jump is, by way of something to stand on that isn't a place of its own: the top of a ladder with a
    // fence post on it (Ledges). where there's a post or a ladder right by it, and dear: a long look, and mostly no
    private void twoUp(Node n, List<Edge> out) {
        for (int dx = -TWO_UP_FAR; dx <= TWO_UP_FAR; dx++) {
            for (int dz = -TWO_UP_FAR; dz <= TWO_UP_FAR; dz++) {
                int x = n.x + dx, y = n.y + 2, z = n.z + dz;
                if (dx * dx + dz * dz > TWO_UP_FAR * TWO_UP_FAR || !stand(x, y, z) || TungstenJumps.rimNode(context, x, y, z) || !(foothold(n, x, y, z) || upALadder(n, dx, dz))) {
                    continue;
                }
                Edge e = edge(n, node(x, y, z), JUMP, 8 + Math.hypot(dx, dz) * ActionCosts.SPRINT_ONE_BLOCK_COST, NOT_BY_RULE);
                e.doubt = TWO_UP_DOUBT;
                e.missed += ground(n, x, y, z);
                out.add(e);
                e.to.in.add(e);
            }
        }
    }

    // a ladder or a vine that starts over our head, and the block it goes up to next door: a hop up into it (no grid move takes a
    // ladder that hasn't a rung to start from)
    private boolean upALadder(Node n, int dx, int dz) {
        return Math.abs(dx) + Math.abs(dz) == 1 && !MovementHelper.isClimbable(context.get(n.x, n.y, n.z).getBlock())
                && MovementHelper.isClimbable(context.get(n.x, n.y + 1, n.z).getBlock());
    }

    private static final int TWO_UP_FAR = 6;
    private static final double TWO_UP_DOUBT = 400;

    // beside x y z and a step or so under it, on n's side: a fence post or the like with a ladder under it
    private boolean foothold(Node n, int x, int y, int z) {
        for (int ox = -1; ox <= 1; ox++) {
            for (int oz = -1; oz <= 1; oz++) {
                if ((ox != 0 || oz != 0) && Math.hypot(x + ox - n.x, z + oz - n.z) <= Math.hypot(x - n.x, z - n.z) + 0.01
                        && TungstenJumps.post(context, x + ox, y - 2, z + oz) && MovementHelper.isClimbable(context.get(x + ox, y - 3, z + oz).getBlock())) {
                    return true;
                }
            }
        }
        return false;
    }

    // how many places on along a recorded way are looked at from a spot on it, and how far off they can be
    private static final int RECORDED = 4, RECORDED_FAR = 9;

    // somebody's been from here to there, whatever the shape of it says: two up by way of a fence post over a ladder is no
    // jump anyone would think of, and the only way on from Dam's wool
    private void recorded(Node n, List<Edge> out) {
        if (look.course == null) {
            return;
        }
        java.util.Set<Node> to = new java.util.LinkedHashSet<>();
        for (long[] way : look.course.ways()) {
            for (int i = 0; i < way.length; i++) {
                if (BlockPos.getY(way[i]) != n.y || Math.abs(BlockPos.getX(way[i]) - n.x) + Math.abs(BlockPos.getZ(way[i]) - n.z) > 1) {
                    continue;
                }
                for (int j = i + 1, found = 0; j < way.length && found < RECORDED; j++) {
                    int x = BlockPos.getX(way[j]), y = BlockPos.getY(way[j]), z = BlockPos.getZ(way[j]);
                    if (Math.hypot(x - n.x, z - n.z) > RECORDED_FAR) {
                        break;
                    }
                    boolean here = false;
                    for (int d = 0; d < 5; d++) { // (or right beside it: it goes by the cell the feet are in)
                        int nx = x + (d == 1 ? 1 : d == 2 ? -1 : 0), nz = z + (d == 3 ? 1 : d == 4 ? -1 : 0);
                        if ((nx != n.x || nz != n.z) && (y <= n.y + 1 || TungstenJumps.ledgeCandidate(context, n.x, n.y, n.z, nx - n.x, y - n.y, nz - n.z)) && stand(nx, y, nz)) {
                            to.add(node(nx, y, nz));
                            here = true;
                        }
                    }
                    found += here ? 1 : 0;
                }
            }
        }
        for (Edge e : out) {
            to.remove(e.to);
        }
        for (Node t : to) {
            Edge e = edge(n, t, JUMP, 8 + Math.hypot(t.x - n.x, t.z - n.z) * ActionCosts.SPRINT_ONE_BLOCK_COST, GUESS);
            e.doubt = RECORDED_DOUBT;
            e.missed += ground(n, t.x, t.y, t.z);
            out.add(e);
            t.in.add(e);
        }
    }

    // (after what's an ordinary jump)
    private static final double RECORDED_DOUBT = 40;

    // under something low that a player standing on this floor just fits under (a top slab over a row of bottom slabs), which
    // the grid's whole blocks say is shut: straight through to the first place with room to stand
    private void squeezes(Node n, List<Edge> out) {
        for (int d = 0; d < 4; d++) {
            int ox = d == 0 ? 1 : d == 1 ? -1 : 0, oz = d == 2 ? 1 : d == 3 ? -1 : 0;
            for (int i = 1; i <= SQUEEZE; i++) {
                int x = n.x + ox * i, z = n.z + oz * i;
                if (!context.isLoaded(x, z)) {
                    break;
                }
                if (i > 1 && stand(x, n.y, z)) {
                    Edge e = edge(n, node(x, n.y, z), JUMP, 10 + i * ActionCosts.WALK_ONE_BLOCK_COST, GUESS);
                    out.add(e);
                    e.to.in.add(e);
                    break;
                }
                if (!lowRoom(x, n.y, z)) {
                    break;
                }
            }
        }
    }

    private static final int SQUEEZE = 5;
    // (the grid's hop doesn't know its floor is throwing it about)
    private static final double OFF_SLIME_HOP = 200, BY_FEEL = 90, TURN_ON_ICE = 60;
    // how much looking into a jump gets, in ticks played out in the sim. not in time: what's found in a second depends on the
    // computer and on what else it's doing, and with it the way that's taken, so what goes here has to go there too
    private static final long QUICK_BOUNCE = 270_000, QUICK = 400_000, DEEP = 600_000, HARDEST = 6_000_000;
    // looked into at once, however many threads there are for it (the same reason)
    private static final int AT_ONCE = 4;

    private boolean lowRoom(int x, int y, int z) {
        net.minecraft.world.phys.shapes.VoxelShape floor = shape(x, y - 1, z), head = shape(x, y + 1, z);
        return !floor.isEmpty() && MovementHelper.fullyPassable(context, x, y, z) && !head.isEmpty()
                && head.min(net.minecraft.core.Direction.Axis.Y) + 2 - floor.max(net.minecraft.core.Direction.Axis.Y) >= 1.8;
    }

    private net.minecraft.world.phys.shapes.VoxelShape shape(int x, int y, int z) {
        return context.get(x, y, z).getCollisionShape(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
    }

    // down onto slime somewhere under us and up off it to somewhere no jump goes
    private void bounces(Node n, List<Edge> out) {
        int x = n.x, y = n.y, z = n.z, r = SLIME_AROUND;
        TungstenJumps.Cache cache = context.tungsten();
        List<int[]> slimes = new ArrayList<>();
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                if (dx * dx + dz * dz > r * r || dx * dx + dz * dz < 2 || !context.isLoaded(x + dx, z + dz) || !cache.bounceBelow(context, x + dx, y, z + dz)) {
                    continue;
                }
                for (int d = 1; d <= TungstenJumps.BOUNCE_DEPTH; d++) {
                    if (TungstenJumps.bouncy(context.get(x + dx, y - d, z + dz))) {
                        if (d >= 2) {
                            slimes.add(new int[]{x + dx, y - d, z + dz});
                        }
                        break;
                    }
                    if (!MovementHelper.fullyPassable(context, x + dx, y - d, z + dz)) {
                        break;
                    }
                }
            }
        }
        // one spot per patch of it, three apart: the nearest first
        slimes.sort((a, b) -> Integer.compare(sq(a[0] - x, a[2] - z), sq(b[0] - x, b[2] - z)));
        List<int[]> spots = new ArrayList<>();
        for (int[] s : slimes) {
            boolean near = false;
            for (int[] t : spots) {
                near |= t[1] == s[1] && sq(t[0] - s[0], t[2] - s[2]) < 9;
            }
            if (!near && spots.size() < 6) {
                spots.add(s);
            }
        }
        for (int[] s : spots) {
            int fall = y - s[1] - 1; // how far down onto it
            int top = s[1] + 1 + Math.max(1, (int) Math.ceil(fall * 0.85 + 1));
            int q = (int) Math.ceil(OFF_SLIME);
            for (int dy = Math.min(top, y + 1); dy > s[1]; dy--) {
                for (int dx = -q; dx <= q; dx++) {
                    for (int dz = -q; dz <= q; dz++) {
                        int tx = s[0] + dx, tz = s[2] + dz;
                        if (dx * dx + dz * dz > OFF_SLIME * OFF_SLIME || tx == x && tz == z || !stand(tx, dy, tz)
                                || TungstenJumps.bouncy(context.get(tx, dy - 1, tz))) {
                            continue;
                        }
                        double across = Math.sqrt(sq(tx - x, tz - z));
                        if (across <= TungstenJumps.reach(context, dy - y) - 1 || across > TungstenJumps.BOUNCE_LEAP_MAX) {
                            continue; // (a jump does that)
                        }
                        Edge e = edge(n, node(tx, dy, tz), BOUNCE, 30 + across * ActionCosts.SPRINT_ONE_BLOCK_COST, NOT_BY_RULE);
                        e.slime = new double[]{s[0] + 0.5, s[2] + 0.5};
                        e.doubt = BOUNCE_DOUBT - DOUBT[NOT_BY_RULE] + 10 * Math.max(0, Math.sqrt(dx * dx + dz * dz) - 4);
                        e.missed += ground(n, tx, dy, tz);
                        out.add(e);
                    }
                }
            }
        }
    }

    private static int sq(int a, int b) {
        return a * a + b * b;
    }

    // looks into the steps of the way that aren't sure yet, the cheapest look first. true when they all are
    private boolean work(List<Edge> way, ExecutorService pool, long until) {
        List<Edge> guesses = new ArrayList<>(), later = new ArrayList<>();
        for (Edge e : way) {
            if (e.stage == GUESS) {
                guesses.add(e);
            } else if (e.stage != SURE) {
                later.add(e);
            }
        }
        for (Edge e : guesses) {
            if (known(e)) {
                continue;
            }
            rule++;
            TungstenJumps.Jump j = context.tungsten().jump(context, e.from.pos(), e.to.pos(), true, true);
            // (one that brushes something on the way that looks like it puts us back: see if the search has a cleaner one)
            if (j != null && look.brushed(j) == 0) {
                sure(e, j);
            } else {
                e.stage = NOT_BY_RULE;
            }
            keep(e);
        }
        if (!guesses.isEmpty()) {
            return false;
        }
        boolean knew = false;
        for (Edge e : later) {
            knew |= e.kind != JUMP && e.stage == NOT_BY_RULE && known(e);
        }
        if (knew) {
            return false;
        }
        if (later.isEmpty()) {
            return rehearse(way, pool);
        }
        // (the ones a quick look hasn't been taken at before the ones it has, and as many at once as there are threads)
        later.sort((a, b) -> Integer.compare(a.stage, b.stage));
        int stage = later.get(0).stage;
        List<Edge> batch = new ArrayList<>();
        List<Future<TungstenSearch.Plan>> asked = new ArrayList<>();
        for (Edge e : later) {
            if (e.stage != stage || batch.size() >= AT_ONCE) {
                break;
            }
            Landing land = TungstenJumps.landing(context, e.to.pos());
            BetterBlockPos src = e.from.pos();
            double[] at = TungstenJumps.standAt(world, src.x, src.y, src.z);
            if (Double.isNaN(at[2]) || land.water()) {
                e.stage = NO;
                continue;
            }
            TungstenSearch.Region region = NeoSearches.region(src, land);
            SnapshotCollision snap = NeoSearches.snapshot(world, src, land, region, e.kind == BOUNCE ? NeoSearches.BOUNCE_LEAP : NeoSearches.NEO);
            double[] via = via(e, land);
            boolean isQuick = stage == NOT_BY_RULE;
            SnapshotCollision ledges = !isQuick && TungstenJumps.ledgeCandidate(context, src.x, src.y, src.z, e.to.x - src.x, e.to.y - src.y, e.to.z - src.z) && !land.grab()
                    ? ledgesRound(src) : null;
            batch.add(e);
            asked.add(pool.submit(() -> {
                // (a bounce that goes is found in a fraction of a second, one that doesn't takes seconds to say so)
                // the full search the same: most of what it finds it finds soon
                long before = PlayerSim.ticks(), most = isQuick ? e.kind == BOUNCE ? QUICK_BOUNCE : QUICK : stage == NOT_AT_A_GLANCE ? DEEP : HARDEST;
                TungstenSearch.CANCELLED.set(() -> PlayerSim.ticks() - before > most || cancelled.getAsBoolean() || Thread.currentThread().isInterrupted()
                        || System.currentTimeMillis() > until);
                try {
                    return look(e.kind, snap, ledges, src, at[2], land, region, via, isQuick);
                } catch (RuntimeException ex) {
                    return null;
                } finally {
                    TungstenSearch.CANCELLED.remove();
                    e.worked = PlayerSim.ticks() - before;
                }
            }));
        }
        boolean over = false;
        for (int i = 0; i < batch.size(); i++) {
            Edge e = batch.get(i);
            TungstenSearch.Plan plan;
            long t = System.currentTimeMillis();
            try {
                plan = asked.get(i).get();
            } catch (Exception ex) {
                plan = null;
            }
            if (stage == NOT_BY_RULE) {
                quick++;
            } else {
                deep++;
            }
            if (LOG) {
                System.out.println("[scout] " + (stage == NOT_BY_RULE ? "quick " : "deep ") + (e.kind == BOUNCE ? "bounce " : e.kind == LEAP ? "leap " : "") + e.from.pos() + " -> " + e.to.pos() + ": "
                        + (plan == null ? "no" : plan.ticks() + " ticks" + (look.brushed(new TungstenJumps.Jump(e.from.pos(), e.to.pos(), 0, JumpPolicy.Variant.EDGE, List.copyOf(plan.states()), plan)) > 0 ? " over scenery" : "")) + ", " + (System.currentTimeMillis() - t) + " ms " + e.worked / 1000 + " kt");
            }
            if (plan != null && plan.ticks() > 0) {
                TungstenJumps.Jump j = new TungstenJumps.Jump(e.from.pos(), e.to.pos(), context.biasJump(plan.ticks() * TungstenJumps.LEAP_COST + context.jumpPenalty),
                        JumpPolicy.Variant.EDGE, List.copyOf(plan.states()), plan);
                if (TungstenJumps.touchesFallFloor(context, j)) {
                    e.stage = NO; // (by way of something that puts us back)
                    continue;
                }
                sure(e, j);
            } else if (over || cancelled.getAsBoolean() || System.currentTimeMillis() > until) {
                over = true; // (stopped half way through looking: that says nothing about it)
                continue;
            } else {
                notFound(e, e.kind == LEAP || stage == HARD ? NO : stage + 1);
            }
            keep(e);
        }
        return false;
    }

    // the whole way is there, on the rule's word for most of it: those jumps flown by the pilot itself before we set off. one
    // that doesn't go is looked into the way the rest are (Chess (hard)'s wall top after stop 4: it stood there five seconds
    // looking for another way across, and then for another way round)
    private boolean rehearse(List<Edge> way, ExecutorService pool) {
        List<Edge> todo = new ArrayList<>();
        List<Future<String>> asked = new ArrayList<>();
        for (Edge e : way) {
            if (e.jump == null || e.jump.plan() != null || e.rehearsed || REHEARSED.contains(e.jump)) {
                continue;
            }
            Landing land = TungstenJumps.landing(context, e.to.pos());
            BetterBlockPos src = e.from.pos();
            double[] at = TungstenJumps.standAt(world, src.x, src.y, src.z);
            if (Double.isNaN(at[2]) || land.water()) {
                continue;
            }
            SnapshotCollision snap = NeoSearches.snapshot(world, src, land, NeoSearches.region(src, land), NeoSearches.NEO);
            JumpPolicy.Variant variant = e.jump.variant();
            todo.add(e);
            asked.add(pool.submit(() -> NeoSearches.rehearse(snap, src, at[2], land, variant, Math.min(src.y, e.to.y))));
        }
        boolean all = true;
        for (int i = 0; i < todo.size(); i++) {
            Edge e = todo.get(i);
            String went;
            try {
                went = asked.get(i).get();
            } catch (Exception ex) {
                went = cancelled.getAsBoolean() ? null : "" + ex.getCause();
            }
            if (LOG && went != null) {
                System.out.println("[scout] rehearsed " + e.from.pos() + " -> " + e.to.pos() + ": " + went);
            }
            e.rehearsed = true;
            if (went == null) {
                if (REHEARSED.size() > 20_000) {
                    REHEARSED.clear();
                }
                REHEARSED.add(e.jump);
                continue;
            }
            all = false;
            e.stage = NOT_BY_RULE;
            e.jump = null;
            keep(e);
        }
        return all && !cancelled.getAsBoolean();
    }

    // (by identity: worked out again after the blocks change, it's another jump)
    private static final java.util.Set<TungstenJumps.Jump> REHEARSED = java.util.Collections.synchronizedSet(java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>()));

    private void notFound(Edge e, int stage) {
        boolean first = e.kind == JUMP && e.stage < NOT_AT_A_GLANCE;
        e.like[0]++;
        e.stage = stage;
        e.doubt = 0;
        if (first) {
            leaps(e);
        }
    }

    private static void keep(Edge e) {
        if (LOOKED.size() > 20_000) {
            LOOKED.clear();
        }
        LOOKED.put(key(e), new Looked(e.stage, e.jump, gen(e)));
    }

    // looked into before, the blocks round it as they are now: what came of it
    private boolean known(Edge e) {
        Looked l = LOOKED.get(key(e));
        if (l == null || l.stage() <= e.stage && l.stage() != SURE || l.gen() != gen(e)) {
            return false;
        }
        if (l.stage() == SURE) {
            if (TungstenJumps.touchesFallFloor(context, l.jump())) {
                e.stage = NO;
            } else {
                sure(e, l.jump());
            }
        } else if (l.stage() == NOT_BY_RULE) {
            e.stage = NOT_BY_RULE;
        } else {
            notFound(e, l.stage());
        }
        return true;
    }

    // the jump e that doesn't go from standing: from the blocks before it, in one go with the jump (or the run) onto it
    private void leaps(Edge e) {
        Landing land = TungstenJumps.landing(context, e.to.pos());
        if (land.grab() || land.water()) {
            return;
        }
        double ex = e.to.x - e.from.x, ez = e.to.z - e.from.z, el = Math.hypot(ex, ez), ux = ex / el, uz = ez / el;
        // (and from a block or two further back along the floor before that one: a longer run at it)
        Map<Node, Double> starts = new HashMap<>();
        for (Edge w : e.from.in) {
            if (w.stage == NO) {
                continue;
            }
            leapFrom(starts, w.from, e, w.cost, ux, uz);
            for (Edge back : w.from.in) {
                if (back.kind == MOVE && back.from != e.from && back.from.y == w.from.y) {
                    leapFrom(starts, back.from, e, w.cost + back.cost, ux, uz);
                }
            }
        }
        List<Map.Entry<Node, Double>> order = new ArrayList<>(starts.entrySet());
        order.sort((a, b) -> Double.compare(a.getValue() - 10 * cos(a.getKey(), e.from, ux, uz), b.getValue() - 10 * cos(b.getKey(), e.from, ux, uz)));
        for (int n = 0; n < order.size() && n < LEAP_FROM; n++) {
            Node from = order.get(n).getKey();
            Edge leap = edge(from, e.to, LEAP, order.get(n).getValue() + e.cost, NOT_BY_RULE);
            leap.doubt = LEAP_DOUBT - DOUBT[NOT_BY_RULE];
            leap.missed += ground(from, e.to.x, e.to.y, e.to.z);
            from.out.add(leap);
        }
    }

    private void leapFrom(Map<Node, Double> starts, Node from, Edge e, double cost, double ux, double uz) {
        if (from.out == null || Math.hypot(e.from.x - from.x, e.from.z - from.z) < 1.9 || cos(from, e.from, ux, uz) < LEAP_COS || e.to.y - from.y > TungstenJumps.TRAIL_LEAP_UP
                || Math.hypot(e.to.x - from.x, e.to.z - from.z) > TungstenJumps.TRAIL_LEAP_MAX || from.y - e.to.y > context.maxFallHeightNoWater) {
            return;
        }
        starts.merge(from, cost, Math::min);
    }

    private static double cos(Node from, Node to, double ux, double uz) {
        double wx = to.x - from.x, wz = to.z - from.z;
        return (wx * ux + wz * uz) / Math.hypot(wx, wz);
    }

    private void sure(Edge e, TungstenJumps.Jump jump) {
        e.stage = SURE;
        if (e.jump == null) {
            e.missed += look.brushed(jump);
        }
        e.cost = jump.cost();
        e.jump = jump;
    }

    private double[] via(Edge e, Landing land) {
        if (e.slime != null) {
            return e.slime;
        }
        BetterBlockPos src = e.from.pos();
        int dx = e.to.x - src.x, dy = e.to.y - src.y, dz = e.to.z - src.z;
        int[] neo = land.grab() ? null : TungstenJumps.neoSide(context, src.x, src.y, src.z, dx, dy, dz);
        if (neo != null) {
            return neo[3] == 1 ? new double[]{(src.x + 0.5 + land.centerX()) / 2 + neo[0] * 0.5, (src.z + 0.5 + land.centerZ()) / 2 + neo[1] * 0.5}
                    : NeoSearches.via(src, land, neo[0], neo[1]);
        }
        double[] corner = land.grab() ? null : TungstenJumps.cornerVia(context, src.x, src.y, src.z, dx, dy, dz);
        return corner != null ? corner : land.grab() ? null : TungstenJumps.bounceBeside(context, src.x, src.y, src.z, dx, dz);
    }

    // the blocks round src for a chain of ledges, with what puts us back marked: one copy for every landing it's asked about
    // from there, so what's worked out for one is there for the next (Ledges)
    private SnapshotCollision ledgesRound(BetterBlockPos src) {
        return ledgesRound.computeIfAbsent(src, s -> {
            SnapshotCollision c = NeoSearches.ledgesRound(world, s);
            c.markBad((x, y, z) -> {
                net.minecraft.world.level.block.state.BlockState b = context.get(x, y, z);
                return !b.isAir() && !TungstenJumps.bouncy(b)
                        && (baritone.behavior.FallFloor.deadly(b.getBlock(), x, y + 1, z) || look.wrong(b.getBlock(), x, y + 1, z));
            });
            return c;
        });
    }

    private final Map<BetterBlockPos, SnapshotCollision> ledgesRound = new HashMap<>();

    private static TungstenSearch.Plan look(int kind, SnapshotCollision snap, SnapshotCollision ledges, BetterBlockPos src, double floorY, Landing land, TungstenSearch.Region region,
                                            double[] via, boolean isQuick) {
        if (kind == BOUNCE) {
            return NeoSearches.solveBounce(snap, src, floorY, land, region, via);
        }
        if (kind == LEAP) {
            return NeoSearches.leapByHops(snap, src, floorY, land);
        }
        if (isQuick) {
            TungstenSearch.Plan hop = NeoSearches.leapByHops(snap, src, floorY, land);
            if (hop != null) {
                return hop;
            }
            NeoSearches.QUICK.set(true);
            try {
                return NeoSearches.solve(snap, src, floorY, land, region, via);
            } finally {
                NeoSearches.QUICK.set(false);
            }
        }
        TungstenSearch.Plan chain = ledges == null ? null : Ledges.plan(ledges, src, floorY, land);
        return chain != null ? chain : NeoSearches.solve(snap, src, floorY, land, region, via);
    }
}
