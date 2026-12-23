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

package baritone.pathing.calc;

import baritone.api.pathing.movement.ActionCosts;
import baritone.Baritone;
import baritone.api.pathing.calc.IPath;
import baritone.api.pathing.calc.IPathFinder;
import baritone.api.pathing.goals.Goal;
import baritone.api.utils.interfaces.IGoalRenderPos;
import baritone.api.utils.BetterBlockPos;
import baritone.api.utils.Helper;
import baritone.api.utils.PathCalculationResult;
import baritone.pathing.movement.CalculationContext;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

import java.util.Optional;

/**
 * Any pathfinding algorithm that keeps track of nodes recursively by their cost (e.g. A*, dijkstra)
 *
 * @author leijurv
 */
public abstract class AbstractNodeCostSearch implements IPathFinder, Helper {

    protected final BetterBlockPos realStart;
    protected final int startX;
    protected final int startY;
    protected final int startZ;

    protected final Goal goal;

    private final CalculationContext context;

    /**
     * nodes live in 16x8x16 cells and only the cells go in the map
     * one big position to node map meant every single lookup was a cache miss into like 8 megs of keys
     * the next node is basically always right next to the last one so it's in the cell we just had. computers love that
     *
     * @see <a href="https://github.com/cabaletta/baritone/issues/107">Issue #107</a>
     */
    private final Long2ObjectOpenHashMap<PathNode[]> cells;
    private PathNode[] prevCell;
    private long prevCellKey = Long.MIN_VALUE; // nobody is pathing 2^27 chunks from spawn. nobody
    private int numNodesCreated;

    private static final int CELL_BITS_X = 4;
    private static final int CELL_BITS_Y = 3;
    private static final int CELL_BITS_Z = 4;
    private static final int CELL_SIZE = 1 << (CELL_BITS_X + CELL_BITS_Y + CELL_BITS_Z);

    protected PathNode startNode;

    protected PathNode mostRecentConsidered;

    protected final PathNode[] bestSoFar = new PathNode[COEFFICIENTS.length];

    // partial paths (no path to the goal yet) must end at or above this y (see Settings.partialPathMaxDrop). bestSoFar only
    // takes nodes up here; bestLowSoFar takes any node, for when there's really nothing else
    protected int partialFloorY = Integer.MIN_VALUE;
    protected final PathNode[] bestLowSoFar = new PathNode[COEFFICIENTS.length];

    private volatile boolean isFinished;

    protected boolean cancelRequested;
    // a what-if (trip asks) failing is not news. no "No path found =(" popup for a search nobody is walking
    protected boolean quiet;

    // the search ended because there was nothing left to expand, not because of a timeout or a cancel. only A* sets it
    protected volatile boolean exhausted;

    private volatile boolean waitedOn;

    /**
     * This is really complicated and hard to explain. I wrote a comment in the old version of MineBot but it was so
     * long it was easier as a Google Doc (because I could insert charts).
     *
     * @see <a href="https://docs.google.com/document/d/1WVHHXKXFdCR1Oz__KtK8sFqyvSwJN_H4lftkHFgmzlc/edit">here</a>
     */
    protected static final double[] COEFFICIENTS = {1.5, 2, 2.5, 3, 4, 5, 10};

    // 1 / COEFFICIENTS. dividing seven times per node is for people who want slow code
    protected static final double[] INVERSE_COEFFICIENTS = new double[COEFFICIENTS.length];

    static {
        for (int i = 0; i < COEFFICIENTS.length; i++) {
            INVERSE_COEFFICIENTS[i] = 1 / COEFFICIENTS[i];
        }
    }

    /**
     * If a path goes less than 5 blocks and doesn't make it to its goal, it's not worth considering.
     */
    protected static final double MIN_DIST_PATH = 5;

    /**
     * there are floating point errors caused by random combinations of traverse and diagonal over a flat area
     * that means that sometimes there's a cost improvement of like 10 ^ -16
     * it's not worth the time to update the costs, decrease-key the heap, potentially repropagate, etc
     * <p>
     * who cares about a hundredth of a tick? that's half a millisecond for crying out loud!
     */
    protected static final double MIN_IMPROVEMENT = 0.01;

