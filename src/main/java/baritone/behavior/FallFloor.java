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
import baritone.api.utils.Helper;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.level.Level;

// a parkour server puts you back on the course when you fall: touch the floor (or go below some height) and you're
// teleported up to the start or the last checkpoint. when that happens, how low the fall went is somewhere the server won't
// let you be, so the planner stays above it from then on in this world (see Settings.learnFallFloor, avoidBelowY)
public final class FallFloor {

    // what's been learned is about the course round where it happened (one world can hold a dozen courses, each with its
    // floor at its own height): this far round it, across
    static final int AROUND = 64;
    // a teleport this soon after another one is the server settling us in (a level's start, a world loading round us), not a
    // put back after a fall
    static final int SETTLE_TICKS = 60;
    // a put back on stepping onto something is to a checkpoint of the same course: not further than this
    static final int PUT_BACK_RANGE = 96;

    private record Learned(int x, int z, int floor) {}

    private static final java.util.List<Learned> FLOORS = new java.util.concurrent.CopyOnWriteArrayList<>();
    // and blocks that put you back when you stand on them, at this height or lower (a desert's sand, a candy level's pink
    // floor): the same block higher up can be part of the course. x z: where (Integer.MIN_VALUE: everywhere, for tests)
    private record Deadly(net.minecraft.world.level.block.Block block, int x, int z, int maxFeetY) {}

    private static final java.util.List<Deadly> DEADLY = new java.util.concurrent.CopyOnWriteArrayList<>();

    // which of a course's blocks put you back goes by where they are, not only by what they are: the logs of the trees beside
    // CubeCraft's River do, and the logs in the course itself, a block lower, don't. so one put back is about the block
    // that did it and what of the same kind it's joined to (a floor of sand, a river of glass, a tree), and only that: with
    // every oak log for 64 blocks round ruled out for one tree there was no way left through the course at all
    // (at: the very block that did it. what's joined to that is only as bad as it looks: Dam's glass is one piece from the lake
    // up through every pillar, it puts you back at the start and carries you further on)
    private record Patch(net.minecraft.world.level.block.Block block, long at, int maxFeetY, it.unimi.dsi.fastutil.longs.LongSet cells) {
        int x() {
            return net.minecraft.core.BlockPos.getX(at);
        }

        int z() {
            return net.minecraft.core.BlockPos.getZ(at);
        }
    }

    private static final java.util.List<Patch> PATCHES = new java.util.concurrent.CopyOnWriteArrayList<>();
    static final int PATCH_CELLS = 8192;
    // somewhere we stood and went on from without being put back for this long after
    static final int FINE_AFTER = 40;
    // and this long, when we'd come down on something else since and that's what put us back
    static final int GONE_ON_FROM = 20;

    private record Fine(net.minecraft.world.level.block.Block block, long cell) {}

    private static final java.util.Set<Fine> FINE = java.util.concurrent.ConcurrentHashMap.newKeySet();
    // the blocks stood on in the last FINE_AFTER ticks, and when: not known to be fine yet
    private record Trying(Fine at, long tick) {}

    private static final java.util.ArrayDeque<Trying> TRYING = new java.util.ArrayDeque<>();
    private static long ticks;
    private static Level world;
    // since the last time on the ground at the top of a fall
    private static double lastX, lastY, lastZ = Double.NaN;
    private static double topY = Double.NaN, lowY = Double.NaN;
    private static int groundTicks, sinceTeleport = SETTLE_TICKS;
    private static boolean landedSincePut = true;
    // what we last came down on below the top of the fall, if we did
    private static net.minecraft.world.level.block.Block lowBlock;
    private static long lowCell;
    // ticks since the player last flew, or since the server let them fly or stopped: a practice mode flown round in and left
    // again puts them back at the start, and whatever they had last touched down on had nothing to do with it (CubeCraft: the
    // clay River starts and finishes on, ruled out before the bot had taken a step)
    static final int FLEW_LATELY = 100;
    private static int sinceFlight = FLEW_LATELY;
    private static boolean couldFly;
    // what we stood on last tick, if we were on the ground: a server that puts you back the moment you step onto its floor (a
    // desert's sand) does it with no fall at all
    private static net.minecraft.world.level.block.Block standBlock;
    private static int standFeet;
    private static long standCell = Long.MIN_VALUE;
    private static int standTicks;
    // whether the cell we stepped onto was where the path was going: arriving at the goal and being sent back (a level
    // finished, a course walked again from its start) isn't the block putting us back
    private static boolean standGoal;
    // a block that puts you back does it the moment you're on it, or near enough (a server can take a second): within this many ticks
    static final int JUST_STEPPED = 40;
    // further than this across in one tick, and standing still after it, is being put somewhere (see tick)
    static final double SHORT_PUT_BACK = 1.2;
    // the cells we've stood in lately: being put back is going somewhere we've already been (the start, the last checkpoint),
    // where finishing a course takes you somewhere new
    private static final long[] SEEN = new long[4096];
    // and when (counting cells): which of them were since the goal we're on was set. somewhere the last go at a course went
    // isn't going back, this time round, it's the way
    private static final long[] SEEN_AT = new long[SEEN.length];
    private static long seenTotal, goalMark;
    private static int seenNext, seenCount;
    private static long seenLast = Long.MIN_VALUE;
    // goes up every time something new is learned: a path planned before it may go right back down there
    private static volatile int generation;
    // goes up only when something has just put us back and we know what: whatever we were doing then is over. that a block's
    // turned out to be fine is no reason to drop anything. (it was: two seconds after stepping on the first of the good glass,
    // half way through the jump to the next)
    private static volatile int learned;

