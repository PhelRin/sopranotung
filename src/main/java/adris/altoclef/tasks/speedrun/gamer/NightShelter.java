package adris.altoclef.tasks.speedrun.gamer;

import adris.altoclef.util.helpers.CombatRules;
import adris.altoclef.util.helpers.RecoverHold;

// the narrow night shelter: a respawn with no armor and no bed at night is a skeleton snack on the surface, and a sealed hole in
// the dirt for the rest of the night is the cheap answer. narrow on purpose (a recent death, or hurt with nothing to heal with,
// is part of the trigger): hiding on every first night would make the run a scaredy cat, but half health, no food and no armor
// is the exact state that dies twice outside. every decision is here, ShelterTask does the digging
public final class NightShelter {
    // worn armor points under this and a night on the surface is worth hiding from (a full iron kit is 15, a chestplate alone 6)
    public static final int ARMOR_LINE = 6;
    // ten minutes of game time: a death at dusk still covers the whole night
    public static final long RECENT_DEATH_TICKS = 12000;
    // a surface is this close to the open sky or less (a ditch counts)
    public static final int SURFACE_DEPTH = 1;
    // the game ticks past the morning we are willing to sit in the hole before giving up on the clock
    public static final long SLACK_TICKS = 1200;
    // how many cells the hole goes down, the cap goes in the top one (flush with the ground, it has walls to be clicked against)
    public static final int DEPTH = 3;
    // the cap plus the pillar out of a 3 deep hole (breaking the cap hands its block back, so this is the cap and two more)
    public static final int BLOCKS_NEEDED = 3;

    // a pick walk is up to 300 blocks, about a minute: night falling mid walk with the shelter blocked is the case this covers
    public static final long PILE_LEAD_TICKS = 1200;

    private NightShelter() {
    }

    // is it night as far as the hole is concerned. windowOpen is !isBrightOutside. past the earliest window that wins (a daytime
    // thunderstorm opens it too, time of day says no). the lead counts the last `lead` ticks before the window as night, and
    // that part is clock only because before the window the sky is still bright
    public static boolean dark(boolean windowOpen, long clockTime, long lead) {
        long tod = Math.floorMod(clockTime, NightSleep.DAY_LENGTH);
        if (tod >= NightSleep.EARLIEST_WINDOW) {
            return windowOpen;
        }
        return lead > 0 && tod >= NightSleep.EARLIEST_WINDOW - lead;
    }

    // everything the branch can see. tripNight = a nether or eyes leg that is home in the overworld (the nether phase only lets a food trip through, NetherPhase.nightHold): the trip may have no bed to use
    // (noBedTonight says) and was not just killed, so a recent death is not asked. armor still is: a kitted trip walks through the night, a naked one hides. note what is not here: low health and a spent bed trip. a sealed hole is the safest place
    // to regen, and the bed trip's tries have nothing to do with this
    public record Trigger(boolean windowOpen, boolean overworld, int armorPoints, boolean noBed, int depthBelowSky, boolean recoveryActive,
                          boolean fighting, boolean busy, boolean usedThisNight, long ticksSinceDeath, boolean tripNight,
                          float health, int hunger, boolean healFood) {
    }

    public static boolean wanted(Trigger t) {
        return t.windowOpen() && t.overworld() && t.armorPoints() < ARMOR_LINE && t.noBed() && t.depthBelowSky() <= SURFACE_DEPTH
                && !t.recoveryActive() && !t.fighting() && !t.busy() && !t.usedThisNight()
                && (t.tripNight() || recentDeath(t.ticksSinceDeath()) || hurtNoHeal(t.health(), t.hunger(), t.healFood()));
    }

    // really hurt, no armor, and nothing to heal with (an empty belly does not regen): a night outside like that is a second
    // death waiting to happen, so it counts like a death did. one heart down is every first night, that is not it
    public static final float HURT_AT = 12;

    public static boolean hurtNoHeal(float health, int hunger, boolean healFood) {
        return health <= HURT_AT && !CombatRules.canRegen(hunger, healFood);
    }

