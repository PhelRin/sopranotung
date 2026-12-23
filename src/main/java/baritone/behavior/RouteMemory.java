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

package baritone.behavior;

import baritone.Baritone;
import baritone.api.utils.BetterBlockPos;
import baritone.api.utils.Helper;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// the way through a course, remembered. every cell the player stands on goes onto a trail (the bot's or yours: playing a
// level by hand teaches it the way too), with the loops taken out and the bits after a fall dropped when the server puts
// you back. the trails, and how each Tungsten jump really went, are kept in the world's Baritone folder, so they're still
// there next session. a search towards a goal some trail goes past follows that trail (Settings.useRouteMemory): its cells
// cost less, and the part path it takes when it can't see all the way is the furthest it got along the trail, not the
// nearest it got to the goal as the crow flies (on a course that winds away from its finish first, that one's a dead end)
public final class RouteMemory {

    // how many trails a world keeps (the oldest goes), and how long one gets
    static final int MAX_TRAILS = 64, MAX_CELLS = 20_000;
    // a trail shorter than this isn't worth keeping
    static final int MIN_CELLS = 8;
    // how often the current trail is written out, in ticks (and whenever a goal is reached, and leaving the world)
    static final int SAVE_TICKS = 600;
    // a teleport this soon after the last one is a level's start settling in, see FallFloor
    static final int SETTLE_TICKS = 60;

    private static final Gson GSON = new GsonBuilder().create();

    private static final class Trail {
        final LongArrayList cells = new LongArrayList();
        // laid down from a recording (#routes learn): somebody playing it, put back where the server put them back. what
        // these stand on is what the course is (see floors)
        boolean learned;
    }

    private static final List<Trail> TRAILS = new ArrayList<>();
    private static final Map<Long, int[]> JUMPS = new HashMap<>();
    // how far from where we are the end of a trail that stops short has to be, for it to be followed
    static final int FAR_ENOUGH = 5;
    // how many times a guide is given from the same spot, for one goal
    static final int GUIDE_TRIES = 3;
    // SOPRANO_GUIDE_LOG: which remembered ways were looked at for a guide, into the log
    private static final boolean GUIDE_LOG = System.getenv("SOPRANO_GUIDE_LOG") != null;
    private static final Long2IntOpenHashMap ASKED_FROM = new Long2IntOpenHashMap();

    // somewhere new to go: every spot gets its tries again
    public static synchronized void newGoal() {
        ASKED_FROM.clear();
    }

    // where the bot has stood with no way on and had to step off to be put back, this time in this world: a trail that goes
    // through one is a way to a dead end, whoever laid it (Chess (harder)'s recording goes from stop 2 down onto the floor
    // under the course, where you fell: followed from anywhere but the black wool, that's where the bot went, and stood there
    // a minute, and was put back, and went there again)
    private static final it.unimi.dsi.fastutil.longs.LongOpenHashSet DEAD_ENDS = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();

    public static synchronized void deadEnd(BetterBlockPos at) {
        if (at != null && DEAD_ENDS.add(net.minecraft.core.BlockPos.asLong(at.x, at.y, at.z))) {
            GUIDES.clear();
        }
    }

    private static boolean throughDeadEnd(LongArrayList cells, int from, int to) {
        if (DEAD_ENDS.isEmpty()) {
            return false;
        }
        for (int i = from; i <= to; i++) {
            long c = cells.getLong(i);
            int x = net.minecraft.core.BlockPos.getX(c), y = net.minecraft.core.BlockPos.getY(c), z = net.minecraft.core.BlockPos.getZ(c);
            for (long d : DEAD_ENDS) {
                if (near(d, x, y, z, 1)) {
                    return true;
                }
            }
        }
        return false;
    }
    private static Object world;
    private static Path file;
    private static boolean dirty;
    private static int ticks;
    // a teleport within this many ticks of stepping onto a block is that block putting us back (FallFloor.JUST_STEPPED)
    static final int PUT_BACK_TICKS = 40;
    // higher than this over where a flight left the ground is more than any jump: flown (or launched)
    static final double FLY_RISE = 1.8;
    // and lower than this under it, a fall (not a jump down a block or two onto the next one)
    static final double FALL_DROP = 3;
    // a tick in the air where the speed up drops by less than this (gravity: 0.08) is flying, and this many in a row is a
    // flight (a head hitting a ceiling stops it dead once, and that's not)
    static final double FLY_DVY = 0.04;
    static final int FLY_TICKS = 3;
    static final double FLY_ACROSS = 4.0;
    // a loop that went is put back (Layer.uncut) only this many cells after it went: round the block it came back onto
    static final int UNCUT_SINCE = 4;
    // on the ground for no more ticks than this and up again higher than a jump goes: a bounce
    static final int BOUNCE_TICKS = 2;
    // the player, laying down trails as they go
    private static Layer live = new Layer();

    private RouteMemory() {}

    // lays trails down from one run, tick by tick: the player's (live) or a recording's (learn)
    private static final class Layer {
        Trail current;
        long lastCell = Long.MIN_VALUE;
        double lastX, lastY, lastZ = Double.NaN;
        int sinceTeleport, cellTicks;
        // put back onto this cell of the trail: what's after it goes, once we see where we end up
        int pendingCut = -1;
        boolean lastGrounded;

        // airborne since leaving the trail, and how far up it got: a rise more than a jump's (flying, a fly back up after a
        // fall) that comes down on or by somewhere already on the trail is a way back there, like walking back
        boolean airborne;
        double takeoffY, peakY, standY;
        // flown since leaving the ground (see step)
        boolean flight, flewFlying;
        int flatTicks;
        double standX, standZ, takeoffX, takeoffZ;
        double lastVy = Double.NaN;
        // what the last walk back onto the trail took off the end of it (a loop, see below), and where it was taken off:
        // put back on if the player then flies to somewhere along it
        LongArrayList cutCells;
        int cutAt;
        // pendingCut is from coming down by the trail after a fall (not a teleport), the cell that was, and the ticks on
        // the ground since
        boolean pendingByFall;
        long pendingCell;
        int pendingGrounded;

