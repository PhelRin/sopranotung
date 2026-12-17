package baritone.pathing.tungsten;

import baritone.pathing.sim.ArrayWorld;
import baritone.pathing.sim.PlayerSim;
import org.junit.Test;

import static org.junit.Assert.*;

// round the end of a wall off a block with no room for a run: a single block between two walls, the next block past the
// second wall, level with it or a block up (Dam after its fence, without the ladder over the landing)
public class EdgeNeoTest {

    private static final int X = 20, Y = 63, Z = 20;

    // the block at X Y Z (stood on at Y + 1), a wall two wide and three high across its north side and another across its
    // south side, and the landing block past the south wall, `up` higher
    static ArrayWorld world(int up) {
        ArrayWorld w = new ArrayWorld(48, 80, 48);
        w.set(X, Y, Z, ArrayWorld.STONE);
        w.fill(X, Y, Z - 1, X + 1, Y + 3, Z - 1, ArrayWorld.STONE);
        w.fill(X, Y, Z + 1, X + 1, Y + 3, Z + 1, ArrayWorld.STONE);
        w.set(X, Y + up, Z + 2, ArrayWorld.STONE);
        return w;
    }

    static Shuffle.Goal goal(int up) {
        return new Shuffle.Goal() {
            @Override
            public double floor() {
                return Y + 1 + up;
            }

            @Override
            public boolean holds(double x, double y, double z) {
                return Math.abs(x - (X + 0.5)) < 0.79 && Math.abs(z - (Z + 2.5)) < 0.79;
            }

            @Override
            public boolean stand(double x, double y, double z) {
                return Math.abs(x - (X + 0.5)) < 0.8 && Math.abs(z - (Z + 0.5)) < 0.8;
            }
        };
    }

    static PlayerSim standing(ArrayWorld w, double x, double z) {
        PlayerSim sim = new PlayerSim(PlayerSim.Params.vanilla(), w);
        sim.x = x;
        sim.y = Y + 1;
        sim.z = z;
        sim.vy = -0.0784;
        sim.onGround = true;
        return sim;
    }

    @Test
    public void roundTheWallFromWhereverItStands() {
        for (int up = 0; up <= 1; up++) {
            // (the middle of the block, and three spots off it: a plan is searched from where the bot really is)
            for (double[] at : new double[][]{{0.5, 0.5}, {0.2, 0.6}, {0.8, 0.45}, {1.1, 0.5}}) {
                ArrayWorld w = world(up);
                PlayerSim start = standing(w, X + at[0], Z + at[1]);
                assertTrue(JumpPolicy.blocked(w, start.x, start.y, start.z, X + 0.5, Y + 1 + up, Z + 2.5));
                TungstenSearch.Plan plan = EdgeNeo.search(start, goal(up), X + 0.5, Z + 2.5);
                assertNotNull(up + " up from " + at[0] + " " + at[1], plan);
                // played back, it ends standing still on the landing block
                PlayerSim sim = start.copy();
                for (PlayerSim.Controls k : plan.keys()) {
                    assertTrue(Keys.step(sim, k));
                }
                assertTrue(sim.onGround);
                assertEquals(Y + 1 + up, sim.y, 1.0E-6);
                assertTrue(goal(up).holds(sim.x, sim.y, sim.z));
                assertTrue(sim.vx * sim.vx + sim.vz * sim.vz < 1.0E-3);
            }
        }
    }

    @Test
    public void nothingWhereTheresNoWayRound() {
        // the walls four wide either way: no end to go round within a jump
        ArrayWorld w = world(1);
        w.fill(X - 3, Y, Z + 1, X + 4, Y + 3, Z + 1, ArrayWorld.STONE);
        assertNull(EdgeNeo.search(standing(w, X + 0.5, Z + 0.5), goal(1), X + 0.5, Z + 2.5));
    }
}
