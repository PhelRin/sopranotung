package adris.altoclef.tasks.speedrun.gamer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class NightBedOrderTest {
    private static final RunState.Pos SPAWN = new RunState.Pos(266, 69, -14);
    private static final RunState.Pos PORTAL = new RunState.Pos(270, 69, -10);

    private static int rank(RunState.Pos bed) {
        if (BedRules.touches(SPAWN, bed)) {
            return NightBedOrder.SPAWN;
        }
        return BedRules.touches(PORTAL, bed) ? NightBedOrder.PORTAL : NightBedOrder.OTHER;
    }

    private static List<RunState.Pos> order(List<RunState.Pos> known, List<RunState.Pos> kept, double px, double pz, int radius) {
        return NightBedOrder.order(known, kept, px, 69, pz, radius, NightBedOrderTest::rank);
    }

    private static RunState.Pos p(int x, int z) {
        return new RunState.Pos(x, 69, z);
    }

    @Test
    public void theSpawnBedTheTrackerNeverListedStillCounts() {
        // the r211 game: respawned at the portal bed, the tracker's nearest bed 138 blocks off
        List<RunState.Pos> got = order(List.of(new RunState.Pos(218, 94, 114)), List.of(SPAWN), 270, -12, 40);
        assertEquals(List.of(SPAWN), got);
    }

    @Test
    public void nothingKnownAndNothingKeptIsNoBed() {
        assertTrue(order(List.of(), List.of(), 0, 0, 40).isEmpty());
    }

    @Test
    public void theSpawnBedBeatsANearerOne() {
        RunState.Pos near = p(262, -12);
        assertEquals(List.of(SPAWN, near), order(List.of(near), List.of(SPAWN), 262, -12, 40));
    }

    @Test
    public void thePortalBedBeatsANearerStrangerButNotTheSpawnBed() {
        RunState.Pos near = p(280, -10);
        assertEquals(List.of(SPAWN, PORTAL, near), order(List.of(near), List.of(PORTAL, SPAWN), 279, -10, 40));
    }

    @Test
    public void theTrackersCopyOfAKeptBedIsNotTriedTwice() {
        RunState.Pos other = p(250, -14);
        List<RunState.Pos> got = order(List.of(other, SPAWN), List.of(SPAWN), 260, -14, 40);
        assertEquals(List.of(SPAWN, other), got);
    }

    @Test
    public void theTrackersHeadHalfOfTheSpawnBedRanksWithIt() {
        // the tracker can list the head, the saved spot is the foot: same bed, same rank, the foot (closer here) first
        RunState.Pos head = new RunState.Pos(SPAWN.x + 1, SPAWN.y, SPAWN.z);
        RunState.Pos other = p(262, -14);
        List<RunState.Pos> got = order(List.of(other, head), List.of(SPAWN), 263, -14, 40);
        assertEquals(List.of(SPAWN, head, other), got);
    }

    @Test
    public void bedsPastTheRadiusAreDroppedKeptOnesToo() {
        RunState.Pos far = p(400, -14);
        assertTrue(order(List.of(far), List.of(SPAWN), 400, 200, 40).isEmpty());
        assertEquals(List.of(far), order(List.of(far), List.of(SPAWN), 400, -14, 40));
    }

    @Test
    public void strangersGoByDistance() {
        RunState.Pos a = p(10, 0);
        RunState.Pos b = p(3, 0);
        RunState.Pos c = p(-6, 0);
        assertEquals(List.of(b, c, a), order(List.of(a, b, c), List.of(), 0, 0, 40));
    }

    @Test
    public void nullSavedBedsAreSkipped() {
        List<RunState.Pos> kept = new ArrayList<>(Arrays.asList(null, SPAWN));
        assertEquals(List.of(SPAWN), order(List.of(), kept, 266, -14, 40));
    }

    @Test
    public void distanceIsToTheBlockCenter() {
        // same as BlockPos.distToCenterSqr: a bed right under our feet is half a block away on each axis
        assertEquals(0.75, NightBedOrder.distToCenterSqr(new RunState.Pos(0, 0, 0), 0, 0, 0), 1e-9);
    }
}