        // grounded: standing on something; floating: in water or on a ladder (swimming up a hanging water block, climbing):
        // both are cells of the way
        void step(double x, double y, double z, int fx, int fy, int fz, boolean grounded, boolean floating) {
            sinceTeleport++;
            // in the air and not coming down the way anything thrown does (gravity takes 0.08 a tick off the speed up):
            // flying, a few ticks of it. a fly over a gap isn't a jump anybody can follow (Chess (harder) after stop 2)
            double vy = Double.isNaN(lastZ) ? Double.NaN : y - lastY;
            if (!grounded && !floating && airborne && !Double.isNaN(vy) && !Double.isNaN(lastVy) && vy - lastVy > -FLY_DVY) {
                if (++flatTicks >= FLY_TICKS) {
                    flight = true;
                }
            } else {
                flatTicks = 0;
            }
            lastVy = vy;
            if (!Double.isNaN(lastZ)) {
                double dx = x - lastX, dz = z - lastZ;
                if (dx * dx + dz * dz > 16 || y - lastY > 2.5) {
                    // put back on a checkpoint after a fall (somewhere on the trail: what came after it was the way that
                    // didn't work), or somewhere new (a level's start, a /tp): a new trail
                    // (a put back comes after falling, off the ground or down below, or the moment we stepped onto
                    // something that does it; standing somewhere a while and then a teleport is a restart, or a /tp: the
                    // trail so far stays as it is, it's still the way)
                    boolean settling = sinceTeleport < SETTLE_TICKS;
                    boolean putBack = !lastGrounded || lastY < y - 1 || cellTicks <= PUT_BACK_TICKS;
                    sinceTeleport = 0;
                    int at = current == null || settling || !putBack ? -1 : indexNear(current.cells, new BetterBlockPos(fx, fy, fz), 1);
                    if (at >= 0) {
                        // (not cut yet: some servers put you back and then send you flying back up to where you got to,
                        // see the first cell stood on after)
                        pendingCut = at;
                        pendingByFall = false;
                    } else {
                        pendingCut = -1;
                        newTrail();
                    }
                    lastCell = Long.MIN_VALUE;
                }
            }
            lastX = x;
            lastY = y;
            lastZ = z;
            lastGrounded = grounded || floating;
            cellTicks++;
            if (grounded || floating) {
                pendingGrounded++;
            }
            boolean flew = false, fell = false;
            boolean flown = false;
            if (!grounded && !floating) {
                if (!airborne) {
                    airborne = true;
                    flight = false;
                    flatTicks = 0;
                    takeoffY = peakY = standY;
                    takeoffX = standX;
                    takeoffZ = standZ;
                }
                peakY = Math.max(peakY, y);
            } else if (airborne) {
                airborne = false;
                flew = peakY - takeoffY > FLY_RISE;
                fell = y < takeoffY - FALL_DROP;
                // (across further than a jump goes, to somewhere no lower: flown over something. flying back up after a
                // miss is FLY_RISE's, below)
                flown = flight && Math.hypot(x - takeoffX, z - takeoffZ) > FLY_ACROSS && y > takeoffY - 1;
                flewFlying = flight;
                flight = false;
            }
            if (grounded || floating) {
                standX = x;
                standY = y;
                standZ = z;
            }
            if (grounded || floating) {
                long cell = net.minecraft.core.BlockPos.asLong(fx, fy, fz);
                if (cell != lastCell) {
                    lastCell = cell;
                    cellTicks = 0;
                    if (current == null) {
                        newTrail();
                    }
                    if (pendingCut >= 0 && near(current.cells.getLong(pendingCut), fx, fy, fz, 1)) {
                        // still on the checkpoint we were put back on (a level's start pad, before it launches you): where
                        // we go from here says what to keep
                        return;
                    }
                    if (pendingCut >= 0) {
                        // the first cell after a put back: further on along the trail (launched back up to the last
                        // checkpoint, the way CubeCraft's Endurance does it) keeps the trail up to there; anywhere else, what
                        // came after the checkpoint we were put back on goes
                        int on = -1;
                        long back = current.cells.getLong(pendingCut);
                        boolean away = Math.abs(net.minecraft.core.BlockPos.getX(back) - fx) > 3 || Math.abs(net.minecraft.core.BlockPos.getY(back) - fy) > 3
                                || Math.abs(net.minecraft.core.BlockPos.getZ(back) - fz) > 3;
                        for (int i = current.cells.size() - 1; away && i > pendingCut; i--) {
                            long c = current.cells.getLong(i);
                            if (Math.abs(net.minecraft.core.BlockPos.getX(c) - fx) <= 1 && Math.abs(net.minecraft.core.BlockPos.getY(c) - fy) <= 1
                                    && Math.abs(net.minecraft.core.BlockPos.getZ(c) - fz) <= 1) {
                                on = i;
                                break;
                            }
                        }
                        // down onto slime the way has been over before, off the end of the way so far, and up off it
                        // higher than the first time: a course that comes back round to the same slime from higher up
                        // for the bigger bounce (Endurance 2). what's between is the way, not a miss: it stays, and the
                        // slime is on it twice
                        boolean again = pendingByFall && on < 0 && flew && !flewFlying && pendingGrounded <= BOUNCE_TICKS + 1
                                && pendingCut + 1 < current.cells.size() && fy > net.minecraft.core.BlockPos.getY(current.cells.getLong(pendingCut + 1));
                        if (again) {
                            if (current.cells.indexOf(pendingCell) < 0 && current.cells.size() < MAX_CELLS) {
                                current.cells.add(pendingCell);
                            }
                        } else {
                            current.cells.size((on >= 0 ? on : pendingCut) + 1);
                        }
                        pendingCut = -1;
                        dirty = true;
                    }
                    if ((flew || fell || flown) && pendingCut < 0) {
                        // came down by somewhere earlier on the trail after a flight or a fall (flown back up after a miss,
                        // fallen down to a lower part of the course): like a put back, where we go from here says what to
                        // keep (flown back up to where we fell from keeps the way between; on from here, it goes)
                        boolean back = false;
                        for (int i = current.cells.size() - 1; i >= 0; i--) {
                            if (near(current.cells.getLong(i), fx, fy, fz, 1)) {
                                if (i < current.cells.size() - 2) {
                                    pendingCut = i;
                                    pendingByFall = true;
                                    pendingCell = cell;
                                    pendingGrounded = 0;
                                    return;
                                }
                                back = true;
                                break;
                            }
                        }
                        boolean flying = flown;
                        for (int i = current.cells.size() - 1; flying && !back && i >= 0; i--) {
                            back = near(current.cells.getLong(i), fx, fy, fz, 2);
                        }
                        if (flying && !back && uncut(fx, fy, fz)) {
                            back = true;
                        }
                        if (flying && !back && !current.cells.isEmpty()) {
                            // flown on somewhere new (across a gap, or up off the floor under a course and onto a part of it
                            // not on the way yet): the way so far stops where we took off, and a new one starts here
                            newTrail();
                        }
                    }
                    int seen = current.cells.indexOf(cell);
                    if (seen >= 0) {
                        // back where we were: the loop since then goes. kept by: a course that winds round and comes back
                        // past a block it has been on is one jump away from being a loop (Endurance 2: all the way round
                        // and up, a jump down the wrong side onto the checkpoint, and a fly back to where that was)
                        LongArrayList cut = new LongArrayList(current.cells.subList(seen + 1, current.cells.size()));
                        if (cutCells != null && cutAt > seen && cutAt <= current.cells.size()) {
                            cut.size(cutAt - seen - 1);
                            cut.addAll(cutCells);
                        }
                        if (!cut.isEmpty()) {
                            cutCells = cut;
                            cutAt = seen + 1;
                        }
                        current.cells.size(seen + 1);
                    } else if (current.cells.size() < MAX_CELLS) {
                        current.cells.add(cell);
                        dirty = true;
                    }
                }
            }
        }

