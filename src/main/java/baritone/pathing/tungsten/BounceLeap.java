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
import java.util.List;

/**
 * Off a block, down onto slime a long way under it, and up off the slime onto the next block: the slime four to fifteen
 * blocks down, the landing ten or more blocks along and anything up to as high as the takeoff, and the slime not always
 * under the straight line between the two (the recorded maps of December: Wheat, Desert 2, Endurance 2).
 * <p>
 * Two halves, each a handful of numbers: where to start the run from, which way to run, and on which tick to jump (or to
 * run off the edge with no jump), sprinting at the slime until the bounce. Then from each different bounce: which way to
 * face, and for how many ticks to go on holding forward before letting go. The first that comes down on the landing and
 * stops there is the plan.
 */
public final class BounceLeap {

    private BounceLeap() {}

    static final int SPOT_YAWS = 16, SPOT_TICKS = 10, STOP_TICKS = 12, SPOTS = 100, RUN_MAX = 14, DOWN_MAX = 60, UP_MAX = 70, BOUNCES = 1200;
    static final float[] RUN_OFF = {0F, -3F, 3F, -6F, 6F, -10F, 10F}, TURN_OFF = {0F, -10F, 10F, -20F, 20F, -32F, 32F};
    static final int[] HOLD = {70, 0, 3, 6, 9, 12, 16, 20, 26}, HOLD_ACROSS = {70, 0, 5, 10, 16};
    static final double STILL = 0.012, CELL = 0.04;
    static final boolean LOG = System.getenv("SOPRANO_SHUFFLE_LOG") != null;

    private record Spot(List<PlayerSim.Controls> keys, SimState state) {}

    private record Bounce(List<PlayerSim.Controls> keys, SimState state, double off) {}

    /**
     * From the sim's state (standing still on what goal.stand() holds) by way of the slime at sx sz to standing still where
     * goal.holds(), tx tz being the middle of that. null for none.
     */
    public static TungstenSearch.Plan search(PlayerSim start, Shuffle.Goal goal, double sx, double sz, double tx, double tz) {
        return search(start, goal, sx, sz, tx, tz, null);
    }

