package baritone.pathing.calc;

import baritone.api.BaritoneAPI;
import baritone.api.Settings;
import baritone.api.pathing.goals.GoalBlock;
import baritone.api.utils.BetterBlockPos;
import baritone.behavior.FallFloor;
import baritone.pathing.tungsten.CourseScout;
import adris.altoclef.util.helpers.ItemFixture;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

// the whole way through a course with nothing remembered of it. (each test on its own patch of the world: what the scout
// has looked into it remembers by where it is)
public class CourseScoutTest {

    private VineLogPathTest.MapWorld world;

    @Before
    public void setUp() {
        ItemFixture.boot();
        world = new VineLogPathTest.MapWorld();
        Settings s = BaritoneAPI.getSettings();
        for (Settings.Setting<?> one : s.allSettings) {
            one.reset();
        }
        s.allowBreak.value = false;
        s.allowPlace.value = false;
        s.allowParkour.value = true;
        s.allowParkourAscend.value = true;
        s.allowTungstenJumps.value = true;
        s.considerPotionEffects.value = false;
        s.chatDebug.value = false;
        s.maxFallHeightNoWater.value = 8;
        FallFloor.forget();
    }

    @After
    public void tearDown() {
        for (Settings.Setting<?> one : BaritoneAPI.getSettings().allSettings) {
            one.reset();
        }
        FallFloor.forget();
    }

    private CourseScout.Result scout(int x, int y, int z, int gx, int gy, int gz) {
        return new CourseScout(new VineLogPathTest.Ctx(world), new BetterBlockPos(x, y, z), new GoalBlock(gx, gy, gz), 2, () -> false).search(60_000);
    }

    private void block(int x, int y, int z) {
        world.set(x, y, z, Blocks.STONE.defaultBlockState());
    }

    private static void joined(CourseScout.Result r, BetterBlockPos from, BetterBlockPos to) {
        assertNotNull("no way found", r.steps());
        BetterBlockPos at = from;
        for (CourseScout.Step s : r.steps()) {
            assertEquals(at, s.from());
            at = s.to();
        }
        assertEquals(to, at);
    }

    @Test
    public void awayFromTheGoalFirst() {
        // the finish is eight blocks off with nothing between: the way is round by the far end, off the straight line all the way
        int[][] pads = {{0, 0}, {-4, 0}, {-8, 0}, {-12, 1}, {-15, 3}, {-15, 7}, {-12, 9}, {-8, 9}, {-4, 9}, {0, 9}};
        for (int[] p : pads) {
            block(p[0], 63, p[1]);
        }
        joined(scout(0, 64, 0, 0, 64, 9), new BetterBlockPos(0, 64, 0), new BetterBlockPos(0, 64, 9));
    }

    @Test
    public void notByWayOfWhatPutsUsBack() {
        // a floor of sand straight across, and pads round the side of it
        for (int x = 200; x <= 212; x++) {
            for (int z = -1; z <= 1; z++) {
                world.set(x, 60, z, Blocks.SAND.defaultBlockState());
            }
        }
        for (int[] p : new int[][]{{199, 0}, {201, 3}, {205, 4}, {209, 4}, {212, 3}, {214, 0}}) {
            block(p[0], 62, p[1]);
        }
        FallFloor.forbid(Blocks.SAND, 4096);
        CourseScout.Result r = scout(199, 63, 0, 214, 63, 0);
        joined(r, new BetterBlockPos(199, 63, 0), new BetterBlockPos(214, 63, 0));
        assertFalse(r.relaxed());
        for (CourseScout.Step s : r.steps()) {
            assertEquals(63, s.to().y);
        }
    }

    @Test
    public void throughItWhenThereIsNoOtherWay() {
        // everything on the only way has put us back once: that can't have been the reason every time
        for (int x = 400; x <= 410; x++) {
            world.set(x, 60, 0, Blocks.SAND.defaultBlockState());
        }
        FallFloor.forbid(Blocks.SAND, 4096);
        CourseScout.Result r = scout(400, 61, 0, 410, 61, 0);
        joined(r, new BetterBlockPos(400, 61, 0), new BetterBlockPos(410, 61, 0));
        assertTrue(r.relaxed());
    }

    @Test
    public void underALowCeiling() {
        // a row of bottom slabs with a top slab over the middle: a player fits (1.8 of 2.0), whole cells say not
        BlockState bottom = Blocks.STONE_SLAB.defaultBlockState(), top = bottom.setValue(SlabBlock.TYPE, SlabType.TOP);
        for (int z = 0; z <= 6; z++) {
            world.set(600, 62, z, bottom);
        }
        world.set(600, 64, 3, top);
        joined(scout(600, 63, 0, 600, 63, 6), new BetterBlockPos(600, 63, 0), new BetterBlockPos(600, 63, 6));
    }

    @Test
    public void noWayIsNoWay() {
        block(800, 63, 0);
        block(800, 63, 12);
        CourseScout.Result r = scout(800, 64, 0, 800, 64, 12);
        assertNull(r.steps());
        assertTrue(r.exhausted());
    }

    @Test
    public void nobodyHasToBeToldAboutTheSand() {
        // the same floor and pads as above, and nothing has ever put us back: anyone can see which of the two is the course
        for (int x = 1000; x <= 1012; x++) {
            for (int z = -4; z <= 1; z++) {
                world.set(x, 60, z, Blocks.SAND.defaultBlockState());
            }
        }
        for (int[] p : new int[][]{{999, 0}, {1001, 3}, {1005, 4}, {1009, 4}, {1012, 3}, {1014, 0}}) {
            block(p[0], 62, p[1]);
        }
        CourseScout.Result r = scout(999, 63, 0, 1014, 63, 0);
        joined(r, new BetterBlockPos(999, 63, 0), new BetterBlockPos(1014, 63, 0));
        for (CourseScout.Step s : r.steps()) {
            assertEquals(63, s.to().y);
        }
    }

    @Test
    public void steppingStonesAreNotTheRiver() {
        // stones that are the top of one big rock, sticking out of a sheet of glass at the same height: by what's joined up
        // underneath it's the stones that are the bigger thing
        for (int x = 1200; x <= 1217; x++) {
            for (int z = -4; z <= 4; z++) {
                boolean stone = z == 0 && x % 4 < 2;
                world.set(x, 60, z, (stone ? Blocks.STONE : Blocks.GLASS).defaultBlockState());
                block(x, 59, z);
                block(x, 58, z);
            }
        }
        CourseScout.Result r = scout(1200, 61, 0, 1217, 61, 0);
        joined(r, new BetterBlockPos(1200, 61, 0), new BetterBlockPos(1217, 61, 0));
        for (CourseScout.Step s : r.steps()) {
            assertTrue(s.to() + " is on the glass", s.to().z == 0 && s.to().x % 4 < 2);
        }
    }

    @Test
    public void notOverATree() {
        for (int[] p : new int[][]{{1400, 0}, {1403, 4}, {1407, 4}, {1410, 0}}) {
            block(p[0], 63, p[1]);
        }
        for (int x = 1403; x <= 1407; x += 4) {
            world.set(x, 63, 0, Blocks.OAK_LEAVES.defaultBlockState());
        }
        CourseScout.Result r = scout(1400, 64, 0, 1410, 64, 0);
        joined(r, new BetterBlockPos(1400, 64, 0), new BetterBlockPos(1410, 64, 0));
        for (CourseScout.Step s : r.steps()) {
            assertTrue(s.to() + " is on the leaves", s.to().z != 0 || s.to().x == 1410);
        }
    }
}
