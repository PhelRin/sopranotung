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

import baritone.api.utils.BetterBlockPos;
import org.junit.BeforeClass;
import org.junit.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.Assert.*;

public class RouteMemoryTest {

    @BeforeClass
    public static void boot() {
        adris.altoclef.util.helpers.ItemFixture.boot();
    }

    private static void stand(Object level, Path dir, int x, int y, int z) {
        RouteMemory.tick(level, dir, x + 0.5, y, z + 0.5, new BetterBlockPos(x, y, z), true);
    }

    @Test
    public void aWindingCourseIsFollowedTheWayItWent() throws Exception {
        Path dir = Files.createTempDirectory("routes");
        Object level = new Object();
        // a course that goes east from the start, round, and back west past the start to the finish
        stand(level, dir, 0, 64, 0);
        for (int x = 1; x <= 10; x++) {
            stand(level, dir, x, 64, 0);
        }
        for (int z = 1; z <= 6; z++) {
            stand(level, dir, 10, 64, z);
        }
        for (int x = 9; x >= -10; x--) {
            stand(level, dir, x, 64, 6);
        }
        RouteMemory.Guide g = RouteMemory.guide(new BetterBlockPos(0, 64, 0), new BetterBlockPos(-10, 64, 6));
        assertNotNull(g);
        assertTrue(g.reachesGoal());
        // east first: further along than the start, though further from the finish
        assertTrue(g.along(5, 64, 0) > g.along(0, 64, 0));
        assertTrue(g.along(-10, 64, 6) > g.along(10, 64, 3));
        // and it lasts: a new session in the same world reads it back
        RouteMemory.save();
        Object again = new Object();
        RouteMemory.tick(again, dir, 100.5, 64, 100.5, new BetterBlockPos(100, 64, 100), true);
        RouteMemory.Guide g2 = RouteMemory.guide(new BetterBlockPos(0, 64, 0), new BetterBlockPos(-10, 64, 6));
        assertNotNull(g2);
        assertEquals(g.length(), g2.length());
    }

    @Test
    public void aFallPutBackDropsWhatCameAfterTheCheckpoint() throws Exception {
        Path dir = Files.createTempDirectory("routes");
        Object level = new Object();
        for (int i = 0; i < 70; i++) {
            stand(level, dir, 0, 64, 0); // (settle in: a level's start teleport doesn't count)
        }
        for (int x = 1; x <= 8; x++) {
            stand(level, dir, x, 64, 0);
        }
        // off the end, onto the floor, and put back on the start
        stand(level, dir, 9, 40, 0);
        stand(level, dir, 10, 40, 0);
        stand(level, dir, 0, 64, 0);
        for (int x = 1; x <= 12; x++) {
            stand(level, dir, x, 64, 1);
        }
        RouteMemory.Guide g = RouteMemory.guide(new BetterBlockPos(0, 64, 0), new BetterBlockPos(12, 64, 1));
        assertNotNull(g);
        assertEquals(-1, g.along(10, 40, 0)); // the floor isn't the way
        assertTrue(g.along(12, 64, 1) > 0);
    }

    @Test
    public void launchedBackUpAfterAFallKeepsTheClimb() throws Exception {
        Path dir = Files.createTempDirectory("routes");
        Object level = new Object();
        for (int i = 0; i < 70; i++) {
            stand(level, dir, 0, 64, 0);
        }
        for (int x = 1; x <= 20; x++) {
            stand(level, dir, x, 64 + x / 2, 0); // a climb
        }
        // off the side, put back on the start, and flown up (no teleport) to where we were
        RouteMemory.tick(level, dir, 20.5, 50, 4.5, new BetterBlockPos(20, 50, 4), false);
        RouteMemory.tick(level, dir, 0.5, 64, 0.5, new BetterBlockPos(0, 64, 0), false);
        for (int k = 1; k <= 10; k++) {
            RouteMemory.tick(level, dir, 2 * k + 0.5, 64 + 0.98 * k, 0.5, new BetterBlockPos(2 * k, 64, 0), false);
        }
        stand(level, dir, 20, 74, 0);
        for (int x = 21; x <= 25; x++) {
            stand(level, dir, x, 74, 0);
        }
        RouteMemory.Guide g = RouteMemory.guide(new BetterBlockPos(0, 64, 0), new BetterBlockPos(25, 74, 0));
        assertNotNull(g);
        assertTrue(g.reachesGoal());
        assertTrue(g.along(10, 69, 0) > 0); // the climb's still on it
    }

