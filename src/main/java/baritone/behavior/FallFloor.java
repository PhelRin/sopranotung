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
    private static Level world;
    // since the last time on the ground at the top of a fall
    private static double lastX, lastY, lastZ = Double.NaN;
    private static double topY = Double.NaN, lowY = Double.NaN;
    private static int groundTicks, sinceTeleport = SETTLE_TICKS;
    private static boolean landedSincePut = true;
    // what we last came down on below the top of the fall, if we did
    private static net.minecraft.world.level.block.Block lowBlock;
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

    private FallFloor() {}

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
        return RouteMemory.floorsNear(x, z) != null;
    }

    // bouncing off slime isn't standing on it: what put us back is what came after
    private static boolean bouncy(net.minecraft.world.level.block.Block b) {
        return b != null && b.getBounceRestitution() > 0;
    }

    public static void forget() {
        FLOORS.clear();
        DEADLY.clear();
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

    // standing on block (in cell y - 1, feet at y) at x z is somewhere the server puts us back from
    public static boolean deadly(net.minecraft.world.level.block.Block block, int x, int feetY, int z) {
        if (DEADLY.isEmpty() || !Baritone.settings().learnFallFloor.value) {
            return false;
        }
        for (Deadly d : DEADLY) {
            if (d.block() == block && feetY <= d.maxFeetY()
                    && (d.x() == Integer.MIN_VALUE || Math.abs(d.x() - x) <= AROUND && Math.abs(d.z() - z) <= AROUND)) {
                return true;
            }
        }
        return false;
    }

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
        }
        sinceTeleport++;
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
            boolean settling = sinceTeleport < SETTLE_TICKS || sinceCommand < OWN_COMMAND_TICKS;
            if (teleported) {
                sinceTeleport = 0;
                landedSincePut = false;
                sinceCommand = OWN_COMMAND_TICKS; // (the one teleport that command gets; the next is something else)
            }
            boolean fell = !Double.isNaN(topY) && topY - lowY >= 0.5 && (y > lowY + 2.5 || across);
            // (and not far: going from one course to another, a level's start that we've stood on before, is a teleport too)
            // (and only just stepped onto it: stood there a while, it's someone starting the level over, not the block)
            if (teleported && !settling && !fell && standBlock != null && !standGoal && standTicks <= JUST_STEPPED && across && dx * dx + dz * dz < PUT_BACK_RANGE * PUT_BACK_RANGE
                    && beenNear(x, y, z)) {
                // walked onto it and got put back straight away, back to where we'd been
                if (!deadly(standBlock, (int) Math.floor(lastX), standFeet, (int) Math.floor(lastZ)) && !RouteMemory.trailFloor(standBlock, lastX, lastZ)) {
                    DEADLY.add(new Deadly(standBlock, (int) Math.floor(lastX), (int) Math.floor(lastZ), standFeet));
                    generation++;
                    if (Baritone.settings().learnFallFloor.value) {
                        Helper.HELPER.logDirect("Stepping onto " + standBlock.getName().getString() + " at y " + standFeet + " put us back, so the paths round here keep off it there and lower now (#set learnFallFloor false to stop that)");
                    }
                }
            }
            if (teleported && !settling && fell) {
                falls++;
                if (lowBlock != null) {
                    // came down on lowBlock and got put back: standing on that, that low, is what does it
                    int feet = (int) Math.floor(lowY + 0.1251);
                    // (but not something the trail we're on stands on: that went fine for whoever laid it, it was
                    // touching something else on the way, a wall of the wrong block, that did it)
                    if (!deadly(lowBlock, (int) Math.floor(lastX), feet, (int) Math.floor(lastZ)) && !RouteMemory.trailFloor(lowBlock, lastX, lastZ) && !bouncy(lowBlock)) {
                        DEADLY.add(new Deadly(lowBlock, (int) Math.floor(lastX), (int) Math.floor(lastZ), feet));
                        generation++;
                        if (Baritone.settings().learnFallFloor.value) {
                            Helper.HELPER.logDirect("Landing on " + lowBlock.getName().getString() + " at y " + feet + " put us back, so the paths round here keep off it there and lower now (#set learnFallFloor false to stop that)");
                        }
                    }
                } else {
                    // never touched down, put back in mid air: that low is somewhere the server won't have us
                    // (a trail that goes lower than that went fine: some block we came down on, not the height, did it)
                    int floor = Math.min((int) Math.floor(lowY + 1.0E-3) + 1, RouteMemory.trailLow(lastX, lastZ));
                    if (floor > learned(lastX, lastZ)) {
                        FLOORS.add(new Learned((int) Math.floor(lastX), (int) Math.floor(lastZ), floor));
                        generation++;
                        if (Baritone.settings().learnFallFloor.value) {
                            Helper.HELPER.logDirect("Falling to y " + (floor - 1) + " put us back, so the paths round here stay at y " + floor + " or higher now (#set learnFallFloor false to stop that)");
                        }
                    }
                }
            }
            if (teleported) {
                topY = lowY = Double.NaN;
                lowBlock = null;
            }
        }
        if (p.onGround()) {
            net.minecraft.world.level.block.Block on = p.level().getBlockState(p.getOnPos()).getBlock();
            long onCell = p.getOnPos().asLong();
            if (onCell != standCell) {
                standCell = onCell;
                standTicks = 0;
                standGoal = goal != null && goal.isInGoal((int) Math.floor(x), (int) Math.floor(y + 0.1251), (int) Math.floor(z));
            }
            standTicks++;
            standBlock = on;
            standFeet = (int) Math.floor(y + 0.1251);
            if (sinceTeleport < SETTLE_TICKS && standTicks == 1 && !landedSincePut) {
                // just put somewhere (a checkpoint): what we're standing on can't be something that resets us, here. a
                // put back right after landing on the same kind of block elsewhere (a fence post, a log) made it look
                // like one, and then the checkpoint itself was somewhere the paths kept off: nothing could be planned
                final net.minecraft.world.level.block.Block here = on;
                final int fx = (int) Math.floor(x), fz = (int) Math.floor(z), ff = standFeet;
                if (DEADLY.removeIf(d -> d.block() == here && ff <= d.maxFeetY()
                        && (d.x() == Integer.MIN_VALUE || Math.abs(d.x() - fx) <= AROUND && Math.abs(d.z() - fz) <= AROUND))) {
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
        groundTicks = p.onGround() || p.onClimbable() ? groundTicks + 1 : 0;
        if (p.onGround() || p.onClimbable()) {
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
            }
        } else if (!Double.isNaN(lowY)) {
            lowY = Math.min(lowY, y);
        }
        lastX = x;
        lastY = y;
        lastZ = z;
    }
}