    AbstractNodeCostSearch(BetterBlockPos realStart, int startX, int startY, int startZ, Goal goal, CalculationContext context) {
        this.realStart = realStart;
        this.startX = startX;
        this.startY = startY;
        this.startZ = startZ;
        this.goal = goal;
        this.context = context;
        this.cells = new Long2ObjectOpenHashMap<>(Baritone.settings().pathingMapDefaultSize.value, Baritone.settings().pathingMapLoadFactor.value);
        keepAbove(goal);
    }

    public void cancel() {
        cancelRequested = true;
    }

    // planning ahead gets the long timeouts because the player is busy walking the current segment anyway. once the
    // segment is over and the player is standing there waiting on us, that stops being true
    public void somebodyIsWaiting() {
        waitedOn = true;
    }

    protected boolean isWaitedOn() {
        return waitedOn;
    }

    // a search that is being waited on gets what a normal search gets, counted from when it started. a plan ahead that
    // already ran 5s toward an unreachable goal used to make the player stand there for the rest of its 5s. no more
    static long capIfWaitedOn(long deadline, long startTime, long normalTimeout) {
        return Math.min(deadline, startTime + normalTimeout);
    }

    // run on the search's own thread before it starts: the setup that's too slow for the game thread (the route guide)
    public Runnable beforeSearch;

    // PendingTables.misses when this search began: more by the end of it and something the search asked about was still
    // being worked out (see bestSoFar)
    private long missesAtStart;

    @Override
    public synchronized PathCalculationResult calculate(long primaryTimeout, long failureTimeout) {
        missesAtStart = baritone.pathing.movement.movements.PendingTables.misses();
        if (isFinished) {
            throw new IllegalStateException("Path finder cannot be reused!");
        }
        cancelRequested = false;
        if (beforeSearch != null) {
            beforeSearch.run();
        }
        context.claimSearchCaches();
        try {
            IPath path = calculate0(primaryTimeout, failureTimeout).map(IPath::postProcess).orElse(null);
            if (cancelRequested) {
                return new PathCalculationResult(PathCalculationResult.Type.CANCELLATION);
            }
            if (path == null) {
                return new PathCalculationResult(PathCalculationResult.Type.FAILURE);
            }
            int previousLength = path.length();
            path = path.cutoffAtLoadedChunks(context.bsi);
            if (path.length() < previousLength) {
                Helper.HELPER.logDebug("Cutting off path at edge of loaded chunks");
                Helper.HELPER.logDebug("Length decreased by " + (previousLength - path.length()));
            } else {
                Helper.HELPER.logDebug("Path ends within loaded chunks");
            }
            previousLength = path.length();
            path = path.staticCutoff(goal);
            if (path.length() < previousLength) {
                Helper.HELPER.logDebug("Static cutoff " + previousLength + " to " + path.length());
            }
            if (goal.isInGoal(path.getDest())) {
                return new PathCalculationResult(PathCalculationResult.Type.SUCCESS_TO_GOAL, path);
            } else {
                return new PathCalculationResult(PathCalculationResult.Type.SUCCESS_SEGMENT, path);
            }
        } catch (Exception e) {
            // the stack trace is for the log, the player gets the short version
            System.out.println("Pathing exception: " + e);
            e.printStackTrace();
            Helper.HELPER.logDirect("Path search failed. See the game log.");
            return new PathCalculationResult(PathCalculationResult.Type.EXCEPTION);
        } finally {
            // this is run regardless of what exception may or may not be raised by calculate0
            isFinished = true;
            context.releaseSearchCaches();
        }
    }

    protected abstract Optional<IPath> calculate0(long primaryTimeout, long failureTimeout);

    /**
     * Determines the distance squared from the specified node to the start
     * node. Intended for use in distance comparison, rather than anything that
     * considers the real distance value, hence the "sq".
     *
     * @param n A node
     * @return The distance, squared
     */
    protected double getDistFromStartSq(PathNode n) {
        int xDiff = n.x - startX;
        int yDiff = n.y - startY;
        int zDiff = n.z - startZ;
        return xDiff * xDiff + yDiff * yDiff + zDiff * zDiff;
    }

    /**
     * Attempts to search the block position hashCode long to {@link PathNode} map
     * for the node mapped to the specified pos. If no node is found,
     * a new node is created.
     *
     * @param x        The x position of the node
     * @param y        The y position of the node
     * @param z        The z position of the node
     * @param hashCode The hash code of the node, provided by {@link BetterBlockPos#longHash(int, int, int)}
     * @return The associated node
     * @see <a href="https://github.com/cabaletta/baritone/issues/107">Issue #107</a>
     */

