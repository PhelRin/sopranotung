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
import baritone.pathing.sim.CollisionProvider;
import baritone.pathing.sim.PlayerSim;

import java.util.ArrayList;
import java.util.List;

// a run at the landing that hops again the moment it touches down on the way (a pillar top between, a block's edge): the
// jump off the pad goes at full speed from wherever the first one came down, further than any jump from standing on it.
// a dam's pillar to the wool four down and seven across is two of those, and nothing else gets there. what the sim makes of
// running straight at the landing from src with W, sprint and jump held, after a run up of a few ticks
public final class HopChain {

    // the most run up ticks tried before the first jump, and the most times it may touch down on the way
    static final int MAX_RUN = 6, MAX_HOPS = 2, MAX_TICKS = 80;
    // aimed at the landing's middle, or this far to either side of it
    static final double[] SIDES = {0, 0.2, -0.2};
    static final double[] SOFT_SIDES = {0.35, -0.35, 0.5, -0.5};
    // where on the block the hop on the spot starts: this far behind its middle (away from the landing) and to either side,
    // never further from the middle than SPOT_MAX on either axis (the box is still well on the block there)
    static final double[] SPOT_BACK = {0.7, 0.45}, SPOT_SIDE = {0, 0.3, -0.3, 0.6, -0.6};
    static final double SPOT_MAX = 0.6, SPOT_NEAR = 0.2;
    static final int SPOT_TICKS = 30;

    private static double clamp(double off) {
        return Math.max(-SPOT_MAX, Math.min(SPOT_MAX, off));
    }
    // and it has to make it with the aim this many degrees off either way too (LookBehavior's wobble)
    static final float JITTER = 1.0F;
    // ticks of backing off first (S held, facing the landing), as far as the block goes
    static final int[] BACKS = {0, 6, 12};
    // the near corner aimed at: this far in from the block's sides
    static final double NEAR_INSET = 0.25;
    static final double[] NEAR_FOLLOW = {0.25, 0.12, 0.0};

    private HopChain() {}

    static final boolean LOG = System.getenv("SOPRANO_HOP_LOG") != null;
    static final String TRACE = System.getenv("SOPRANO_HOP_TRACE");

    public static TungstenSearch.Plan plan(CollisionProvider world, BetterBlockPos src, double floorY, Landing land) {
        return plan(world, src, floorY, land, p -> true);
    }

