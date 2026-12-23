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

import baritone.api.utils.BetterBlockPos;
import baritone.pathing.movement.movements.PendingTables;
import baritone.pathing.sim.CollisionProvider;
import baritone.pathing.sim.PlayerSim;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;

// the neos the rule can't do: round a wall three thick (one down, the only way there's air time for it), round a two thick
// one off a one block runway, two of them back to back with a one block pad between (no stopping on the pad, the speed off
// the first is what makes the second). the full search finds those, but it takes seconds, so it runs in the background:
// the planner gets "don't know yet" (PendingTables) and the answer the next time it asks.
//
// the search has no idea how wobbly the aim will be, it finds one exact flight, often with a hundredth of a block to spare.
// so it searches a world with the walls fattened and the floors thinned (InflatedCollision), and whatever it finds gets
// flown here a few times over with the aim jittering the way LookBehavior jitters it, tracked the way the executor tracks
// it (JumpPilot). a flight that doesn't land every time isn't offered
public final class NeoSearches {

    // the margins tried, in the order they most often turn up something that flies, and whether the search is told to go by
    // way of the row beside the wall: much quicker when it works, but the flight it finds is sometimes not one that flies
    // every time, and then the plain search often has one that does
    // never 0, and a couple of hundredths when it can: a flight that brushes a wall in the plan is one the real game pushes
    // off it differently (the sprint after a bump goes by the camera, see JumpPolicy.bumpsAWall), and the real player is
    // never exactly where the plan said
    static final double[] MARGINS = {0.02, 0.01, 0.01, 0.02};
    static final boolean[] VIA = {true, true, false, false};
    // sim ticks per search, a second or two each: the search by way of the side is quick when it works at all, the plain
    // one needs more room
    static final long[] BUDGETS = {1_000_000, 1_000_000, 1_500_000, 1_500_000};
    static final int FLIGHTS = 16;
    // what the jitter flights call a wobbly aim: LookBehavior's randomLooking113 is up to a degree either side
    static final double JITTER = 2.0;

    record Key(long src, long dest, long hash, int kind) {}

    // what a job is: a neo (the full search), two neos in one flight, or a chain of walks and jumps by way of ledges
    // (or one by way of slime beside the line, the full search too: BOUNCE)
    static final int NEO = 0, COMBO = 1, LEDGES = 2, LEAP = 3, BOUNCE = 4;
    // (a leap's full search, after its hop chains came to nothing: see work)
    static final int LEAP_FULL = 5;
    // a leap along the remembered way by way of the slime it came down on (one, or two one after the other): BounceLeap,
    // once and whole (half a second to a few, and a quick look's budget cuts it off before it has got anywhere). a kind of
    // its own: asked as BOUNCE it shared its answer with whatever A* had asked about the same two blocks by way of the
    // slime it guessed at, and the first of the two to be asked was the only one worked out
    static final int BOUNCE_LEAP = 6;

    static final boolean LOG = System.getenv("SOPRANO_NEO_LOG") != null;
    static final boolean FLY_DEBUG = System.getenv("SOPRANO_FLY_DEBUG") != null;

    private static final Object PENDING = new Object(), NONE = new Object();
    private static final Map<Key, Object> RESULTS = new ConcurrentHashMap<>();
    // every plan found, by where from and to alone. a plan's key has the generation of the chunks round it in it, and that
    // moves when nothing the jump touches has: a level started over builds its blocks again, chunks unload behind us and
    // load again. the same jump was then searched for from nothing (a minute, the second go at Chess (harder), with the
    // bot giving up on the wait and wandering off). a plan that still flies in the blocks as they are now is still the plan
    private record Old(long src, long dest, int kind) {}

    private static final Map<Old, TungstenSearch.Plan> LAST = new ConcurrentHashMap<>();

    private static void keep(Key key, TungstenSearch.Plan plan) {
        if (LAST.size() > MAX_RESULTS) {
            LAST.clear();
        }
        LAST.put(new Old(key.src(), key.dest(), key.kind()), plan);
    }

    // whether a plan found before still lands, flown the way it was tried when it was found
    private static boolean stillFlies(CollisionProvider world, BetterBlockPos src, double floorY, Landing land, TungstenSearch.Plan plan, int kind) {
        try {
            if (kind == LEDGES) {
                return fliesEveryTime(world, src, floorY, land, plan);
            }
            if (kind == LEAP || kind == LEAP_FULL) {
                return landed(world, src, floorY, land, plan, false) >= leapLanded();
            }
            return landed(world, src, floorY, land, plan, true) == flights();
        } catch (RuntimeException e) {
            return false; // (blocks the sim won't do there now)
        }
    }
    private static final List<Job> QUEUE = new ArrayList<>();
    private static int workers;
    // at the lowest priority: these are seconds of work each, and the game needs the cores more. one on a small machine,
    // up to three where there are cores to spare (the game uses two or three; each worker more is that much sooner a jump
    // the path is waiting on gets worked out)
    private static final int MAX_WORKERS = Math.max(1, Math.min(3, Runtime.getRuntime().availableProcessors() / 2 - 1));
    // a job further than this from the player when its turn comes is dropped (asked again if a path gets near it again):
    // a long #goto asks about every wall along the way, and working them all out up front is minutes of a busy core
    private static final double MAX_JOB_DISTANCE = 48;
    // where the player is: the jobs nearest it go first, they're the ones a path is about to want
    private static volatile double focusX = Double.NaN, focusY = Double.NaN, focusZ = Double.NaN;

    // deep: the quick look (see work) came to nothing, this is the search with the whole budget
    private record Job(Key key, SnapshotCollision world, BetterBlockPos src, double floorY, Landing land, TungstenSearch.Region region,
                       double[] via, int kind, boolean deep) {
        boolean combo() {
            return kind == COMBO;
        }
    }