    protected PathNode getNodeAtPosition(int x, int y, int z, long hashCode) {
        long cellKey = ((long) ((x >> CELL_BITS_X) & 0xFFFFFFF) << 36)
                | ((long) ((z >> CELL_BITS_Z) & 0xFFFFFFF) << 8)
                | ((y >> CELL_BITS_Y) & 0xFF);
        PathNode[] cell;
        if (cellKey == prevCellKey && prevCell != null) {
            cell = prevCell;
        } else {
            cell = cells.get(cellKey);
            if (cell == null) {
                cell = new PathNode[CELL_SIZE];
                cells.put(cellKey, cell);
            }
            prevCell = cell;
            prevCellKey = cellKey;
        }
        int index = ((y & ((1 << CELL_BITS_Y) - 1)) << (CELL_BITS_X + CELL_BITS_Z))
                | ((z & ((1 << CELL_BITS_Z) - 1)) << CELL_BITS_X)
                | (x & ((1 << CELL_BITS_X) - 1));
        PathNode node = cell[index];
        if (node == null) {
            node = new PathNode(x, y, z, goal);
            cell[index] = node;
            numNodesCreated++;
        }
        return node;
    }

    @Override
    public Optional<IPath> pathToMostRecentNodeConsidered() {
        return Optional.ofNullable(mostRecentConsidered).map(node -> new Path(realStart, startNode, node, 0, goal, context));
    }

    @Override
    public Optional<IPath> bestPathSoFar() {
        return bestSoFar(false, 0);
    }

    // where partial paths have to stay (see Settings.partialPathMaxDrop): goal is the goal as asked for, before a far one gets
    // its y dropped. a goal without a height (going to an x z, exploring, a set of blocks) leaves partial paths alone
    public void keepAbove(Goal goal) {
        int drop = Baritone.settings().partialPathMaxDrop.value;
        if (drop < 0 || !(goal instanceof IGoalRenderPos)) {
            partialFloorY = Integer.MIN_VALUE;
            return;
        }
        partialFloorY = Math.min(startY, ((IGoalRenderPos) goal).getGoalPos().getY()) - drop;
        // a course that goes down more than that is fine as long as it stays off the floor under it: what partialPathMaxDrop
        // is there to stop is a path down onto the ground under a parkour map, with no way back up. so with ground under us
        // (the lowest floor round the start, not far down), anything a couple of blocks over it will do
        int ground = groundUnder(context, startX, startY, startZ);
        if (ground != Integer.MIN_VALUE) {
            // (anywhere above the ground itself: the dead ends a bit above it, a chess piece, a course's lower floor with no
            // way back up, are what avoidPockets is for)
            partialFloorY = Math.min(partialFloorY, ground + 1);
        }
    }

    private static boolean something(CalculationContext context, int x, int y, int z) {
        net.minecraft.world.level.block.state.BlockState state = context.get(x, y, z);
        return !state.isAir() && (!state.getFluidState().isEmpty()
                || !state.getCollisionShape(context.bsi.access, net.minecraft.core.BlockPos.ZERO).isEmpty());
    }

    // a part path down off the course onto something with no way back up from it (a chess piece under a parkour level, the
    // floor of one that doesn't reset you) is a dead end the bot would sit in for good. a part path that ends more than a
    // block under the start has to end somewhere the search found a way on from that gets back up near the start's height;
    // if the best one doesn't, the best one that does (or one that doesn't go down at all) instead
    private void avoidPockets() {
        int band = startY - 1;
        boolean any = false;
        for (PathNode b : bestSoFar) {
            any |= b != null && b.y < band; // (only worth the walk over the tree if one of them went down)
        }
        if (!any) {
            return;
        }
        java.util.List<PathNode> all = tree();
        for (int i = 0; i < COEFFICIENTS.length; i++) {
            PathNode b = bestSoFar[i];
            if (b == null || !pocket(b, band)) {
                continue;
            }
            PathNode best = null;
            double bestH = Double.MAX_VALUE;
            for (PathNode n : all) {
                if (n.y < partialFloorY || pocket(n, band) || getDistFromStartSq(n) <= MIN_DIST_PATH * MIN_DIST_PATH) {
                    continue;
                }
                double h = n.estimatedCostToGoal + n.cost * INVERSE_COEFFICIENTS[i];
                if (h < bestH) {
                    bestH = h;
                    best = n;
                }
            }
            bestSoFar[i] = best;
        }
    }

