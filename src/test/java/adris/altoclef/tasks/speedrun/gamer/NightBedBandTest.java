package adris.altoclef.tasks.speedrun.gamer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.List;
import org.junit.Test;

// the give on nightBedRadius: one bed on the line used to flip "bed ready" / "go hunt wool" every few seconds (r211 game 4)
public class NightBedBandTest {
    private static final int RADIUS = 40;
    private static final int SLACK = 6;
    private static final RunState.Pos BED = new RunState.Pos(266, 69, -14);

    // one look the way NightBeds.find makes it: near by the band's limit, and the answer settled back in
    private static boolean look(NightBedBand band, RunState.Pos bed, double blocks) {
        boolean near = blocks <= band.limit(bed, RADIUS, SLACK);
        band.settle(near ? bed : null, true, blocks, RADIUS, SLACK);
        return near;
    }

    @Test
    public void game4ReadingsGiveOneAnswer() {
        NightBedBand band = new NightBedBand();
        double[] readings = {39.8, 40.1, 39.9, 40.2, 40.0, 40.1, 39.8, 40.2, 40.1, 39.9, 40.2};
        for (double d : readings) {
            assertTrue("at " + d, look(band, BED, d));
        }
    }

    @Test
    public void aBedThatNeverCountedStillNeedsTheRadius() {
        NightBedBand band = new NightBedBand();
        assertFalse(look(band, BED, 40.1));
        assertFalse(look(band, BED, 40.2));
        assertFalse(look(band, BED, 44));
        assertTrue(look(band, BED, 40.0));
        assertTrue(look(band, BED, 44));
    }

    @Test
    public void theGiveEndsPastRadiusPlusSlack() {
        NightBedBand band = new NightBedBand();
        assertTrue(look(band, BED, 39));
        assertTrue(look(band, BED, 46));
        assertFalse(look(band, BED, 46.1));
        // and it has to come all the way back in now
        assertFalse(look(band, BED, 43));
        assertTrue(look(band, BED, 40));
    }

    @Test
    public void theGiveBelongsToTheBedNotTheSpot() {
        NightBedBand band = new NightBedBand();
        assertTrue(look(band, BED, 39));
        // the other half of the same bed
        assertEquals(RADIUS + SLACK, band.limit(new RunState.Pos(267, 69, -14), RADIUS, SLACK));
        // a different bed gets the plain radius
        RunState.Pos other = new RunState.Pos(300, 69, -14);
        assertEquals(RADIUS, band.limit(other, RADIUS, SLACK));
        // the finder took the other one: the give moves with it
        band.settle(other, true, 38, RADIUS, SLACK);
        assertEquals(RADIUS, band.limit(BED, RADIUS, SLACK));
        assertEquals(RADIUS + SLACK, band.limit(other, RADIUS, SLACK));
    }

    @Test
    public void aBedTurnedDownForSomethingElseKeepsTheGive() {
        NightBedBand band = new NightBedBand();
        assertTrue(look(band, BED, 39.8));
        // monsters by it this look: not found, but it is still standing 42 off
        band.settle(null, true, 42, RADIUS, SLACK);
        assertEquals(RADIUS + SLACK, band.limit(BED, RADIUS, SLACK));
        // broken
        band.settle(null, false, 42, RADIUS, SLACK);
        assertNull(band.held());
    }

    @Test
    public void deathAndDimensionStartPlain() {
        NightBedBand band = new NightBedBand();
        band.inDimension("OVERWORLD");
        assertTrue(look(band, BED, 39));
        band.reset();
        assertFalse(look(band, BED, 41));

        assertTrue(look(band, BED, 39));
        // the same dimension every tick changes nothing
        band.inDimension("OVERWORLD");
        assertEquals(RADIUS + SLACK, band.limit(BED, RADIUS, SLACK));
        band.inDimension("NETHER");
        assertNull(band.held());
        band.inDimension("OVERWORLD");
        assertFalse(look(band, BED, 41));
    }

    // the finder and the far walk read the same limit, so a bed is never both near and a walk, or neither
    @Test
    public void finderAndFarWalkAgree() {
        for (boolean held : new boolean[]{false, true}) {
            NightBedBand band = new NightBedBand();
            if (held) {
                assertTrue(look(band, BED, 39));
            }
            int limit = band.limit(BED, RADIUS, SLACK);
            for (int tenths = 300; tenths <= 600; tenths++) {
                double px = BED.x + 0.5 + tenths / 10.0;
                double d = px - (BED.x + 0.5);
                boolean found = !NightBedOrder.order(List.of(), List.of(BED), px, BED.y + 0.5, BED.z + 0.5,
                        bed -> band.limit(bed, RADIUS, SLACK), bed -> NightBedOrder.SPAWN).isEmpty();
                boolean walkSaysNear = NightShelter.farBed(d, limit, 200, 12000) == NightShelter.FarBed.NEAR;
                assertEquals("held " + held + " at " + d, found, walkSaysNear);
            }
        }
    }
}
