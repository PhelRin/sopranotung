package baritone.pathing.tungsten;

import baritone.pathing.sim.ArrayWorld;
import baritone.pathing.sim.PlayerSim;
import org.junit.Test;

import static org.junit.Assert.*;

// off a block, a long way down onto slime and up off it onto the next block: further down and further across than the
// jumps A* asks about (CubeCraft's Wheat, Endurance 2 and Desert 2)
public class BounceLeapTest {

    private static final int X = 10, Y = 40, Z = 30;

    // the block stood on at X Y Z, slime `down` under its top and (sx, sz) from it, and the landing block (lx, lz) from it
    // and `drop` lower
    static ArrayWorld world(int down, int sx, int sz, int lx, int lz, int drop) {
        ArrayWorld w = new ArrayWorld(64, 64, 64);
        w.set(X, Y, Z, ArrayWorld.STONE);
        w.fill(X + sx - 1, Y - down, Z + sz - 1, X + sx, Y - down, Z + sz, ArrayWorld.SLIME);
        w.set(X + lx, Y - drop, Z + lz, ArrayWorld.STONE);
        return w;
    }

    static Shuffle.Goal goal(int lx, int lz, int drop) {
        return new Shuffle.Goal() {
            @Override
            public double floor() {
                return Y + 1 - drop;
            }

            @Override
            public boolean holds(double x, double y, double z) {
                return Math.abs(x - (X + lx + 0.5)) < 0.79 && Math.abs(z - (Z + lz + 0.5)) < 0.79;
            }

            @Override
            public boolean stand(double x, double y, double z) {
                return Math.abs(y - (Y + 1)) < 1.0E-6 && Math.abs(x - (X + 0.5)) < 0.8 && Math.abs(z - (Z + 0.5)) < 0.8;
            }
        };
    }

    static PlayerSim standing(ArrayWorld w) {
        PlayerSim sim = new PlayerSim(PlayerSim.Params.vanilla(), w);
        sim.x = X + 0.5;
        sim.y = Y + 1;
        sim.z = Z + 0.5;
        sim.vy = -0.0784;
        sim.onGround = true;
        return sim;
    }

    private static void lands(String what, int down, int sx, int sz, int lx, int lz, int drop) {
        ArrayWorld w = world(down, sx, sz, lx, lz, drop);
        PlayerSim start = standing(w);
        TungstenSearch.Plan plan = BounceLeap.search(start, goal(lx, lz, drop), X + sx, Z + sz, X + lx + 0.5, Z + lz + 0.5);
        assertNotNull(what, plan);
        // played back: down onto the slime, and it ends standing still on the landing block
        PlayerSim sim = start.copy();
        boolean bounced = false;
        for (PlayerSim.Controls k : plan.keys()) {
            assertTrue(what, Keys.step(sim, k));
            bounced |= sim.y < Y - down + 1.6;
        }
        assertTrue(what, bounced);
        assertTrue(what, sim.onGround);
        assertEquals(what, Y + 1 - drop, sim.y, 1.0E-6);
        assertTrue(what, goal(lx, lz, drop).holds(sim.x, sim.y, sim.z));
        assertTrue(what, sim.vx * sim.vx + sim.vz * sim.vz < 1.0E-3);
    }

    @Test
    public void downOntoSlimeAndUpOntoTheNextBlock() {
        lands("nine down, eleven across (Wheat)", 9, 5, 0, 11, 0, 3);
        lands("fifteen down, thirteen across (Endurance 2)", 15, 9, 0, 13, 1, 6);
        lands("the slime two blocks beside the line (Desert 2)", 4, 6, 2, 10, -1, 4);
    }

    @Test
    public void nothingWithoutTheSlime() {
        ArrayWorld w = world(9, 5, 0, 11, 0, 3);
        w.fill(X + 4, Y - 9, Z - 1, X + 5, Y - 9, Z, ArrayWorld.AIR);
        assertNull(BounceLeap.search(standing(w), goal(11, 0, 3), X + 5, Z, X + 11.5, Z + 0.5));
    }
}
