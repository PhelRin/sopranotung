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
 * A jump round the end of a wall from a foothold with no room for a run up: a single block between two walls, and the
 * next block past the second wall, a block up (Dam, after the fence: the way the player who recorded it got round on the
 * twenty fifth go).
 * <p>
 * What makes it go: standing on the block you're inside the wall's line (the block holds you only where your side
 * overlaps it, and the wall is over the block), so the jump can't start there. A couple of ticks of run along the
 * edge, a hair off it, takes you out past the wall's line and off the block on the same tick, and the tick after
 * that the game still has you on the ground: the jump goes then, with the run's speed, and steers back in behind the
 * wall once it's past.
 * <p>
 * So: a spot to start from (a walk some way and a stop, anywhere on the foothold), a run of none to a few ticks at a
 * yaw, the jump at that yaw, and one turn in the air. The takeoffs that clear their first two ticks are tried, the
 * likeliest first.
 */
public final class EdgeNeo {

    private EdgeNeo() {}

    static final int SPOT_YAWS = 16, SPOT_TICKS = 14, STOP_TICKS = 12, RUN_MAX = 4, AIR_MAX = 14, TURN_MAX = 8, LAND_WALK = 5;
    static final float RUN_STEP = 5F, RUN_SPREAD = 75F, TURN_STEP = 15F, TURN_SPREAD = 90F;
    static final int TAKEOFFS = 600, SPOTS = 400;
    static final double AHEAD = 4;
    static final double STILL = 0.012, CELL = 0.02;

    private record Spot(List<PlayerSim.Controls> keys, SimState state) {}

    private record Takeoff(Spot spot, float yaw, boolean sprint, int run, SimState state, double speed) {}

