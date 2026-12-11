package adris.altoclef.tasks.speedrun.gamer.tasks;

import adris.altoclef.AltoClef;
import adris.altoclef.tasks.movement.CustomBaritoneGoalTask;
import adris.altoclef.tasks.resources.CollectBedTask;
import adris.altoclef.tasks.speedrun.gamer.NightBedBand;
import adris.altoclef.tasks.speedrun.gamer.NightBedOrder;
import adris.altoclef.tasks.speedrun.gamer.NightShelter;
import adris.altoclef.tasks.speedrun.gamer.Respawn;
import adris.altoclef.tasks.speedrun.gamer.RunState;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.ui.HudText;
import adris.altoclef.util.helpers.ItemHelper;
import adris.altoclef.util.helpers.WorldHelper;
import baritone.api.pathing.goals.Goal;
import baritone.api.pathing.goals.GoalNear;
import baritone.api.utils.Dimension;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;

import java.util.ArrayList;
import java.util.List;

// the bed questions a night asks the world, with nothing of the gamer in them. the gamer and a schematic build both run a
// night (NightSleepTask) and both ask these the same way
public final class NightBeds {
    private NightBeds() {
    }

    // one of our own beds from an earlier trip, still standing close enough to walk back for. one that is gone is forgotten
    public static boolean leftover(AltoClef mod, RunState state, int bedRadius, Runnable save) {
        RunState.Pos at = state.nightBed;
        if (at == null) {
            return false;
        }
        BlockPos pos = new BlockPos(at.x, at.y, at.z);
        boolean standing = mod.getWorld().hasChunkAt(pos) && mod.getWorld().getBlockState(pos).getBlock() instanceof BedBlock;
        if (standing && pos.closerToCenterThan(mod.getPlayer().position(), bedRadius + 8)) {
            return true;
        }
        // taken or broken by somebody, or too far or unloaded to walk back for: not ours to keep a claim on. a claim left standing
        // here would start a trip that reads an unloaded bed as air and goes looking for its item
        state.nightBed = null;
        save.run();
        return false;
    }

    // a bed that is already standing close by and that we can sleep in right now: not on copper (a trial chamber's), nothing
    // nasty within the game's box around it. our own night bed never gets here, a trip that left one is a cleanup trip first
    public static BlockPos find(AltoClef mod, int bedRadius) {
        return find(mod, bedRadius, 0, null);
    }

    // same, with the gamer's give on the radius (NightBedBand): the bed that counted last time counts out to bedRadius + slack.
    // band null = the plain radius
    public static BlockPos find(AltoClef mod, int bedRadius, int slack, NightBedBand band) {
        BlockPos got = firstUsable(mod, limit(bedRadius, slack, band));
        if (band != null) {
            RunState.Pos held = band.held();
            BlockPos heldPos = held == null ? null : new BlockPos(held.x, held.y, held.z);
            boolean stands = heldPos != null && mod.getWorld().hasChunkAt(heldPos) && mod.getWorld().getBlockState(heldPos).getBlock() instanceof BedBlock;
            double blocks = heldPos == null ? 0 : Math.sqrt(heldPos.distToCenterSqr(mod.getPlayer().position()));
            band.settle(got == null ? null : new RunState.Pos(got.getX(), got.getY(), got.getZ()), stands, blocks, bedRadius, slack);
        }
        return got;
    }

    private static NightBedOrder.Limit limit(int bedRadius, int slack, NightBedBand band) {
        return band == null ? bed -> bedRadius : bed -> band.limit(bed, bedRadius, slack);
    }

    private static BlockPos firstUsable(AltoClef mod, NightBedOrder.Limit limit) {
        var tracker = mod.getBlockTracker();
        Vec3 at = mod.getPlayer().position();
        // sleeping anywhere else moves our respawn off the bed we already have, so the spawn bed (or the portal bed) beats a nearer one
        for (RunState.Pos bed : NightBedOrder.order(posList(tracker.getKnownLocations(CollectBedTask.BEDS)), keptStanding(mod),
                at.x, at.y, at.z, limit, NightBeds::rank)) {
            BlockPos pos = new BlockPos(bed.x, bed.y, bed.z);
            if (!(mod.getWorld().getBlockState(pos).getBlock() instanceof BedBlock) || tracker.unreachable(pos)) {
                continue;
            }
            BlockPos head = WorldHelper.getBedHead(mod, pos);
            if (head == null || NightSleepTask.monstersBlock(mod, head) || onCopper(mod, head)) {
                continue;
            }
            return pos;
        }
        return null;
    }

    // what find thinks of the closest bed it knows (the tracker's and the ones we keep), closest by plain distance before any
    // of its checks. for the log line when the prep's "is a bed ready" flaps, so it says which check is the one going back and forth
    public static String nearestWhy(AltoClef mod, int bedRadius) {
        return nearestWhy(mod, bedRadius, 0, null);
    }