    // a quick look first, for every search that's waiting: one try with a tenth of the budget, a third of a second where
    // the whole thing is ten. most searches that find anything find it that soon (a neo off a pad: fifty thousand sim
    // ticks of a million), and most that find nothing spend the lot finding that out, margin after margin. with the whole
    // budget each in turn, the jump the path stood waiting on sat behind eight searches that came to nothing: Lab 16, a
    // minute and a half before the first hop. the ones the quick look says nothing to get the whole budget afterwards
    static final long QUICK_BUDGET = 100_000, QUICK_LEAP_BUDGET = 150_000;
    // how far back in the queue a whole budget search goes (blocks squared, the way priority measures)
    static final double DEEP_BACK = 150;
    // a quick look by way of slime (BOUNCE) from a block right round us gets this many times the budget: Dam, nine blocks off
    // the top of the first ladder by way of the slime beside the line, is found in two thirds of a second, just past what
    // a quick look has, and the whole-budget search for it waited its turn for a minute. (only those: every quick look
    // from where we stand at three times the budget, and the whole-budget ones from here moved up the queue as well, made
    // the Lab's neo sections twice as slow, 113 s for 15 and 16 where v21 took 54, with a fall waiting on a pad)
    static final int QUICK_HERE = 3;
    private static final ThreadLocal<Integer> QUICK_SCALE = ThreadLocal.withInitial(() -> 1);

    // the job's from the block the player is standing on (as priority has it)
    private static boolean here(BetterBlockPos s) {
        return within(s, 1);
    }

    private static boolean within(BetterBlockPos s, double sq) {
        double dx = s.x + 0.5 - focusX, dy = s.y - focusY, dz = s.z + 0.5 - focusZ;
        return !Double.isNaN(dx + dy + dz) && dx * dx + dy * dy + dz * dz < sq;
    }

    // (right round us: the one off the top of a ladder is asked for from the rung under it, a second before we're there)
    static final double QUICK_HERE_SQ = 6.25;
    static final ThreadLocal<Boolean> QUICK = ThreadLocal.withInitial(() -> false);

    private static boolean quickKind(int kind) {
        return kind == NEO || kind == COMBO || kind == LEAP_FULL || kind == BOUNCE;
    }

    // how long the searches to each landing (its long hash) have spent coming up with nothing lately: a landing no way to
    // has been found to from one spot is usually one there's no way to from the spots next to it either, and each of those
    // is seconds of search. so the more time gone on it the further back its jobs go, and the others (a jump further on
    // that the path is waiting for) get a turn
    private static final Map<Long, Long> FAILED_MS = new ConcurrentHashMap<>();
    // ms of fruitless search that count as a block further from the player (squared, the way pick measures)
    private static final double FAILED_MS_PER_SQ_BLOCK = 10;

    private NeoSearches() {}

    public static void focus(double x, double y, double z) {
        double dx = x - focusX, dz = z - focusZ;
        boolean moved = Double.isNaN(dx + dz) || dx * dx + dz * dz > MAX_JOB_DISTANCE * MAX_JOB_DISTANCE;
        focusX = x;
        focusY = y;
        focusZ = z;
        if (moved) {
            FAILED_MS.clear();
            // somewhere else altogether (a teleport, a new level): what was waiting round the old place would hold up the
            // queue for minutes. dropped, and asked again if a path ever comes back there
            synchronized (QUEUE) {
                QUEUE.removeIf(job -> {
                    double jx = job.src().x + 0.5 - x, jz = job.src().z + 0.5 - z;
                    boolean far = jx * jx + jz * jz > MAX_JOB_DISTANCE * MAX_JOB_DISTANCE;
                    if (far) {
                        RESULTS.remove(job.key());
                    }
                    return far;
                });
            }
        }
    }

    // the searched plan from src to land, standing still at src's middle with the feet at floorY. null when there's none,
    // WAIT when there's none yet and it's being worked out (only when schedule, which is what queues it)
    // via: the point the swing round the wall goes through (see TungstenSearch's heuristic)
    static TungstenSearch.Plan lookup(CollisionProvider world, BetterBlockPos src, double floorY, Landing land, double[] via,
                                      boolean combo, boolean schedule) {
        return lookup(world, src, floorY, land, via, combo ? COMBO : NEO, schedule);
    }

    /** What's known to put you back round here, for a ledge chain to keep off, and a number that changes when it does. */
    record Bad(SnapshotCollision.BadFloor floor, long signature) {}

    // set by whoever asks for a ledge chain (TungstenJumps.ledges), for the lookup it makes
    static final ThreadLocal<Bad> BAD = new ThreadLocal<>();

    static TungstenSearch.Plan lookup(CollisionProvider world, BetterBlockPos src, double floorY, Landing land, double[] via,
                                      int kind, boolean schedule) {
        // a ledge chain looks at everything round src (Ledges keeps that for every landing it's asked about)
        TungstenSearch.Region region = kind == LEDGES ? ledgesRegion(src) : region(src, land);
        long srcKey = BetterBlockPos.longHash(src), destKey = BetterBlockPos.longHash(land.x(), land.y(), land.z());
        // what the answer depends on is the blocks round the jump: the same while none of their chunks has changed
        // (ChunkGens), a few lookups instead of reading and hashing every one of them each time A* asks (which was most of
        // what A* spent its time on)
        long gen = baritone.utils.ChunkGens.of(Mth.floor(region.minX()) - 2, Mth.floor(region.minZ()) - 2,
                Mth.floor(region.maxX()) + 2, Mth.floor(region.maxZ()) + 2);
        Bad bad = kind == LEDGES ? BAD.get() : null;
        if (bad != null) {
            // (a chain of ledges goes by what's known to put you back, too: worked out again when that's changed)
            gen = gen * 31 + bad.signature();
        }
        SnapshotCollision snap = null;
        Key key = new Key(srcKey, destKey, gen, kind);
        Object known = RESULTS.get(key);
        if (known instanceof TungstenSearch.Plan plan) {
            return plan;
        }
        if (known == null) {
            Old oldKey = new Old(srcKey, destKey, kind);
            TungstenSearch.Plan old = LAST.get(oldKey);
            if (old != null) {
                if (stillFlies(world, src, floorY, land, old, kind)) {
                    RESULTS.put(key, old);
                    if (LOG) {
                        System.out.println("[neo search] " + src + " -> " + land + ": the plan from before still flies (" + old.ticks() + " ticks)");
                    }
                    return old;
                }
                LAST.remove(oldKey, old);
            }
        }
        if (!schedule || known == NONE) {
            return null;
        }
        if (known == PENDING) {
            // still being worked out: say so again, so whoever is waiting on it knows it's still worth waiting for
            PendingTables.missed(key, () -> RESULTS.get(key) != PENDING);
            return WAIT;
        }
        if (!roomFor(src, land, kind)) {
            // the queue's full of jobs nearer the player than this one: not now (no copy of the blocks for it, no place in
            // the queue to be thrown out of a moment later). whoever asks again when it's nearer gets it queued
            // ("not yet", not "no": a no is kept by whoever asked (TungstenJumps' pairs) and never asked again, and with
            // the queue full of ledge chains that was the jump off the pad we stood on, Lab 16. nobody's told to wait for
            // it either, PendingTables hears nothing)
            return WAIT;
        }
        if (RESULTS.putIfAbsent(key, PENDING) == null) {
            PendingTables.missed(key, () -> RESULTS.get(key) != PENDING);
            if (snap == null || kind == BOUNCE || kind == BOUNCE_LEAP) {
                snap = snapshot(world, src, land, region, kind);
            }
            if (bad != null) {
                snap.markBad(bad.floor());
            }
            synchronized (QUEUE) {
                QUEUE.add(new Job(key, snap, src, floorY, land, region, via, kind, false));
                if (QUEUE.size() > MAX_QUEUE) {
                    // too many waiting (a long #goto asks about every wall along the way, and each holds a copy of the blocks
                    // round it): the one that would go last goes now, and gets asked again when a path comes near it
                    int worst = pick(false);
                    RESULTS.remove(QUEUE.remove(worst).key());
                }
                if (workers < MAX_WORKERS) {
                    workers++;
                    Thread t = new Thread(NeoSearches::work, "Soprano neo search");
                    t.setDaemon(true);
                    t.setPriority(Thread.MIN_PRIORITY);
                    t.start();
                }
            }
        }
        return WAIT;
    }

