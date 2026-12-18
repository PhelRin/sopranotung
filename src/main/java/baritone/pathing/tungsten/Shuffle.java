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

import baritone.pathing.sim.PlayerSim;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.PriorityQueue;

/**
 * A short awkward move between two footholds a block or two apart that no jump rule covers: round a fence post by
 * hanging on the ladder under it and pushing into the post (a ladder is climbed by the cell the feet are in, not by
 * touching it, so with a fence over the ladder you go up beside the post as long as you're walking into it), off a
 * ladder's top into the ladder next to it and up that.
 *
 * Nothing clever: every way of holding the keys for a couple of ticks at a time, walking (no sprint: a sprint's first
 * tick is further than these footholds are wide), with or without space (a jump off the ground, a climb on a ladder),
 * kept inside a box round the two footholds, shortest first. The space of places and speeds in a box that small is
 * small enough to go through.
 */
public final class Shuffle {

    private Shuffle() {}

    // the keys are held this many ticks at a time
    static final int HOLD = 2;
    // the eight ways to face, and how far outside the two footholds it may go (across, up, down)
    static final int YAWS = 8;
    static final double MARGIN = 1.3, ABOVE = 1.6, BELOW = 1.3;
    // states are the same place and speed to this (blocks across, blocks up, blocks a tick)
    static final double CELL = 0.05, CELL_Y = 0.0625, SPEED = 0.04, SPEED_Y = 0.1;
    // standing still: slower than this, and still there after this many ticks of nothing held
    static final double STILL = 0.012;
    static final int REST_TICKS = 6;
    // (a block of straight line left to go counts as this many ticks: twice what a walk takes, to go at the landing first)
    static final double PER_BLOCK = 8.0;
    public static final long BUDGET = 80_000;

    private static final class Node {
        final SimState state;
        final Node parent;
        final PlayerSim.Controls keys;
        final int ticks;
        final double f;

        Node(SimState state, Node parent, PlayerSim.Controls keys, int ticks, double f) {
            this.state = state;
            this.parent = parent;
            this.keys = keys;
            this.ticks = ticks;
            this.f = f;
        }
    }

    /** Where a shuffle is going: a floor height, and whether a spot at that height is on the foothold. */
    public interface Goal {
        double floor();

        boolean holds(double x, double y, double z);

        /** Somewhere on the way that may be stood on (not the goal): false for ground that isn't the course's. */
        default boolean stand(double x, double y, double z) {
            return true;
        }
    }

    /**
     * From the sim's state (standing, at rest) to standing at rest on the landing. null for none inside the budget
     * (states looked at).
     */
    public static TungstenSearch.Plan search(PlayerSim start, Landing land, long budget) {
        return search(start, new Goal() {
            @Override
            public double floor() {
                return land.floor();
            }

            @Override
            public boolean holds(double x, double y, double z) {
                return land.holds(x, y, z);
            }
        }, land.centerX(), land.centerZ(), budget);
    }

    /** The same to anywhere the goal holds, tx tz being about where that is. */
    public static TungstenSearch.Plan search(PlayerSim start, Goal land, double tx, double tz, long budget) {
        return search(start, land, tx, tz, budget, false);
    }

