package adris.altoclef.tasks.speedrun.gamer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import adris.altoclef.tasks.speedrun.gamer.NightShelter.Column;
import adris.altoclef.tasks.speedrun.gamer.NightShelter.Trigger;
import adris.altoclef.util.helpers.NightSleepHook;
import java.util.List;
import org.junit.Test;

// the night hole after a death: when it applies, which column, when it ends
public class NightShelterTest {

    // night, overworld, armor 0, no bed, on the surface, no recovery, no fight, free, unused, died two minutes ago
    private static Trigger base() {
        return new Trigger(true, true, 0, true, 0, false, false, false, false, 2400, false, 20f, 20, false);
    }

    private static Trigger with(Trigger t, java.util.function.UnaryOperator<TriggerBuilder> f) {
        return f.apply(new TriggerBuilder(t)).build();
    }

    // records have no withers, a tiny mutable copy keeps the cases short
    private static final class TriggerBuilder {
        boolean window, overworld, noBed, recovery, fighting, busy, used, trip;
        int armor, depth, hunger;
        float health;
        boolean healFood;
        long since;

        TriggerBuilder(Trigger t) {
            window = t.windowOpen();
            overworld = t.overworld();
            armor = t.armorPoints();
            noBed = t.noBed();
            depth = t.depthBelowSky();
            recovery = t.recoveryActive();
            fighting = t.fighting();
            busy = t.busy();
            used = t.usedThisNight();
            since = t.ticksSinceDeath();
            trip = t.tripNight();
            health = t.health();
            hunger = t.hunger();
            healFood = t.healFood();
        }

        Trigger build() {
            return new Trigger(window, overworld, armor, noBed, depth, recovery, fighting, busy, used, since, trip, health, hunger, healFood);
        }
    }

    @Test
    public void aDeathTonightWithNoArmorAndNoBedOnTheSurfaceHides() {
        assertTrue(NightShelter.wanted(base()));
    }

    // a nether leg home for food at dusk: no death asked, the rest still applies. the engine decides what noBed means
    // there (no bed at all, or a bed keepsSpawnBed will not let it use), the trigger only takes the answer
    @Test
    public void aNakedTripNightHidesWithNoDeath() {
        assertTrue(NightShelter.wanted(with(base(), b -> {
            b.trip = true;
            b.since = -1;
            b.armor = 0;
            return b;
        })));
        assertFalse(NightShelter.wanted(with(base(), b -> {
            b.trip = true;
            b.since = -1;
            b.armor = 0;
            b.noBed = false;
            return b;
        })));
        assertFalse(NightShelter.wanted(with(base(), b -> {
            b.trip = true;
            b.since = -1;
            b.armor = 0;
            b.used = true;
            return b;
        })));
    }

    // a kitted trip walks through the night
    @Test
    public void anArmoredTripNightDoesNotHide() {
        assertFalse(NightShelter.wanted(with(base(), b -> {
            b.trip = true;
            b.since = -1;
            b.armor = 15;
            return b;
        })));
    }

    @Test
    public void noBedTonightIsNoBedOrASpawnBedWeKeep() {
        GamerPhase n = GamerPhase.NETHER;
        assertTrue(NightShelter.noBedTonight(n, NightSleep.BedSource.NONE, false));
        assertTrue(NightShelter.noBedTonight(n, NightSleep.BedSource.NONE, true));
        // a nether food trip uses its bag bed with the portal bed standing, the way back in clicks the portal bed again
        assertFalse(NightShelter.noBedTonight(n, NightSleep.BedSource.BAG, true));
        assertTrue(NightShelter.noBedTonight(GamerPhase.EYES, NightSleep.BedSource.CRAFT, true));
        // the spawn bed is gone: sleep in the bag bed, no hole
        assertFalse(NightShelter.noBedTonight(n, NightSleep.BedSource.BAG, false));
        assertFalse(NightShelter.noBedTonight(n, NightSleep.BedSource.CRAFT, false));
        assertFalse(NightShelter.noBedTonight(n, NightSleep.BedSource.FOUND, true));
        assertFalse(NightShelter.noBedTonight(GamerPhase.GATHER, NightSleep.BedSource.BAG, true));
    }