    /**
     * From the sim's state (standing, at rest, on what goal.stand() holds) to standing at rest where goal.holds(), tx tz
     * being about where that is. null for none.
     */
    public static TungstenSearch.Plan search(PlayerSim start, Shuffle.Goal goal, double tx, double tz) {
        long simTicks = 0;
        java.util.function.BooleanSupplier cancelled = TungstenSearch.CANCELLED.get();
        double y0 = start.y, floor = goal.floor();
        PlayerSim sim = start.copy(), probe = start.copy();
        PlayerSim.Controls none = new PlayerSim.Controls(0, 0, false, false, 0F);
        SimState first = SimState.of(start);

        // where to start from: a walk one way for some ticks, then let go until still, all of it on the foothold
        List<Spot> spots = new ArrayList<>();
        LongOpenHashSet seen = new LongOpenHashSet();
        spots.add(new Spot(List.of(), first));
        seen.add(cell(first.x, first.z));
        // (and once more from each of those: into a corner along a wall, then out along the edge to the right hair's breadth)
        for (int from = 0, firsts = -1; from < spots.size() && spots.size() < SPOTS && (firsts < 0 || from < firsts); from++) {
            Spot base = spots.get(from);
            for (int i = 0; i < SPOT_YAWS; i++) {
                PlayerSim.Controls walk = new PlayerSim.Controls(1, 0, false, false, i * 360F / SPOT_YAWS);
                for (int n = 1; n <= SPOT_TICKS; n++) {
                    base.state.write(sim);
                    List<PlayerSim.Controls> keys = new ArrayList<>(base.keys);
                    boolean ok = true;
                    for (int t = 0; t < n && ok; t++) {
                        ok = on(sim, walk, goal, y0);
                        keys.add(walk);
                        simTicks++;
                    }
                    if (!ok) {
                        break; // (walked off it: more of the same does too)
                    }
                    for (int t = 0; t < STOP_TICKS && ok && sim.vx * sim.vx + sim.vz * sim.vz > STILL * STILL; t++) {
                        ok = on(sim, none, goal, y0);
                        keys.add(none);
                        simTicks++;
                    }
                    if (ok && sim.vx * sim.vx + sim.vz * sim.vz <= STILL * STILL && seen.add(cell(sim.x, sim.z))) {
                        spots.add(new Spot(keys, SimState.of(sim)));
                    }
                }
            }
            if (from == 0) {
                firsts = spots.size();
            }
        }

        // takeoffs: from each spot a run at a yaw, walking or sprinting, and the jump after none to RUN_MAX ticks of it
        // (as long as the game has us on the ground, which on the tick after running off the edge it still does). kept if
        // the jump and the tick after it touch nothing
        List<Takeoff> takeoffs = new ArrayList<>();
        for (Spot s : spots) {
            if (cancelled != null && cancelled.getAsBoolean()) {
                return null;
            }
            float to = yawTo(s.state.x, s.state.z, tx, tz);
            for (float d = -RUN_SPREAD; d <= RUN_SPREAD; d += RUN_STEP) {
                float yaw = to + d;
                PlayerSim.Controls jump = new PlayerSim.Controls(1, 0, true, true, yaw), fly = new PlayerSim.Controls(1, 0, false, true, yaw);
                for (int sp = 0; sp < 2; sp++) {
                    PlayerSim.Controls run = new PlayerSim.Controls(1, 0, false, sp == 1, yaw);
                    s.state.write(sim);
                    for (int m = 0; m <= RUN_MAX; m++) {
                        if (m > 0) {
                            simTicks++;
                            if (!Keys.step(sim, run) || !sim.onGround || Math.abs(sim.y - y0) > 1.0E-6) {
                                break;
                            }
                        } else if (sp == 1) {
                            continue; // (no run: the same takeoff as walking's)
                        }
                        SimState at = SimState.of(sim);
                        at.write(probe);
                        simTicks += 2;
                        if (Keys.step(probe, jump) && !probe.onGround && !probe.horizontalCollision
                                && Keys.step(probe, fly) && !probe.onGround && !probe.horizontalCollision) {
                            double ux = tx - at.x, uz = tz - at.z;
                            if (probe.vx * ux + probe.vz * uz > 0) {
                                // (how far off it could be a few ticks on, going as it is: the nearest and fastest first)
                                takeoffs.add(new Takeoff(s, yaw, sp == 1, m, at,
                                        AHEAD * Math.sqrt(probe.vx * probe.vx + probe.vz * probe.vz) - Math.hypot(tx - probe.x, tz - probe.z)));
                            }
                        }
                    }
                }
            }
        }
        takeoffs.sort((a, b) -> Double.compare(b.speed, a.speed));
        if (LOG) {
            System.out.println("[edge neo] " + spots.size() + " spots, " + takeoffs.size() + " takeoffs");
        }

        // flights: the jump, on at its yaw for a few ticks, then one turn and that yaw until it's down
        double[] nearest = {0, 0, 0, 99};
        for (int n = 0; n < takeoffs.size() && n < TAKEOFFS; n++) {
            if (cancelled != null && cancelled.getAsBoolean()) {
                return null;
            }
            Takeoff t = takeoffs.get(n);
            float to = yawTo(t.state.x, t.state.z, tx, tz);
            PlayerSim.Controls jump = new PlayerSim.Controls(1, 0, true, true, t.yaw), straight = new PlayerSim.Controls(1, 0, false, true, t.yaw);
            for (int k = 1; k <= TURN_MAX; k++) {
                for (float d = -TURN_SPREAD; d <= TURN_SPREAD; d += TURN_STEP) {
                    PlayerSim.Controls turned = new PlayerSim.Controls(1, 0, false, true, to + d);
                    t.state.write(sim);
                    List<PlayerSim.Controls> keys = new ArrayList<>();
                    keys.add(jump);
                    simTicks++;
                    boolean ok = Keys.step(sim, jump), landed = false;
                    for (int i = 1; i <= AIR_MAX && ok && !landed; i++) {
                        PlayerSim.Controls c = i < k ? straight : turned;
                        ok = Keys.step(sim, c);
                        keys.add(c);
                        simTicks++;
                        if (LOG && ok && sim.y >= floor) {
                            double off = Math.hypot(tx - sim.x, tz - sim.z);
                            if (off < nearest[3]) {
                                nearest = new double[]{sim.x, sim.y, sim.z, off};
                            }
                        }
                        if (sim.onGround) {
                            landed = Math.abs(sim.y - floor) < 1.0E-6 && goal.holds(sim.x, sim.y, sim.z);
                            ok = landed;
                        } else if (sim.vy < 0 && sim.y < floor - 1.0E-6) {
                            ok = false; // (under it and falling)
                        }
                    }
                    if (!landed) {
                        continue;
                    }
                    List<PlayerSim.Controls> stop = settle(sim, probe, goal, tx, tz);
                    if (stop == null) {
                        continue;
                    }
                    List<PlayerSim.Controls> all = new ArrayList<>(t.spot.keys);
                    PlayerSim.Controls run = new PlayerSim.Controls(1, 0, false, t.sprint, t.yaw);
                    for (int m = 0; m < t.run; m++) {
                        all.add(run);
                    }
                    all.addAll(keys);
                    all.addAll(stop);
                    if (LOG) {
                        System.out.printf("[edge neo] takeoff %d: from %.3f %.3f, %s %d ticks at yaw %.1f, turn to %.1f after %d, %d ticks%n", n,
                                t.spot.state.x, t.spot.state.z, t.sprint ? "sprint" : "walk", t.run, t.yaw, to + d, k, all.size());
                    }
                    return plan(start, all, takeoffs.size(), simTicks);
                }
            }
        }
        if (LOG) {
            System.out.printf("[edge neo] none: %d sim ticks, nearest over the floor %.3f %.3f %.3f (%.2f off)%n", simTicks, nearest[0], nearest[1], nearest[2], nearest[3]);
        }
        return null;
    }