        // flown to (by) a cell of the loop that went: that much of the loop is the way after all, and it's back
        boolean uncut(int fx, int fy, int fz) {
            if (cutCells == null || current == null || current.cells.size() < cutAt || current.cells.size() > cutAt + UNCUT_SINCE) {
                return false;
            }
            for (int j = cutCells.size() - 1; j >= 0; j--) {
                if (near(cutCells.getLong(j), fx, fy, fz, 1)) {
                    current.cells.size(cutAt);
                    current.cells.addAll(cutCells.subList(0, j + 1));
                    cutCells = null;
                    dirty = true;
                    return true;
                }
            }
            return false;
        }

        void newTrail() {
            cutCells = null;
            if (current != null && current.cells.size() < MIN_CELLS) {
                TRAILS.remove(current);
            }
            current = new Trail();
            TRAILS.add(current);
            // the oldest of the bot's own runs go: never one learned from a recording. (the oldest of all went, and they're
            // the first in the file: after a few dozen runs of its own the bot had forgotten six levels' recordings, and
            // Desert didn't get off its start)
            int own = 0;
            for (Trail t : TRAILS) {
                if (!t.learned) {
                    own++;
                }
            }
            for (int i = 0; own > MAX_TRAILS && i < TRAILS.size(); ) {
                Trail t = TRAILS.get(i);
                if (!t.learned && t != current) {
                    TRAILS.remove(i);
                    own--;
                } else {
                    i++;
                }
            }
        }

        void done() {
            if (current != null && current.cells.size() < MIN_CELLS) {
                TRAILS.remove(current);
            }
            current = null;
        }
    }

    // every tick, with the player, where the cells are (playerFeet: a slab or a head counts as the cell over it), whether
    // they're on the ground, and the world's Baritone folder (null: none, nothing kept)
    public static void tick(Object level, Path worldDir, double x, double y, double z, BetterBlockPos feet, boolean grounded) {
        tick(level, worldDir, x, y, z, feet, grounded, false);
    }

    // a tick's step, kept back while a search thread is in here putting a guide together (tens of ms, and the game thread
    // waited on it: the biggest of the stutters left). game thread only
    private record Step(Object level, Path worldDir, double x, double y, double z, BetterBlockPos feet, boolean grounded, boolean floating) {}
    private static final java.util.ArrayDeque<Step> STEPS = new java.util.ArrayDeque<>();
    // how many threads are in (or waiting to get into) one of the slow parts
    private static final java.util.concurrent.atomic.AtomicInteger BUSY = new java.util.concurrent.atomic.AtomicInteger();

    public static void tick(Object level, Path worldDir, double x, double y, double z, BetterBlockPos feet, boolean grounded, boolean floating) {
        STEPS.add(new Step(level, worldDir, x, y, z, feet, grounded, floating));
        if (BUSY.get() > 0 && STEPS.size() < 100) {
            return; // next tick, or the one after: the trail's the same, a tick or two later
        }
        synchronized (RouteMemory.class) {
            Step st;
            while ((st = STEPS.poll()) != null) {
                tick0(st.level(), st.worldDir(), st.x(), st.y(), st.z(), st.feet(), st.grounded(), st.floating());
            }
        }
    }

    private static void tick0(Object level, Path worldDir, double x, double y, double z, BetterBlockPos feet, boolean grounded, boolean floating) {
        if (level != world) {
            save();
            world = level;
            load(worldDir == null ? null : worldDir.resolve("routes.json"));
            live = new Layer();
            ASKED_FROM.clear();
            DEAD_ENDS.clear();
        }
        live.step(x, y, z, feet.x, feet.y, feet.z, grounded, floating);
        if (++ticks % SAVE_TICKS == 0) {
            save();
        }
    }

    // a run played before (a #record recording's trace: x y z, and 1 on the ground, 2 in water or on a ladder, 0 in the air, a tick at a time), laid down as trails in
    // this world, moved by dx dy dz (a map rebuilt somewhere else). how many cells it came to
    public static synchronized int learn(List<double[]> ticks, int dx, int dy, int dz) {
        Layer l = new Layer();
        int before = cellCount();
        java.util.Set<Trail> had = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        had.addAll(TRAILS);
        for (double[] t : ticks) {
            double x = t[0] + dx, y = t[1] + dy, z = t[2] + dz;
            // (the cell the feet are in, the way playerFeet has it: a slab's top or a head is the cell over it)
            l.step(x, y, z, (int) Math.floor(x), (int) Math.floor(y + 0.1251), (int) Math.floor(z), t[3] == 1, t[3] == 2);
        }
        l.done();
        for (Trail t : TRAILS) {
            if (!had.contains(t)) {
                t.learned = true;
            }
        }
        dirty = true;
        trailVersion++;
        return cellCount() - before;
    }

    // the ways a recording's ticks come to, in the recording's own coordinates and without remembering any of them
    static synchronized List<long[]> waysOf(List<double[]> ticks) {
        List<Trail> had = new ArrayList<>(TRAILS);
        boolean was = dirty;
        int version = trailVersion;
        learn(ticks, 0, 0, 0);
        List<long[]> out = new ArrayList<>();
        for (Trail t : TRAILS) {
            if (had.stream().noneMatch(h -> h == t)) {
                out.add(t.cells.toLongArray());
            }
        }
        TRAILS.clear();
        TRAILS.addAll(had);
        GUIDES.clear();
        dirty = was;
        trailVersion = version;
        return out;
    }

    // a trail as it is, cell by cell (tests and tools: a routes.json's trail checked offline)
    public static synchronized void remember(List<BetterBlockPos> cells) {
        Trail t = new Trail();
        for (BetterBlockPos p : cells) {
            t.cells.add(net.minecraft.core.BlockPos.asLong(p.x, p.y, p.z));
        }
        t.learned = true; // (a routes.json's trail checked offline: the recording's, as a rule)
        TRAILS.add(t);
        GUIDES.clear();
        trailVersion++;
    }

    private static int cellCount() {
        int n = 0;
        for (Trail t : TRAILS) {
            n += t.cells.size();
        }
        return n;
    }

    private static boolean near(long c, int x, int y, int z, int reach) {
        return Math.abs(net.minecraft.core.BlockPos.getX(c) - x) <= reach && Math.abs(net.minecraft.core.BlockPos.getY(c) - y) <= 1
                && Math.abs(net.minecraft.core.BlockPos.getZ(c) - z) <= reach;
    }

    private static int indexNear(LongArrayList cells, BetterBlockPos p, int reach) {
        for (int i = cells.size() - 1; i >= 0; i--) {
            long c = cells.getLong(i);
            if (Math.abs(net.minecraft.core.BlockPos.getX(c) - p.x) <= reach && Math.abs(net.minecraft.core.BlockPos.getY(c) - p.y) <= 1
                    && Math.abs(net.minecraft.core.BlockPos.getZ(c) - p.z) <= reach) {
                return i;
            }
        }
        return -1;
    }

    // how a Tungsten jump from src to dest went in the game
    private static long lastMissed, lastMissedAt;