    /**
     * The same, and after the first slime a second bounce off the slime at next[0] next[1] before the landing (Desert 2: off
     * a ladder's top, slime, slime, and up onto the next ladder's top). next null for one bounce.
     */
    public static TungstenSearch.Plan search(PlayerSim start, Shuffle.Goal goal, double sx, double sz, double tx, double tz, double[] next) {
        long simTicks = 0;
        java.util.function.BooleanSupplier cancelled = TungstenSearch.CANCELLED.get();
        double y0 = start.y, floor = goal.floor();
        PlayerSim sim = start.copy(), probe = start.copy();
        PlayerSim.Controls none = new PlayerSim.Controls(0, 0, false, false, 0F);
        SimState first = SimState.of(start);

        // where to start the run from: a walk one way and a stop, on the block (the far end of it gives the longest run)
        List<Spot> spots = new ArrayList<>();
        LongOpenHashSet seen = new LongOpenHashSet();
        spots.add(new Spot(List.of(), first));
        seen.add(cell(first.x, first.z, 0, 0, 0));
        for (int i = 0; i < SPOT_YAWS && spots.size() < SPOTS; i++) {
            PlayerSim.Controls walk = new PlayerSim.Controls(1, 0, false, false, i * 360F / SPOT_YAWS);
            for (int n = 1; n <= SPOT_TICKS; n++) {
                first.write(sim);
                List<PlayerSim.Controls> keys = new ArrayList<>();
                boolean ok = true;
                for (int t = 0; t < n && ok; t++) {
                    ok = EdgeNeo.on(sim, walk, goal, y0);
                    keys.add(walk);
                    simTicks++;
                }
                if (!ok) {
                    break;
                }
                for (int t = 0; t < STOP_TICKS && ok && sim.vx * sim.vx + sim.vz * sim.vz > STILL * STILL; t++) {
                    ok = EdgeNeo.on(sim, none, goal, y0);
                    keys.add(none);
                    simTicks++;
                }
                if (ok && sim.vx * sim.vx + sim.vz * sim.vz <= STILL * STILL && seen.add(cell(sim.x, sim.z, 0, 0, 0))) {
                    spots.add(new Spot(keys, SimState.of(sim)));
                }
            }
        }

        // down: from each spot a sprint at the slime, a little to either side of it, the jump after none to RUN_MAX ticks of
        // it or no jump at all (run off the edge), forward held until the bounce
        List<Bounce> bounces = new ArrayList<>();
        seen.clear();
        for (Spot s : spots) {
            if (cancelled != null && cancelled.getAsBoolean()) {
                return null;
            }
            float at = EdgeNeo.yawTo(s.state.x, s.state.z, sx, sz);
            for (float d : RUN_OFF) {
                float yaw = at + d;
                PlayerSim.Controls run = new PlayerSim.Controls(1, 0, false, true, yaw), jump = new PlayerSim.Controls(1, 0, true, true, yaw);
                // (jumpAt RUN_MAX + 1: never, off the edge at a run)
                for (int jumpAt = 0; jumpAt <= RUN_MAX + 1; jumpAt++) {
                    s.state.write(sim);
                    List<PlayerSim.Controls> keys = new ArrayList<>(s.keys);
                    boolean ok = true, jumped = false, bounced = false;
                    for (int t = 0; t < RUN_MAX + DOWN_MAX && ok && !bounced; t++) {
                        boolean now = t == jumpAt && sim.onGround;
                        if (t == jumpAt && !sim.onGround || t < jumpAt && !sim.onGround && jumpAt <= RUN_MAX) {
                            ok = false; // (off the edge before the jump's tick: the no-jump run has that one)
                            break;
                        }
                        PlayerSim.Controls c = now ? jump : run;
                        jumped |= now;
                        ok = Keys.step(sim, c);
                        keys.add(c);
                        simTicks++;
                        bounced = ok && sim.bounced;
                        if (ok && !bounced && sim.onGround && (jumped || jumpAt > RUN_MAX) && t > jumpAt + 1) {
                            ok = false; // (down on something that isn't slime)
                        }
                        if (ok && sim.onGround && !bounced && Math.abs(sim.y - y0) > 1.0E-6 && !(jumped && t == jumpAt)) {
                            ok = false;
                        }
                    }
                    if (!ok || !bounced || sim.vy <= 0) {
                        continue;
                    }
                    // (high enough to come back up to the landing at all)
                    double apex = sim.y;
                    for (double v = sim.vy; v > 0; v = (v - 0.08) * 0.98) {
                        apex += v;
                    }
                    if (apex < floor && next == null || !seen.add(cell(sim.x, sim.z, sim.vx, sim.vz, sim.vy))) {
                        continue;
                    }
                    double hx = (next == null ? tx : next[0]) - sim.x, hz = (next == null ? tz : next[1]) - sim.z, hl = Math.hypot(hx, hz), vl = Math.hypot(sim.vx, sim.vz);
                    // how far off the way to the landing it's heading, as a sideways speed
                    double off = hl < 1.0E-6 || vl < 1.0E-6 ? 0 : Math.abs(sim.vx * hz - sim.vz * hx) / hl;
                    bounces.add(new Bounce(keys, SimState.of(sim), off));
                }
            }
        }
        bounces.sort((a, b) -> Double.compare(a.off, b.off));
        if (LOG) {
            System.out.println("[bounce leap] " + spots.size() + " spots, " + bounces.size() + " bounces, " + simTicks + " sim ticks");
        }
        if (next != null) {
            // across: from each bounce off the first slime a yaw at the second, forward held all the way or let go early,
            // until it's down on that and up off it. those are the bounces the way up starts from
            List<Bounce> second = new ArrayList<>();
            seen.clear();
            for (int n = 0; n < bounces.size() && n < BOUNCES && second.size() < BOUNCES; n++) {
                if (cancelled != null && cancelled.getAsBoolean()) {
                    return null;
                }
                Bounce b = bounces.get(n);
                float to = EdgeNeo.yawTo(b.state.x, b.state.z, next[0], next[1]);
                for (float d : TURN_OFF) {
                    PlayerSim.Controls fly = new PlayerSim.Controls(1, 0, false, true, to + d), coast = new PlayerSim.Controls(0, 0, false, false, to + d);
                    for (int hold : HOLD_ACROSS) {
                        b.state.write(sim);
                        List<PlayerSim.Controls> keys = new ArrayList<>(b.keys);
                        boolean ok = true, bounced = false;
                        for (int t = 0; t < UP_MAX && ok && !bounced; t++) {
                            PlayerSim.Controls c = t < hold ? fly : coast;
                            ok = Keys.step(sim, c);
                            keys.add(c);
                            simTicks++;
                            bounced = ok && sim.bounced;
                            if (ok && sim.onGround && !bounced) {
                                ok = false; // (down on something that isn't slime)
                            }
                        }
                        if (!ok || !bounced || sim.vy <= 0) {
                            continue;
                        }
                        double apex = sim.y;
                        for (double v = sim.vy; v > 0; v = (v - 0.08) * 0.98) {
                            apex += v;
                        }
                        if (apex < floor || !seen.add(cell(sim.x, sim.z, sim.vx, sim.vz, sim.vy))) {
                            continue;
                        }
                        double hx = tx - sim.x, hz = tz - sim.z, hl = Math.hypot(hx, hz), vl = Math.hypot(sim.vx, sim.vz);
                        double off = hl < 1.0E-6 || vl < 1.0E-6 ? 0 : Math.abs(sim.vx * hz - sim.vz * hx) / hl;
                        second.add(new Bounce(keys, SimState.of(sim), off));
                    }
                }
            }
            second.sort((a, b) -> Double.compare(a.off, b.off));
            if (LOG) {
                System.out.println("[bounce leap] " + second.size() + " second bounces, " + simTicks + " sim ticks");
            }
            bounces = second;
        }

        // up: from each bounce a yaw, and forward held for so many ticks and then let go
        double[] nearest = {0, 0, 0, 99};
        for (int n = 0; n < bounces.size() && n < BOUNCES; n++) {
            if (cancelled != null && cancelled.getAsBoolean()) {
                return null;
            }
            Bounce b = bounces.get(n);
            float to = EdgeNeo.yawTo(b.state.x, b.state.z, tx, tz);
            for (float d : TURN_OFF) {
                PlayerSim.Controls fly = new PlayerSim.Controls(1, 0, false, true, to + d), coast = new PlayerSim.Controls(0, 0, false, false, to + d);
                for (int hold : HOLD) {
                    b.state.write(sim);
                    List<PlayerSim.Controls> keys = new ArrayList<>();
                    boolean ok = true, landed = false;
                    for (int t = 0; t < UP_MAX && ok && !landed; t++) {
                        PlayerSim.Controls c = t < hold ? fly : coast;
                        ok = Keys.step(sim, c);
                        keys.add(c);
                        simTicks++;
                        if (LOG && ok && sim.vy < 0 && Math.abs(sim.y - floor) < 0.5) {
                            double o = Math.hypot(tx - sim.x, tz - sim.z);
                            if (o < nearest[3]) {
                                nearest = new double[]{sim.x, sim.y, sim.z, o};
                            }
                        }
                        if (ok && sim.onGround) {
                            // (down with the edge of the feet on the edge of the block counts: it's the block, and the
                            // speed it came in with or a step at the middle takes the rest of us onto it, see settle)
                            double ex = tx - sim.x, ez = tz - sim.z, el = Math.max(1.0E-6, Math.hypot(ex, ez));
                            landed = !sim.bounced && Math.abs(sim.y - floor) < 1.0E-6
                                    && (goal.holds(sim.x, sim.y, sim.z) || goal.holds(sim.x + ex / el * EDGE, sim.y, sim.z + ez / el * EDGE));
                            ok = landed;
                        } else if (ok && sim.vy < 0 && sim.y < floor - 1.0E-6) {
                            ok = false;
                        }
                    }
                    if (!landed) {
                        continue;
                    }
                    List<PlayerSim.Controls> stop = settle(sim, probe, goal, tx, tz);
                    if (stop == null) {
                        continue;
                    }
                    List<PlayerSim.Controls> all = new ArrayList<>(b.keys);
                    all.addAll(keys);
                    all.addAll(stop);
                    if (LOG) {
                        System.out.printf("[bounce leap] bounce %d at %.2f %.2f %.2f (up at %.2f), then yaw %.0f held %d: %d ticks, %d sim ticks%n", n,
                                b.state.x, b.state.y, b.state.z, b.state.vy, to + d, hold, all.size(), simTicks);
                    }
                    return EdgeNeo.plan(start, all, bounces.size(), simTicks);
                }
            }
        }
        if (LOG) {
            System.out.printf("[bounce leap] none: %d sim ticks, nearest at the landing's height %.2f %.2f %.2f (%.2f off)%n", simTicks, nearest[0], nearest[1], nearest[2], nearest[3]);
        }
        return null;
    }