    private static SnapshotCollision snapshot(CollisionProvider world, BetterBlockPos src, Landing land, TungstenSearch.Region region) {
        return snapshot(world, src, land, region, NEO);
    }

    static SnapshotCollision snapshot(CollisionProvider world, BetterBlockPos src, Landing land, TungstenSearch.Region region, int kind) {
        int minY = Math.min(src.y, land.y()) - 5, maxY = Math.max(src.y, land.y()) + 4;
        if (kind == BOUNCE || kind == BOUNCE_LEAP) {
            // (the slime can be a long way under both ends, and the bounce goes over the takeoff's height on the way)
            minY = Math.min(minY, src.y - TungstenJumps.BOUNCE_DEPTH - 2);
            maxY += 2;
        }
        return new SnapshotCollision(world, Mth.floor(region.minX()) - 2, minY, Mth.floor(region.minZ()) - 2,
                Mth.floor(region.maxX()) + 2, maxY, Mth.floor(region.maxZ()) + 2);
    }

    private static TungstenSearch.Region ledgesRegion(BetterBlockPos src) {
        return TungstenSearch.Region.around(src.x + 0.5, src.z + 0.5, src.x + 0.5, src.z + 0.5, src.y - 6, Ledges.REACH + 1);
    }

    /** The blocks a chain of ledges from src could have to do with, wherever it's to. */
    static SnapshotCollision ledgesRound(CollisionProvider world, BetterBlockPos src) {
        return snapshot(world, src, new Landing(src.x, src.y, src.z, false, false, false, 0.5, 0.5, false), ledgesRegion(src), LEDGES);
    }

    private static long snapshotHash(CollisionProvider world, BetterBlockPos src, Landing land, TungstenSearch.Region region) {
        int minY = Math.min(src.y, land.y()) - 5, maxY = Math.max(src.y, land.y()) + 4;
        return SnapshotCollision.hashOf(world, Mth.floor(region.minX()) - 2, minY, Mth.floor(region.minZ()) - 2,
                Mth.floor(region.maxX()) + 2, maxY, Mth.floor(region.maxZ()) + 2);
    }

    // at most this many worked out searches kept
    private static final int MAX_RESULTS = 4000;

    // at most this many jobs waiting
    private static final int MAX_QUEUE = 200;

    // what lookup says for "being worked out"
    static final TungstenSearch.Plan WAIT = new TungstenSearch.Plan(List.of(), List.of(), 0, 0);

    // the middle of the row beside the line, halfway along
    public static double[] via(BetterBlockPos src, Landing land, int sideX, int sideZ) {
        return new double[]{(src.x + 0.5 + land.centerX()) / 2 + sideX, (src.z + 0.5 + land.centerZ()) / 2 + sideZ};
    }

    public static TungstenSearch.Region region(BetterBlockPos src, Landing land) {
        return TungstenSearch.Region.around(src.x + 0.5, src.z + 0.5, land.centerX(), land.centerZ(), Math.min(src.y, land.y()) - 4, 3);
    }

    // the job to do next (first true), or the one to do last (false). QUEUE held
    private static int pick(boolean first) {
        int best = 0;
        double bestD = first ? Double.MAX_VALUE : -Double.MAX_VALUE;
        for (int i = 0; i < QUEUE.size(); i++) {
            Job j = QUEUE.get(i);
            double d = priority(j.src(), j.land(), j.kind(), i) + (j.deep() ? DEEP_BACK : 0);
            if (first ? d < bestD : d >= bestD) {
                bestD = d;
                best = i;
            }
        }
        return best;
    }