    // every node the search reached, each knowing the highest y anywhere on from it in the search tree (treeTop) and whether
    // anything on from it is still open or still being worked out (treeOpen)
    private java.util.List<PathNode> tree() {
        java.util.List<PathNode> all = new java.util.ArrayList<>();
        for (PathNode[] cell : cells.values()) {
            for (PathNode n : cell) {
                if (n != null && n.cost < ActionCosts.COST_INF) {
                    n.treeTop = Integer.MIN_VALUE;
                    n.treeOpen = false;
                    all.add(n);
                }
            }
        }
        for (PathNode n : all) {
            int depth = 0;
            for (PathNode p = n; p != null && depth < 256; p = p.previous, depth++) {
                if (p.treeTop >= n.y) {
                    break; // (everything further up already knows something at least this high)
                }
                p.treeTop = n.y;
            }
            if (n.isOpen() || n.pending) {
                depth = 0;
                for (PathNode p = n; p != null && !p.treeOpen && depth < 256; p = p.previous, depth++) {
                    p.treeOpen = true;
                }
            }
        }
        return all;
    }

    // nowhere nearer the goal than here, and stuck here before: a parkour course often winds away from its finish before it
    // comes back (the hell level's start goes the other way round a lava pit). somewhere new the search can get to, the
    // nearest the goal of those, so the next search starts from further along. never somewhere we've stood lately (that's
    // where we came from), nor a dead end down below
    // searches from one spot that came up empty before going lower anyway, things still being worked out or not
    static final int STUCK_TIMES_TO_GO_LOWER = 3;
    // how long a search that finds nothing waits on the jumps still being worked out from round its start before it goes
    // somewhere new instead, and how near the start (blocks) those jumps' takeoffs have to be
    static final long EXPLORE_AFTER_MS = 30_000;
    static final long ASKED_WAIT_MS = 6_000;
    static final double EXPLORE_PENDING_NEAR = 2.5;

    // the node the search got to that's furthest along the remembered way (and a few cells along at least), or null
    private PathNode furthestAlong(baritone.behavior.RouteMemory.Guide guide) {
        PathNode best = null;
        int bestAt = MIN_ALONG - 1;
        for (PathNode[] cell : cells.values()) {
            for (PathNode n : cell) {
                if (n == null || n.cost >= ActionCosts.COST_INF) {
                    continue;
                }
                int at = baritone.pathing.tungsten.TungstenJumps.alongOverEdge(context, guide, n.x, n.y, n.z);
                if (at > bestAt || at == bestAt && best != null && n.cost < best.cost) {
                    bestAt = at;
                    best = n;
                }
            }
        }
        return best;
    }

    // a remembered way has to take us at least this many cells along it to be worth a part path (one: the next post the
    // player jumped to is progress, even when nothing past it can be seen yet and it is lower than here)
    static final int MIN_ALONG = 1;

    // a part path that ends where we've just been stood: on a course that goes away from its finish first (aqua's start goes
    // east round to stop 1, the finish is west), the best part path from the far end is back where we came from, and from
    // there it's out to the far end again, back and forth for good. the best one that ends somewhere we haven't been instead,
    // if there is one; if there isn't, it stands (the search's answer, and the stuck handling takes it from there)
    private void avoidGoingBack() {
        java.util.List<PathNode> all = null;
        for (int i = 0; i < COEFFICIENTS.length; i++) {
            PathNode b = bestSoFar[i];
            if (b == null || getDistFromStartSq(b) <= MIN_DIST_PATH * MIN_DIST_PATH || !baritone.behavior.FallFloor.beenNearThisGoal(b.x, b.y, b.z)) {
                continue;
            }
            int band = startY - 1;
            PathNode best = null;
            double bestH = Double.MAX_VALUE;
            if (all == null) {
                all = tree();
            }
            for (PathNode n : all) {
                if (n.y < partialFloorY || pocket(n, band) || getDistFromStartSq(n) <= MIN_DIST_PATH * MIN_DIST_PATH
                        || baritone.behavior.FallFloor.beenNearThisGoal(n.x, n.y, n.z)) {
                    continue;
                }
                double h = n.estimatedCostToGoal + n.cost * INVERSE_COEFFICIENTS[i];
                if (h < bestH) {
                    bestH = h;
                    best = n;
                }
            }
            if (best != null) {
                bestSoFar[i] = best;
            }
        }
    }