    static final boolean LOG = System.getenv("SOPRANO_SHUFFLE_LOG") != null;

    // one tick of keys that stays on the foothold: on the ground, at its height, where it may be stood on
    private static boolean on(PlayerSim sim, PlayerSim.Controls c, Shuffle.Goal goal, double y0) {
        return Keys.step(sim, c) && sim.onGround && Math.abs(sim.y - y0) < 1.0E-6 && goal.stand(sim.x, sim.y, sim.z);
    }

    // down on the landing with the flight's speed: the keys that bring it to a stop there (let go, or a few ticks of walking at
    // the middle of it first), null if it goes off. sim is left stopped
    private static List<PlayerSim.Controls> settle(PlayerSim sim, PlayerSim probe, Shuffle.Goal goal, double tx, double tz) {
        SimState down = SimState.of(sim);
        PlayerSim.Controls none = new PlayerSim.Controls(0, 0, false, false, 0F);
        for (int walk = 0; walk <= LAND_WALK; walk++) {
            down.write(probe);
            List<PlayerSim.Controls> keys = new ArrayList<>();
            boolean ok = true;
            for (int t = 0; t < walk && ok; t++) {
                PlayerSim.Controls c = new PlayerSim.Controls(1, 0, false, false, yawTo(probe.x, probe.z, tx, tz));
                ok = on(probe, c, goal) ;
                keys.add(c);
            }
            for (int t = 0; t < STOP_TICKS && ok && probe.vx * probe.vx + probe.vz * probe.vz > STILL * STILL; t++) {
                ok = on(probe, none, goal);
                keys.add(none);
            }
            // (and stays: a few ticks more of nothing)
            for (int t = 0; t < 4 && ok; t++) {
                ok = on(probe, none, goal);
                keys.add(none);
            }
            if (ok && probe.vx * probe.vx + probe.vz * probe.vz <= STILL * STILL) {
                SimState.of(probe).write(sim);
                return keys;
            }
        }
        return null;
    }

    private static boolean on(PlayerSim sim, PlayerSim.Controls c, Shuffle.Goal goal) {
        return Keys.step(sim, c) && sim.onGround && Math.abs(sim.y - goal.floor()) < 1.0E-6 && goal.holds(sim.x, sim.y, sim.z);
    }

    // the yaw that faces tx tz from x z (0 is +z, 90 is -x)
    static float yawTo(double x, double z, double tx, double tz) {
        return (float) Math.toDegrees(Math.atan2(-(tx - x), tz - z));
    }

    private static long cell(double x, double z) {
        return Math.round(x / CELL) * 0x9E3779B97F4A7C15L ^ Math.round(z / CELL);
    }

    private static TungstenSearch.Plan plan(PlayerSim start, List<PlayerSim.Controls> keys, long looked, long simTicks) {
        // played back tick by tick from the start: the states are what the pilot follows
        PlayerSim sim = start.copy();
        List<SimState> states = new ArrayList<>();
        states.add(SimState.of(sim));
        for (PlayerSim.Controls c : keys) {
            Keys.step(sim, c);
            states.add(SimState.of(sim));
        }
        return new TungstenSearch.Plan(new ArrayList<>(keys), states, (int) looked, simTicks);
    }
}