    public static synchronized void jumped(BetterBlockPos src, BetterBlockPos dest, boolean landed) {
        long key = jumpKey(src.x, src.y, src.z, dest.x, dest.y, dest.z);
        JUMP_NAMES.putIfAbsent(key, src.x + " " + src.y + " " + src.z + ">" + dest.x + " " + dest.y + " " + dest.z);
        if (!landed) {
            // (told twice of the one miss, by the jump itself and by the put back it ended in)
            long now = System.currentTimeMillis();
            if (key == lastMissed && now - lastMissedAt < 2000) {
                return;
            }
            lastMissed = key;
            lastMissedAt = now;
        }
        int[] v = JUMPS.computeIfAbsent(key, k -> new int[2]);
        v[landed ? 0 : 1]++;
        dirty = true;
    }

    // what that's worth in extra cost, in ticks: a jump that's never once landed in the game, and missed a few times, is one
    // to go round if there's another way (the sim said yes, the game keeps saying no)
    public static double penalty(int x, int y, int z, int tx, int ty, int tz) {
        if (JUMPS.isEmpty() || !Baritone.settings().useRouteMemory.value) {
            return 0;
        }
        int[] v;
        synchronized (RouteMemory.class) {
            v = JUMPS.get(jumpKey(x, y, z, tx, ty, tz));
        }
        // (from the first miss: a miss on a parkour course is a fall and a trip back, one is enough to try the other way when
        // there's one about as good. a jump that's landed plenty and missed once costs next to nothing)
        if (v == null || v[1] < 1) {
            return 0;
        }
        if (v[0] == 0 && v[1] >= NEVER_LANDS) {
            return NEVER_PENALTY; // (missed every time, never once landed: whatever the sim says, it's not a way, go round)
        }
        double missRate = v[1] / (double) (v[0] + v[1]);
        return missRate * MISS_PENALTY * Math.min(v[1], 5);
    }

    /** How often that jump's been missed in the game, when it's never once landed; 0 when it has. */
    public static int neverLanded(int x, int y, int z, int tx, int ty, int tz) {
        if (JUMPS.isEmpty() || !Baritone.settings().useRouteMemory.value) {
            return 0;
        }
        synchronized (RouteMemory.class) {
            int[] v = JUMPS.get(jumpKey(x, y, z, tx, ty, tz));
            return v == null || v[0] > 0 ? 0 : v[1];
        }
    }

    static final double MISS_PENALTY = 20;
    // missed this many times in the game and never landed: as good as no jump at all
    static final int NEVER_LANDS = 4;
    static final double NEVER_PENALTY = 100_000;

    private static long jumpKey(int x, int y, int z, int tx, int ty, int tz) {
        return net.minecraft.core.BlockPos.asLong(x, y, z) * 31 + net.minecraft.core.BlockPos.asLong(tx, ty, tz);
    }

    // the way from start towards goal along a trail: each of its cells from the one by the start on, with how far along it
    // is (1 for the next cell, and up). to the goal if a trail goes past it after going past the start (the shortest such
    // way); otherwise to the far end of the trail that got furthest on from here (as far as we got last time: on a course
    // that winds, how near the goal the trail came says nothing, the end of it is where we were stuck, and on from there is
    // where to look). null when no trail goes past the start
    // what the trail the way is on stands on and climbs (the blocks in and under its cells, as far as they're loaded), or
    // null if none of it is loaded: on a course where most blocks put you back (a dam's glass, a pillar of the wrong wood),
    // the ones the trail went over are the ones that don't. (but not something it only went over once or twice that's
    // all over the place round it: a recording made in a practice mode, where nothing puts you back, has the odd cell down
    // on the dam's glass, and a block there's only a couple of on the course, a coloured block the way goes over once, is
    // still the course)
    public static java.util.Set<net.minecraft.world.level.block.Block> floors(Guide g, baritone.pathing.movement.CalculationContext ctx) {
        int low = Integer.MAX_VALUE;
        for (long c : g.cells()) {
            low = Math.min(low, net.minecraft.core.BlockPos.getY(c));
        }
        java.util.Set<net.minecraft.world.level.block.Block> out = null;
        // the recordings of this course, if there are any (a trail of the bot's own may have stood on what put it back,
        // or be one stretch of the course and not the rest), or else the trail the way is on
        long c0 = g.cell(0);
        for (long[] whole : learnedNear(net.minecraft.core.BlockPos.getX(c0), net.minecraft.core.BlockPos.getZ(c0))) {
            java.util.Set<net.minecraft.world.level.block.Block> f = floorsMemo(whole, ctx);
            if (f != null) {
                if (out == null) {
                    out = new java.util.HashSet<>();
                }
                out.addAll(f);
            }
        }
        if (out == null) {
            // no recording of this course: the bot's own trail. what it stood on is this search's floors, but not a course's
            // for after (a run of the Lab's section 15 made the Sky tower's purpur, sixty blocks back, somewhere no path
            // could land, and the full run stopped there)
            out = floorsMemo(g.whole(), ctx);
            if (out != null) {
                lastFloors = java.util.Set.of();
            }
            return out;
        }
        lastFloors = out;
        lastLow = low;
        lastFloorsX = net.minecraft.core.BlockPos.getX(g.cell(0));
        lastFloorsZ = net.minecraft.core.BlockPos.getZ(g.cell(0));
        return out;
    }

    private static final java.util.Map<Long, java.util.Set<net.minecraft.world.level.block.Block>> FLOORS_MEMO = new java.util.concurrent.ConcurrentHashMap<>();

    private static java.util.Set<net.minecraft.world.level.block.Block> floorsMemo(long[] whole, baritone.pathing.movement.CalculationContext ctx) {
        long key = whole.length == 0 ? 0 : whole[0] * 31 + whole.length;
        java.util.Set<net.minecraft.world.level.block.Block> out = FLOORS_MEMO.get(key);
        if (out == null) {
            out = floorsOf(whole, ctx);
            if (out == null) {
                return null;
            }
            if (FLOORS_MEMO.size() > 64) {
                FLOORS_MEMO.clear();
            }
            FLOORS_MEMO.put(key, out);
        }
        return out;
    }

    /** Whether there's a recording (#routes learn) of a course round x z. */
    public static boolean recordedNear(int x, int z) {
        return !learnedNear(x, z).isEmpty();
    }

    // every learned trail with a cell within LEARNED_NEAR across of x z
    private static synchronized List<long[]> learnedNear(int x, int z) {
        List<long[]> out = new ArrayList<>();
        for (Trail t : TRAILS) {
            if (!t.learned) {
                continue;
            }
            for (int i = 0; i < t.cells.size(); i++) {
                long c = t.cells.getLong(i);
                if (Math.abs(net.minecraft.core.BlockPos.getX(c) - x) <= LEARNED_NEAR && Math.abs(net.minecraft.core.BlockPos.getZ(c) - z) <= LEARNED_NEAR) {
                    out.add(t.cells.toLongArray());
                    break;
                }
            }
        }
        return out;
    }

    static final int LEARNED_NEAR = 8;