    // why no column made the cut: how many of the candidates fail each check, for the log line when the hole has nowhere to go
    public static String failCounts(java.util.List<Column> columns) {
        int[] n = new int[8];
        for (Column c : columns) {
            n[0] += c.topDiggable() && c.midDiggable() && c.lowDiggable() ? 0 : 1;
            n[1] += c.floorSolid() ? 0 : 1;
            n[2] += c.floorFluid() ? 1 : 0;
            n[3] += c.fluidNear() ? 1 : 0;
            n[4] += c.wallsSolid() ? 0 : 1;
            n[5] += c.openAbove() ? 0 : 1;
            n[6] += c.capSupply() >= BLOCKS_NEEDED ? 0 : 1;
        }
        return "no column: " + columns.size() + " looked at, " + n[0] + " not diggable, " + n[1] + " no floor, " + n[2] + " fluid floor, "
                + n[3] + " fluid near, " + n[4] + " open walls, " + n[5] + " no open sky, " + n[6] + " short on cap blocks";
    }

    // no bed for tonight: none to be had, or one the trip may not use because it would move the spawn bed (NightSleep.keepsSpawnBed)
    public static boolean noBedTonight(GamerPhase phase, NightSleep.BedSource source, boolean spawnBedStands) {
        return source == NightSleep.BedSource.NONE || NightSleep.keepsSpawnBed(phase, source, spawnBedStands);
    }

    // -1 = no death on record (or the clock went backwards, a relog)
    public static boolean recentDeath(long ticksSinceDeath) {
        return ticksSinceDeath >= 0 && ticksSinceDeath <= RECENT_DEATH_TICKS;
    }

    // dig to walk bounces one attempt may take before it counts as lost (each one is a trip out of the column and back)
    public static final int MAX_BOUNCES = 3;

    public static boolean bounceOver(int bounces) {
        return bounces >= MAX_BOUNCES;
    }

    // ---- the once per night flag, keyed on the day count (NightSleep.nightOf). the bed trip's budget is not touched

    public static final class Once {
        private long night = Long.MIN_VALUE;
        private long retried = Long.MIN_VALUE;

        public boolean used(long nightOf) {
            return night == nightOf;
        }

        // a try started: the night is spent unless it gives up and reopen() hands it back
        public void mark(long nightOf) {
            night = nightOf;
        }

        // a try gave up: the night gets one more at another spot, once. false = the retry was already used
        public boolean reopen(long nightOf) {
            if (night != nightOf || retried == nightOf) {
                return false;
            }
            retried = nightOf;
            night = Long.MIN_VALUE;
            return true;
        }
    }

    // ---- the hole

    // what the world says about one candidate column. top/mid/low are the three cells the hole is made of
    public record Column(boolean topDiggable, boolean midDiggable, boolean lowDiggable, boolean floorSolid, boolean floorFluid,
                         boolean fluidNear, boolean wallsSolid, boolean openAbove, int capSupply) {
    }

    public static boolean columnOk(Column c) {
        return c.topDiggable() && c.midDiggable() && c.lowDiggable() && c.floorSolid() && !c.floorFluid() && !c.fluidNear()
                && c.wallsSolid() && c.openAbove() && c.capSupply() >= BLOCKS_NEEDED;
    }

    // first good column in the order given (ours first, then the nearest ones), -1 = none
    public static int pickColumn(java.util.List<Column> columns) {
        for (int i = 0; i < columns.size(); i++) {
            if (columnOk(columns.get(i))) {
                return i;
            }
        }
        return -1;
    }

    // what a bare hand (or the shovel we may not have) takes down fast. a pick opens up the harder stuff, but never the
    // unbreakable (hardness -1) or obsidian
    public static boolean diggable(boolean shovelMineable, boolean pickMineable, float hardness, boolean havePick) {
        if (hardness < 0 || hardness > 3) {
            return false;
        }
        return shovelMineable || (pickMineable && havePick);
    }

