package baritone.pathing.tungsten;

import baritone.pathing.sim.ArrayWorld;
import baritone.pathing.sim.PlayerSim;
import org.junit.Test;

import static org.junit.Assert.*;

// from one hanging column of water down into the side of another, further off than a hop out of the top goes and its top
// two under ours: sink to the bottom of our own, swim up out of the side of it, and the column catches the top of us on
// the way past (CubeCraft's Aqua 3)
public class WaterDropTest {

    private static final int X = 20, Y = 40, Z = 20;

    // our column (two high, its top at Y), and one three high whose top is two under that, three over and two across
    static ArrayWorld world() {
        ArrayWorld w = new ArrayWorld(48, 64, 48);
        w.fill(X, Y - 1, Z, X, Y, Z, ArrayWorld.WATER);
        w.fill(X + 3, Y - 4, Z - 2, X + 3, Y - 2, Z - 2, ArrayWorld.WATER);
        return w;
    }

    // treading in the top of our column, the way the planner starts a jump out of water (TungstenJumps.simulate): whether
    // any moment of the bob gets there
    static JumpPolicy.Rollout fromTheBob(ArrayWorld w, Landing land) {
        for (int spot = 0; spot < 2; spot++) {
            double[] at = JumpPolicy.treadSpot(spot, X + 0.5, Z + 0.5, land);
            PlayerSim sim = new PlayerSim(PlayerSim.Params.vanilla(), w);
            sim.x = at[0];
            sim.y = Y + 0.2;
            sim.z = at[1];
            for (int t = 0; t < JumpPolicy.TREAD_SETTLE + JumpPolicy.TREAD_SWING; t++) {
                if (t >= JumpPolicy.TREAD_SETTLE) {
                    JumpPolicy.Rollout r = JumpPolicy.forgiving(sim.copy(), land);
                    if (r != null && r.ticks() > 0) {
                        return r;
                    }
                }
                if (!Keys.step(sim, JumpPolicy.tread(sim, at[0], at[1], land))) {
                    break;
                }
            }
        }
        return null;
    }

    @Test
    public void downIntoTheSideOfTheColumn() {
        Landing land = Landing.swim(X + 3, Y - 2, Z - 2, true);
        JumpPolicy.Rollout r = fromTheBob(world(), land);
        assertNotNull(r);
        assertTrue(r.states().get(r.states().size() - 1).inWater);
        assertTrue(land.reached(r.states().get(r.states().size() - 1), 0));
        // out of the side of ours from down in it, not off the top: never over where the bob has us
        for (int i = 0; i < r.states().size(); i++) {
            assertTrue(r.states().get(i).y < Y + 1.3);
        }
    }

    @Test
    public void fromALoneBlockOfWaterToo() {
        // our water one block only: nothing to sink into, so it's up and out of the side of that
        ArrayWorld w = world();
        w.set(X, Y - 1, Z, ArrayWorld.AIR);
        Landing land = Landing.swim(X + 3, Y - 2, Z - 2, true);
        JumpPolicy.Rollout r = fromTheBob(w, land);
        assertNotNull(r);
        assertTrue(land.reached(r.states().get(r.states().size() - 1), 0));
    }

    @Test
    public void notWithNoColumnThere() {
        ArrayWorld w = world();
        w.fill(X + 3, Y - 4, Z - 2, X + 3, Y - 2, Z - 2, ArrayWorld.AIR);
        assertNull(fromTheBob(w, Landing.swim(X + 3, Y - 2, Z - 2, true)));
    }
}