    // lower goes first
    private static double priority(BetterBlockPos s, Landing l, int kind, int i) {
        double dx = s.x + 0.5 - focusX, dy = s.y - focusY, dz = s.z + 0.5 - focusZ;
        // a combo (two neos in one flight) only matters when the second one can't go from standing on the pad,
        // so it waits until the single ones are done, and then it may not be needed at all
        // and the ones going away from the player (onwards) before the ones coming back towards it: a path
        // forwards needs the first kind, the second kind is A* looking behind itself
        double lx = l.centerX() - focusX, lz = l.centerZ() - focusZ;
        boolean back = !Double.isNaN(dx + dz) && lx * lx + lz * lz < dx * dx + dz * dz;
        // near the player first, a ledge chain as if it were ten blocks further off (they're the way when nothing
        // else is, and a lot more of them get asked about), going back as if thirty
        boolean far = Double.isNaN(dx + dy + dz);
        // (not for a search from the block we're standing on: what failed there was another kind of search for the same
        // landing, and the kind that finds it, by way of the slime, went to the very back of the queue for it. Dam again)
        Long failed = !far && dx * dx + dy * dy + dz * dz < 1 ? null : FAILED_MS.get(BetterBlockPos.longHash(l.x(), l.y(), l.z()));
        double d = (failed == null ? 0 : failed / FAILED_MS_PER_SQ_BLOCK) + (kind == COMBO ? 1.0E9 : 0) + (far ? i + (kind == LEDGES ? 1.0E6 : 0) + (back ? 1.0E7 : 0)
                : dx * dx + dy * dy + dz * dz + (kind == LEDGES ? 100 : 0) + (back ? 900 : 0));
        if (kind == LEAP && !far && !back) {
            // a leap along the remembered way (somebody went that way) near us: before the rest, it's the way on.
            // not one coming back towards us: that's A* looking behind itself along the trail, and a chess level's
            // dozens of those held up the jump on for minutes. (as if a quarter as far, not first wherever it is: the
            // leaps all along the level ahead held up the one jump off the block we were standing on for minutes)
            d = d / 16 - 30;
            // (and it's only the hop chains now, a fraction of a second each, see work: the full search waits, LEAP_FULL.
            // so every hop chain in twenty blocks or so goes before the rest: on Chess (harder) the one off the wool
            // waited eight minutes behind the searches round wherever the bot had wandered off to)
        }
        if (kind == LEAP_FULL) {
            d += 50; // (after the leaps' hop chains near us, see work)
        }
        if (!far && dx * dx + dy * dy + dz * dz < 1 && kind != LEDGES && kind != COMBO) {
            d -= 20; // from where we're standing: what the path is waiting on right now
        }
        return d;
    }

    // the player's too far from the job's start for it to be wanted now
    private static boolean gone(Job job) {
        double fx = job.src().x + 0.5 - focusX, fz = job.src().z + 0.5 - focusZ;
        return !Double.isNaN(fx + fz) && fx * fx + fz * fz > MAX_JOB_DISTANCE * MAX_JOB_DISTANCE;
    }

    // whether a new job would get a place in the queue: there's room, or it goes before the last one there
    private static boolean roomFor(BetterBlockPos src, Landing land, int kind) {
        synchronized (QUEUE) {
            if (QUEUE.size() < MAX_QUEUE) {
                return true;
            }
            double worst = -Double.MAX_VALUE;
            for (int i = 0; i < QUEUE.size(); i++) {
                Job j = QUEUE.get(i);
                worst = Math.max(worst, priority(j.src(), j.land(), j.kind(), i) + (j.deep() ? DEEP_BACK : 0));
            }
            return priority(src, land, kind, QUEUE.size()) < worst;
        }
    }

    // what each worker is on right now
    private static final Map<Thread, Job> RUNNING = new ConcurrentHashMap<>();

    // a jump from within r blocks of here is waiting its turn or being worked out (of the ledge chains only the ones from
    // the block itself: those get asked about by the dozen round anywhere a search has come up empty, and nearly all of
    // them come to nothing)
    public static boolean pendingNear(int x, int y, int z, double r) {
        for (Job j : RUNNING.values()) {
            if (near(j, x, y, z, r)) {
                return true;
            }
        }
        synchronized (QUEUE) {
            for (Job j : QUEUE) {
                if (near(j, x, y, z, r)) {
                    return true;
                }
            }
        }
        return false;
    }

    // the last search that came back with a plan: where from, and when
    private static volatile BetterBlockPos foundAt;
    private static volatile long foundMs;

    // a search from within r of x y z came back with a plan in the last ms milliseconds: the path that was being planned
    // while it was worked out hasn't seen it (the chain off the block the bot stood on came back, the path search already
    // running came back empty a moment later with nothing else waiting, and the bot stepped off: Chess (harder) after stop 8)
    public static boolean foundNear(int x, int y, int z, double r, long ms) {
        BetterBlockPos at = foundAt;
        if (at == null || System.currentTimeMillis() - foundMs > ms) {
            return false;
        }
        double dx = at.x - x, dz = at.z - z;
        return Math.abs(at.y - y) <= 2 && dx * dx + dz * dz <= r * r;
    }

    private static boolean near(Job j, int x, int y, int z, double r) {
        double dx = j.src().x - x, dz = j.src().z - z;
        if (j.kind() == LEDGES) {
            return j.src().x == x && j.src().y == y && j.src().z == z; // (only the chains from the very block)
        }
        return Math.abs(j.src().y - y) <= 2 && dx * dx + dz * dz <= r * r;
    }

    /**
     * drops everything that's waiting to be worked out: the course scout has taken over from the search that asked for it,
     * and works out what it needs itself. (seventy jumps nobody was going to take, minutes of them, next to the scout and
     * then all the way along the course)
     */
    static void dropQueued() {
        synchronized (QUEUE) {
            for (Job j : QUEUE) {
                RESULTS.remove(j.key(), PENDING);
            }
            QUEUE.clear();
            drops++;
        }
    }

    // how often that's happened: the ones being worked out at the time are off too
    private static volatile int drops;