    // where we've been, exactly, the last PULL_BACK ticks. a server that doesn't take a move puts us right back where the move
    // before it left us: that's about the move, not the block we were on (CubeCraft's River: pulled back off a log of the
    // course's own, and the log ruled out for it). a put back goes to a checkpoint. the same block doing it twice is the block
    static final int PULL_BACK = 60;
    private static final double[][] BEEN = new double[PULL_BACK][];
    private static int beenNext;
    private static final it.unimi.dsi.fastutil.longs.LongSet PULLED = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();

    static void been(double x, double y, double z) {
        BEEN[beenNext++ % PULL_BACK] = new double[]{x, y, z};
    }

    // where we were last put: put there again, that's the checkpoint, however short a time ago we were stood on it
    private static double[] put;

    // put at x y z from the block at cell: only pulled back a moment, and the first time from there
    static boolean pulledBack(double x, double y, double z, long cell) {
        if (put != null && Math.abs(put[0] - x) < 0.1 && Math.abs(put[1] - y) < 0.1 && Math.abs(put[2] - z) < 0.1) {
            return false;
        }
        for (double[] b : BEEN) {
            if (b != null && Math.abs(b[0] - x) < 1.0E-3 && Math.abs(b[1] - y) < 1.0E-3 && Math.abs(b[2] - z) < 1.0E-3) {
                return PULLED.add(cell);
            }
        }
        return false;
    }

    private FallFloor() {}

    public static int learned() {
        return learned;
    }

    // times we've been put anywhere at all
    private static int teleports;

    public static int teleports() {
        return teleports;
    }

    public static int generation() {
        return generation;
    }

    // the highest floor learned round x z (Integer.MIN_VALUE for none)
    public static int learned(double x, double z) {
        if (!Baritone.settings().learnFallFloor.value) {
            return Integer.MIN_VALUE;
        }
        int best = Integer.MIN_VALUE;
        for (Learned l : FLOORS) {
            if (Math.abs(l.x() - x) <= AROUND && Math.abs(l.z() - z) <= AROUND) {
                best = Math.max(best, l.floor());
            }
        }
        return best;
    }

    // a course that puts you back when you fall, round x z: something's been learned about it, or we've a trail on it
    public static boolean parkourHere(double x, double z) {
        for (Learned l : FLOORS) {
            if (Math.abs(l.x() - x) <= AROUND && Math.abs(l.z() - z) <= AROUND) {
                return true;
            }
        }
        for (Deadly d : DEADLY) {
            if (d.x() != Integer.MIN_VALUE && Math.abs(d.x() - x) <= AROUND && Math.abs(d.z() - z) <= AROUND) {
                return true;
            }
        }
        for (Patch d : PATCHES) {
            if (Math.abs(d.x() - x) <= AROUND && Math.abs(d.z() - z) <= AROUND) {
                return true;
            }
        }
        return RouteMemory.floorsNear(x, z) != null;
    }

    // what kind of block is at x y z (the level, or a test's)
    interface Blocks {
        net.minecraft.world.level.block.Block at(int x, int y, int z);
    }

