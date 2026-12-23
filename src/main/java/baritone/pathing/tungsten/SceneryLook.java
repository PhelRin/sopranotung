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
import baritone.api.pathing.goals.GoalBlock;
import baritone.api.utils.BetterBlockPos;
import baritone.behavior.FallFloor;
import baritone.behavior.KnownCourses;
import baritone.pathing.movement.CalculationContext;
import baritone.pathing.movement.MovementHelper;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.BarrierBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.LiquidBlock;

/**
 * What a player sees before the first jump: which blocks are the course and which are what it's built over. Nothing in the
 * blocks says which ones put you back, but the course is odds and ends hung in the way, and the rest is a river, a beach, a
 * wood: a lot of the same thing side by side. What counts is what shows, not what it's joined to underneath: River's stepping
 * stones are the top of a rock of a hundred thousand blocks, and four of them stick out of the water. (On fifteen recorded
 * levels nearly every block stood on shows a patch of 22 or less of its kind, nearly every one beside the course that puts you
 * back 60 or more, and nobody ever stood on leaves.) It's a price and not a no: now and then the way does go along the ground.
 */
final class SceneryLook {

    // how much of the same side by side (corners and a step up or down count) starts to look like scenery, and when it can't
    // be anything else
    static final int PIECE = 24, ALL_ONE = 60;
    // what stepping on it costs, in ticks: more than any amount of looking for a way that doesn't
    static final double MOST = 4000, LEAVES = 3000;
    // and each step along it after that
    static final double SAME_PIECE = 300;
    private static final double CHANGE = 30, OFF_COLOUR = 120;
    // that many loose bits of what both ends stand on, and the course may well be all of it (Wheat's orange, past a windmill's
    // sails; both Endurances' wool). a nudge and no more: Chess has a hundred bits of its start's planks and isn't made of them
    private static final int LOOSE_BITS = 30, AROUND = 24, UP_DOWN = 16;
    // how near the start or the finish what it's on is sure to be fine
    private static final int BY = 2;
    // a block further down than both ends of the course
    private static final double DOWN = 100;

    // a kind of block the recordings of this course never stood on, somewhere they never went. not a no: a recording can have
    // left out a stretch
    private static final double NOT_COURSE = 2500;
    // a kind that's put us back round here, and never once been fine: what one block of it did the next will do (Endurance's
    // oak, four times one after the other). not a no either: River's logs, in the trees and in the course
    private static final double PUT_US_BACK = 1200;
    // and a kind we've not stood on yet, for each kind that's put us back so far: Dam's oak, its glass, its concrete, its dirt,
    // its moss, one fall after the other, with the wool fine all along
    private static final double UNPROVEN = 300;
    private static final int UNPROVEN_MOST = 3;

    static final class Piece {
        final Block block;
        int size;
        // it's been stood on and was fine
        boolean known;

        private Piece(Block block) {
            this.block = block;
        }
    }

    private final CalculationContext context;
    private final Long2ObjectOpenHashMap<Piece> pieces = new Long2ObjectOpenHashMap<>();
    private final BetterBlockPos start;
    private final GoalBlock goal;
    // the lower of the start and the finish
    private final int line;
    // what the whole course looks to be made of, if it's one thing
    private final Block colour;
    // what the recordings say, if this course is one of them
    final KnownCourses.Course course;

    SceneryLook(CalculationContext context, BetterBlockPos start, Goal goal) {
        this.context = context;
        this.start = start;
        this.goal = goal instanceof GoalBlock g ? g : null;
        this.line = this.goal == null ? start.y : Math.min(start.y, this.goal.y);
        Piece from = under(start.x, start.y, start.z), to = this.goal == null || !context.isLoaded(this.goal.x, this.goal.z) ? null : under(this.goal.x, this.goal.y, this.goal.z);
        this.course = KnownCourses.at((x, y, z) -> context.isLoaded(x, z) ? context.get(x, y, z).getBlock() : null, start, this.goal == null ? start : new BetterBlockPos(this.goal.x, this.goal.y, this.goal.z));
        this.colour = from != null && to != null && from.block == to.block && looseBits(from.block) ? from.block : null;
    }