    @Test
    public void noRecentDeathNoShelter() {
        assertFalse(NightShelter.wanted(with(base(), b -> {
            b.since = -1;
            return b;
        })));
        assertFalse(NightShelter.wanted(with(base(), b -> {
            b.since = NightShelter.RECENT_DEATH_TICKS + 1;
            return b;
        })));
        assertTrue(NightShelter.wanted(with(base(), b -> {
            b.since = NightShelter.RECENT_DEATH_TICKS;
            return b;
        })));
    }

    @Test
    public void armorAtTheLineOrAboveGoesOnAsNormal() {
        assertFalse(NightShelter.wanted(with(base(), b -> {
            b.armor = NightShelter.ARMOR_LINE;
            return b;
        })));
        assertTrue(NightShelter.wanted(with(base(), b -> {
            b.armor = NightShelter.ARMOR_LINE - 1;
            return b;
        })));
    }

    @Test
    public void underGroundADayOrAnotherDimensionOrABedIsNoCase() {
        assertFalse(NightShelter.wanted(with(base(), b -> {
            b.depth = 6;
            return b;
        })));
        assertFalse(NightShelter.wanted(with(base(), b -> {
            b.window = false;
            return b;
        })));
        assertFalse(NightShelter.wanted(with(base(), b -> {
            b.overworld = false;
            return b;
        })));
        assertFalse(NightShelter.wanted(with(base(), b -> {
            b.noBed = false;
            return b;
        })));
    }

    @Test
    public void aFightAndTheRecoveryWalkComeFirst() {
        assertFalse(NightShelter.wanted(with(base(), b -> {
            b.fighting = true;
            return b;
        })));
        assertFalse(NightShelter.wanted(with(base(), b -> {
            b.recovery = true;
            return b;
        })));
        assertFalse(NightShelter.wanted(with(base(), b -> {
            b.busy = true;
            return b;
        })));
    }

    // a spent bed trip is not an input at all: the answer for it is the base answer
    @Test
    public void aSpentBedTripDoesNotBlockIt() {
        assertTrue(NightShelter.wanted(base()));
        for (var c : Trigger.class.getRecordComponents()) {
            assertFalse(c.getName().toLowerCase().contains("spent"));
        }
    }

    // no death on record, but hurt with a belly too empty to regen and no food to fix it
    @Test
    public void hurtWithNothingToHealWithHidesWithoutADeath() {
        assertTrue(NightShelter.wanted(with(base(), b -> {
            b.since = -1;
            b.health = 8;
            b.hunger = 4;
            return b;
        })));
        // a heart or three down with an empty belly is every first night, not a reason to hide
        assertFalse(NightShelter.wanted(with(base(), b -> {
            b.since = -1;
            b.health = 16;
            b.hunger = 4;
            return b;
        })));
        assertTrue(NightShelter.wanted(with(base(), b -> {
            b.since = -1;
            b.health = NightShelter.HURT_AT;
            b.hunger = 4;
            return b;
        })));
        // at the line or above with an empty belly: not hurt enough
        assertFalse(NightShelter.wanted(with(base(), b -> {
            b.since = -1;
            b.health = 19;
            b.hunger = 4;
            return b;
        })));
        // hp 19 with a full belly: regens on its own
        assertFalse(NightShelter.wanted(with(base(), b -> {
            b.since = -1;
            b.health = 19;
            b.hunger = 20;
            return b;
        })));
        // hurt but fed: it will regen on its own
        assertFalse(NightShelter.wanted(with(base(), b -> {
            b.since = -1;
            b.health = 10;
            b.hunger = 18;
            return b;
        })));
        // hurt and hungry but carrying food
        assertFalse(NightShelter.wanted(with(base(), b -> {
            b.since = -1;
            b.health = 8;
            b.hunger = 4;
            b.healFood = true;
            return b;
        })));
        // the rest of the gates still apply
        assertFalse(NightShelter.wanted(with(base(), b -> {
            b.since = -1;
            b.health = 8;
            b.hunger = 4;
            b.armor = NightShelter.ARMOR_LINE;
            return b;
        })));
        assertFalse(NightShelter.wanted(with(base(), b -> {
            b.since = -1;
            b.health = 8;
            b.hunger = 4;
            b.noBed = false;
            return b;
        })));
    }