    private static void work() {
        while (true) {
            Job job;
            RUNNING.remove(Thread.currentThread());
            synchronized (QUEUE) {
                if (QUEUE.isEmpty()) {
                    workers--;
                    return;
                }
                int best = pick(true);
                job = QUEUE.remove(best);
                RUNNING.put(Thread.currentThread(), job);
            }
            if (gone(job)) {
                RESULTS.remove(job.key()); // not now: whoever asks again when it's nearer gets it queued again
                continue;
            }
            // and called off part way when the player goes somewhere else: a search round a wall four hundred blocks back
            // went on for eighteen seconds while the neo the path was waiting on sat behind it
            final Job running = job;
            final int before = drops;
            TungstenSearch.CANCELLED.set(() -> gone(running) || drops != before);
            TungstenSearch.Plan plan = null;
            long t0 = System.currentTimeMillis();
            if (job.kind() == LEAP) {
                // the hop chains first, a fraction of a second: for every leap that's waiting, before any of the full
                // searches (seconds each, and most come to nothing). the one hop that does it was the last of ten leaps
                // off a block on Chess (harder), a minute behind the rest
                TungstenSearch.Plan hop = null;
                try {
                    hop = leapByHops(job.world(), job.src(), job.floorY(), job.land());
                } catch (Throwable t) {
                    // (as below)
                }
                TungstenSearch.CANCELLED.remove();
                if (hop == null && drops != before) {
                    RESULTS.remove(job.key());
                    continue;
                }
                if (hop == null) {
                    synchronized (QUEUE) {
                        QUEUE.add(new Job(job.key(), job.world(), job.src(), job.floorY(), job.land(), job.region(), job.via(), LEAP_FULL, false));
                    }
                    continue;
                }
                if (LOG) {
                    System.out.println("[neo search] " + job.src() + " -> " + job.land() + ": " + hop.ticks() + " ticks by hops in " + (System.currentTimeMillis() - t0) + " ms, " + QUEUE.size() + " queued");
                }
                RESULTS.put(job.key(), hop);
                keep(job.key(), hop);
                PendingTables.found();
                continue;
            }
            boolean quick = !job.deep() && quickKind(job.kind());
            QUICK.set(quick);
            QUICK_SCALE.set(quick && job.kind() == BOUNCE && within(job.src(), QUICK_HERE_SQ) ? QUICK_HERE : 1);
            try {
                plan = job.kind() == COMBO ? solveCombo(job.world(), job.src(), job.floorY(), job.land(), job.region())
                        : job.kind() == LEAP_FULL ? solveLeapFull(job.world(), job.src(), job.floorY(), job.land(), job.region())
                        : job.kind() == LEDGES ? Ledges.plan(job.world(), job.src(), job.floorY(), job.land())
                        : job.kind() == BOUNCE || job.kind() == BOUNCE_LEAP ? solveBounce(job.world(), job.src(), job.floorY(), job.land(), job.region(), job.via())
                        : solve(job.world(), job.src(), job.floorY(), job.land(), job.region(), job.via());
            } catch (Throwable t) {
                // a search that fell over is a search that found nothing
            } finally {
                QUICK.set(false);
                QUICK_SCALE.set(1);
            }
            if (LOG) {
                System.out.println("[neo search] " + (job.kind() == LEDGES ? "(ledges) " : quick ? "(quick) " : "") + job.src() + " -> " + job.land() + ": "
                        + (plan == null ? "none" : plan.ticks() + " ticks") + " in " + (System.currentTimeMillis() - t0) + " ms, " + QUEUE.size() + " queued");
            }
            TungstenSearch.CANCELLED.remove();
            if (plan == null && quick && !gone(job) && drops == before) {
                synchronized (QUEUE) {
                    QUEUE.add(new Job(job.key(), job.world(), job.src(), job.floorY(), job.land(), job.region(), job.via(), job.kind(), true));
                }
                continue;
            }
            if (plan != null) {
                PendingTables.found();
                foundAt = job.src();
                foundMs = System.currentTimeMillis();
            }
            if (plan == null && (gone(job) || drops != before)) {
                RESULTS.remove(job.key());
                continue;
            }
            if (plan == null) {
                FAILED_MS.merge(BetterBlockPos.longHash(job.land().x(), job.land().y(), job.land().z()), System.currentTimeMillis() - t0, Long::sum);
            }
            if (RESULTS.size() > MAX_RESULTS) {
                // (a long session, a big map: every plan worked out is kept, each with all its ticks. past this many they go,
                // and get worked out again if a path ever wants one again)
                RESULTS.entrySet().removeIf(e -> e.getValue() != PENDING);
            }
            RESULTS.put(job.key(), plan == null ? NONE : plan);
            if (plan != null) {
                keep(job.key(), plan);
            }
        }
    }

    // the search, margin by margin, and the jitter flights. public for the tests
    public static TungstenSearch.Plan solve(CollisionProvider world, BetterBlockPos src, double floorY, Landing land, TungstenSearch.Region region) {
        return solve(world, src, floorY, land, region, null);
    }

    // a bounce further along than the full search has ever found one, or off slime this far down: BounceLeap's
    static final double LEAP_BOUNCE_BEYOND = 9.5;
    static final int LEAP_BOUNCE_DOWN = 4;

    // by way of slime (via, the middle of the slime's top). near and shallow, the full search by way of it as before (Dam's);
    // far, or a long way down, or when that has nothing with its whole budget: BounceLeap
    public static TungstenSearch.Plan solveBounce(CollisionProvider world, BetterBlockPos src, double floorY, Landing land, TungstenSearch.Region region,
                                           double[] via) {
        if (via == null) {
            return solve(world, src, floorY, land, region, null);
        }
        double dx = land.centerX() - (src.x + 0.5), dz = land.centerZ() - (src.z + 0.5);
        int down = 0;
        while (down <= TungstenJumps.BOUNCE_DEPTH + 1 && world.bounce(Mth.floor(via[0]), Mth.floor(floorY) - 1 - down, Mth.floor(via[1])) <= 0) {
            down++;
        }
        // (two of them, one bounce after the other: the leap's, the full search has one point to go by way of)
        double[] next = via.length >= 4 ? new double[]{via[2], via[3]} : null;
        boolean far = next != null || dx * dx + dz * dz > LEAP_BOUNCE_BEYOND * LEAP_BOUNCE_BEYOND || down >= LEAP_BOUNCE_DOWN && down <= TungstenJumps.BOUNCE_DEPTH + 1;
        TungstenSearch.Plan plan = far ? null : solve(world, src, floorY, land, region, via);
        if (plan == null && (far || !QUICK.get())) {
            // (standing where the node stands: on a ladder's top or the rim of a block that's not the middle of the cell)
            double[] at = TungstenJumps.standAt(world, src.x, src.y, src.z);
            PlayerSim sim = new PlayerSim(PlayerSim.Params.vanilla(), world);
            sim.x = src.x + (Double.isNaN(at[0]) ? 0.5 : at[0]);
            sim.y = floorY;
            sim.z = src.z + (Double.isNaN(at[1]) ? 0.5 : at[1]);
            sim.vy = -0.0784;
            sim.onGround = true;
            long t0 = System.currentTimeMillis();
            plan = BounceLeap.search(sim, new Shuffle.Goal() {
                @Override
                public double floor() {
                    return land.floor();
                }

                @Override
                public boolean holds(double x, double y, double z) {
                    return land.holds(x, y, z);
                }

                @Override
                public boolean stand(double x, double y, double z) {
                    return Math.abs(x - (src.x + 0.5)) < BOUNCE_RUN && Math.abs(z - (src.z + 0.5)) < BOUNCE_RUN;
                }
            }, via[0], via[1], land.centerX(), land.centerZ(), next);
            if (LOG) {
                System.out.println("[neo search]   bounce leap, the slime " + down + " down" + (next != null ? " and another after it" : "") + ": " + (plan == null ? "nothing" : plan.ticks() + " ticks")
                        + " in " + (System.currentTimeMillis() - t0) + " ms");
            }
        }
        return plan;
    }