    @Test
    public void flyingBackAfterAMissLeavesNothingBehind() throws Exception {
        Path dir = Files.createTempDirectory("routes");
        Object level = new Object();
        for (int i = 0; i < 70; i++) {
            stand(level, dir, 0, 64, 0);
        }
        for (int x = 1; x <= 5; x++) {
            stand(level, dir, x, 64, 0);
        }
        // a miss: down onto the floor, a walk about, and flown back up to the block it went from (one over)
        for (int y = 63; y > 55; y--) {
            RouteMemory.tick(level, dir, 6.5, y, 0.5, new BetterBlockPos(6, y, 0), false);
        }
        stand(level, dir, 6, 55, 0);
        stand(level, dir, 6, 55, 1);
        stand(level, dir, 6, 55, 2);
        for (int y = 56; y <= 66; y++) {
            RouteMemory.tick(level, dir, 5.5, y, 0.5, new BetterBlockPos(5, y, 0), false);
        }
        stand(level, dir, 5, 64, 1);
        for (int x = 6; x <= 12; x++) {
            stand(level, dir, x, 64, 1);
        }
        RouteMemory.Guide g = RouteMemory.guide(new BetterBlockPos(0, 64, 0), new BetterBlockPos(12, 64, 1));
        assertNotNull(g);
        assertTrue(g.reachesGoal());
        assertEquals(-1, g.along(6, 55, 1)); // the floor isn't the way
    }

    @Test
    public void aLoopFlownBackOntoIsStillTheWay() throws Exception {
        // round a loop and up it, a jump down the wrong side onto a block already on the way, and a fly back to where that
        // was (Endurance 2's recording): the loop is the way, not a walk back
        Path dir = Files.createTempDirectory("routes");
        Object level = new Object();
        for (int i = 0; i < 70; i++) {
            stand(level, dir, 0, 64, 0);
        }
        for (int x = 1; x <= 10; x++) {
            stand(level, dir, x, 64, 0);
        }
        for (int z = 1; z <= 4; z++) {
            stand(level, dir, 10, 64, z);
        }
        stand(level, dir, 9, 65, 4);
        stand(level, dir, 8, 66, 4);
        stand(level, dir, 7, 66, 4);
        stand(level, dir, 6, 66, 3);
        // the jump down the wrong side, onto the block at 5 64 0
        double[] fall = {66.4, 66.6, 66.5, 66.2, 65.7, 65.0, 64.2};
        for (int i = 0; i < fall.length; i++) {
            RouteMemory.tick(level, dir, 6.4 - 0.12 * i, fall[i], 2.6 - 0.3 * i, new BetterBlockPos(5, (int) fall[i], 1), false);
        }
        for (int i = 0; i < 5; i++) {
            stand(level, dir, 5, 64, 0);
        }
        // and flown back up to the loop
        for (int i = 1; i <= 8; i++) {
            double y = Math.min(66.5, 64 + 0.5 * i);
            RouteMemory.tick(level, dir, 5.5 + 0.25 * i, y, 0.5 + 0.5 * i, new BetterBlockPos(5, (int) y, 1), false);
        }
        stand(level, dir, 7, 66, 4);
        for (int z = 5; z <= 8; z++) {
            stand(level, dir, 7, 66, z);
        }
        RouteMemory.Guide g = RouteMemory.guide(new BetterBlockPos(0, 64, 0), new BetterBlockPos(7, 66, 8));
        assertNotNull(g);
        assertTrue(g.reachesGoal());
        assertTrue(g.along(10, 64, 2) > g.along(5, 64, 0)); // round the loop
        assertTrue(g.along(7, 66, 6) > g.along(10, 64, 2));
        assertEquals(-1, g.along(6, 66, 3)); // (not the end of it the jump down went from)
    }

    // thrown from x0 y0 z0 at v0 up, to come down at x1 z1 on landY: the ticks in the air, the way gravity has them
    private static void thrown(Object level, Path dir, double x0, double y0, double z0, double v0, double x1, double landY, double z1) {
        java.util.List<Double> ys = new java.util.ArrayList<>();
        double y = y0, v = v0;
        while (true) {
            y += v;
            v = (v - 0.08) * 0.98;
            if (v < 0 && y <= landY) {
                break;
            }
            ys.add(y);
        }
        for (int i = 0; i < ys.size(); i++) {
            double f = (i + 1.0) / (ys.size() + 1), x = x0 + (x1 - x0) * f, z = z0 + (z1 - z0) * f;
            RouteMemory.tick(level, dir, x, ys.get(i), z, new BetterBlockPos((int) Math.floor(x), (int) Math.floor(ys.get(i)), (int) Math.floor(z)), false);
        }
    }