    /**
     * The same, with sprinting as well when sprint is set (twice the ways to hold the keys, so half as far for the budget):
     * for a jump round the end of a wall from a block with no room for a run, where walking doesn't get far enough.
     */
    public static TungstenSearch.Plan search(PlayerSim start, Goal land, double tx, double tz, long budget, boolean sprint) {
        double ty = land.floor();
        double minX = Math.min(start.x, tx) - MARGIN, maxX = Math.max(start.x, tx) + MARGIN;
        double minZ = Math.min(start.z, tz) - MARGIN, maxZ = Math.max(start.z, tz) + MARGIN;
        double minY = Math.min(start.y, ty) - BELOW, maxY = Math.max(start.y, ty) + ABOVE;
        PlayerSim sim = start.copy();
        PlayerSim probe = start.copy();
        List<PlayerSim.Controls> actions = new ArrayList<>();
        for (int i = 0; i < YAWS; i++) {
            float yaw = i * 360F / YAWS;
            actions.add(new PlayerSim.Controls(1, 0, false, false, yaw));
            actions.add(new PlayerSim.Controls(1, 0, true, false, yaw));
            if (sprint) {
                actions.add(new PlayerSim.Controls(1, 0, false, true, yaw));
                actions.add(new PlayerSim.Controls(1, 0, true, true, yaw));
            }
        }
        actions.add(new PlayerSim.Controls(0, 0, false, false, 0F));
        actions.add(new PlayerSim.Controls(0, 0, true, false, 0F));
        PriorityQueue<Node> open = new PriorityQueue<>((a, b) -> Double.compare(a.f, b.f));
        LongOpenHashSet seen = new LongOpenHashSet();
        SimState first = SimState.of(start);
        open.add(new Node(first, null, null, 0, 0));
        seen.add(key(first));
        long looked = 0, simTicks = 0;
        double[] restAt = {0, 0, 0, 99}, anyAt = {0, 0, 0, 99};
        int shown = 0;
        java.util.function.BooleanSupplier cancelled = TungstenSearch.CANCELLED.get();
        while (!open.isEmpty() && looked < budget) {
            Node n = open.poll();
            looked++;
            if ((looked & 1023) == 0 && cancelled != null && cancelled.getAsBoolean()) {
                return null;
            }

            if (LOG) {
                double ex = tx - n.state.x, ey = ty - n.state.y, ez = tz - n.state.z, off = Math.sqrt(ex * ex + ey * ey + ez * ez);
                if (off < 0.15 && shown++ < 12) {
                    System.out.printf("[shuffle] near: %.3f %.3f %.3f v(%.3f %.3f %.3f) ground %s climb %s H %s holds %s t %d%n", n.state.x, n.state.y, n.state.z,
                            n.state.vx, n.state.vy, n.state.vz, n.state.onGround, n.state.climbing, n.state.horizontalCollision, land.holds(n.state.x, n.state.y, n.state.z), n.ticks);
                }
                if (off < anyAt[3]) {
                    anyAt = new double[]{n.state.x, n.state.y, n.state.z, off};
                }
                if (off < restAt[3] && n.state.onGround && n.state.vx * n.state.vx + n.state.vz * n.state.vz < STILL * STILL) {
                    restAt = new double[]{n.state.x, n.state.y, n.state.z, off};
                }
            }
            for (PlayerSim.Controls c : actions) {
                n.state.write(sim);
                boolean ok = true;
                for (int t = 0; t < HOLD && ok; t++) {
                    ok = Keys.step(sim, c) && sim.x > minX && sim.x < maxX && sim.z > minZ && sim.z < maxZ && sim.y > minY && sim.y < maxY
                            // (touching down on what's not to be stood on, for a tick in the middle of a hold too)
                            && (!sim.onGround || land.stand(sim.x, sim.y, sim.z) || Math.abs(sim.y - ty) < 1.0E-6 && land.holds(sim.x, sim.y, sim.z));
                    simTicks++;
                }
                if (!ok) {
                    continue;
                }
                SimState s = SimState.of(sim);
                if (!seen.add(key(s))) {
                    continue;
                }
                int ticks = n.ticks + HOLD;
                if (s.onGround && land.holds(s.x, s.y, s.z) && Math.abs(s.y - land.floor()) < 1.0E-6) {
                    // on it: let go and see whether it stops there. (not left to the queue: everything that can be reached
                    // in as many ticks from the start would come off it first, a quarter of a million states)
                    int stop = stops(s, probe, land);
                    if (stop >= 0) {
                        return plan(start, new Node(s, n, c, ticks, 0), stop, looked, simTicks);
                    }
                }
                double dx = tx - s.x, dy = ty - s.y, dz = tz - s.z;
                open.add(new Node(s, n, c, ticks, ticks + PER_BLOCK * Math.sqrt(dx * dx + dy * dy + dz * dz)));
            }
        }
        if (LOG) {
            System.out.printf("[shuffle] none: %d looked at, %d left open, %d seen, nearest at rest %.3f %.3f %.3f (%.2f off), nearest at all %.3f %.3f %.3f (%.2f off)%n",
                    looked, open.size(), seen.size(), restAt[0], restAt[1], restAt[2], restAt[3], anyAt[0], anyAt[1], anyAt[2], anyAt[3]);
        }
        return null;
    }

    static final boolean LOG = System.getenv("SOPRANO_SHUFFLE_LOG") != null;

    // how many ticks of nothing held it takes to stand still on the landing from s, and stay (-1: it doesn't)
    private static int stops(SimState s, PlayerSim probe, Goal land) {
        s.write(probe);
        PlayerSim.Controls none = new PlayerSim.Controls(0, 0, false, false, 0F);
        int stop = -1;
        for (int i = 0; i <= STOP_TICKS + REST_TICKS; i++) {
            if (stop < 0 && probe.vx * probe.vx + probe.vz * probe.vz < STILL * STILL) {
                stop = i;
            }
            if (stop >= 0 && i >= stop + REST_TICKS) {
                return land.holds(probe.x, probe.y, probe.z) ? stop : -1;
            }
            if (stop < 0 && i >= STOP_TICKS) {
                return -1;
            }
            if (!Keys.step(probe, none) || !probe.onGround || Math.abs(probe.y - land.floor()) > 1.0E-6 || !land.holds(probe.x, probe.y, probe.z)) {
                return -1;
            }
        }
        return -1;
    }

    static final int STOP_TICKS = 10;

    private static long key(SimState s) {
        long h = Math.round(s.x / CELL) * 0x9E3779B97F4A7C15L;
        h = (h ^ Math.round(s.z / CELL)) * 0xC2B2AE3D27D4EB4FL;
        h = (h ^ Math.round(s.y / CELL_Y)) * 0x165667B19E3779F9L;
        h = (h ^ Math.round(s.vx / SPEED)) * 0x9E3779B97F4A7C15L;
        h = (h ^ Math.round(s.vz / SPEED)) * 0xC2B2AE3D27D4EB4FL;
        h = (h ^ Math.round(s.vy / SPEED_Y)) * 0x165667B19E3779F9L;
        return h ^ (s.onGround ? 1 : 0) ^ (s.climbing ? 2 : 0) ^ (s.horizontalCollision ? 4 : 0);
    }

    private static TungstenSearch.Plan plan(PlayerSim start, Node end, int stop, long looked, long simTicks) {
        List<PlayerSim.Controls> held = new ArrayList<>();
        for (Node n = end; n.parent != null; n = n.parent) {
            held.add(n.keys);
        }
        Collections.reverse(held);
        // played back tick by tick from the start: the states are what the pilot follows
        PlayerSim sim = start.copy();
        List<PlayerSim.Controls> keys = new ArrayList<>();
        List<SimState> states = new ArrayList<>();
        states.add(SimState.of(sim));
        for (PlayerSim.Controls c : held) {
            for (int t = 0; t < HOLD; t++) {
                Keys.step(sim, c);
                keys.add(c);
                states.add(SimState.of(sim));
            }
        }
        PlayerSim.Controls none = new PlayerSim.Controls(0, 0, false, false, 0F);
        for (int t = 0; t < stop; t++) {
            Keys.step(sim, none);
            keys.add(none);
            states.add(SimState.of(sim));
        }
        return new TungstenSearch.Plan(keys, states, (int) looked, simTicks);
    }
}