    /** What standing at x y z costs for how it looks, coming from fx fy fz. */
    double price(int fx, int fy, int fz, int x, int y, int z) {
        // further down than both ends of it is towards where a fall puts you back
        double down = y < fy && y < line ? DOWN * (Math.min(fy, line) - y) : 0;
        Piece p = under(x, y, z);
        if (course != null) {
            if (course.cells().contains(BlockPos.asLong(x, y, z))) {
                return 0; // (somebody's stood right here and gone on)
            }
            Block on = p == null ? edgeOf(x, y, z) : p.block;
            if (on == null || p != null && (p.known || atAnEnd(p, x, y, z))) {
                return down;
            }
            // (of a kind that's course, but a whole beach of it: that much looks like what it looks like)
            return down + (course.floors().contains(on) ? p == null ? 0 : look(p) : NOT_COURSE);
        }
        if (p == null && colour != null) {
            // nothing under it: stood on the edge of the block next door. on a course all of one thing that had better be it
            // (Wheat, orange from start to finish: on the lip of an upside down stair on somebody's balcony, and it put us
            // back one time in three)
            Block edge = edgeOf(x, y, z);
            return down + (edge != null && edge != colour ? 2 * OFF_COLOUR : 0);
        }
        if (p == null || p.known || atAnEnd(p, x, y, z)) {
            return down;
        }
        double look = look(p);
        Piece from = under(fx, fy, fz);
        // (a course mostly goes on in what it's made of: a little for changing, to choose between two ways as good as each other)
        double change = colour != null ? p.block == colour ? 0 : OFF_COLOUR : from != null && from.block != p.block ? CHANGE : 0;
        double sus = FallFloor.suspect(p.block, x, y, z);
        change += sus > 0 ? PUT_US_BACK * sus : UNPROVEN * Math.min(UNPROVEN_MOST, FallFloor.unproven(p.block, x, z));
        return down + change + (look > 0 && from == p ? Math.min(look, SAME_PIECE) : look);
    }

    // on what the start or the finish is on, right by it: fine there, whatever it is (Desert's finish is on the sand that's the
    // end of you everywhere else). only what it's on: a start on a bank has the river right beside it
    private boolean atAnEnd(Piece p, int x, int y, int z) {
        return by(start.x, start.y, start.z, x, y, z) && p == under(start.x, start.y, start.z)
                || goal != null && by(goal.x, goal.y, goal.z, x, y, z) && p == under(goal.x, goal.y, goal.z);
    }

    private static boolean by(int ax, int ay, int az, int x, int y, int z) {
        return Math.abs(ax - x) <= BY && Math.abs(ay - y) <= 1 && Math.abs(az - z) <= BY;
    }

    /**
     * What a jump costs for what it runs over between its two blocks: the run up along the next block over, a step to a stop.
     * (Wheat: from one block of the course to the next, by way of the leaves beside it.)
     */
    double brushed(TungstenJumps.Jump jump) {
        if (jump.trace() == null) {
            return 0;
        }
        double most = 0;
        BetterBlockPos a = jump.src(), b = jump.dest();
        for (SimState st : jump.trace()) {
            if (!st.onGround) {
                continue;
            }
            // the block that holds us up and the one the middle of us is over: a server may go by either
            if (st.hasSupport) {
                most = Math.max(most, brushed(a, b, st.supportX, st.supportY, st.supportZ));
            }
            most = Math.max(most, brushed(a, b, Mth.floor(st.x), Mth.floor(st.y - 0.01), Mth.floor(st.z)));
        }
        return most;
    }

    /** Whether the ground at x y z looks like what puts you back: stepping stones level with the water are jumped between. */
    boolean notGround(int x, int y, int z) {
        Piece p = under(x, y, z);
        return p != null && !p.known && (look(p) > 0 || wrong(p.block, x, y, z)) && !atAnEnd(p, x, y, z);
    }

    // of a kind that isn't course, as far as anyone knows
    boolean wrong(Block on, int x, int y, int z) {
        return course == null ? FallFloor.suspect(on, x, y, z) > 0 : !course.floors().contains(on) && !course.cells().contains(BlockPos.asLong(x, y, z));
    }

    private double brushed(BetterBlockPos a, BetterBlockPos b, int x, int y, int z) {
        if (x == a.x && z == a.z || x == b.x && z == b.z || MovementHelper.fullyPassable(context, x, y, z)) {
            return 0;
        }
        Block block = context.get(x, y, z).getBlock();
        Piece p = piece(x, y, z, block);
        // (along the same piece as either end of it is no news)
        return p.known || atAnEnd(p, x, y + 1, z) || TungstenJumps.bouncy(context.get(x, y, z)) || p == under(a.x, a.y, a.z) || p == under(b.x, b.y, b.z) ? 0
                : Math.max(look(p), wrong(block, x, y + 1, z) ? course == null ? PUT_US_BACK * FallFloor.suspect(block, x, y + 1, z) : NOT_COURSE : 0);
    }