    // how far from the middle of the takeoff block a bounce leap's run may start
    static final double BOUNCE_RUN = 2.6;

    public static TungstenSearch.Plan solve(CollisionProvider world, BetterBlockPos src, double floorY, Landing land, TungstenSearch.Region region,
                                            double[] via) {
        int minFeet = Math.min(src.y, land.y()), maxFeet = Math.max(src.y, land.y());
        // (a walk round it on the level is RimWalk's, tried before anything gets this far)
        boolean quick = QUICK.get();
        if (land.grab()) {
            // a ladder a long way off: the run at it from the right spot on the block, space held (HopChain). the search has
            // no key for holding space in the air, and without it the catch at the very bottom of a short ladder slides off
            TungstenSearch.Plan hop = leapByHops(world, src, floorY, land);
            if (hop != null) {
                return hop;
            }
        }
        for (int attempt = 0; attempt < MARGINS.length; attempt++) {
            if (quick && attempt != (via != null ? 0 : 2)) {
                continue; // (the quick look: the one try that most often does it, by way of the side when there is one)
            }
            double m = MARGINS[attempt];
            InflatedCollision fat = new InflatedCollision(world, m, minFeet, maxFeet);
            TungstenSearch.Plan plan = TungstenSearch.search(standing(fat, src, floorY), land, region, quick ? QUICK_BUDGET * QUICK_SCALE.get() : BUDGETS[attempt], null, floorY,
                    VIA[attempt] ? via : null);
            if (plan == null || plan.ticks() == 0) {
                if (LOG) {
                    System.out.println("[neo search]   margin " + m + (VIA[attempt] && via != null ? " via" : "") + ": nothing");
                }
                continue;
            }
            int landed = landed(world, src, floorY, land, plan, true);
            if (LOG) {
                PlayerSim a = standing(fat, src, floorY), b = standing(world, src, floorY);
                System.out.println("[neo search]   start fat " + a.x + " " + a.z + " real " + b.x + " " + b.z + " floorY " + floorY);
                System.out.println("[neo search]   margin " + m + (VIA[attempt] && via != null ? " via" : "") + ": " + plan.ticks() + " ticks, " + landed + "/" + flights() + " flights"
                        + (landed < flights() ? " (" + flight(world, src, floorY, land, plan, landed) + ")" : ""));
            }
            if (landed == flights()) {
                return plan;
            }
        }
        return null;
    }

    // how many of the trial flights of a plan land, and how many there are. with the aim exact while a jump is flown
    // (exactAimInJumps) the game flies what the sim flies, and what's left to be wrong is where we stand when it starts: the
    // staging stops within a few hundredths of the spot, not on it. so: from the spot, and from a little off it each way.
    // with the aim left to wobble, sixteen flights with it wobbling the way LookBehavior wobbles it
    static final double[][] EXACT_STARTS = {{0, 0}, {0.03, 0}, {-0.03, 0}, {0, 0.03}, {0, -0.03}};
    // how much of that a plan is tried from (1: all of it). a chain along rims a quarter of a block wide is played from
    // within JumpPilot's STAGE_OFF_EXACT of its start or not at all, and three jumps on is no place for twice that
    static final ThreadLocal<Double> START_SCALE = ThreadLocal.withInitial(() -> 1.0);
    static final double CHAIN_SCALE = 0.5;

    static boolean exact() {
        return baritone.Baritone.settings().exactAimInJumps.value;
    }

    static int flights() {
        return exact() ? EXACT_STARTS.length : FLIGHTS;
    }

    // the i'th trial flight: null when it lands, what went wrong otherwise
    static String flight(CollisionProvider world, BetterBlockPos src, double floorY, Landing land, TungstenSearch.Plan plan, int i) {
        if (!exact()) {
            return flyFrom(world, src, floorY, land, plan, i, JITTER);
        }
        PlayerSim sim = standing(world, src, floorY);
        double startX = sim.x, startZ = sim.z;
        if (!plan.states().isEmpty()) {
            // (from where the plan itself starts: the pilot stands there before it goes, JumpPilot.stageX)
            sim.x = plan.states().get(0).x;
            sim.z = plan.states().get(0).z;
        }
        sim.x += EXACT_STARTS[i][0] * START_SCALE.get();
        sim.z += EXACT_STARTS[i][1] * START_SCALE.get();
        if (i > 0 && (!roomAt(world, sim.x, sim.y, sim.z) || !standsAt(sim))) {
            return null; // (a wall where that start would be, or no floor under it: nobody ends up standing there)
        }
        return fly(sim, land, plan, startX, startZ, i, 0);
    }

    // left alone for a tick, a player put there is still there, on the ground: it's somewhere to stand (not the air beside
    // a fence top, or the low half of a stair under feet that were on the high half)
    private static boolean standsAt(PlayerSim at) {
        PlayerSim probe = at.copy();
        return Keys.step(probe, Keys.release(0F)) && probe.onGround && Math.abs(probe.y - at.y) < 1.0E-6;
    }

    // nothing solid where a player standing at x y z would be
    private static boolean roomAt(CollisionProvider world, double x, double y, double z) {
        baritone.pathing.sim.BoxList boxes = new baritone.pathing.sim.BoxList();
        for (int bx = Mth.floor(x - 0.3); bx <= Mth.floor(x + 0.3); bx++) {
            for (int by = Mth.floor(y) - 1; by <= Mth.floor(y + 1.8); by++) {
                for (int bz = Mth.floor(z - 0.3); bz <= Mth.floor(z + 0.3); bz++) {
                    world.boxes(bx, by, bz, boxes);
                }
            }
        }
        for (int b = 0; b < boxes.size(); b++) {
            if (boxes.get(b, 0) < x + 0.3 && boxes.get(b, 3) > x - 0.3 && boxes.get(b, 2) < z + 0.3 && boxes.get(b, 5) > z - 0.3
                    && boxes.get(b, 1) < y + 1.8 && boxes.get(b, 4) > y + 1.0E-7) {
                return false;
            }
        }
        return true;
    }