    // somewhere new is at least this far (across) from anywhere we've stood lately: not another spot on the same platform
    static final int EXPLORE_AWAY = 2;

    private PathNode explore() {
        int band = startY - 1;
        PathNode best = null;
        double bestH = Double.MAX_VALUE;
        for (PathNode n : tree()) {
            // (and only on the search's frontier: something on from it still open, or still being worked out. a spot the
            // search went right round already is a dead end, however near the goal: a pit under the finish)
            if (!n.treeOpen || n.y < partialFloorY || pocket(n, band) || getDistFromStartSq(n) <= MIN_DIST_PATH * MIN_DIST_PATH
                    || baritone.behavior.FallFloor.beenWithin(n.x, n.y, n.z, EXPLORE_AWAY)) {
                continue;
            }
            double h = n.estimatedCostToGoal + n.cost * 0.1;
            if (h < bestH) {
                bestH = h;
                best = n;
            }
        }
        return best;
    }

    // down below the start, and nothing the search has seen on from there gets back up near the start's height: a dead end,
    // as far as anyone knows yet
    private static boolean pocket(PathNode n, int band) {
        // (still open, or still being worked out, isn't enough: the pit under a level's finish has plenty of both, and a
        // part path down into it was where the bot ended up for good. a way back up has to be in what the search has seen;
        // a course that really does go on lower is what "going lower" in bestSoFar is for, once we've been stuck)
        return n.y < band && n.treeTop < band;
    }

    // how far round, and down, to look for the floor under the start
    static final int GROUND_AROUND = 6, GROUND_DOWN = 24;

    // the feet height on the lowest floor in the columns round x z, under y (Integer.MIN_VALUE if none of them has one within
    // GROUND_DOWN: a course over the void, where the drop rule stands as it is)
    static int groundUnder(CalculationContext context, int x, int y, int z) {
        if (context == null || context.bsi == null) {
            return Integer.MIN_VALUE;
        }
        int lowest = Integer.MAX_VALUE;
        for (int dx = -GROUND_AROUND; dx <= GROUND_AROUND; dx += 3) {
            for (int dz = -GROUND_AROUND; dz <= GROUND_AROUND; dz += 3) {
                if (!context.isLoaded(x + dx, z + dz)) {
                    return Integer.MIN_VALUE;
                }
                // the lowest surface (something solid, or water, with room over it) in the column
                int found = Integer.MIN_VALUE;
                boolean above = !something(context, x + dx, y, z + dz);
                for (int cy = y - 1; cy >= y - GROUND_DOWN; cy--) {
                    boolean here = something(context, x + dx, cy, z + dz);
                    if (here && above) {
                        found = cy + 1;
                    }
                    above = !here;
                }
                if (found != Integer.MIN_VALUE) {
                    lowest = Math.min(lowest, found); // (a column of solid all the way, or open all the way, says nothing)
                }
            }
        }
        return lowest == Integer.MAX_VALUE ? Integer.MIN_VALUE : lowest;
    }

    private static final boolean WAIT_LOG = System.getenv("SOPRANO_NEO_LOG") != null;

    // whether x y z is on the remembered way (or next to it, or a block over or under a cell of it)
    private boolean onGuide(int x, int y, int z) {
        for (int dy = -1; dy <= 2 && context.routeGuide != null; dy++) {
            if (context.routeGuide.alongNear(x, y + dy, z) >= 0) {
                return true;
            }
        }
        return false;
    }