    double look(Piece p) {
        double big = p.size <= PIECE ? 0 : MOST * Math.min(1, Math.log((double) p.size / PIECE) / Math.log((double) ALL_ONE / PIECE));
        if (p.block instanceof LeavesBlock || p.block instanceof BarrierBlock) {
            // (a tree, or something nobody can see is there)
            big = Math.max(big, LEAVES);
        }
        return big;
    }

    // the piece of what a player with their feet in the cell is stood on (or in), null for a ladder and the like
    Piece under(int x, int y, int z) {
        Block block = context.get(x, y - 1, z).getBlock();
        if (!MovementHelper.fullyPassable(context, x, y - 1, z)) {
            return piece(x, y - 1, z, block);
        }
        block = context.get(x, y, z).getBlock();
        return block instanceof LiquidBlock ? piece(x, y, z, block) : null;
    }

    // the block whose rim a player in this cell is stood on, with air under the middle of them (TungstenJumps.rimNode)
    private Block edgeOf(int x, int y, int z) {
        for (int d = 0; d < 4; d++) {
            int nx = x + TungstenJumps.DIR_X[d], nz = z + TungstenJumps.DIR_Z[d];
            if (!MovementHelper.fullyPassable(context, nx, y - 1, nz) && MovementHelper.canWalkOn(context, nx, y - 1, nz)) {
                return context.get(nx, y - 1, nz).getBlock();
            }
        }
        return null;
    }

    private synchronized Piece piece(int x, int y, int z, Block block) {
        Piece had = pieces.get(BlockPos.asLong(x, y, z));
        if (had != null) {
            return had;
        }
        Piece p = new Piece(block);
        LongOpenHashSet in = new LongOpenHashSet();
        LongArrayList todo = new LongArrayList();
        in.add(BlockPos.asLong(x, y, z));
        todo.add(BlockPos.asLong(x, y, z));
        for (int i = 0; i < todo.size() && in.size() < ALL_ONE; i++) {
            long c = todo.getLong(i);
            int cx = BlockPos.getX(c), cy = BlockPos.getY(c), cz = BlockPos.getZ(c);
            for (int k = 0; k < 27; k++) {
                int nx = cx + k % 3 - 1, ny = cy + k / 3 % 3 - 1, nz = cz + k / 9 - 1;
                long n = BlockPos.asLong(nx, ny, nz);
                if (in.contains(n) || !context.isLoaded(nx, nz) || context.get(nx, ny, nz).getBlock() != block || !shows(nx, ny, nz)) {
                    continue;
                }
                Piece other = pieces.get(n);
                if (other != null) {
                    // (run into one that was too big to go round all of: it's more of that)
                    for (long own : in) {
                        pieces.put(own, other);
                    }
                    return other;
                }
                in.add(n);
                todo.add(n);
            }
        }
        p.size = in.size();
        for (long own : in) {
            pieces.put(own, p);
            p.known |= FallFloor.stoodFine(block, own);
        }
        return p;
    }

    // whether there's room over a block to be stood on it
    private boolean shows(int x, int y, int z) {
        return MovementHelper.fullyPassable(context, x, y + 1, z) && MovementHelper.fullyPassable(context, x, y + 2, z);
    }

    // whether there are LOOSE_BITS separate small pieces of block round the start, the finish and between
    private boolean looseBits(Block block) {
        java.util.Set<Piece> bits = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (int x = Math.min(start.x, goal.x) - AROUND; x <= Math.max(start.x, goal.x) + AROUND; x++) {
            for (int z = Math.min(start.z, goal.z) - AROUND; z <= Math.max(start.z, goal.z) + AROUND; z++) {
                if (!context.isLoaded(x, z)) {
                    continue;
                }
                for (int y = Math.min(start.y, goal.y) - UP_DOWN; y <= Math.max(start.y, goal.y) + UP_DOWN; y++) {
                    if (context.get(x, y, z).getBlock() == block && shows(x, y, z)) {
                        Piece p = piece(x, y, z, block);
                        if (p.size < PIECE && bits.add(p) && bits.size() >= LOOSE_BITS) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }
}