    static int landed(CollisionProvider world, BetterBlockPos src, double floorY, Landing land, TungstenSearch.Plan plan, boolean all) {
        int landed = 0;
        for (int i = 0; i < flights(); i++) {
            if (flight(world, src, floorY, land, plan, i) == null) {
                landed++;
            } else if (all) {
                break;
            }
        }
        return landed;
    }

    // a leap along the remembered way (TungstenJumps.trailLeap): the plain search, no margin (a start on the rim of a block
    // round a post is right up against it, and a margin has it stuck in the post), a bigger budget (a run, a touchdown on
    // the way and a second jump are a long plan), and it has to stand most of the wobbly flights, not all: somebody's made
    // this one, and a miss is a put back
    static final long LEAP_BUDGET = 3_000_000;
    static final int LEAP_LANDED = 12;

    // (with the aim exact: from the spot itself and most of the starts beside it)
    static int leapLanded() {
        return exact() ? EXACT_STARTS.length - 1 : LEAP_LANDED;
    }

    public static TungstenSearch.Plan solveLeap(CollisionProvider world, BetterBlockPos src, double floorY, Landing land, TungstenSearch.Region region) {
        TungstenSearch.Plan hop = leapByHops(world, src, floorY, land);
        return hop != null ? hop : solveLeapFull(world, src, floorY, land, region);
    }

    // a run at it hopping off whatever's on the way (HopChain): a few thousand ticks of sim, where the search is millions,
    // and the search doesn't find those. null if there's none that lands often enough
    static TungstenSearch.Plan leapByHops(CollisionProvider world, BetterBlockPos src, double floorY, Landing land) {
        TungstenSearch.Plan hop = HopChain.plan(world, src, floorY, land);
        if (hop != null) {
            int landed = landed(world, src, floorY, land, hop, false);
            if (LOG) {
                System.out.println("[neo search]   leap by hops: " + hop.ticks() + " ticks, " + landed + "/" + flights() + " flights");
            }
            if (landed >= leapLanded()) {
                return hop;
            }
        }
        return null;
    }

    // the full search for a leap
    static TungstenSearch.Plan solveLeapFull(CollisionProvider world, BetterBlockPos src, double floorY, Landing land, TungstenSearch.Region region) {
        TungstenSearch.Plan plan = TungstenSearch.search(standing(world, src, floorY), land, region, QUICK.get() ? QUICK_LEAP_BUDGET * QUICK_SCALE.get() : LEAP_BUDGET, null);
        if (plan == null || plan.ticks() == 0) {
            if (LOG) {
                System.out.println("[neo search]   leap: nothing");
            }
            return null;
        }
        int landed = landed(world, src, floorY, land, plan, false);
        if (LOG) {
            System.out.println("[neo search]   leap: " + plan.ticks() + " ticks, " + landed + "/" + flights() + " flights");
        }
        return landed >= leapLanded() ? plan : null;
    }

    // two neos in one flight: only ever turned up by the plain search with no margin (and then flies fine, the pad in the middle
    // puts it back on track), so that's all it gets, it's a lot of searching for something that's usually not there
    static final long COMBO_BUDGET = 2_000_000;

    public static TungstenSearch.Plan solveCombo(CollisionProvider world, BetterBlockPos src, double floorY, Landing land, TungstenSearch.Region region) {
        TungstenSearch.Plan plan = TungstenSearch.search(standing(world, src, floorY), land, region, QUICK.get() ? QUICK_LEAP_BUDGET * QUICK_SCALE.get() : COMBO_BUDGET, null);
        if (plan == null || plan.ticks() == 0) {
            return null;
        }
        return landed(world, src, floorY, land, plan, true) == flights() ? plan : null;
    }

    static boolean fliesEveryTime(CollisionProvider world, BetterBlockPos src, double floorY, Landing land, TungstenSearch.Plan plan) {
        return fliesEveryTime(world, src, floorY, land, plan, FLIGHTS);
    }

    static boolean fliesEveryTime(CollisionProvider world, BetterBlockPos src, double floorY, Landing land, TungstenSearch.Plan plan, int flights) {
        if (exact()) {
            START_SCALE.set(CHAIN_SCALE);
            try {
                // (from the spot itself and all but one of the starts beside it, like a leap: the pilot tries a plan dry
                // from where it stands before it goes (JumpPilot.fliesFrom), so a start that doesn't fly is one it doesn't
                // go from, not a fall. Dam's chain over the fence post flies from four of the five)
                return flight(world, src, floorY, land, plan, 0) == null && landed(world, src, floorY, land, plan, false) >= flights() - 1;
            } finally {
                START_SCALE.set(1.0);
            }
        }
        for (long seed = 0; seed < flights; seed++) {
            if (flyFrom(world, src, floorY, land, plan, seed, JITTER) != null) {
                return false;
            }
        }
        return true;
    }

    // fly from standing still at src
    static String flyFrom(CollisionProvider world, BetterBlockPos src, double floorY, Landing land, TungstenSearch.Plan plan, long seed, double jitter) {
        PlayerSim sim = standing(world, src, floorY);
        return fly(sim, land, plan, sim.x, sim.z, seed, jitter);
    }

    // standing still at src: in its middle, or wherever in it the floor is (TungstenJumps.standAt)
    static PlayerSim standing(CollisionProvider world, BetterBlockPos src, double floorY) {
        PlayerSim sim = new PlayerSim(PlayerSim.Params.vanilla(), world);
        double[] at = TungstenJumps.standAt(world, src.x, src.y, src.z);
        double[] here = START_AT.get();
        sim.x = here != null ? here[0] : src.x + at[0];
        sim.y = floorY;
        sim.z = here != null ? here[1] : src.z + at[1];
        sim.vy = -0.0784;
        sim.onGround = true;
        return sim;
    }

    // (a third of a tenth: we're already stood where it starts, give or take the last of the slide)
    private static final double HERE_SCALE = 0.35;