    // the first thing in the bag we may put over our head. a falling block (sand, gravel) would land on us and suffocate, so
    // those are never picked even when they are all we have
    public static int pickCap(boolean[] falling, boolean[] have) {
        for (int i = 0; i < falling.length; i++) {
            if (have[i] && !falling[i]) {
                return i;
            }
        }
        return -1;
    }

    // ---- the wait

    // the morning: the day count moved on from the one we sealed in. day time 0 is the sunrise
    public static boolean morning(long nightWeSealedIn, long dayTime) {
        return NightSleep.nightOf(dayTime) > nightWeSealedIn;
    }

    // game ticks to wait at the most: what is left of the day count plus some slack. game time, not wall time, a lagging
    // client has fewer ticks per second and the night is made of ticks
    public static long waitCap(long dayTime) {
        return NightSleep.DAY_LENGTH - Math.floorMod(dayTime, NightSleep.DAY_LENGTH) + SLACK_TICKS;
    }

    // cap = waitCap taken once when the cap went on: it shrinks as the night goes, asking again each tick would end the wait early
    public static boolean waitOver(long nightWeSealedIn, long dayTime, long ticksSealed, long cap) {
        return morning(nightWeSealedIn, dayTime) || ticksSealed > cap;
    }

    // hit while sealed: whoever it is got in (or an arrow found a gap), mob defense gets its hands back
    public static boolean hurtWhileSealed(float before, float now) {
        return now < before - 0.01f;
    }

    // ---- the far bed: the spawn bed past nightBedRadius. a bed skips the night in about a minute, the hole sits out all ten,
    // so when the walk fits in the dusk we go and sleep in it instead of digging in. only after a death (the far bed is the one
    // we just respawned at, a walk we know the way back on), everything else about the hole stays the same

    // clear weather lets anybody into a bed from here (rain opens it earlier, at EARLIEST_WINDOW). the walk aims to get there
    // about now, there is no point standing naked next to a bed that says no
    public static final long BED_OPENS = 12542;
    // surface monsters start spawning at 13188 in clear weather. be at the bed before that, a naked walk past it is the thing the
    // hole exists for
    public static final long LATEST_ARRIVAL = 13000;
    // a path is not a straight line and sprinting stops at low hunger: 4 blocks a second all in, so 5 ticks a block
    public static final double TICKS_PER_BLOCK = 5;
    // on top of the guess, for the hill or the river the guess did not see
    public static final long WALK_MARGIN_TICKS = 400;
    // the game takes a bed click from 3 blocks across and 2 up or down of either half's bottom centre
    // (ServerPlayer.isReachableBedBlock). half a block inside that across, up and down is whole blocks anyway
    public static final double CLICK_ACROSS = 2.5;
    public static final double CLICK_UPDOWN = 2;
    // past LATEST_ARRIVAL the walk goes on only this close to the bed, the last few steps beat digging a hole
    public static final double NEAR_ENOUGH = 20;
    // this much health down from the best on the way and something is hitting us. a short drop is a heart, an arrow is more
    public static final float WALK_HURT = 2;
    // no closer by STUCK_BLOCKS in STUCK_TICKS and the path is not happening
    public static final double STUCK_BLOCKS = 2;
    public static final long STUCK_TICKS = 400;

    public static long walkTicks(double blocks) {
        return Math.round(blocks * TICKS_PER_BLOCK);
    }

    // how long before BED_OPENS the walk sets off
    public static long farBedLead(double blocks) {
        return walkTicks(blocks) + WALK_MARGIN_TICKS;
    }

    public enum FarBed {
        // NEAR: inside nightBedRadius, the ordinary night trip has it. FAR: past the cap. LATE: we would get there after LATEST_ARRIVAL
        NEAR, FAR, NOT_YET, LATE, GO
    }