    static java.util.Set<net.minecraft.world.level.block.Block> floorsOf(long[] whole, baritone.pathing.movement.CalculationContext ctx) {
        java.util.Map<net.minecraft.world.level.block.Block, Integer> count = new java.util.HashMap<>();
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (long c : whole) {
            int x = net.minecraft.core.BlockPos.getX(c), y = net.minecraft.core.BlockPos.getY(c), z = net.minecraft.core.BlockPos.getZ(c);
            minX = Math.min(minX, x);
            maxX = Math.max(maxX, x);
            minY = Math.min(minY, y);
            maxY = Math.max(maxY, y);
            minZ = Math.min(minZ, z);
            maxZ = Math.max(maxZ, z);
            for (int dy = 0; dy >= -1; dy--) {
                net.minecraft.world.level.block.state.BlockState s = ctx.get(x, y + dy, z);
                if (!s.isAir()) {
                    count.merge(s.getBlock(), 1, Integer::sum);
                }
            }
        }
        if (count.isEmpty()) {
            return null;
        }
        // how many of each of the rare ones there are round the trail (a few blocks out, and down to the floor under it)
        java.util.Map<net.minecraft.world.level.block.Block, Integer> around = new java.util.HashMap<>();
        count.forEach((b, n) -> {
            if (n < FLOOR_CELLS) {
                around.put(b, 0);
            }
        });
        if (!around.isEmpty() && (long) (maxX - minX + 7) * (maxY - minY + 13) * (maxZ - minZ + 7) <= FLOOR_SCAN) {
            for (int x = minX - 3; x <= maxX + 3; x++) {
                for (int z = minZ - 3; z <= maxZ + 3; z++) {
                    for (int y = minY - 10; y <= maxY + 2; y++) {
                        net.minecraft.world.level.block.Block b = ctx.get(x, y, z).getBlock();
                        Integer n = around.get(b);
                        if (n != null) {
                            around.put(b, n + 1);
                        }
                    }
                }
            }
        }
        java.util.Set<net.minecraft.world.level.block.Block> out = new java.util.HashSet<>();
        count.forEach((b, n) -> {
            Integer all = around.get(b);
            if (n >= FLOOR_CELLS || all == null || all <= Math.max(FLOOR_PLENTY, n * FLOOR_RARE)) {
                out.add(b);
            }
        });
        return out;
    }

    // a block the trail went over fewer times than FLOOR_CELLS is only one it stands on if there are no more than this many
    // times as many of them round it (the dam's glass: two cells of the trail, hundreds of blocks)
    static final int FLOOR_RARE = 12;
    // (a course's few dozen heads or slabs, of which the trail stood on one or two, are still the course: it takes more
    // of them than this round it, the dam's hundreds of glass blocks, to be the stuff in between)
    static final int FLOOR_PLENTY = 64;
    // (and only looked for in no more than this many cells round the trail)
    static final long FLOOR_SCAN = 4_000_000;

    static final int FLOOR_CELLS = 3;

    private static volatile java.util.Set<net.minecraft.world.level.block.Block> lastFloors = java.util.Set.of();
    private static volatile int lastFloorsX, lastFloorsZ, lastLow = Integer.MAX_VALUE;

    // how low the trail we're on goes (Integer.MAX_VALUE if we're not on one round x z): a reset lower down than that is no
    // reason to keep above where the trail goes
    public static int trailLow(double x, double z) {
        return Math.abs(x - lastFloorsX) <= 128 && Math.abs(z - lastFloorsZ) <= 128 ? lastLow : Integer.MAX_VALUE;
    }

    // what the trail we were last on stands on, if it's round x z (null if not): a search the trail's given up on (it kept
    // failing from here, GUIDE_TRIES) is still on that course, and the course is still glass but for the wool
    public static java.util.Set<net.minecraft.world.level.block.Block> floorsNear(double x, double z) {
        return !lastFloors.isEmpty() && Math.abs(x - lastFloorsX) <= FLOORS_NEAR && Math.abs(z - lastFloorsZ) <= FLOORS_NEAR ? lastFloors : null;
    }

    // how far from where the last recorded course's guide started its floors still count with no guide. (128 reached from
    // Hell's row of the Lab's levels into the Lab itself)
    static final int FLOORS_NEAR = 64;

    // the trail we're on (the last one planned along, if it's round x z) stands on block: so it isn't what puts us back
    public static boolean trailFloor(net.minecraft.world.level.block.Block block, double x, double z) {
        return Math.abs(x - lastFloorsX) <= 128 && Math.abs(z - lastFloorsZ) <= 128 && lastFloors.contains(block);
    }

    // a path from here failed (a jump missed, a move that took too long, no path at all): see guide
    public static synchronized void failedFrom(BetterBlockPos at) {
        if (at == null) {
            return;
        }
        int n = ASKED_FROM.addTo(net.minecraft.core.BlockPos.asLong(at.x, at.y, at.z), 1) + 1;
        if (n == GUIDE_TRIES) {
            baritone.api.utils.Helper.HELPER.logDebug("The way we went before isn't working from here, finding another");
        }
    }

    // the last few guides worked out, for a couple of seconds: planning ahead asks for one from the same spot to the same goal
    // again and again, and putting one together (the joins especially) is tens of ms of the game thread
    private record Memo(Guide guide, long at, int asked) {}
    private static final java.util.Map<Long, Memo> GUIDES = new java.util.HashMap<>();
    private static final long GUIDE_MEMO_MS = 2000;

    public static Guide guide(BetterBlockPos start, BetterBlockPos goal) {
        if (!Baritone.settings().useRouteMemory.value) {
            return null;
        }
        BUSY.incrementAndGet();
        try {
            return guideLocked(start, goal);
        } finally {
            BUSY.decrementAndGet();
        }
    }

    private static synchronized Guide guideLocked(BetterBlockPos start, BetterBlockPos goal) {
        long k = net.minecraft.core.BlockPos.asLong(start.x, start.y, start.z) * 31 + net.minecraft.core.BlockPos.asLong(goal.x, goal.y, goal.z);
        int asked = ASKED_FROM.get(net.minecraft.core.BlockPos.asLong(start.x, start.y, start.z));
        long now = System.currentTimeMillis();
        Memo m = GUIDES.get(k);
        if (m != null && now - m.at() < GUIDE_MEMO_MS && m.asked() == asked) {
            return m.guide();
        }
        if (GUIDES.size() > 64) {
            GUIDES.clear();
        }
        Guide made = guide0(start, goal);
        GUIDES.put(k, new Memo(made, now, asked));
        return made;
    }

    private static Guide guide0(BetterBlockPos start, BetterBlockPos goal) {
        // the ways learned from recordings first (somebody went that way on purpose), then the ones the bot's own runs left
        // (which go wherever it wandered: a dead end it tried, the way round it took when it couldn't do a jump)
        // (a learned one that gets there; else whatever does, the bot's own runs' too; else the learned one that stops short)
        Guide g = guide(start, goal, true);
        if (g != null && g.reachesGoal()) {
            return g;
        }
        Guide any = guide(start, goal, false);
        return any != null && (any.reachesGoal() || g == null) ? any : g;
    }