    // lands from just as we are now, slide and all, and from a centimetre off to every side: Hell's six blocks across and two
    // down landed from the spot with seven millimetres to spare, and hit the side of the block
    private static boolean solid(SnapshotCollision snap, PlayerSim at, BetterBlockPos src, Landing land, TungstenSearch.Plan plan) {
        PlayerSim live = standing(snap, src, at.y);
        live.vx = at.vx;
        live.vz = at.vz;
        if (fly(live, land, plan, at.x, at.z, 0, 0, true) != null) {
            return false;
        }
        for (int i = 0; i < EXACT_STARTS.length; i++) {
            PlayerSim sim = standing(snap, src, at.y);
            sim.x += EXACT_STARTS[i][0] * HERE_SCALE;
            sim.z += EXACT_STARTS[i][1] * HERE_SCALE;
            if (roomAt(snap, sim.x, sim.y, sim.z) && standsAt(sim) && fly(sim, land, plan, at.x, at.z, i, 0, true) != null) {
                return false;
            }
        }
        return true;
    }

    // where on the block this thread's jumps start from, if not where they usually do (fromHere)
    private static final ThreadLocal<double[]> START_AT = new ThreadLocal<>();

    /**
     * a jump from the very spot the player's stood still on, when the one that was planned from the middle of the block
     * doesn't go from there (two hundredths off it is all it takes for a long one): the same quick look the planner took,
     * from here. a tenth of a second where the search from nothing is seconds, most of the time for no answer
     */
    public static TungstenSearch.Plan fromHere(CollisionProvider world, PlayerSim at, BetterBlockPos src, Landing land) {
        if (land.water() || Math.hypot(at.vx, at.vz) > 0.01) {
            return null;
        }
        SnapshotCollision snap = snapshot(world, src, land, region(src, land));
        START_AT.set(new double[]{at.x, at.z});
        START_SCALE.set(HERE_SCALE);
        QUICK.set(true);
        try {
            TungstenSearch.Plan hop = HopChain.plan(snap, src, at.y, land, p -> solid(snap, at, src, land, p));
            if (hop != null) {
                return hop;
            }
            TungstenSearch.Plan plan = solve(snap, src, at.y, land, region(src, land), null);
            return plan != null && solid(snap, at, src, land, plan) ? plan : null;
        } finally {
            QUICK.set(false);
            START_SCALE.set(1.0);
            START_AT.remove();
        }
    }

    // the executor's pilot flying a searched plan against a player whose aim is off the way LookBehavior's is
    // (randomLooking113, up to a degree either side every tick, and the mouse's 0.15 degree steps). null when it lands
    public static String fly(PlayerSim real, Landing land, TungstenSearch.Plan plan, double startX, double startZ, long seed, double jitter) {
        return fly(real, land, plan, startX, startZ, seed, jitter, false);
    }

    // stood still on the spot, and a centimetre and a bit off it: where the staging leaves us (JumpPilot.STAGE_OFF_EXACT)
    private static final double[][] REHEARSE_FROM = {{0, 0}, {0.01, 0.01}, {-0.01, -0.01}, {0.01, -0.01}, {-0.01, 0.01}};

    /**
     * the jump the rule came up with, flown start to finish by the pilot that'll do it: over to its spot, off it, down and
     * stood still. what the rule says from the middle of the block isn't always there when the pilot asks again from where
     * it's come to a stop. null when it lands every time, what went wrong otherwise
     */
    static String rehearse(CollisionProvider world, BetterBlockPos src, double floorY, Landing land, JumpPolicy.Variant variant, int lowest) {
        for (double[] from : REHEARSE_FROM) {
            PlayerSim sim = standing(world, src, floorY);
            double startX = sim.x, startZ = sim.z;
            sim.x += from[0];
            sim.z += from[1];
            if (!standsAt(sim)) {
                continue;
            }
            JumpPilot pilot = new JumpPilot(land, startX, startZ, variant);
            String went = "timeout";
            for (int t = 0; t < 400; t++) {
                JumpPilot.Decision d = pilot.tick(sim);
                if (d.status() == JumpPilot.Status.DONE) {
                    went = null;
                    break;
                }
                if (d.status() != JumpPilot.Status.PRESS) {
                    went = d.status() + " " + d.why();
                    break;
                }
                if (!Keys.step(sim, d.keys())) {
                    went = "sim: " + sim.failure();
                    break;
                }
                if (sim.y < lowest - 3) {
                    went = "fell";
                    break;
                }
            }
            if (went != null) {
                return went;
            }
        }
        return null;
    }

    // now: straight off from where it is, no going over to the plan's own start first
    private static String fly(PlayerSim real, Landing land, TungstenSearch.Plan plan, double startX, double startZ, long seed, double jitter, boolean now) {
        Random rnd = new Random(seed);
        JumpPilot pilot = new JumpPilot(land, startX, startZ, JumpPolicy.Variant.EDGE);
        if (now) {
            pilot.track(plan);
        } else {
            pilot.fallback(plan);
        }
        float yaw = 0F;
        for (int t = 0; t < 400; t++) {
            JumpPilot.Decision d = pilot.tick(real);
            if (d.status() == JumpPilot.Status.DONE) {
                return null;
            }
            if (d.status() != JumpPilot.Status.PRESS) {
                return d.status() + " " + d.why() + " at " + SimState.of(real);
            }
            PlayerSim.Controls k = d.keys();
            if (FLY_DEBUG) {
                System.out.println("[fly] " + t + " " + SimState.of(real) + " " + k + " |" + pilot.lastWork + " variant " + pilot.variantNow());
            }
            double r = rnd.nextDouble() - 0.5;
            if (Math.abs(r) < 0.1) {
                r *= 4;
            }
            float desired = k.moveYaw() + (float) ((rnd.nextDouble() - 0.5) * 0.01 + r * jitter);
            yaw += Math.round(Mth.wrapDegrees(desired - yaw) / 0.15F) * 0.15F;
            if (!Keys.step(real, new PlayerSim.Controls(k.forward(), k.left(), k.jump(), k.sprint(), yaw, yaw))) {
                return "sim: " + real.failure();
            }
            if (real.y < Math.min(land.y(), floorOf(plan)) - 3) {
                return "fell at " + SimState.of(real);
            }
        }
        return "timeout";
    }

    private static double floorOf(TungstenSearch.Plan plan) {
        double low = Double.MAX_VALUE;
        for (SimState s : plan.states()) {
            low = Math.min(low, s.y);
        }
        return low;
    }
}