    // down on the landing (or on the edge of it, the middle of us not over it yet) with the flight's speed: the keys that
    // bring it to a stop on it, let go or a few ticks of walking at the middle of it first. by EDGE_TICKS it has to be on it
    // properly, and stay. null if it goes off; sim is left stopped
    private static List<PlayerSim.Controls> settle(PlayerSim sim, PlayerSim probe, Shuffle.Goal goal, double tx, double tz) {
        SimState down = SimState.of(sim);
        PlayerSim.Controls none = new PlayerSim.Controls(0, 0, false, false, 0F);
        for (int walk = 0; walk <= LAND_WALK; walk++) {
            down.write(probe);
            List<PlayerSim.Controls> keys = new ArrayList<>();
            boolean ok = true;
            for (int t = 0; t < walk && ok; t++) {
                PlayerSim.Controls c = new PlayerSim.Controls(1, 0, false, false, EdgeNeo.yawTo(probe.x, probe.z, tx, tz));
                ok = on(probe, c, goal, keys.size());
                keys.add(c);
            }
            for (int t = 0; t < STOP_TICKS && ok && (probe.vx * probe.vx + probe.vz * probe.vz > STILL * STILL || !goal.holds(probe.x, probe.y, probe.z)); t++) {
                ok = on(probe, none, goal, keys.size());
                keys.add(none);
            }
            for (int t = 0; t < 4 && ok; t++) {
                ok = on(probe, none, goal, EDGE_TICKS);
                keys.add(none);
            }
            if (ok && probe.vx * probe.vx + probe.vz * probe.vz <= STILL * STILL) {
                SimState.of(probe).write(sim);
                return keys;
            }
        }
        return null;
    }

    private static boolean on(PlayerSim sim, PlayerSim.Controls c, Shuffle.Goal goal, int tick) {
        return Keys.step(sim, c) && sim.onGround && Math.abs(sim.y - goal.floor()) < 1.0E-6 && (tick < EDGE_TICKS || goal.holds(sim.x, sim.y, sim.z));
    }

    // how far outside the landing the middle of us may come down (the feet are 0.3 either side of it), for how many ticks
    // after that it may still be outside it, and how many ticks of walking at the middle of the landing are tried
    static final double EDGE = 0.25;
    static final int EDGE_TICKS = 5, LAND_WALK = 6;

    private static long cell(double x, double z, double vx, double vz, double vy) {
        long h = Math.round(x / CELL) * 0x9E3779B97F4A7C15L ^ Math.round(z / CELL) * 0xC2B2AE3D27D4EB4FL;
        h ^= Math.round(vx / 0.02) * 0x165667B19E3779F9L ^ Math.round(vz / 0.02) * 0x27D4EB2F165667C5L ^ Math.round(vy / 0.05) * 0x85EBCA77C2B2AE63L;
        return h;
    }
}