    @Test
    public void failCountsNamesWhatEachColumnMissed() {
        String s = NightShelter.failCounts(List.of(col(good(), 5), col(good(), 0), good()));
        assertTrue(s, s.startsWith("no column: 3 looked at, 1 not diggable, 0 no floor, 0 fluid floor, 0 fluid near, 1 open walls"));
    }

    @Test
    public void onceAPerNightAndTheNextNightIsFresh() {
        NightShelter.Once once = new NightShelter.Once();
        assertFalse(once.used(3));
        once.mark(3);
        assertTrue(once.used(3));
        assertFalse(once.used(4));
        assertFalse(NightShelter.wanted(with(base(), b -> {
            b.used = true;
            return b;
        })));
    }

    @Test
    public void aGivenUpNightGetsOneRetryThenIsSpent() {
        NightShelter.Once once = new NightShelter.Once();
        once.mark(3);
        assertTrue(once.used(3));
        assertTrue(once.reopen(3));
        assertFalse(once.used(3));
        once.mark(3);
        assertTrue(once.used(3));
        assertFalse(once.reopen(3));
        assertTrue(once.used(3));
        assertFalse(once.used(4));
    }

    @Test
    public void aNightThatWasNeverTriedCannotBeReopened() {
        NightShelter.Once once = new NightShelter.Once();
        assertFalse(once.reopen(3));
        once.mark(3);
        assertFalse(once.reopen(4));
        assertTrue(once.used(3));
    }

    @Test
    public void threeBouncesLoseTheAttempt() {
        assertFalse(NightShelter.bounceOver(0));
        assertFalse(NightShelter.bounceOver(NightShelter.MAX_BOUNCES - 1));
        assertTrue(NightShelter.bounceOver(NightShelter.MAX_BOUNCES));
    }

    @Test
    public void theBedTripsBudgetIsNotTouched() {
        NightSleep.Budget budget = new NightSleep.Budget();
        budget.roll(5);
        boolean spentBefore = budget.spent(1, 1.0);
        NightShelter.Once once = new NightShelter.Once();
        once.mark(5);
        NightShelter.wanted(base());
        assertEquals(spentBefore, budget.spent(1, 1.0));
        assertFalse(budget.spent(1, 1.0));
        assertEquals(0, budget.attempts());
    }

    private static Column good() {
        return new Column(true, true, true, true, false, false, true, true, 3);
    }

    private static Column col(Column c, int what) {
        return switch (what) {
            case 0 -> new Column(false, c.midDiggable(), c.lowDiggable(), c.floorSolid(), c.floorFluid(), c.fluidNear(), c.wallsSolid(), c.openAbove(), c.capSupply());
            case 1 -> new Column(c.topDiggable(), c.midDiggable(), false, c.floorSolid(), c.floorFluid(), c.fluidNear(), c.wallsSolid(), c.openAbove(), c.capSupply());
            case 2 -> new Column(c.topDiggable(), c.midDiggable(), c.lowDiggable(), false, c.floorFluid(), c.fluidNear(), c.wallsSolid(), c.openAbove(), c.capSupply());
            case 3 -> new Column(c.topDiggable(), c.midDiggable(), c.lowDiggable(), c.floorSolid(), true, c.fluidNear(), c.wallsSolid(), c.openAbove(), c.capSupply());
            case 4 -> new Column(c.topDiggable(), c.midDiggable(), c.lowDiggable(), c.floorSolid(), c.floorFluid(), true, c.wallsSolid(), c.openAbove(), c.capSupply());
            case 5 -> new Column(c.topDiggable(), c.midDiggable(), c.lowDiggable(), c.floorSolid(), c.floorFluid(), c.fluidNear(), false, c.openAbove(), c.capSupply());
            case 6 -> new Column(c.topDiggable(), c.midDiggable(), c.lowDiggable(), c.floorSolid(), c.floorFluid(), c.fluidNear(), c.wallsSolid(), false, c.capSupply());
            default -> new Column(c.topDiggable(), c.midDiggable(), c.lowDiggable(), c.floorSolid(), c.floorFluid(), c.fluidNear(), c.wallsSolid(), c.openAbove(), NightShelter.BLOCKS_NEEDED - 1);
        };
    }

