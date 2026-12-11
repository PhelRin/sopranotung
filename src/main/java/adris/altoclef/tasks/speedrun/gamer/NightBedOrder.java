package adris.altoclef.tasks.speedrun.gamer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

// the order NightBeds.find tries beds in, pure so it can be tested without a world. the tracker's beds are not all of them:
// the tracker finds blocks through baritone's world search, and that drops every block we said not to break, which is the
// portal bed (PortalBedStep.guarded) and so very often the spawn bed too. so the beds we keep come in on their own, read
// straight from the world by the caller, and go through the same checks after this
public final class NightBedOrder {
    // spawn bed first (sleeping in it moves nothing), then the portal bed, then everything else by distance
    public static final int SPAWN = 0;
    public static final int PORTAL = 1;
    public static final int OTHER = 2;

    private NightBedOrder() {
    }

    public interface Rank {
        int of(RunState.Pos bed);
    }

    // how close a bed has to be to count (NightBedBand gives the one that already counted a few blocks more)
    public interface Limit {
        int of(RunState.Pos bed);
    }

    // known (the tracker's) and kept (the spawn and portal beds the world says stand), inside the radius, no doubles. a bed
    // the tracker lists twice (both halves) stays twice, the first one that passes the checks wins and they are the same bed
    public static List<RunState.Pos> order(List<RunState.Pos> known, List<RunState.Pos> kept, double px, double py, double pz,
                                           int radius, Rank rank) {
        return order(known, kept, px, py, pz, bed -> radius, rank);
    }

    public static List<RunState.Pos> order(List<RunState.Pos> known, List<RunState.Pos> kept, double px, double py, double pz,
                                           Limit limit, Rank rank) {
        List<RunState.Pos> all = new ArrayList<>(known.size() + kept.size());
        List<double[]> keys = new ArrayList<>(known.size() + kept.size());
        addInside(all, keys, kept, px, py, pz, limit, rank);
        addInside(all, keys, known, px, py, pz, limit, rank);
        List<Integer> idx = new ArrayList<>(all.size());
        for (int i = 0; i < all.size(); i++) {
            idx.add(i);
        }
        // stable, so a tie keeps the kept bed in front of the tracker's copy of it
        idx.sort(Comparator.<Integer>comparingDouble(i -> keys.get(i)[0]).thenComparingDouble(i -> keys.get(i)[1]));
        List<RunState.Pos> out = new ArrayList<>(all.size());
        for (int i : idx) {
            out.add(all.get(i));
        }
        return out;
    }

    private static void addInside(List<RunState.Pos> all, List<double[]> keys, List<RunState.Pos> from, double px, double py,
                                  double pz, Limit limit, Rank rank) {
        for (RunState.Pos bed : from) {
            if (bed == null || all.contains(bed)) {
                continue;
            }
            double d = distToCenterSqr(bed, px, py, pz);
            double r = limit.of(bed);
            if (d > r * r) {
                continue;
            }
            all.add(bed);
            keys.add(new double[]{rank.of(bed), d});
        }
    }

    // same as BlockPos.distToCenterSqr
    public static double distToCenterSqr(RunState.Pos bed, double px, double py, double pz) {
        double dx = bed.x + 0.5 - px;
        double dy = bed.y + 0.5 - py;
        double dz = bed.z + 0.5 - pz;
        return dx * dx + dy * dy + dz * dz;
    }
}