    public static String nearestWhy(AltoClef mod, int bedRadius, int slack, NightBedBand band) {
        var tracker = mod.getBlockTracker();
        BlockPos nearest = null;
        double best = Double.POSITIVE_INFINITY;
        List<BlockPos> beds = new ArrayList<>(tracker.getKnownLocations(CollectBedTask.BEDS));
        for (RunState.Pos kept : keptStanding(mod)) {
            beds.add(new BlockPos(kept.x, kept.y, kept.z));
        }
        for (BlockPos pos : beds) {
            double d = pos.distToCenterSqr(mod.getPlayer().position());
            if (d < best) {
                best = d;
                nearest = pos;
            }
        }
        if (nearest == null) {
            return "no bed known";
        }
        String where = "nearest " + nearest.toShortString() + " at " + Math.round(Math.sqrt(best) * 10) / 10.0;
        int radius = limit(bedRadius, slack, band).of(new RunState.Pos(nearest.getX(), nearest.getY(), nearest.getZ()));
        if (best > (double) radius * radius) {
            return where + ", past the " + radius + " radius";
        }
        if (!(mod.getWorld().getBlockState(nearest).getBlock() instanceof BedBlock)) {
            return where + ", not a bed any more";
        }
        if (tracker.unreachable(nearest)) {
            return where + ", unreachable";
        }
        BlockPos head = WorldHelper.getBedHead(mod, nearest);
        if (head == null) {
            return where + ", no head";
        }
        if (NightSleepTask.monstersBlock(mod, head)) {
            return where + ", monsters";
        }
        return onCopper(mod, head) ? where + ", on copper" : where + ", usable";
    }

    // the spawn bed and the portal bed while a run is on, when the world shows them standing. the tracker never lists either
    // once the portal bed guard is on (see NightBedOrder), so the bed we respawned at six blocks away read as "no bed known".
    // overworld only, the saved spots are overworld ones and an unloaded chunk reads as air
    private static List<RunState.Pos> keptStanding(AltoClef mod) {
        List<RunState.Pos> out = new ArrayList<>(2);
        RunState run = Respawn.boundRun();
        if (run == null || WorldHelper.getCurrentDimension() != Dimension.OVERWORLD) {
            return out;
        }
        for (RunState.Pos bed : new RunState.Pos[]{Respawn.overworldBed(), run.portalBed}) {
            if (bed == null || out.contains(bed)) {
                continue;
            }
            BlockPos pos = new BlockPos(bed.x, bed.y, bed.z);
            if (mod.getWorld().hasChunkAt(pos) && mod.getWorld().getBlockState(pos).getBlock() instanceof BedBlock) {
                out.add(bed);
            }
        }
        return out;
    }

    private static int rank(RunState.Pos bed) {
        if (Respawn.isSpawnBed(bed.x, bed.y, bed.z)) {
            return NightBedOrder.SPAWN;
        }
        return Respawn.isPortalBed(bed.x, bed.y, bed.z) ? NightBedOrder.PORTAL : NightBedOrder.OTHER;
    }

    private static List<RunState.Pos> posList(List<BlockPos> from) {
        List<RunState.Pos> out = new ArrayList<>(from.size());
        for (BlockPos p : from) {
            out.add(new RunState.Pos(p.getX(), p.getY(), p.getZ()));
        }
        return out;
    }

    private static boolean onCopper(AltoClef mod, BlockPos pos) {
        Block below = mod.getWorld().getBlockState(pos.below()).getBlock();
        for (Block copper : ItemHelper.itemsToBlocks(ItemHelper.COPPER_BLOCKS)) {
            if (copper == below) {
                return true;
            }
        }
        return false;
    }

    // ---- the far bed's walk (GamerTask.farBedTick): somewhere the bed can be clicked from, not the bed itself. a bed with
    // its sides walled in (one tucked in by the portal) has no spot next to it, and the old goal of standing on the bed
    // never got closer than a couple of blocks while the click was in reach the whole time

    // either half of the bed is in click reach of where we stand (NightShelter.inBedReach)
    public static boolean inReach(AltoClef mod, BlockPos bed) {
        Vec3 p = mod.getPlayer().position();
        return reachFrom(mod, bed, p.x, p.y, p.z);
    }

    private static boolean reachFrom(AltoClef mod, BlockPos bed, double x, double y, double z) {
        for (BlockPos half : halves(mod, bed)) {
            if (half != null && NightShelter.inBedReach(x, y, z, half.getX(), half.getY(), half.getZ())) {
                return true;
            }
        }
        return false;
    }

    // the block we know of and both halves the world says it has (null halves when the chunk is not loaded)
    private static BlockPos[] halves(AltoClef mod, BlockPos bed) {
        return new BlockPos[]{bed, WorldHelper.getBedHead(mod, bed), WorldHelper.getBedFoot(mod, bed)};
    }

    public static final class ReachTask extends CustomBaritoneGoalTask {
        private final BlockPos bed;

        public ReachTask(BlockPos bed) {
            this.bed = bed;
        }

        @Override
        protected Goal newGoal(AltoClef mod) {
            BlockPos[] halves = halves(mod, bed);
            // (heading for the bed is the right direction even when the last few blocks are walled off)
            GoalNear toward = new GoalNear(bed, 2);
            return new Goal() {
                @Override
                public boolean isInGoal(int x, int y, int z) {
                    for (BlockPos half : halves) {
                        if (half != null && NightShelter.inBedReach(x + 0.5, y, z + 0.5, half.getX(), half.getY(), half.getZ())) {
                            return true;
                        }
                    }
                    return false;
                }

                @Override
                public double heuristic(int x, int y, int z) {
                    return toward.heuristic(x, y, z);
                }
            };
        }

        @Override
        protected boolean isEqual(Task other) {
            return other instanceof ReachTask r && r.bed.equals(bed);
        }

        @Override
        protected String toDebugString() {
            return "Getting in reach of the bed at " + bed.toShortString();
        }

        @Override
        protected String toHudString() {
            return "Walking to the bed at " + HudText.pos(bed);
        }
    }
}