    @Test
    public void aColumnNeedsEveryPartRight() {
        assertTrue(NightShelter.columnOk(good()));
        for (int i = 0; i < 8; i++) {
            assertFalse("case " + i, NightShelter.columnOk(col(good(), i)));
        }
    }

    @Test
    public void theFirstGoodColumnWinsAndNoneIsMinusOne() {
        assertEquals(-1, NightShelter.pickColumn(List.of()));
        assertEquals(-1, NightShelter.pickColumn(List.of(col(good(), 5), col(good(), 3))));
        assertEquals(1, NightShelter.pickColumn(List.of(col(good(), 5), good(), good())));
        assertEquals(0, NightShelter.pickColumn(List.of(good(), good())));
    }

    @Test
    public void dirtIsDiggableByHandStoneNeedsAPick() {
        assertTrue(NightShelter.diggable(true, false, 0.5f, false));
        assertFalse(NightShelter.diggable(false, true, 1.5f, false));
        assertTrue(NightShelter.diggable(false, true, 1.5f, true));
        assertFalse(NightShelter.diggable(false, true, 50f, true));
        assertFalse(NightShelter.diggable(true, false, -1f, true));
        assertFalse(NightShelter.diggable(false, false, 0.5f, true));
    }

    @Test
    public void aFallingBlockIsNeverTheCap() {
        // gravel and sand first in the bag, dirt after
        assertEquals(2, NightShelter.pickCap(new boolean[]{true, true, false}, new boolean[]{true, true, true}));
        // only falling ones in the bag
        assertEquals(-1, NightShelter.pickCap(new boolean[]{true, false}, new boolean[]{true, false}));
        assertEquals(-1, NightShelter.pickCap(new boolean[]{}, new boolean[]{}));
    }

    @Test
    public void theMorningIsTheNextDayCountNotTheClockOfTheWall() {
        assertFalse(NightShelter.morning(3, 3 * 24000L + 23000));
        assertTrue(NightShelter.morning(3, 4 * 24000L));
        assertTrue(NightShelter.morning(3, 4 * 24000L + 500));
    }

    @Test
    public void theWaitCapIsWhatIsLeftOfTheNightPlusSlack() {
        assertEquals(24000 - 13000 + NightShelter.SLACK_TICKS, NightShelter.waitCap(13000));
        assertEquals(NightShelter.SLACK_TICKS + 1000, NightShelter.waitCap(23000));
        long cap = NightShelter.waitCap(14000);
        assertFalse(NightShelter.waitOver(3, 3 * 24000L + 14000, 100, cap));
        assertTrue(NightShelter.waitOver(3, 3 * 24000L + 14000, cap + 1, cap));
        assertTrue(NightShelter.waitOver(3, 4 * 24000L + 5, 100, cap));
    }

    @Test
    public void beingHitWhileSealedLiftsTheStandDown() {
        assertTrue(NightShelter.hurtWhileSealed(20, 18));
        assertFalse(NightShelter.hurtWhileSealed(18, 18));
        assertFalse(NightShelter.hurtWhileSealed(18, 20));
    }

    @Test
    public void sealedStandsDownAtAnyHealthAndGoesStale() {
        NightSleepHook.clear();
        NightSleepHook.clearSheltered();
        assertFalse(NightSleepHook.standsDown(2, 100));
        NightSleepHook.setSheltered(100);
        assertTrue(NightSleepHook.standsDown(2, 100));
        assertTrue(NightSleepHook.standsDown(20, 100 + NightSleepHook.STALE_TICKS));
        assertFalse(NightSleepHook.standsDown(20, 101 + NightSleepHook.STALE_TICKS));
        NightSleepHook.setSheltered(100);
        NightSleepHook.clear();
        assertTrue(NightSleepHook.standsDown(2, 100));
        NightSleepHook.clearSheltered();
        assertFalse(NightSleepHook.standsDown(2, 100));
    }