    private static Guide guide(BetterBlockPos start, BetterBlockPos goal, boolean learnedOnly) {
        // failed from the same spot over and over (for the same goal): the way it went doesn't work from here (the trail's
        // next jump keeps failing, or it went somewhere that's a dead end), so the search is on its own. (failed, not
        // asked: planning ahead asks from the same spot a dozen times a jump, and a way that's working got dropped)
        int asked = ASKED_FROM.get(net.minecraft.core.BlockPos.asLong(start.x, start.y, start.z));
        if (asked >= GUIDE_TRIES) {
            return null;
        }
        LongArrayList bestCells = null;
        int bestS = -1, bestEnd = -1;
        boolean bestReaches = false;
        // (the ones that stop short, each joined on along whatever crosses it to the goal, if anything does: see below)
        long[] joinedBest = null;
        int joinedS = -1;
        LongArrayList joinedCells = null;
        for (Trail t : TRAILS) {
            if (learnedOnly && !t.learned) {
                continue;
            }
            LongArrayList cells = t.cells;
            int s = indexNear(cells, start, 1);
            if (s < 0) {
                continue;
            }
            int end = -1;
            for (int i = s + 1; i < cells.size(); i++) {
                long c = cells.getLong(i);
                if (Math.abs(net.minecraft.core.BlockPos.getX(c) - goal.x) <= 2 && Math.abs(net.minecraft.core.BlockPos.getY(c) - goal.y) <= 2
                        && Math.abs(net.minecraft.core.BlockPos.getZ(c) - goal.z) <= 2) {
                    end = i;
                    break;
                }
            }
            // (and on as long as it gets nearer still: the goal itself, not the first cell within reach of it)
            while (end >= 0 && end + 1 < cells.size() && dist2(cells.getLong(end + 1), goal) < dist2(cells.getLong(end), goal)) {
                end++;
            }
            boolean reaches = end >= 0;
            if (GUIDE_LOG) {
                System.out.println("[guide] from " + start + " to " + goal + (learnedOnly ? " (learned only)" : "") + ": trail " + TRAILS.indexOf(t)
                        + (t.learned ? " learned" : "") + " of " + cells.size() + ", at " + s + ", " + (reaches ? "gets there at " + end : "stops short")
                        + (t == live.current ? ", the one being laid down" : "")
                        + (!reaches && dist2(cells.getLong(cells.size() - 1), start) < FAR_ENOUGH * FAR_ENOUGH ? ", ends round the corner" : "")
                        + (throughDeadEnd(cells, s, reaches ? end : cells.size() - 1) ? ", through a dead end" : ""));
            }
            if (!reaches) {
                // one that stops short is only any use if it went further than here: not the one being laid down now (it
                // ends where we are), and not one that ends round the corner
                if (t == live.current) {
                    continue;
                }
                end = cells.size() - 1;
                if (dist2(cells.getLong(end), start) < FAR_ENOUGH * FAR_ENOUGH) {
                    continue;
                }
            }
            if (end - s < MIN_GUIDE) {
                continue;
            }
            if (throughDeadEnd(cells, s, end)) {
                continue;
            }
            if (!reaches) {
                long[] part = new long[end - s + 1];
                for (int i = s; i <= end; i++) {
                    part[i - s] = cells.getLong(i);
                }
                long[] j = join(part, goal, JOINS, cells, learnedOnly);
                if (j != null && (joinedBest == null || j.length < joinedBest.length)) {
                    joinedBest = j;
                    joinedS = s;
                    joinedCells = cells;
                }
            }
            boolean better = bestCells == null || reaches && !bestReaches
                    || reaches == bestReaches && (reaches ? end - s < bestEnd - bestS : end - s > bestEnd - bestS);
            if (better) {
                bestCells = cells;
                bestS = s;
                bestEnd = end;
                bestReaches = reaches;
            }
        }
        if (GUIDE_LOG) {
            System.out.println("[guide]   picked " + (bestCells == null ? "none" : "one of " + bestCells.size() + " from " + bestS + " to " + bestEnd
                    + (bestReaches ? " (gets there)" : " (stops short)")) + (joinedBest != null ? ", joined on to the goal: " + joinedBest.length + " cells" : "")
                    + ", asked from here " + asked + " times");
        }
        if (bestCells == null) {
            return null;
        }
        long[] order = new long[bestEnd - bestS + 1];
        for (int i = bestS; i <= bestEnd; i++) {
            order[i - bestS] = bestCells.getLong(i);
        }
        long[] whole = bestCells.toLongArray();
        if (!bestReaches && joinedBest != null) {
            // none goes all the way from here, but one that stops short does, on along another that crosses it and gets
            // there (a recording of just the hard bit, from the checkpoint before it to a couple past: the rest of the
            // way is the whole level's recording's). the shortest of those
            long[] jw = joinedCells.toLongArray();
            long[] w = new long[joinedS + joinedBest.length];
            System.arraycopy(jw, 0, w, 0, joinedS);
            System.arraycopy(joinedBest, 0, w, joinedS, joinedBest.length);
            order = joinedBest;
            whole = w;
            bestReaches = true;
        }
        // and the few cells of the trail before where it starts. the start is the furthest along of the trail's cells next
        // to where we stand, which can be a cell or two on from the block we're on or the one we have to go by: off the
        // guide, that block got no leap asked from it and counted as off the way (the ladder top under Desert's pillar,
        // the block before the stair on Chess (harder), where the bot then waited and wandered off)
        LongArrayList trail = joinedCells != null && order == joinedBest ? joinedCells : bestCells;
        int at = joinedCells != null && order == joinedBest ? joinedS : bestS;
        int back = Math.min(GUIDE_BACK, at);
        if (back > 0) {
            long[] longer = new long[order.length + back];
            for (int i = 0; i < back; i++) {
                longer[i] = trail.getLong(at - back + i);
            }
            System.arraycopy(order, 0, longer, back, order.length);
            order = longer;
        }
        Long2IntOpenHashMap index = new Long2IntOpenHashMap();
        index.defaultReturnValue(-1);
        for (int i = 0; i < order.length; i++) {
            index.putIfAbsent(order[i], i);
        }
        return new Guide(index, order.length - 1, bestReaches, order, whole);
    }

    // how many more trails a guide that stops short may go on along
    // (three: Chess (harder) is four recordings end to end, the start, the tower, the long one and the finish)
    static final int JOINS = 3;
    // how many of the trail's cells before the guide's start are part of it
    static final int GUIDE_BACK = 8;

