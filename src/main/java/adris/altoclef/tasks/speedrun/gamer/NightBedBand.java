package adris.altoclef.tasks.speedrun.gamer;

// the night's "is that bed close enough" with a little give. a bed right on nightBedRadius read 39.8 one second and 40.2 the next
// as we walked about, and the evening flipped between "bed ready" and "go hunt wool" eleven times in a minute and a half (and once
// crafted a spare bed off a 40.1). so the bed that counted as near keeps counting until it is past radius + slack, and a bed that
// did not count still needs radius. one answer for the night bed finder (NightBedOrder) and the far walk (NightShelter.farBed):
// both ask limit() for the same bed, so a bed is never near to one and a walk to the other. not saved, a reload starts plain
public final class NightBedBand {
    // the bed that counted as near last time (either half), null = none
    private RunState.Pos bed;
    private String dimension;

    // how close this bed has to be to count as near
    public int limit(RunState.Pos candidate, int radius, int slack) {
        return bed != null && candidate != null && BedRules.touches(bed, candidate) ? radius + slack : radius;
    }

    // what the finder came up with this time. a bed it found takes the give over (the give is the bed's, not a spot's). found
    // nothing: the held bed keeps the give while it stands inside radius + slack (a creeper next to it is not the bed moving
    // away), and loses it once it is further or gone
    public void settle(RunState.Pos found, boolean heldStands, double heldBlocks, int radius, int slack) {
        if (found != null) {
            bed = found;
            return;
        }
        if (bed != null && (!heldStands || heldBlocks > radius + slack)) {
            bed = null;
        }
    }

    public RunState.Pos held() {
        return bed;
    }

    // a death: we are somewhere else now, with a different evening ahead
    public void reset() {
        bed = null;
    }

    // asked every tick. a new dimension is a new set of beds (the numbers of an overworld bed mean nothing in the nether)
    public void inDimension(String now) {
        if (!now.equals(dimension)) {
            dimension = now;
            bed = null;
        }
    }
}