    @Test
    public void aSwingFromTheGroundOnTheClimbIsAFight() {
        NightSleepHook.clear();
        NightSleepHook.clearSheltered();
        NightSleepHook.set(NightSleep.Stage.LIFT, 100);
        assertTrue(NightSleepHook.standsDown(20, 100));
        NightSleepHook.noteMeleeHit(100);
        assertFalse(NightSleepHook.standsDown(20, 150));
        // past the window it stands down again, we climbed out of reach or it gave up
        NightSleepHook.set(NightSleep.Stage.LIFT, 201);
        assertTrue(NightSleepHook.standsDown(20, 201));
        // up on top a hit does not end the stand down (an arrow, or the build reach), only low health does
        NightSleepHook.set(NightSleep.Stage.BUILD, 210);
        NightSleepHook.noteMeleeHit(210);
        assertTrue(NightSleepHook.standsDown(20, 210));
        NightSleepHook.clear();
    }

    // ---- dark: the shared night rule

    @Test
    public void darkNeedsTheWindowAndTheClock() {
        long w = NightSleep.EARLIEST_WINDOW;
        assertTrue(NightShelter.dark(true, w, 0));
        assertFalse(NightShelter.dark(false, w, 0));
        assertFalse(NightShelter.dark(true, w - 1, 0));
        // a daytime storm opens the sky window but the clock says day
        assertFalse(NightShelter.dark(true, 6000, 0));
        // days wrap
        assertTrue(NightShelter.dark(true, NightSleep.DAY_LENGTH * 3 + w + 5, 0));
    }

    @Test
    public void theLeadCountsTheTicksBeforeTheWindowOnlyByTheClock() {
        long w = NightSleep.EARLIEST_WINDOW;
        long lead = NightShelter.PILE_LEAD_TICKS;
        assertTrue(NightShelter.dark(false, w - lead, lead));
        assertTrue(NightShelter.dark(false, w - 1, lead));
        assertFalse(NightShelter.dark(false, w - lead - 1, lead));
        assertFalse(NightShelter.dark(false, w - 1, 0));
    }

    @Test
    public void theLeadDoesNotReachIntoTheMorning() {
        long lead = NightShelter.PILE_LEAD_TICKS;
        assertFalse(NightShelter.dark(false, 0, lead));
        assertFalse(NightShelter.dark(false, 100, lead));
        // night past the window with a bright sky is the morning
        assertFalse(NightShelter.dark(false, NightSleep.DAY_LENGTH - 10, lead));
    }

    // ---- the far bed (r206)

    @Test
    public void aFarBedSetsOffSoItGetsThereAsTheBedOpens() {
        // 120 blocks: 600 ticks of walking and 400 of slack, so it goes at 11542 and not a tick before
        assertEquals(1000, NightShelter.farBedLead(120));
        assertEquals(NightShelter.FarBed.NOT_YET, NightShelter.farBed(120, 40, 200, 11541));
        assertEquals(NightShelter.FarBed.GO, NightShelter.farBed(120, 40, 200, 11542));
        // the last start that still beats the monsters, then the hole
        assertEquals(NightShelter.FarBed.GO, NightShelter.farBed(120, 40, 200, 12400));
        assertEquals(NightShelter.FarBed.LATE, NightShelter.farBed(120, 40, 200, 12401));
        assertEquals(NightShelter.FarBed.LATE, NightShelter.farBed(120, 40, 200, 18000));
    }

    @Test
    public void aFarBedOnlyCoversTheGapPastTheNormalRadiusUpToTheCap() {
        // inside nightBedRadius the ordinary night trip has it, the walk never starts there
        assertEquals(NightShelter.FarBed.NEAR, NightShelter.farBed(40, 40, 200, 12000));
        assertEquals(NightShelter.FarBed.GO, NightShelter.farBed(41, 40, 200, 12542));
        assertEquals(NightShelter.FarBed.FAR, NightShelter.farBed(201, 40, 200, 11000));
        // the cap's own start is a minute before the normal window opens and still gets there before 13000
        assertEquals(NightShelter.FarBed.GO, NightShelter.farBed(200, 40, 200, 11142));
        assertEquals(NightShelter.FarBed.LATE, NightShelter.farBed(200, 40, 200, 12001));
    }