    // tod is the time of day. a day trip that ran late or a busy evening can push the start past the point it still makes it,
    // then it is the hole like before
    public static FarBed farBed(double blocks, int nearRadius, int farRadius, long tod) {
        if (blocks <= nearRadius) {
            return FarBed.NEAR;
        }
        if (blocks > farRadius) {
            return FarBed.FAR;
        }
        if (tod < BED_OPENS - farBedLead(blocks)) {
            return FarBed.NOT_YET;
        }
        return tod + walkTicks(blocks) > LATEST_ARRIVAL ? FarBed.LATE : FarBed.GO;
    }

    // the hole's own trigger, asked as of the moment the bed opens, and only for a death (a hurt one with nothing to eat or a
    // nether leg home stays with the hole: the bed is not the one we just respawned at, and hurt is not the state to walk in).
    // the trigger passed in has the death age the hole would see then (ticksSinceDeath + the ticks left to BED_OPENS)
    public static boolean farBedWanted(Trigger t) {
        return wanted(t) && recentDeath(t.ticksSinceDeath());
    }

    // the death age the hole would ask about once the bed opens
    public static long deathAgeAtOpen(long ticksSinceDeath, long tod) {
        return ticksSinceDeath < 0 ? ticksSinceDeath : ticksSinceDeath + Math.max(0, BED_OPENS - tod);
    }

    // standing at px py pz, can the bed half at bx by bz be clicked
    public static boolean inBedReach(double px, double py, double pz, int bx, int by, int bz) {
        return Math.abs(px - (bx + 0.5)) <= CLICK_ACROSS && Math.abs(py - by) <= CLICK_UPDOWN && Math.abs(pz - (bz + 0.5)) <= CLICK_ACROSS;
    }

    // the evening's own bed (NightPrep) goes first: a wool hunt that found sheep or a craft that is going can still end in a bed
    // close by and no walk at all. only once it has nothing going (no sheep, no wood, gave up) is the far bed worth it
    public static boolean prepAllowsWalk(NightSleep.Prep last, boolean prepRunning) {
        return !prepRunning && last != NightSleep.Prep.WOOL && last != NightSleep.Prep.CRAFT;
    }

    public enum WalkEnd {
        ON, ARRIVED, HURT, STUCK, SLOW, LATE
    }

    // the walk, every tick. inReach = the bed can be clicked from here. walked and sinceBest are ticks, startBlocks is how far the
    // bed was when we set off. hurt first: a hit at the bed is still a hit
    public static WalkEnd walkEnd(boolean inReach, double blocks, float health, float bestHealth, long walked, long sinceBest, double startBlocks,
                                  long tod) {
        if (bestHealth - health >= WALK_HURT) {
            return WalkEnd.HURT;
        }
        if (inReach) {
            return WalkEnd.ARRIVED;
        }
        if (sinceBest > STUCK_TICKS) {
            return WalkEnd.STUCK;
        }
        if (walked > 2 * walkTicks(startBlocks) + WALK_MARGIN_TICKS) {
            return WalkEnd.SLOW;
        }
        return late(blocks, tod) ? WalkEnd.LATE : WalkEnd.ON;
    }

    // monsters are about from 13188: past LATEST_ARRIVAL only a bed in sight is worth going on for, and not for long
    public static boolean late(double blocks, long tod) {
        return tod >= LATEST_ARRIVAL + WALK_MARGIN_TICKS || (tod >= LATEST_ARRIVAL && blocks > NEAR_ENOUGH);
    }

    public enum AtBed {
        WAIT, SLEEP, GIVE_UP
    }

    // at the bed early: wait for it to open. a window that still says no well after BED_OPENS is a clock we read wrong, not a
    // reason to stand there all night
    public static AtBed atBed(boolean windowOpen, long tod) {
        if (windowOpen) {
            return AtBed.SLEEP;
        }
        return tod >= BED_OPENS + WALK_MARGIN_TICKS ? AtBed.GIVE_UP : AtBed.WAIT;
    }

    // the bed the trip is handed has to be the spawn bed itself: anything else moves the respawn off it
    public static boolean sameBed(RunState.Pos spawn, RunState.Pos found) {
        return spawn != null && found != null && BedRules.touches(spawn, found);
    }
}