    // the blocks of the same kind as the one at cell that it's joined to (edges and corners count), no higher than it is and
    // no further than AROUND
    static it.unimi.dsi.fastutil.longs.LongSet patch(Blocks blocks, long cell) {
        int x0 = net.minecraft.core.BlockPos.getX(cell), y0 = net.minecraft.core.BlockPos.getY(cell), z0 = net.minecraft.core.BlockPos.getZ(cell);
        net.minecraft.world.level.block.Block kind = blocks.at(x0, y0, z0);
        it.unimi.dsi.fastutil.longs.LongOpenHashSet in = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
        it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue todo = new it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue();
        in.add(cell);
        todo.enqueue(cell);
        while (!todo.isEmpty() && in.size() < PATCH_CELLS) {
            long c = todo.dequeueLong();
            int x = net.minecraft.core.BlockPos.getX(c), y = net.minecraft.core.BlockPos.getY(c), z = net.minecraft.core.BlockPos.getZ(c);
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        int nx = x + dx, ny = y + dy, nz = z + dz;
                        if (ny > y0 || Math.abs(nx - x0) > AROUND || Math.abs(nz - z0) > AROUND || y0 - ny > AROUND) {
                            continue;
                        }
                        long n = net.minecraft.core.BlockPos.asLong(nx, ny, nz);
                        if (!in.contains(n) && blocks.at(nx, ny, nz) == kind) {
                            in.add(n);
                            todo.enqueue(n);
                        }
                    }
                }
            }
        }
        return in;
    }

    static final int RISING_FLOOR = 30;

    // cells, and the blocks of the same kind a step up from them and on from there
    private static it.unimi.dsi.fastutil.longs.LongSet rising(Blocks blocks, it.unimi.dsi.fastutil.longs.LongSet cells, int x0, int y0, int z0) {
        net.minecraft.world.level.block.Block kind = blocks.at(x0, y0, z0);
        it.unimi.dsi.fastutil.longs.LongOpenHashSet in = new it.unimi.dsi.fastutil.longs.LongOpenHashSet(cells);
        it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue todo = new it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue();
        cells.forEach(todo::enqueue);
        while (!todo.isEmpty() && in.size() < PATCH_CELLS) {
            long c = todo.dequeueLong();
            int x = net.minecraft.core.BlockPos.getX(c), y = net.minecraft.core.BlockPos.getY(c), z = net.minecraft.core.BlockPos.getZ(c);
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        int nx = x + dx, nz = z + dz;
                        long n = net.minecraft.core.BlockPos.asLong(nx, y + dy, nz);
                        // (not straight up: that's a wall or a trunk)
                        if (dx == 0 && dz == 0 || Math.abs(nx - x0) > AROUND || Math.abs(nz - z0) > AROUND || in.contains(n) || blocks.at(nx, y + dy, nz) != kind) {
                            continue;
                        }
                        in.add(n);
                        todo.enqueue(n);
                    }
                }
            }
        }
        return in;
    }

    // standing on the block at cell got us put back. false if there's nothing to learn from it (that very block has been fine
    // before: something else did it, a level started over, a way out of a practice mode)
    static boolean learn(Blocks blocks, long cell, int feetY) {
        int x = net.minecraft.core.BlockPos.getX(cell), y = net.minecraft.core.BlockPos.getY(cell), z = net.minecraft.core.BlockPos.getZ(cell);
        net.minecraft.world.level.block.Block kind = blocks.at(x, y, z);
        if (FINE.contains(new Fine(kind, cell))) {
            return false;
        }
        it.unimi.dsi.fastutil.longs.LongSet cells = patch(blocks, cell);
        for (Fine f : FINE) {
            if (f.block() == kind) {
                // (joined to it or not, a block that's been fine stays one we may stand on)
                cells.remove(f.cell());
            }
        }
        if (cells.size() >= RISING_FLOOR) {
            // (a floor, not a block or two: the same floor where it steps up, too. River's glass goes up a block every few)
            cells = rising(blocks, cells, x, y, z);
            for (Fine f : FINE) {
                if (f.block() == kind) {
                    cells.remove(f.cell());
                }
            }
        }
        PATCHES.add(new Patch(kind, cell, feetY, cells));
        generation++;
        learned++;
        return true;
    }

    // stood on the block at cell and nothing came of it: that kind isn't what puts us back round here, wherever else it did
    static void fine(net.minecraft.world.level.block.Block block, long cell) {
        if (!FINE.add(new Fine(block, cell))) {
            return;
        }
        for (Patch p : PATCHES) {
            if (p.block() == block) {
                generation++; // (it counts for the ones round it as well, see nearer)
            }
            if (p.block() == block && p.cells().contains(cell)) {
                it.unimi.dsi.fastutil.longs.LongOpenHashSet less = new it.unimi.dsi.fastutil.longs.LongOpenHashSet(p.cells());
                less.remove(cell);
                PATCHES.remove(p);
                PATCHES.add(new Patch(p.block(), p.at(), p.maxFeetY(), less));
            }
        }
    }

    // bouncing off slime isn't standing on it: what put us back is what came after
    private static boolean bouncy(net.minecraft.world.level.block.Block b) {
        return b != null && b.getBounceRestitution() > 0;
    }

    public static void forget() {
        FLOORS.clear();
        DEADLY.clear();
        PATCHES.clear();
        FINE.clear();
        TRYING.clear();
        PULLED.clear();
        put = null;
        java.util.Arrays.fill(BEEN, null);
        seenCount = seenNext = 0;
        seenLast = Long.MIN_VALUE;
    }

    // a new goal: what counts as going back starts over (beenWithin, beenNearThisGoal)
    public static synchronized void markGoal() {
        goalMark = seenTotal;
    }

    // stood within r (across, a block up or down) of the cell at x y z since the goal was set, in this world
    public static boolean beenWithin(int bx, int by, int bz, int r) {
        for (int i = 0; i < seenCount; i++) {
            if (SEEN_AT[i] < goalMark) {
                continue;
            }
            long c = SEEN[i];
            if (Math.abs(net.minecraft.core.BlockPos.getX(c) - bx) <= r && Math.abs(net.minecraft.core.BlockPos.getY(c) - by) <= 1
                    && Math.abs(net.minecraft.core.BlockPos.getZ(c) - bz) <= r) {
                return true;
            }
        }
        return false;
    }

    // stood in (or right next to) the cell at x y z lately, in this world
    public static boolean beenNear(double x, double y, double z) {
        return beenNear(x, y, z, Long.MIN_VALUE);
    }

    // the same, since the goal we're on was set
    public static boolean beenNearThisGoal(double x, double y, double z) {
        return beenNear(x, y, z, goalMark);
    }

    private static boolean beenNear(double x, double y, double z, long since) {
        int bx = (int) Math.floor(x), by = (int) Math.floor(y + 0.01), bz = (int) Math.floor(z);
        for (int i = 0; i < seenCount; i++) {
            if (SEEN_AT[i] < since) {
                continue;
            }
            long c = SEEN[i];
            if (Math.abs(net.minecraft.core.BlockPos.getX(c) - bx) <= 1 && Math.abs(net.minecraft.core.BlockPos.getY(c) - by) <= 1
                    && Math.abs(net.minecraft.core.BlockPos.getZ(c) - bz) <= 1) {
                return true;
            }
        }
        return false;
    }

    /**
     * How many kinds of block have put us back round x z, for a kind that's never been stood on there: 0 for one that has.
     * the more kinds do, the more it's worth sticking to the ones that don't.
     */
    public static int unproven(net.minecraft.world.level.block.Block block, int x, int z) {
        if (PATCHES.isEmpty() || !Baritone.settings().learnFallFloor.value) {
            return 0;
        }
        java.util.Set<net.minecraft.world.level.block.Block> bad = new java.util.HashSet<>();
        for (Patch p : PATCHES) {
            if (Math.abs(p.x() - x) <= AROUND && Math.abs(p.z() - z) <= AROUND) {
                bad.add(p.block());
            }
        }
        for (Fine f : FINE) {
            if (f.block() == block && Math.abs(net.minecraft.core.BlockPos.getX(f.cell()) - x) <= AROUND && Math.abs(net.minecraft.core.BlockPos.getZ(f.cell()) - z) <= AROUND) {
                return 0;
            }
        }
        return bad.size();
    }

    public static boolean stoodFine(net.minecraft.world.level.block.Block block, long cell) {
        return FINE.contains(new Fine(block, cell));
    }

    // of the block's own kind there's one that's been fine nearer to the cell than d2 (squared): that says more about it than
    // one further off that put us back does
    private static boolean nearer(net.minecraft.world.level.block.Block block, int x, int y, int z, double d2) {
        for (Fine f : FINE) {
            if (f.block() == block && far(f.cell(), x, y, z) < d2) {
                return true;
            }
        }
        return false;
    }

    private static double far(long cell, int x, int y, int z) {
        double dx = net.minecraft.core.BlockPos.getX(cell) - x, dy = net.minecraft.core.BlockPos.getY(cell) - y, dz = net.minecraft.core.BlockPos.getZ(cell) - z;
        return dx * dx + dy * dy + dz * dz;
    }

    // in the middle of a floor of it, a lake or a field, and not the top of a pillar or the end of a row
    private static boolean floor(Patch p, int x, int y, int z) {
        if (p.cells().size() < RISING_FLOOR) {
            return false;
        }
        int n = 0;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                n += (dx != 0 || dz != 0) && p.cells().contains(net.minecraft.core.BlockPos.asLong(x + dx, y, z + dz)) ? 1 : 0;
            }
        }
        return n >= FLOOR_SIDES;
    }

    private static final int FLOOR_SIDES = 4;

    /**
     * Standing on block (in the cell under feetY, or a slab in it) at x z puts us back, as good as certain: the block that did
     * it, the ones right beside that, and the rest of the floor it's part of. Not everything of its kind, and not everything
     * it's joined to: see suspect.
     */
    public static boolean deadly(net.minecraft.world.level.block.Block block, int x, int feetY, int z) {
        if (DEADLY.isEmpty() && PATCHES.isEmpty() || !Baritone.settings().learnFallFloor.value) {
            return false;
        }
        for (Patch p : PATCHES) {
            if (p.block() != block) {
                continue;
            }
            // (the block is the one under the feet, or a slab the feet are half way up)
            for (int y = feetY - 1; y <= feetY; y++) {
                if (!p.cells().contains(net.minecraft.core.BlockPos.asLong(x, y, z))) {
                    continue;
                }
                double d2 = far(p.at(), x, y, z);
                boolean beside = y == net.minecraft.core.BlockPos.getY(p.at()) && d2 <= 2;
                if ((beside || floor(p, x, y, z)) && !nearer(block, x, y, z, d2)) {
                    return true;
                }
            }
        }
        for (Deadly d : DEADLY) {
            if (d.block() == block && feetY <= d.maxFeetY()
                    && (d.x() == Integer.MIN_VALUE || Math.abs(d.x() - x) <= AROUND && Math.abs(d.z() - z) <= AROUND)) {
                return true;
            }
        }
        return false;
    }

    /**
     * How likely it looks that block puts us back there, 0 to 1, for one that isn't known to: another of its kind has. Less the
     * further off that was, and nothing once one nearer than that has been fine. A price, never a reason to stop or to turn
     * back: the same block that puts you back at the start of a course can be the course itself further on.
     */
    public static double suspect(net.minecraft.world.level.block.Block block, int x, int feetY, int z) {
        if (PATCHES.isEmpty() || !Baritone.settings().learnFallFloor.value) {
            return 0;
        }
        double nearest = Double.MAX_VALUE;
        for (Patch p : PATCHES) {
            if (p.block() == block && Math.abs(p.x() - x) <= AROUND && Math.abs(p.z() - z) <= AROUND) {
                nearest = Math.min(nearest, far(p.at(), x, feetY - 1, z));
            }
        }
        if (nearest == Double.MAX_VALUE || nearer(block, x, feetY - 1, z, nearest)) {
            return 0;
        }
        return Math.max(SUSPECT_LEAST, Math.min(1, SUSPECT_NEAR / Math.sqrt(Math.max(1, nearest))));
    }

    // as bad as it gets up to this far off, and never less than this for being further
    private static final double SUSPECT_NEAR = 8, SUSPECT_LEAST = 0.3;

    // for the tests, and a level whose rules are known: standing on block at feet height maxFeetY or lower resets you, anywhere
    public static void forbid(net.minecraft.world.level.block.Block block, int maxFeetY) {
        DEADLY.add(new Deadly(block, Integer.MIN_VALUE, 0, maxFeetY));
    }

    // every tick, with the player
    // falls that got us put back, since the game started (PathingBehavior logs what it was doing when one happens)
    private static int falls;

    public static int falls() {
        return falls;
    }

    // times we've been put back somewhere we'd been, whatever for
    private static int putBacks;

    public static int putBacks() {
        return putBacks;
    }

    private static Blocks blocks(Level level) {
        net.minecraft.core.BlockPos.MutableBlockPos at = new net.minecraft.core.BlockPos.MutableBlockPos();
        return (x, y, z) -> level.getBlockState(at.set(x, y, z)).getBlock();
    }

    // the last time the bot stepped off on purpose to be put back (System.currentTimeMillis), for the fall log
    private static volatile long steppedOffAt;

    public static void steppedOff() {
        steppedOffAt = System.currentTimeMillis();
    }

    public static boolean steppedOffLately() {
        return System.currentTimeMillis() - steppedOffAt < 15_000;
    }

    public static void tick(LocalPlayer p) {
        tick(p, null);
    }

    // a command the player sent themselves (/function to start a level over, /tp, a click on a chat line that runs one): a
    // teleport this soon after it is the command's doing, not a put back after a fall. flying round a level in creative and
    // then starting it again had "falling to y 46 put us back" learned, and every jump under y 47 for 64 blocks round refused
    static final int OWN_COMMAND_TICKS = 40;
    private static volatile int sinceCommand = OWN_COMMAND_TICKS;

    public static void commandSent() {
        sinceCommand = 0;
    }

    public static void tick(LocalPlayer p, baritone.api.pathing.goals.Goal goal) {
        if (p == null) {
            return;
        }
        if (p.level() != world) {
            world = p.level();
            forget();
            lowBlock = null;
            lastZ = Double.NaN;
            topY = lowY = Double.NaN;
            sinceTeleport = 0;
            sinceFlight = FLEW_LATELY;
            couldFly = p.getAbilities().mayfly;
        }
        sinceTeleport++;
        ticks++;
        if (p.getAbilities().flying || p.getAbilities().mayfly != couldFly) {
            couldFly = p.getAbilities().mayfly;
            sinceFlight = 0;
        } else if (sinceFlight < FLEW_LATELY) {
            sinceFlight++;
        }
        if (sinceCommand < OWN_COMMAND_TICKS) {
            sinceCommand++;
        }
        double x = p.getX(), y = p.getY(), z = p.getZ();
        if (p.getAbilities().flying || p.isSpectator() || p.isPassenger() || p.isFallFlying()) {
            // flying (creative, spectator), riding or gliding: going down isn't falling and nothing puts us back for it
            if (!Double.isNaN(lastZ)) {
                double dx = x - lastX, dy = y - lastY, dz = z - lastZ;
                if (dx * dx + dz * dz > 16 || dy > 2.5) {
                    sinceTeleport = 0;
                    landedSincePut = false;
                }
            }
            topY = lowY = Double.NaN;
            lowBlock = null;
            standBlock = null;
            groundTicks = 0;
            lastX = x;
            lastY = y;
            lastZ = z;
            return;
        }
        if (!Double.isNaN(lastZ)) {
            double dx = x - lastX, dy = y - lastY, dz = z - lastZ;
            // (or not as far, further than anything moves in a tick, and stopped dead: put back on a checkpoint a block or two
            // from the block that did it. Dam's stop 8 is under two blocks from the glass wall's top, and three landings on
            // it in a row went by unseen)
            net.minecraft.world.phys.Vec3 v = p.getDeltaMovement();
            boolean across = dx * dx + dz * dz > 16
                    || dx * dx + dz * dz > SHORT_PUT_BACK * SHORT_PUT_BACK && v.x * v.x + v.z * v.z < 1.0E-4;
            boolean teleported = across || dy > 2.5;
            // put back: up from where the fall got to, or anywhere well away (a server that catches you a block under the
            // course puts you back on a checkpoint at the same height, somewhere else)
            boolean settling = sinceTeleport < SETTLE_TICKS || sinceCommand < OWN_COMMAND_TICKS || sinceFlight < FLEW_LATELY;
            if (teleported) {
                teleports++;
                // (stood on and gone on from a good while ago: it wasn't that one)
                while (TRYING.size() > 1 && ticks - TRYING.peek().tick() > GONE_ON_FROM) {
                    Fine f = TRYING.poll().at();
                    if (f.cell() != standCell && f.cell() != lowCell) {
                        fine(f.block(), f.cell());
                    }
                }
                TRYING.clear();
                sinceTeleport = 0;
                landedSincePut = false;
                sinceCommand = OWN_COMMAND_TICKS; // (the one teleport that command gets; the next is something else)
            }
            boolean fell = !Double.isNaN(topY) && topY - lowY >= 0.5 && (y > lowY + 2.5 || across);
            boolean back = teleported && !settling && beenNear(x, y, z) && dx * dx + dz * dz < PUT_BACK_RANGE * PUT_BACK_RANGE;
            if (back) {
                putBacks++;
                // (whether or not there's anything new in it: the path in hand starts where we've been put, so it was still good, and
                // the same jump onto the same glass was made twelve times running)
                learned++;
            }
            // (caught in the air over it: the block we were about to be on. not the goal's, that's a course finished)
            long under = teleported && !settling && standBlock == null ? about(p.level(), lastX, lastY, lastZ, fallSpeed) : Long.MIN_VALUE;
            if (under != Long.MIN_VALUE && goal != null && goal.isInGoal(net.minecraft.core.BlockPos.getX(under), net.minecraft.core.BlockPos.getY(under) + 1, net.minecraft.core.BlockPos.getZ(under))) {
                under = Long.MIN_VALUE;
            } else if (back && under != Long.MIN_VALUE) {
                fell = true; // (a hop on the level: nothing fallen, and put back all the same)
            }
            // (and not far: going from one course to another, a level's start that we've stood on before, is a teleport too)
            // (and only just stepped onto it: stood there a while, it's someone starting the level over, not the block)
            if (teleported && !settling && !fell && standBlock != null && !standGoal && standTicks <= JUST_STEPPED && across && dx * dx + dz * dz < PUT_BACK_RANGE * PUT_BACK_RANGE
                    && beenNear(x, y, z)) {
                // walked onto it and got put back straight away, back to where we'd been
                int sx = net.minecraft.core.BlockPos.getX(standCell), sz = net.minecraft.core.BlockPos.getZ(standCell);
                if (!deadly(standBlock, sx, standFeet, sz) && !RouteMemory.trailFloor(standBlock, lastX, lastZ) && !pulledBack(x, y, z, standCell)
                        && learn(blocks(p.level()), standCell, standFeet)) {
                    if (Baritone.settings().learnFallFloor.value) {
                        Helper.HELPER.logDirect("Stepping onto " + standBlock.getName().getString() + " at y " + standFeet + " put us back, so the paths keep off that one and what it's joined to now (#set learnFallFloor false to stop that)");
                    }
                }
            }
            if (teleported && !settling && fell) {
                falls++;
                if (standBlock == null) {
                    // put back a moment before touching down: the server had us in the cell over it already. it's that block,
                    // not how low it is (River's first steps: "stay over y 94", and the finish is at y 92)
                    if (under != Long.MIN_VALUE) {
                        lowCell = under;
                        lowBlock = p.level().getBlockState(net.minecraft.core.BlockPos.of(under)).getBlock();
                        lowY = net.minecraft.core.BlockPos.getY(under) + 1;
                    }
                }
                if (Baritone.settings().chatDebug.value) {
                    System.out.println("[put back] from " + lastX + " " + lastY + " " + lastZ + ", down on " + lowBlock + (lowBlock == null ? "" : " " + net.minecraft.core.BlockPos.of(lowCell).toShortString()
                            + (FINE.contains(new Fine(lowBlock, lowCell)) ? ", fine before" : "") + (PULLED.contains(lowCell) ? ", pulled back from it before" : "")));
                }
                if (lowBlock != null) {
                    // came down on lowBlock and got put back: standing on that, that low, is what does it
                    int feet = (int) Math.floor(lowY + 0.1251);
                    // (but not something the trail we're on stands on: that went fine for whoever laid it, it was
                    // touching something else on the way, a wall of the wrong block, that did it)
                    int sx = net.minecraft.core.BlockPos.getX(lowCell), sz = net.minecraft.core.BlockPos.getZ(lowCell);
                    if (!deadly(lowBlock, sx, feet, sz) && !RouteMemory.trailFloor(lowBlock, lastX, lastZ) && !bouncy(lowBlock) && !pulledBack(x, y, z, lowCell)
                            && learn(blocks(p.level()), lowCell, feet)) {
                        if (Baritone.settings().learnFallFloor.value) {
                            Helper.HELPER.logDirect("Landing on " + lowBlock.getName().getString() + " at y " + feet + " put us back, so the paths keep off that one and what it's joined to now (#set learnFallFloor false to stop that)");
                        }
                    }
                } else {
                    // never touched down, put back in mid air: that low is somewhere the server won't have us
                    // (a trail that goes lower than that went fine: some block we came down on, not the height, did it)
                    int floor = Math.min((int) Math.floor(lowY + 1.0E-3) + 1, RouteMemory.trailLow(lastX, lastZ));
                    // (nor lower than somewhere we've stood and were fine, or than where we're going)
                    for (Fine f : FINE) {
                        if (Math.abs(net.minecraft.core.BlockPos.getX(f.cell()) - lastX) <= AROUND && Math.abs(net.minecraft.core.BlockPos.getZ(f.cell()) - lastZ) <= AROUND) {
                            floor = Math.min(floor, net.minecraft.core.BlockPos.getY(f.cell()) + 1);
                        }
                    }
                    if (goal instanceof baritone.api.pathing.goals.GoalBlock g && Math.abs(g.x - lastX) <= 2 * AROUND && Math.abs(g.z - lastZ) <= 2 * AROUND) {
                        floor = Math.min(floor, g.y);
                    }
                    if (floor > learned(lastX, lastZ)) {
                        FLOORS.add(new Learned((int) Math.floor(lastX), (int) Math.floor(lastZ), floor));
                        generation++;
                        learned++;
                        if (Baritone.settings().learnFallFloor.value) {
                            Helper.HELPER.logDirect("Falling to y " + (floor - 1) + " put us back, so the paths round here stay at y " + floor + " or higher now (#set learnFallFloor false to stop that)");
                        }
                    }
                }
            }
            if (teleported) {
                topY = lowY = Double.NaN;
                lowBlock = null;
                java.util.Arrays.fill(BEEN, null);
                put = new double[]{x, y, z};
            }
        }
        been(x, y, z);
        // (for a tick after a teleport the game still has us on the block we were on before it: that very block, the one that put
        // us back, was then "what we've been put on, so it's fine", and forgotten again as soon as it was learned)
        boolean grounded = p.onGround() && under(p.getOnPos(), x, y, z);
        if (grounded) {
            net.minecraft.world.level.block.Block on = p.level().getBlockState(p.getOnPos()).getBlock();
            long onCell = p.getOnPos().asLong();
            if (onCell != standCell) {
                standCell = onCell;
                standTicks = 0;
                standGoal = goal != null && goal.isInGoal((int) Math.floor(x), (int) Math.floor(y + 0.1251), (int) Math.floor(z));
            }
            standTicks++;
            // (let to fly but not in creative: a server's practice mode, which doesn't put anyone back for anything)
            if (standTicks == 1 && !bouncy(on) && (!p.getAbilities().mayfly || p.getAbilities().instabuild)) {
                TRYING.add(new Trying(new Fine(on, onCell), ticks));
            }
            standBlock = on;
            standFeet = (int) Math.floor(y + 0.1251);
            if (sinceTeleport < SETTLE_TICKS && standTicks == 1 && !landedSincePut) {
                // just put somewhere (a checkpoint): what we're standing on can't be something that resets us, here. a
                // put back right after landing on the same kind of block elsewhere (a fence post, a log) made it look
                // like one, and then the checkpoint itself was somewhere the paths kept off: nothing could be planned
                final net.minecraft.world.level.block.Block here = on;
                final int fx = (int) Math.floor(x), fz = (int) Math.floor(z), ff = standFeet;
                boolean wasDeadly = deadly(here, net.minecraft.core.BlockPos.getX(onCell), ff, net.minecraft.core.BlockPos.getZ(onCell));
                DEADLY.removeIf(d -> d.block() == here && ff <= d.maxFeetY()
                        && (d.x() == Integer.MIN_VALUE || Math.abs(d.x() - fx) <= AROUND && Math.abs(d.z() - fz) <= AROUND));
                fine(here, onCell);
                if (wasDeadly) {
                    generation++;
                    Helper.HELPER.logDebug("Put back onto " + here.getName().getString() + ": that's not what resets us here after all");
                }
            }
            // (the first floor after being put somewhere, that is: the next jump coming down on the glass inside the
            // settling time isn't being put back onto it)
            landedSincePut = true;
            long cell = net.minecraft.core.BlockPos.asLong((int) Math.floor(x), (int) Math.floor(y + 0.01), (int) Math.floor(z));
            if (cell != seenLast) {
                seenLast = cell;
                SEEN[seenNext] = cell;
                SEEN_AT[seenNext] = seenTotal++;
                seenNext = (seenNext + 1) % SEEN.length;
                seenCount = Math.min(seenCount + 1, SEEN.length);
            }
        } else {
            standBlock = null;
        }
        while (!TRYING.isEmpty() && ticks - TRYING.peek().tick() > FINE_AFTER) {
            Fine f = TRYING.poll().at();
            fine(f.block(), f.cell());
        }
        groundTicks = grounded || p.onClimbable() ? groundTicks + 1 : 0;
        if (grounded || p.onClimbable()) {
            // on the ground: the start of the next fall, unless this is the bottom of one (and still there a second later,
            // it's just somewhere lower down, walked or dropped to)
            if (Double.isNaN(topY) || y >= topY - 1 || groundTicks > 20) {
                topY = y;
                lowY = y;
                lowBlock = null;
            } else {
                lowY = Math.min(lowY, y);
                net.minecraft.core.BlockPos on = p.getOnPos();
                lowBlock = p.level().getBlockState(on).getBlock();
                lowCell = on.asLong();
            }
        } else if (!Double.isNaN(lowY)) {
            lowY = Math.min(lowY, y);
        }
        fallSpeed = Double.isNaN(lastZ) ? 0 : Math.max(0, lastY - y);
        lastX = x;
        lastY = y;
        lastZ = z;
    }

    private static double fallSpeed;

    // whether the block at can be what a player with their feet at x y z stands on
    static boolean under(net.minecraft.core.BlockPos at, double x, double y, double z) {
        return Math.abs(at.getX() + 0.5 - x) < 1.5 && Math.abs(at.getZ() + 0.5 - z) < 1.5 && at.getY() < y + 0.1 && at.getY() > y - 2.6;
    }

    // the block a player falling at speed from x y z comes down on in the next couple of ticks, Long.MIN_VALUE for none
    private static long about(Level level, double x, double y, double z, double speed) {
        double reach = 2 * speed + 0.3;
        net.minecraft.world.phys.AABB box = new net.minecraft.world.phys.AABB(x - 0.3, y - reach, z - 0.3, x + 0.3, y, z + 0.3);
        long best = Long.MIN_VALUE;
        double top = -1.0E9, off = 0;
        for (net.minecraft.core.BlockPos at : net.minecraft.core.BlockPos.betweenClosed(net.minecraft.util.Mth.floor(box.minX), net.minecraft.util.Mth.floor(box.minY) - 1, net.minecraft.util.Mth.floor(box.minZ),
                net.minecraft.util.Mth.floor(box.maxX), net.minecraft.util.Mth.floor(box.maxY), net.minecraft.util.Mth.floor(box.maxZ))) {
            net.minecraft.world.phys.shapes.VoxelShape shape = level.getBlockState(at).getCollisionShape(level, at);
            if (shape.isEmpty()) {
                continue;
            }
            double t = at.getY() + shape.max(net.minecraft.core.Direction.Axis.Y), o = Math.hypot(at.getX() + 0.5 - x, at.getZ() + 0.5 - z);
            if (t <= y + 1.0E-4 && t >= y - reach && (t > top + 1.0E-6 || t > top - 1.0E-6 && o < off)) {
                top = t;
                off = o;
                best = at.asLong();
            }
        }
        return best;
    }
}