    @Test
    public void onlyADeathSendsUsToTheFarBed() {
        assertTrue(NightShelter.farBedWanted(base()));
        // hurt with nothing to eat hides, but that is not a state to walk 200 blocks in
        Trigger hurt = with(base(), b -> {
            b.since = -1;
            b.health = 8f;
            b.hunger = 10;
            return b;
        });
        assertTrue(NightShelter.wanted(hurt));
        assertFalse(NightShelter.farBedWanted(hurt));
        // a nether leg home hides with no death, the walk does not
        Trigger trip = with(base(), b -> {
            b.trip = true;
            b.since = -1;
            return b;
        });
        assertTrue(NightShelter.wanted(trip));
        assertFalse(NightShelter.farBedWanted(trip));
        // and everything the hole asks still has to say yes: armor, a bed of our own, underground, a fight
        assertFalse(NightShelter.farBedWanted(with(base(), b -> {
            b.armor = NightShelter.ARMOR_LINE;
            return b;
        })));
        assertFalse(NightShelter.farBedWanted(with(base(), b -> {
            b.noBed = false;
            return b;
        })));
        assertFalse(NightShelter.farBedWanted(with(base(), b -> {
            b.depth = 5;
            return b;
        })));
        assertFalse(NightShelter.farBedWanted(with(base(), b -> {
            b.fighting = true;
            return b;
        })));
    }

    @Test
    public void theDeathIsAgedToWhenTheBedOpens() {
        // asked 1000 ticks early, the hole would see the death 1000 ticks older
        assertEquals(12000, NightShelter.deathAgeAtOpen(11000, 11542));
        assertTrue(NightShelter.recentDeath(NightShelter.deathAgeAtOpen(11000, 11542)));
        assertFalse(NightShelter.recentDeath(NightShelter.deathAgeAtOpen(11001, 11542)));
        // past the open it is just the age, and no death stays no death
        assertEquals(500, NightShelter.deathAgeAtOpen(500, 13000));
        assertEquals(-1, NightShelter.deathAgeAtOpen(-1, 11542));
    }

    @Test
    public void theWalkGivesUpOnAHitAPathThatGoesNowhereOrTheClock() {
        // in reach, blocks, health, best health, walked, since best, start blocks, tod
        assertEquals(NightShelter.WalkEnd.ON, NightShelter.walkEnd(false, 60, 20, 20, 300, 20, 120, 12000));
        assertEquals(NightShelter.WalkEnd.ARRIVED, NightShelter.walkEnd(true, 3, 20, 20, 600, 20, 120, 12400));
        // a hit beats getting there: the bed trip would start with something on us
        assertEquals(NightShelter.WalkEnd.HURT, NightShelter.walkEnd(true, 2, 17, 20, 600, 20, 120, 12400));
        // a heart from a drop is not a reason
        assertEquals(NightShelter.WalkEnd.ON, NightShelter.walkEnd(false, 60, 19, 20, 300, 20, 120, 12000));
        assertEquals(NightShelter.WalkEnd.STUCK, NightShelter.walkEnd(false, 60, 20, 20, 500, 401, 120, 12000));
        // twice the guess and the slack: 2 * 600 + 400
        assertEquals(NightShelter.WalkEnd.ON, NightShelter.walkEnd(false, 30, 20, 20, 1600, 20, 120, 12300));
        assertEquals(NightShelter.WalkEnd.SLOW, NightShelter.walkEnd(false, 30, 20, 20, 1601, 20, 120, 12300));
    }

    // close but not in reach is not there yet: the old 2.5 block rule is gone, reach decides
    @Test
    public void onlyClickReachCountsAsThere() {
        assertEquals(NightShelter.WalkEnd.ON, NightShelter.walkEnd(false, 2, 20, 20, 600, 20, 120, 12400));
        assertEquals(NightShelter.WalkEnd.ARRIVED, NightShelter.walkEnd(true, 4, 20, 20, 600, 20, 120, 12400));
    }

    // past 13000 it goes on only within 20 blocks of the bed, and not past 13400 at all
    @Test
    public void lateMeansCloseOrNothing() {
        assertFalse(NightShelter.late(150, 12999));
        assertTrue(NightShelter.late(21, 13000));
        assertFalse(NightShelter.late(20, 13000));
        assertFalse(NightShelter.late(5, 13399));
        assertTrue(NightShelter.late(5, 13400));
        assertEquals(NightShelter.WalkEnd.LATE, NightShelter.walkEnd(false, 30, 20, 20, 900, 20, 120, 13000));
        assertEquals(NightShelter.WalkEnd.ON, NightShelter.walkEnd(false, 15, 20, 20, 900, 20, 120, 13000));
    }