    protected Optional<IPath> bestSoFar(boolean logInfo, int numNodes) {
        if (startNode == null) {
            return Optional.empty();
        }
        if (partialFloorY != Integer.MIN_VALUE && numNodes > 0) {
            avoidPockets(); // (the search's own answer, not the peeks at it to draw the path so far)
            avoidGoingBack();
        }
        if (numNodes > 0 && context.routeGuide != null) {
            // a remembered way from here: as far along it as the search got, rather than as near the goal (RouteMemory)
            PathNode along = furthestAlong(context.routeGuide);
            // (not if that's where we already are: a path nowhere, and next it's the stuck handling's wander off somewhere new
            // and the trail straight back here, round and round until the jump on from here is worked out. Lab 16, minutes)
            if (along != null && along != startNode) {
                if (logInfo) {
                    logDebug("Going along the way we went before (" + context.routeGuide.along(along.x, along.y, along.z) + " of " + context.routeGuide.length() + ")");
                }
                return Optional.of(new Path(realStart, startNode, along, numNodes, goal, context));
            }
        }
        // stood on the remembered way with no more of it found from here, and a jump from right here still being worked out
        // (the trail's own next one, as a rule: the ones the rule can't do are searched for in the background): wait for it
        // rather than take the part path that gets nearest the goal some other way. that one is off the way somebody went,
        // usually down, and on a course a block the way doesn't go by is a block there's no way on from: Dam, a hop down
        // off the pillar top a second before the chain up onto the fence was ready, and stood there for good. for the
        // first half minute; after that whatever there is
        // (or one this very search was told "don't know yet" about: a chain of hops is worked out in a few milliseconds,
        // done before the search that asked for it is, and the answer was there for the next search while this one went
        // back the way it came. Chess (harder), the leap off the third block)
        boolean young = numNodes > 0 && baritone.pathing.tungsten.TungstenJumps.stuckForMs(startX, startY, startZ) < EXPLORE_AFTER_MS;
        boolean waitHere = young && baritone.pathing.tungsten.NeoSearches.pendingNear(startX, startY, startZ, EXPLORE_PENDING_NEAR);
        // (a few seconds for that one: an answer that was on its way is there by the next look, and one that isn't coming
        // shouldn't hold a part path up for half a minute)
        boolean justAsked = numNodes > 0 && baritone.pathing.movement.movements.PendingTables.misses() != missesAtStart
                && baritone.pathing.tungsten.TungstenJumps.stuckForMs(startX, startY, startZ) < ASKED_WAIT_MS;
        // (on the way: the guide starts from the furthest along of its cells round where we are, which can be the one up on
        // the slab next door and not the ladder top we're standing on, a cell or two before it)
        boolean onTheWay = false;
        for (int dy = -1; dy <= 2 && !onTheWay && context.routeGuide != null; dy++) {
            onTheWay = context.routeGuide.alongNear(startX, startY + dy, startZ) >= 0;
        }
        boolean waitOnTheWay = (waitHere || justAsked) && onTheWay;
        if (WAIT_LOG && numNodes > 0) {
            System.out.println("[wait] from " + startX + " " + startY + " " + startZ + ": nodes " + numNodes + " stuck for "
                    + baritone.pathing.tungsten.TungstenJumps.stuckForMs(startX, startY, startZ) + " ms, pending near " + waitHere + ", just asked " + justAsked
                    + " (misses " + missesAtStart + " -> " + baritone.pathing.movement.movements.PendingTables.misses() + "), guide "
                    + (context.routeGuide == null ? "none" : onTheWay ? "here" : "not here") + ", waiting " + waitOnTheWay);
        }
        double bestDist = 0;
        for (int i = 0; i < COEFFICIENTS.length; i++) {
            if (bestSoFar[i] == null) {
                continue;
            }
            double dist = getDistFromStartSq(bestSoFar[i]);
            if (dist > bestDist) {
                bestDist = dist;
            }
            if (dist > MIN_DIST_PATH * MIN_DIST_PATH && !waitOnTheWay) { // square the comparison since distFromStartSq is squared
                if (COEFFICIENTS[i] >= 3 && onTheWay && !onGuide(bestSoFar[i].x, bestSoFar[i].y, bestSoFar[i].z)) {
                    // standing on the way we went before, and the best there is leads off it at a cost that says it's no way
                    // at all: onto the chess piece next to the course, twice, while the jump on was being worked out
                    continue;
                }
                if (logInfo) {
                    if (COEFFICIENTS[i] >= 3) {
                        System.out.println("Warning: cost coefficient is greater than three! Probably means that");
                        System.out.println("the path I found is pretty terrible (like sneak-bridging for dozens of blocks)");
                        System.out.println("But I'm going to do it anyway, because yolo");
                    }
                    System.out.println("Path goes for " + Math.sqrt(dist) + " blocks");
                    logDebug("A* cost coefficient " + COEFFICIENTS[i]);
                }
                return Optional.of(new Path(realStart, startNode, bestSoFar[i], numNodes, goal, context));
            }
        }
        // instead of returning bestSoFar[0], be less misleading
        // if it actually won't find any path, don't make them think it will by rendering a dark blue that will never actually happen
        // nowhere from here with the usual moves: next time, look for chains by way of ledges round here too
        boolean stuckHereBefore = baritone.pathing.tungsten.TungstenJumps.wantLedges(startX, startY, startZ);
        // nowhere to go at this height. going lower is a last resort: only once we've already been stuck right here, and nothing
        // (a neo, a ledge chain) is still being worked out that might show a way on up here
        // (or stuck right here a few times over: the background is never done on a big map, there's always something
        // queued, and waiting on all of it was waiting for good)
        int timesStuck = numNodes > 0 ? baritone.pathing.tungsten.TungstenJumps.stuckHere(startX, startY, startZ) : 0;
        if (partialFloorY != Integer.MIN_VALUE && stuckHereBefore && !waitOnTheWay
                && (!baritone.pathing.movement.movements.PendingTables.waiting() || timesStuck >= STUCK_TIMES_TO_GO_LOWER)) {
            for (int i = 0; i < COEFFICIENTS.length; i++) {
                if (bestLowSoFar[i] != null && getDistFromStartSq(bestLowSoFar[i]) > MIN_DIST_PATH * MIN_DIST_PATH) {
                    if (logInfo) {
                        logDebug("Nothing on at this height, going lower");
                    }
                    return Optional.of(new Path(realStart, startNode, bestLowSoFar[i], numNodes, goal, context));
                }
            }
        }
        // (not while a jump from right here is still being worked out, for the first half minute of that: the way on is
        // most likely that jump, and wandering off meant being somewhere else when it was ready. worse, a wander planned
        // ahead from the end of a path leads back along it, and got spliced into early: off the pad before the one the
        // path was going to, back to the start of the section, the searches round the far end waiting behind the ones
        // round wherever we'd wandered to. Lab 16, a minute and a half of hopping between the same three pads)
        // (and never for the path after this one, planned ahead from where this one ends: a wander from there starts back
        // along the path we're on, the executor splices into it early because it passes right where we stand, and we
        // turn round in the middle of the way forward. Chess (harder): the whole of the first recording found, and
        // the bot back at the start because nothing was known yet past its last block. when we get there and there's
        // still nothing, the search from there is the one that wanders)
        if (partialFloorY != Integer.MIN_VALUE && stuckHereBefore && numNodes > 0 && !waitHere && !planningAhead) {
            PathNode somewhereNew = explore();
            if (somewhereNew != null) {
                if (logInfo) {
                    logDebug("Nothing nearer the goal from here, going on somewhere new");
                }
                return Optional.of(new Path(realStart, startNode, somewhereNew, numNodes, goal, context));
            }
        }
        if (logInfo) {
            logDebug("Even with a cost coefficient of " + COEFFICIENTS[COEFFICIENTS.length - 1] + ", I couldn't get more than " + Math.sqrt(bestDist) + " blocks");
            logDebug("No path found =(");
            if (!planningAhead) {
                logNotification("No path found =(", true);
            }
        }
        return Optional.empty();
    }

    // an empty result from a search that ran out of nodes is a real "can't get there", from a timed out one it is only "not
    // yet". NOT exposed on public api
    // planning the next segment while the current one still runs: coming up empty there isn't news (the path goes on, and
    // it's asked again in a moment), so no popup for it. NOT exposed on public api
    protected boolean planningAhead;

    public final void planningAhead() {
        planningAhead = true;
    }

    public final void quiet() {
        quiet = true;
    }

    public final boolean exhausted() {
        return exhausted;
    }

    @Override
    public final boolean isFinished() {
        return isFinished;
    }

    @Override
    public final Goal getGoal() {
        return goal;
    }

    public BetterBlockPos getStart() {
        return new BetterBlockPos(startX, startY, startZ);
    }

    // as if nothing had been looked at yet, for the same search to be done over
    protected void forgetNodes() {
        cells.clear();
        prevCell = null;
        numNodesCreated = 0;
    }

    protected int mapSize() {
        return numNodesCreated;
    }
}