    @Test
    public void roundAndBackOverTheSameSlimeIsTheWay() throws Exception {
        // down onto slime and up, round and up some more, and down onto the same slime from higher for the bigger bounce
        // (Endurance 2): what's between the two bounces is the way, not a miss
        Path dir = Files.createTempDirectory("routes");
        Object level = new Object();
        for (int i = 0; i < 70; i++) {
            stand(level, dir, 0, 64, 0);
        }
        for (int x = 1; x <= 4; x++) {
            stand(level, dir, x, 64, 0);
        }
        thrown(level, dir, 4.5, 64, 0.5, 0.42, 6.5, 60, 0.5);
        stand(level, dir, 6, 60, 0); // (the slime: one tick on it)
        thrown(level, dir, 6.5, 60, 0.5, 0.85, 9.5, 62, 0.5);
        stand(level, dir, 9, 62, 0);
        stand(level, dir, 10, 63, 1);
        stand(level, dir, 10, 64, 2);
        stand(level, dir, 9, 65, 3);
        stand(level, dir, 8, 66, 3);
        stand(level, dir, 7, 66, 2);
        thrown(level, dir, 7.5, 66, 2.5, 0.42, 6.5, 60, 1.5);
        stand(level, dir, 6, 60, 1); // (the slime again, the block of it next door)
        thrown(level, dir, 6.5, 60, 1.5, 1.1, 6.5, 64, 5.5);
        for (int z = 5; z <= 8; z++) {
            stand(level, dir, 6, 64, z);
        }
        RouteMemory.Guide g = RouteMemory.guide(new BetterBlockPos(0, 64, 0), new BetterBlockPos(6, 64, 8));
        assertNotNull(g);
        assertTrue(g.reachesGoal());
        assertTrue(g.along(9, 62, 0) > g.along(6, 60, 0)); // up off the first bounce
        assertTrue(g.along(7, 66, 2) > g.along(9, 62, 0)); // round
        assertTrue(g.along(6, 60, 1) > g.along(7, 66, 2)); // the slime again
        assertTrue(g.along(6, 64, 6) > g.along(6, 60, 1));
    }

    @Test
    public void restartingTheLevelKeepsTheWay() throws Exception {
        Path dir = Files.createTempDirectory("routes");
        Object level = new Object();
        for (int i = 0; i < 70; i++) {
            stand(level, dir, 0, 64, 0);
        }
        for (int x = 1; x <= 12; x++) {
            stand(level, dir, x, 64, 0);
        }
        for (int i = 0; i < 40; i++) {
            stand(level, dir, 12, 64, 0); // (at the finish a while)
        }
        stand(level, dir, 0, 64, 0); // and the level started over: not a fall
        RouteMemory.Guide g = RouteMemory.guide(new BetterBlockPos(0, 64, 0), new BetterBlockPos(12, 64, 0));
        assertNotNull(g);
        assertTrue(g.reachesGoal());
    }

    @Test
    public void aRecordingTeachesTheWayMoved() throws Exception {
        Path dir = Files.createTempDirectory("routes");
        stand(new Object(), dir, 500, 64, 500);
        // a recorded run (a few ticks a cell) somewhere else, rebuilt 100 east of where it was played
        String trace = "tick,world,x,y,z,onGround\n" + java.util.stream.IntStream.range(0, 60)
                .mapToObj(i -> i + ",0," + (i / 3 + 0.5) + ",64.0,0.5,1").collect(java.util.stream.Collectors.joining("\n"));
        java.util.List<double[]> ticks = baritone.command.defaults.RoutesCommand.parse(trace);
        assertEquals(60, ticks.size());
        assertTrue(RouteMemory.learn(ticks, 100, 0, 0) >= 15);
        RouteMemory.Guide g = RouteMemory.guide(new BetterBlockPos(100, 64, 0), new BetterBlockPos(119, 64, 0));
        assertNotNull(g);
        assertTrue(g.reachesGoal());
    }

    @Test
    public void theTrailBeingLaidDownIsntFollowed() throws Exception {
        Path dir = Files.createTempDirectory("routes");
        Object level = new Object();
        // first time on a level: the only trail is the one we're making, and it ends where we are
        for (int x = 0; x <= 6; x++) {
            stand(level, dir, x, 64, 0);
        }
        stand(level, dir, 5, 64, 0);
        assertNull(RouteMemory.guide(new BetterBlockPos(5, 64, 0), new BetterBlockPos(40, 64, 20)));
    }

    @Test
    public void jumpsThatKeepMissingCostMore() {
        BetterBlockPos a = new BetterBlockPos(1000, 70, 1000), b = new BetterBlockPos(1003, 70, 1000);
        assertEquals(0, RouteMemory.penalty(a.x, a.y, a.z, b.x, b.y, b.z), 0);
        RouteMemory.jumped(a, b, false);
        RouteMemory.jumped(a, b, false);
        RouteMemory.jumped(a, b, false);
        assertTrue(RouteMemory.penalty(a.x, a.y, a.z, b.x, b.y, b.z) > 0);
    }
}