    // way (from where we are) on along trails that cross it, as far as the goal: the shortest, or null. a trail crossing
    // it is one with a cell next to one of its own (a block either way, one up or down), after which it goes on
    private static long[] join(long[] way, BetterBlockPos goal, int joins, LongArrayList from, boolean learnedOnly) {
        long[] best = null;
        for (Trail t : TRAILS) {
            LongArrayList c = t.cells;
            if (c == from || learnedOnly && !t.learned) {
                continue; // (the one the way is along already)
            }
            // (the first place along the way it crosses this trail, and the last place along the trail it does there)
            int at = -1, k = -1;
            for (int i = 1; i < way.length && at < 0; i++) {
                long w = way[i];
                int wx = net.minecraft.core.BlockPos.getX(w), wy = net.minecraft.core.BlockPos.getY(w), wz = net.minecraft.core.BlockPos.getZ(w);
                for (int j = c.size() - 2; j >= 0; j--) {
                    if (near(c.getLong(j), wx, wy, wz, 1)) {
                        at = i;
                        k = j;
                        break;
                    }
                }
            }
            if (at < 0) {
                continue;
            }
            // (on along the way as long as it's still alongside this one: where the two go the same way, the way's own
            // cells, it's the one being followed, and the switch is where they part)
            while (at + 1 < way.length) {
                long w = way[at + 1];
                int wx = net.minecraft.core.BlockPos.getX(w), wy = net.minecraft.core.BlockPos.getY(w), wz = net.minecraft.core.BlockPos.getZ(w);
                int j = c.size() - 2;
                while (j >= 0 && !near(c.getLong(j), wx, wy, wz, 1)) {
                    j--;
                }
                if (j < 0) {
                    break;
                }
                at++;
                k = j;
            }
            int end = -1;
            for (int j = k + 1; j < c.size(); j++) {
                long cj = c.getLong(j);
                if (Math.abs(net.minecraft.core.BlockPos.getX(cj) - goal.x) <= 2 && Math.abs(net.minecraft.core.BlockPos.getY(cj) - goal.y) <= 2
                        && Math.abs(net.minecraft.core.BlockPos.getZ(cj) - goal.z) <= 2) {
                    end = j;
                    break;
                }
            }
            while (end >= 0 && end + 1 < c.size() && dist2(c.getLong(end + 1), goal) < dist2(c.getLong(end), goal)) {
                end++;
            }
            int last = end >= 0 ? end : c.size() - 1;
            if (last - k < MIN_GUIDE && end < 0) {
                continue;
            }
            long[] on = new long[at + 1 + last - k];
            System.arraycopy(way, 0, on, 0, at + 1);
            for (int j = k + 1; j <= last; j++) {
                on[at + j - k] = c.getLong(j);
            }
            if (end < 0) {
                // (this one stops short too: on again from it, if there's one more to go)
                if (joins <= 1 || last - k < FAR_ENOUGH) {
                    continue;
                }
                on = join(on, goal, joins - 1, c, learnedOnly);
                if (on == null) {
                    continue;
                }
            }
            if (best == null || on.length < best.length) {
                best = on;
            }
        }
        return best;
    }

    private static long dist2(long c, BetterBlockPos p) {
        long dx = net.minecraft.core.BlockPos.getX(c) - p.x, dy = net.minecraft.core.BlockPos.getY(c) - p.y, dz = net.minecraft.core.BlockPos.getZ(c) - p.z;
        return dx * dx + dy * dy + dz * dz;
    }

    // a trail has to go on at least this far from the start to be any guide
    static final int MIN_GUIDE = 3;

    // the jumps along the trails (a cell to one of the next few on, either end give or take a block across: a trail cell
    // can be the one over an edge you jumped from): the planner tries harder at these, somebody's made them
    private static volatile it.unimi.dsi.fastutil.longs.LongOpenHashSet[] PAIR_SETS = {
            new it.unimi.dsi.fastutil.longs.LongOpenHashSet(), new it.unimi.dsi.fastutil.longs.LongOpenHashSet()};
    private static int pairsFor = -1;

    public static boolean trailJump(int x, int y, int z, int tx, int ty, int tz) {
        if (!Baritone.settings().useRouteMemory.value) {
            return false;
        }
        return pairSets()[0].contains(jumpKey(x, y, z, tx, ty, tz));
    }

    // a jump between two cells the trail itself went through (or the ladder a block under the second), not one a block either
    // side of them: the few worth a background search from anywhere, a rim, a ladder top
    public static boolean trailJumpExact(int x, int y, int z, int tx, int ty, int tz) {
        if (!Baritone.settings().useRouteMemory.value) {
            return false;
        }
        return pairSets()[1].contains(jumpKey(x, y, z, tx, ty, tz));
    }

    private static it.unimi.dsi.fastutil.longs.LongOpenHashSet[] pairSets() {
        it.unimi.dsi.fastutil.longs.LongOpenHashSet[] p = PAIR_SETS;
        if (pairsFor != trailVersion) {
            BUSY.incrementAndGet();
            try {
                synchronized (RouteMemory.class) {
                    if (pairsFor != trailVersion) {
                        PAIR_SETS = p = pairs();
                        pairsFor = trailVersion;
                    } else {
                        p = PAIR_SETS;
                    }
                }
            } finally {
                BUSY.decrementAndGet();
            }
        }
        return p;
    }

    private static volatile int trailVersion;

    private static it.unimi.dsi.fastutil.longs.LongOpenHashSet[] pairs() {
        it.unimi.dsi.fastutil.longs.LongOpenHashSet out = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
        it.unimi.dsi.fastutil.longs.LongOpenHashSet exact = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
        int[][] near = {{0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (Trail t : TRAILS) {
            LongArrayList c = t.cells;
            for (int i = 0; i < c.size(); i++) {
                long a = c.getLong(i);
                int ax = net.minecraft.core.BlockPos.getX(a), ay = net.minecraft.core.BlockPos.getY(a), az = net.minecraft.core.BlockPos.getZ(a);
                for (int j = i + 1; j < Math.min(c.size(), i + 5); j++) {
                    long b = c.getLong(j);
                    int bx = net.minecraft.core.BlockPos.getX(b), by = net.minecraft.core.BlockPos.getY(b), bz = net.minecraft.core.BlockPos.getZ(b);
                    if (Math.abs(bx - ax) <= 1 && Math.abs(bz - az) <= 1 && by == ay) {
                        continue; // (a step)
                    }
                    exact.add(jumpKey(ax, ay, az, bx, by, bz));
                    exact.add(jumpKey(ax, ay, az, bx, by - 1, bz));
                    // (and a block higher: on a bottom slab the trail has the slab's own cell, the grid the cell over it)
                    exact.add(jumpKey(ax, ay, az, bx, by + 1, bz));
                    for (int[] u : near) {
                        for (int[] v : near) {
                            out.add(jumpKey(ax + u[0], ay, az + u[1], bx + v[0], by, bz + v[1]));
                            // (and a block lower: the ladder under a cell the trail went up past, the way it was caught)
                            out.add(jumpKey(ax + u[0], ay, az + u[1], bx + v[0], by - 1, bz + v[1]));
                        }
                    }
                }
            }
        }
        return new it.unimi.dsi.fastutil.longs.LongOpenHashSet[]{out, exact};
    }

    // how far along the way a cell is (-1: not on it), how long the way is, whether it goes all the way to the goal
    // (whole: every cell of the trail it's on, from the start of it)
    public record Guide(Long2IntOpenHashMap index, int length, boolean reachesGoal, long[] cells, long[] whole) {
        public int along(int x, int y, int z) {
            return index.get(net.minecraft.core.BlockPos.asLong(x, y, z));
        }

        // the same, or the furthest along of the cells next to it (a block either side of where the player went, on the
        // same level): -1 if none is on the way
        public int alongNear(int x, int y, int z) {
            int best = along(x, y, z);
            if (best >= 0) {
                return best;
            }
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx != 0 || dz != 0) {
                        best = Math.max(best, along(x + dx, y, z + dz));
                    }
                }
            }
            return best;
        }