    /** the first of them that will do: one that won't isn't the end of it, the next run up at it may be a better one. */
    static TungstenSearch.Plan plan(CollisionProvider world, BetterBlockPos src, double floorY, Landing land, java.util.function.Predicate<TungstenSearch.Plan> willDo) {
        if (land.water()) {
            return null;
        }
        double dx = land.centerX() - (src.x + 0.5), dz = land.centerZ() - (src.z + 0.5);
        double dist = Math.sqrt(dx * dx + dz * dz);
        if (dist < 3) {
            return null;
        }
        double px = -dz / dist, pz = dx / dist;
        // (run -1: run at it all the way to the edge and jump there, however far that is: across the block next door,
        // a corner on the way, the way somebody runs at a jump from a block back)
        // (and first backing off away from it, to the far side of the block, for more run up)
        // aimed at the middle (or a little to either side), or at the near corner or edge of the block: a jump onto the
        // corner of a block a long way off diagonally is the shortest way there, and the only one that makes it
        // (Chess (hard)'s black wool after stop 4)
        List<double[]> aims = new ArrayList<>();
        for (double side : SIDES) {
            aims.add(new double[]{land.centerX() + px * side, land.centerZ() + pz * side});
        }
        aims.add(new double[]{Math.max(land.x() + NEAR_INSET, Math.min(land.x() + 1 - NEAR_INSET, src.x + 0.5)),
                Math.max(land.z() + NEAR_INSET, Math.min(land.z() + 1 - NEAR_INSET, src.z + 0.5))});
        // (and the nearest point of it from wherever we are, every tick: runs at the corner, then turns for it in the air,
        // the way a player goes for the corner of a block off at an angle)
        for (double inset : NEAR_FOLLOW) {
            aims.add(new double[]{Double.NaN, inset});
        }
        for (int back : BACKS) {
            for (int run = -1; run <= MAX_RUN; run++) {
                if (TungstenSearch.stopped()) {
                    return null;
                }
                for (double[] aim : aims) {
                    double ax = aim[0], az = aim[1];
                    TungstenSearch.Plan p = fly(world, src, floorY, land, back, run, ax, az, Double.NaN, Double.NaN, 0F);
                    if (p != null && fly(world, src, floorY, land, back, run, ax, az, Double.NaN, Double.NaN, JITTER) != null
                            && fly(world, src, floorY, land, back, run, ax, az, Double.NaN, Double.NaN, -JITTER) != null && willDo.test(p)) {
                        return p;
                    }
                }
            }
        }
        // from a spot at the back of the block, to one side or the other: the run from there leaves the block at a different
        // place (off its corner, not its side: a little nearer the landing, Desert's ladder after stop 4).
        // and a hop on the spot first: lands on the block's far end already moving, and the jump from there goes a block
        // further than any from standing on it. aimed wider to either side too: a post next to the landing (Desert's log
        // after stop 3) is flown round, not at
        List<double[]> wide = new ArrayList<>(aims);
        for (double side : SOFT_SIDES) {
            wide.add(new double[]{land.centerX() + px * side, land.centerZ() + pz * side});
        }
        double ux = dx / dist, uz = dz / dist;
        for (double behind : SPOT_BACK) {
            for (double side : SPOT_SIDE) {
                if (TungstenSearch.stopped()) {
                    return null;
                }
                double[] spot = {src.x + 0.5 + clamp(px * side - ux * behind), src.z + 0.5 + clamp(pz * side - uz * behind)};
                for (double[] aim : wide) {
                    double ax = aim[0], az = aim[1];
                    // (a run from there to the edge and the jump off it, or the hop on the spot and the jump where it lands)
                    for (boolean soft : new boolean[]{false, true}) {
                        int run = soft ? 0 : -1;
                        TungstenSearch.Plan p = fly(world, src, floorY, land, 0, run, ax, az, Double.NaN, Double.NaN, 0F, 1.0, spot, soft);
                        if (p != null && fly(world, src, floorY, land, 0, run, ax, az, Double.NaN, Double.NaN, VIA_JITTER, 1.0, spot, soft) != null
                                && fly(world, src, floorY, land, 0, run, ax, az, Double.NaN, Double.NaN, -VIA_JITTER, 1.0, spot, soft) != null
                                && fly(world, src, floorY, land, 0, run, ax, az, Double.NaN, Double.NaN, 0F, VIA_DRAG, spot, soft) != null && willDo.test(p)) {
                            if (LOG) {
                                System.out.printf("[hop chain] %s: from %.2f %.2f aim %.2f %.2f%n", soft ? "a hop on the spot first" : "a run from a spot", spot[0], spot[1], ax, az);
                            }
                            return p;
                        }
                    }
                }
            }
        }
        // by way of a block on the way: the first jump at the bit of it nearest the landing, and the hop off it at the
        // landing. off at an angle from the straight line, it's what a straight run at the landing never touches (Chess
        // (harder) after stop 2: off the black wool onto the corner of the quartz, and on from its edge to the stair)
        for (double[] via : vias(world, src, floorY, land)) {
            for (int back : BACKS) {
                for (int run = -1; run <= MAX_RUN; run++) {
                    if (TungstenSearch.stopped()) {
                        return null;
                    }
                    for (double inset : VIA_INSETS) {
                        double vx = Math.max(via[0] + inset, Math.min(via[0] + 1 - inset, land.centerX()));
                        double vz = Math.max(via[1] + inset, Math.min(via[1] + 1 - inset, land.centerZ()));
                        for (double[] aim : new double[][]{{land.centerX(), land.centerZ()}, {Double.NaN, NEAR_FOLLOW[0]}}) {
                            TungstenSearch.Plan p = fly(world, src, floorY, land, back, run, aim[0], aim[1], vx, vz, 0F);
                            if (p != null && fly(world, src, floorY, land, back, run, aim[0], aim[1], vx, vz, VIA_JITTER) != null
                                    && fly(world, src, floorY, land, back, run, aim[0], aim[1], vx, vz, -VIA_JITTER) != null
                                    && fly(world, src, floorY, land, back, run, aim[0], aim[1], vx, vz, 0F, VIA_DRAG) != null && willDo.test(p)) {
                                if (LOG) {
                                    System.out.printf("[hop chain] by way of %d %d: back %d run %d inset %.2f%n", (int) via[0], (int) via[1], back, run, inset);
                                }
                                return p;
                            }
                        }
                    }
                }
            }
        }
        return null;
    }