    // the game's own box: 3 across and 2 up or down of a half's bottom centre, we stay half a block inside across
    @Test
    public void bedReachIsTheGamesBoxAroundEitherHalf() {
        // a bed walled in on its sides, clicked from a ledge 2 up and a block and a half off
        assertTrue(NightShelter.inBedReach(267.5, 71, -15.5, 266, 69, -14));
        assertTrue(NightShelter.inBedReach(102.5, 64, 100.5, 100, 64, 100));
        assertFalse(NightShelter.inBedReach(103.5, 64, 100.5, 100, 64, 100));
        assertFalse(NightShelter.inBedReach(100.5, 67, 100.5, 100, 64, 100));
        assertTrue(NightShelter.inBedReach(100.5, 62, 100.5, 100, 64, 100));
        assertFalse(NightShelter.inBedReach(100.5, 61, 100.5, 100, 64, 100));
    }

    // the evening's wool hunt or craft goes first, the walk only once it has nothing going
    @Test
    public void theWalkNeverCutsOffTheEveningsBed() {
        assertFalse(NightShelter.prepAllowsWalk(NightSleep.Prep.WOOL, true));
        assertFalse(NightShelter.prepAllowsWalk(NightSleep.Prep.CRAFT, true));
        // a hunt between two ticks of its task is still a hunt
        assertFalse(NightShelter.prepAllowsWalk(NightSleep.Prep.WOOL, false));
        assertFalse(NightShelter.prepAllowsWalk(NightSleep.Prep.CRAFT, false));
        assertTrue(NightShelter.prepAllowsWalk(NightSleep.Prep.NO_SHEEP, false));
        assertTrue(NightShelter.prepAllowsWalk(NightSleep.Prep.NO_WOOD, false));
        assertTrue(NightShelter.prepAllowsWalk(NightSleep.Prep.GAVE_UP, false));
        assertTrue(NightShelter.prepAllowsWalk(NightSleep.Prep.TOO_LATE, false));
    }

    @Test
    public void atTheBedEarlyWeWaitForItToOpen() {
        assertEquals(NightShelter.AtBed.WAIT, NightShelter.atBed(false, 12000));
        assertEquals(NightShelter.AtBed.SLEEP, NightShelter.atBed(true, 12542));
        // rain opens it early, that is fine too
        assertEquals(NightShelter.AtBed.SLEEP, NightShelter.atBed(true, 12100));
        assertEquals(NightShelter.AtBed.WAIT, NightShelter.atBed(false, 12941));
        assertEquals(NightShelter.AtBed.GIVE_UP, NightShelter.atBed(false, 12942));
    }

    // the night trip may only sleep in the spawn bed itself (either half), never a stranger's next to it: that one would move
    // the respawn off ours
    @Test
    public void theTripIsOnlyHandedTheSpawnBed() {
        RunState.Pos spawn = new RunState.Pos(243, 73, -32);
        assertTrue(NightShelter.sameBed(spawn, new RunState.Pos(243, 73, -32)));
        assertTrue(NightShelter.sameBed(spawn, new RunState.Pos(244, 73, -32)));
        assertFalse(NightShelter.sameBed(spawn, new RunState.Pos(246, 73, -32)));
        assertFalse(NightShelter.sameBed(null, new RunState.Pos(243, 73, -32)));
        assertFalse(NightShelter.sameBed(spawn, null));
    }

    // the spawn bed is never ours to take back: the morning pickup only goes for state.nightBed, which a trip to a standing
    // bed never writes, and the stronghold leg's adoption has nothing to adopt
    @Test
    public void sleepingInTheSpawnBedLeavesNothingToPickUp() {
        RunState state = new RunState();
        state.phase = GamerPhase.IRON;
        Respawn.set(state, new RunState.Pos(243, 73, -32), "OVERWORLD");
        assertNull(state.nightBed);
        assertFalse(Respawn.keepNightBed(state.phase, state));
        assertFalse(Respawn.adoptNightBed(state, 0, 0));
        assertEquals(243, Respawn.bed(state).x);
    }
}