        // the k-th cell of the way (BlockPos.asLong), or Long.MIN_VALUE past the end
        public long cell(int k) {
            return k >= 0 && k < cells.length ? cells[k] : Long.MIN_VALUE;
        }
    }

    public static synchronized void forget() {
        TRAILS.clear();
        GUIDES.clear();
        JUMPS.clear();
        JUMP_NAMES.clear();
        live = new Layer();
        dirty = true;
        trailVersion++;
    }

    public static synchronized int trailCount() {
        return TRAILS.size();
    }

    private static void load(Path f) {
        // (a write still on its way from the last save is what we'd be reading: wait for it)
        try {
            WRITER.submit(() -> { }).get(5, java.util.concurrent.TimeUnit.SECONDS);
        } catch (Exception ignored) {
            // (no file then, or the old one: a route not loaded is a route learned again)
        }
        trailVersion++;
        TRAILS.clear();
        GUIDES.clear();
        JUMPS.clear();
        JUMP_NAMES.clear();
        file = f;
        dirty = false;
        if (f == null || !Files.exists(f)) {
            return;
        }
        try {
            // (read by hand, not by Gson reflection: the release jar's obfuscation gives a record's fields the same short name)
            com.google.gson.JsonObject o = com.google.gson.JsonParser.parseString(Files.readString(f)).getAsJsonObject();
            java.util.Set<Integer> learned = new java.util.HashSet<>();
            if (o.has("learned")) {
                for (com.google.gson.JsonElement e : o.getAsJsonArray("learned")) {
                    learned.add(e.getAsInt());
                }
            }
            if (o.has("trails")) {
                for (com.google.gson.JsonElement e : o.getAsJsonArray("trails")) {
                    com.google.gson.JsonArray flat = e.getAsJsonArray();
                    Trail t = new Trail();
                    for (int i = 0; i + 2 < flat.size(); i += 3) {
                        t.cells.add(net.minecraft.core.BlockPos.asLong(flat.get(i).getAsInt(), flat.get(i + 1).getAsInt(), flat.get(i + 2).getAsInt()));
                    }
                    t.learned = learned.contains(TRAILS.size());
                    TRAILS.add(t);
        GUIDES.clear();
                }
            }
            if (o.has("jumps")) {
                for (Map.Entry<String, com.google.gson.JsonElement> e : o.getAsJsonObject("jumps").entrySet()) {
                    String[] q = e.getKey().split("[ >]");
                    long key = jumpKey(Integer.parseInt(q[0]), Integer.parseInt(q[1]), Integer.parseInt(q[2]),
                            Integer.parseInt(q[3]), Integer.parseInt(q[4]), Integer.parseInt(q[5]));
                    com.google.gson.JsonArray v = e.getValue().getAsJsonArray();
                    JUMPS.put(key, new int[]{v.get(0).getAsInt(), v.get(1).getAsInt()});
                    JUMP_NAMES.put(key, e.getKey());
                }
            }
        } catch (Exception e) {
            Helper.HELPER.logDebug("Couldn't read the routes in " + f + ": " + e);
        }
    }

    // (and the jump keys back out: kept alongside, the hash doesn't come apart)
    private static final Map<Long, String> JUMP_NAMES = new HashMap<>();

    public static synchronized void save() {
        if (!dirty || file == null) {
            return;
        }
        trailVersion++; // (the live trail's grown: the jumps along it, worked out again when next asked)
        dirty = false;
        List<int[]> trails = new ArrayList<>();
        List<Integer> learnedAt = new ArrayList<>();
        for (Trail t : TRAILS) {
            if (t.cells.size() < MIN_CELLS) {
                continue;
            }
            if (t.learned) {
                learnedAt.add(trails.size());
            }
            int[] flat = new int[t.cells.size() * 3];
            for (int i = 0; i < t.cells.size(); i++) {
                long c = t.cells.getLong(i);
                flat[i * 3] = net.minecraft.core.BlockPos.getX(c);
                flat[i * 3 + 1] = net.minecraft.core.BlockPos.getY(c);
                flat[i * 3 + 2] = net.minecraft.core.BlockPos.getZ(c);
            }
            trails.add(flat);
        }
        Map<String, int[]> jumps = new HashMap<>();
        for (Map.Entry<Long, int[]> e : JUMPS.entrySet()) {
            String name = JUMP_NAMES.get(e.getKey());
            if (name != null) {
                jumps.put(name, e.getValue().clone());
            }
        }
        // (the copy above is all the game thread does: turning it into json and writing it is tens of ms, a stutter every
        // thirty seconds, so that goes on a thread of its own, one write at a time in the order they were asked for)
        Path target = file;
        WRITER.execute(() -> write(target, trails, learnedAt, jumps));
    }

    private static final java.util.concurrent.ExecutorService WRITER = new java.util.concurrent.ThreadPoolExecutor(0, 1, 5,
            java.util.concurrent.TimeUnit.SECONDS, new java.util.concurrent.LinkedBlockingQueue<>(), r -> {
        Thread t = new Thread(r, "Soprano routes writer");
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });

    private static void write(Path file, List<int[]> trails, List<Integer> learnedAt, Map<String, int[]> jumps) {
        try {
            Files.createDirectories(file.getParent());
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            // (written by hand: see load)
            com.google.gson.JsonObject o = new com.google.gson.JsonObject();
            com.google.gson.JsonArray ts = new com.google.gson.JsonArray();
            for (int[] flat : trails) {
                com.google.gson.JsonArray a = new com.google.gson.JsonArray();
                for (int v : flat) {
                    a.add(v);
                }
                ts.add(a);
            }
            o.add("trails", ts);
            com.google.gson.JsonArray ls = new com.google.gson.JsonArray();
            for (int i : learnedAt) {
                ls.add(i);
            }
            o.add("learned", ls);
            com.google.gson.JsonObject js = new com.google.gson.JsonObject();
            for (Map.Entry<String, int[]> e : jumps.entrySet()) {
                com.google.gson.JsonArray a = new com.google.gson.JsonArray();
                a.add(e.getValue()[0]);
                a.add(e.getValue()[1]);
                js.add(e.getKey(), a);
            }
            o.add("jumps", js);
            Files.writeString(tmp, GSON.toJson(o));
            Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) { // (never the game's problem: a route not saved is a route learned again)
            Helper.HELPER.logDebug("Couldn't save the routes to " + file + ": " + e);
        }
    }
}