    // how far in from the via block's sides the first jump aims (less than nothing: the middle of us just off it, the box
    // still on it), and the aim's wobble that still has to make it
    static final double[] VIA_INSETS = {0.15, 0.0, -0.15, -0.22, -0.27};
    static final float VIA_JITTER = 0.5F;
    static final double VIA_DRAG = 0.998;
    static final int MAX_VIAS = 6;

    // blocks between src and the landing with a top a hop can go from: as high as src's floor give or take, not src's
    // own cell or the landing's
    static List<double[]> vias(CollisionProvider world, BetterBlockPos src, double floorY, Landing land) {
        List<double[]> out = new ArrayList<>();
        int x0 = Math.min(src.x, land.x()) - 1, x1 = Math.max(src.x, land.x()) + 1;
        int z0 = Math.min(src.z, land.z()) - 1, z1 = Math.max(src.z, land.z()) + 1;
        int fy = (int) Math.floor(floorY);
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                if (x == src.x && z == src.z || x == land.x() && z == land.z()) {
                    continue;
                }
                double ds = Math.hypot(x + 0.5 - (src.x + 0.5), z + 0.5 - (src.z + 0.5)), dl = Math.hypot(x + 0.5 - land.centerX(), z + 0.5 - land.centerZ());
                if (ds < 1.5 || dl < 1.5) {
                    continue;
                }
                for (int y = fy; y <= fy + 1; y++) {
                    double top = TungstenJumps.floorTop(world, x, y, z);
                    if (!Double.isNaN(top) && top >= floorY - 0.6 && top <= floorY + 1.3) {
                        out.add(new double[]{x, z, ds + dl});
                        break;
                    }
                }
            }
        }
        // (the ones least out of the way first)
        out.sort((a, b) -> Double.compare(a[2], b[2]));
        return out.size() > MAX_VIAS ? out.subList(0, MAX_VIAS) : out;
    }

    // running on with no jump, the next tick is off the ground
    // (and not back on it straight after: running across the corner where two blocks meet, the box drops off for a tick
    // and lands on the next block, and a jump there comes down on that block, short)
    private static boolean offTheEdge(PlayerSim sim, float yaw) {
        PlayerSim next = sim.copy();
        if (!Keys.step(next, Keys.run(yaw, false)) || next.onGround) {
            return false;
        }
        for (int i = 0; i < 3; i++) {
            if (!Keys.step(next, Keys.run(yaw, false))) {
                return true;
            }
            if (next.onGround && Math.abs(next.y - sim.y) < 0.6) {
                return false;
            }
        }
        return true;
    }

    private static TungstenSearch.Plan fly(CollisionProvider world, BetterBlockPos src, double floorY, Landing land, int back, int run, double ax,
                                           double az, double viaX, double viaZ, float aimError) {
        return fly(world, src, floorY, land, back, run, ax, az, viaX, viaZ, aimError, 1.0);
    }

    private static TungstenSearch.Plan fly(CollisionProvider world, BetterBlockPos src, double floorY, Landing land, int back, int run, double ax,
                                           double az, double viaX, double viaZ, float aimError, double drag) {
        return fly(world, src, floorY, land, back, run, ax, az, viaX, viaZ, aimError, drag, null, false);
    }

    // drag: what's left of the speed across each tick in the air, on top of what the sim takes (1: none). a plan that only
    // just makes it in the sim falls short in the game, which is a hair slower (Chess (harder)'s stair, by half a hundredth)
    // spot (x z, or null): walk there on the block first and stand still. where on the block the run starts decides where it
    // leaves it and the line it flies, so a few are tried.
    // soft: the first jump goes with W alone, sprint only once it's in the air. half as far as a sprint jump, so it comes
    // down on the same block it left, at the far end of it and at speed, and the jump from there is a running one (a
    // player's hop on the spot before a long jump off a single block)
    private static TungstenSearch.Plan fly(CollisionProvider world, BetterBlockPos src, double floorY, Landing land, int back, int run, double ax,
                                           double az, double viaX, double viaZ, float aimError, double drag, double[] spot, boolean soft) {
        PlayerSim sim = NeoSearches.standing(world, src, floorY);
        PlayerSim probe = sim.copy();
        List<PlayerSim.Controls> keys = new ArrayList<>();
        List<SimState> states = new ArrayList<>();
        states.add(SimState.of(sim));
        for (int b = 0; b < back; b++) {
            PlayerSim.Controls c = new PlayerSim.Controls(-1, 0, false, false, Keys.yaw(land.centerX() - sim.x, land.centerZ() - sim.z) + aimError);
            PlayerSim next = sim.copy();
            boolean ok = Keys.step(next, c) && next.onGround && Math.abs(next.y - floorY) < 1.0E-6;
            // (and as far as it can turn round from: going back, the first ticks of the run at it carry on backwards)
            for (int i = 0; ok && i < 4; i++) {
                ok = Keys.step(next, Keys.run(Keys.yaw(land.centerX() - next.x, land.centerZ() - next.z), false)) && next.onGround;
            }
            if (!ok) {
                break; // (as far back as there's floor)
            }
            Keys.step(sim, c);
            keys.add(c);
            states.add(SimState.of(sim));
        }
        for (int i = 0; spot != null && i < SPOT_TICKS; i++) {
            // (walked, W let go a step short, and stood still: the hop is measured from a standstill)
            double dx = spot[0] - sim.x, dz = spot[1] - sim.z, d = Math.sqrt(dx * dx + dz * dz), v2 = sim.vx * sim.vx + sim.vz * sim.vz;
            boolean walk = d > SPOT_NEAR && i < SPOT_TICKS - 10;
            if (!walk && v2 < 1.0E-6) {
                break;
            }
            PlayerSim.Controls c = walk ? Keys.push(Keys.yaw(dx, dz), false) : Keys.release(Keys.yaw(land.centerX() - sim.x, land.centerZ() - sim.z));
            if (!Keys.step(sim, c) || !sim.onGround || Math.abs(sim.y - floorY) > 1.0E-6) {
                return null;
            }
            keys.add(c);
            states.add(SimState.of(sim));
        }
        if (spot != null) {
            // (still on it a moment later: the last step of a walk off an edge still counts as on the ground)
            PlayerSim wait = sim.copy();
            for (int i = 0; i < 3; i++) {
                if (!Keys.step(wait, Keys.release(0F)) || !wait.onGround || Math.abs(wait.y - floorY) > 1.0E-6) {
                    return null;
                }
            }
        }
        double low = Math.min(floorY, land.floor()) - 1.0;
        boolean airborne = false, jumped = false;
        int hops = 0;
        for (int t = 0; t < MAX_TICKS; t++) {
            double tx = ax, tz = az;
            if (hops == 0 && !Double.isNaN(viaX)) {
                tx = viaX; // (the run and the first jump: at the block on the way. the hop off it goes at the landing)
                tz = viaZ;
            } else if (Double.isNaN(ax)) {
                tx = Math.max(land.x() + az, Math.min(land.x() + 1 - az, sim.x));
                tz = Math.max(land.z() + az, Math.min(land.z() + 1 - az, sim.z));
            }
            float yaw = Keys.yaw(tx - sim.x, tz - sim.z) + aimError;
            boolean jump = sim.onGround && (run >= 0 ? t >= run : hops > 0 || offTheEdge(sim, yaw));
            // (at a ladder: space kept held in the air. the tick the feet come into its cell with space down is already a
            // climb, without it that tick slides and the next one is under a ladder one block long)
            boolean hold = land.grab() && !sim.onGround && jumped;
            PlayerSim.Controls c = soft && jump && hops == 0 ? new PlayerSim.Controls(1, 0, true, false, yaw) : Keys.run(yaw, jump || hold);
            if (jump) {
                jumped = true;
            }
            if (!Keys.step(sim, c)) {
                return null;
            }
            if (drag != 1.0 && !sim.onGround) {
                sim.vx *= drag;
                sim.vz *= drag;
            }
            keys.add(c);
            states.add(SimState.of(sim));
            if (TRACE != null && TRACE.equals(back + " " + run + " " + (Double.isNaN(ax) ? "f" + az : "") ) && aimError == 0F) {
                System.out.printf("[hop chain] t%d %.3f %.3f %.3f %s%s%n", t, sim.x, sim.y, sim.z, sim.onGround ? "g" : "a", jump ? " jump" : "");
            }
            if (!sim.onGround) {
                airborne = true;
                if (land.grab() && jumped && land.gripping(SimState.of(sim))) {
                    // (a ladder or a vine to catch: caught. the grip holds on and shuffles to its cell)
                    List<PlayerSim.Controls> grip = TungstenSearch.settle(sim, probe, land);
                    if (grip == null) {
                        return null;
                    }
                    for (PlayerSim.Controls g : grip) {
                        Keys.step(sim, g);
                        keys.add(g);
                        states.add(SimState.of(sim));
                    }
                    return hops == 0 && run >= 0 ? null : new TungstenSearch.Plan(keys, states, 0, 0);
                }
                if (sim.y < low) {
                    if (LOG) {
                        System.out.printf("[hop chain] back %d run %d%s aim %.2f %.2f: fell at %.3f %.3f %.3f after %d hops%n", back, run, (spot != null ? String.format(" from %.2f %.2f", spot[0], spot[1]) : "") + (soft ? " soft" : ""), ax, az, sim.x, sim.y, sim.z, hops);
                    }
                    return null;
                }
                continue;
            }
            if (!airborne || !jumped) {
                // (back down without a jump: the run across a corner where two blocks meet, it carries on)
                airborne = false;
                if (run >= 0 && t >= run + 1 || run < 0 && t > MAX_TICKS / 2) {
                    return null; // (held jump on the ground and didn't go up: a ceiling. or ran and ran and never got to an edge)
                }
                continue;
            }
            airborne = false;
            // (on its floor, or a stair's low step half a block under it: the settle walks on up)
            if (JumpPolicy.onTheBlock(SimState.of(sim), land)
                    && (Math.abs(sim.y - land.floor()) < 0.01 || land.low() && Math.abs(sim.y - (land.floor() - 0.5)) < 0.01)) {
                List<PlayerSim.Controls> settle = TungstenSearch.settle(sim, probe, land);
                if (settle == null) {
                    return null;
                }
                for (PlayerSim.Controls s : settle) {
                    Keys.step(sim, s);
                    keys.add(s);
                    states.add(SimState.of(sim));
                }
                // (with no hop and no run up it's any plain jump's)
                return hops == 0 && run >= 0 ? null : new TungstenSearch.Plan(keys, states, 0, 0);
            }
            if (LOG && !Double.isNaN(viaX) && aimError == 0F) {
                System.out.printf("[hop chain]   via %.2f %.2f back %d run %d: down at %.3f %.3f %.3f v(%.3f %.3f)%n", viaX, viaZ, back, run, sim.x, sim.y, sim.z, sim.vx, sim.vz);
            }
            if (++hops > MAX_HOPS) {
                return null;
            }
        }
        return null;
    }
}
