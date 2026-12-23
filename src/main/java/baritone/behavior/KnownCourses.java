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

import baritone.Baritone;
import baritone.api.utils.BetterBlockPos;
import baritone.command.defaults.RoutesCommand;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;

/**
 * What the #record recordings know about the course we're at: which blocks are course and which are what it's built over.
 * A server gives every player a copy of a map of their own, a thousand blocks along from the next one, so a recording's
 * coordinates are only good for the copy it was made in. What it's recognised by is its blocks: the way's own footing, laid
 * over what's here, has to be the same kinds in the same places. (Dam: light blue wool, over a lake of light blue glass that
 * puts you back. It was recorded, and the bot went by way of a tree, a house and a mushroom.)
 */
public final class KnownCourses {

    /**
     * @param floors the kinds of block the recorded ways here stand on
     * @param cells  where they stand (the feet's cells)
     * @param ways   the same cells in the order they were come to, a recorded way each
     */
    public record Course(Set<Block> floors, LongOpenHashSet cells, List<long[]> ways, List<String> names) {}

    /** What kind of block is at x y z, null where it isn't known. */
    public interface Blocks {
        Block at(int x, int y, int z);
    }

    // one way through a recording: the feet's cells, and the kind of block each is stood on ("" where there's nothing under
    // the middle of it, the edge of the block next door)
    static final class Way {
        int[] cells; // x y z x y z...
        String[] kinds;
        // how many of the block there are round here, for each kind: what's rare is what to look for first
        Map<String, Integer> plenty = new HashMap<>();
    }

    static final class Recording {
        String name;
        long stamp;
        List<Way> ways = new ArrayList<>();
        List<String> floors = new ArrayList<>();
    }

    private static final int VERSION = 1;
    // a way of fewer cells than this is a hop across a lobby, and matches anywhere
    private static final int FEWEST = 8;
    // this much of a way's footing has to be the same blocks here
    private static final double SAME = 0.85;
    private static final int COMPARED = 80, CANDIDATES = 16;
    // how far round the start and the finish to look
    private static final int ROUND = 40;

    private static volatile Path dir;
    private static volatile List<Recording> recordings;

    private KnownCourses() {}

    public static void setDirectory(Path recordingsDir) {
        dir = recordingsDir;
        recordings = null;
    }

    /** What the recordings say about the course between from and to, null when none is of it. Off the game thread: it reads files. */
    public static Course at(Blocks blocks, BetterBlockPos from, BetterBlockPos to) {
        if (!Baritone.settings().useRecordings.value) {
            return null;
        }
        List<Recording> all = all();
        if (all.isEmpty()) {
            return null;
        }
        Set<Block> floors = new HashSet<>();
        LongOpenHashSet cells = new LongOpenHashSet();
        List<long[]> ways = new ArrayList<>();
        List<String> names = new ArrayList<>();
        Look look = new Look(blocks, from, to, all);
        for (Recording r : all) {
            boolean here = false;
            for (Way w : r.ways) {
                long off = look.place(w);
                if (off == Long.MIN_VALUE) {
                    continue;
                }
                here = true;
                int dx = BlockPos.getX(off), dz = BlockPos.getZ(off);
                long[] way = new long[w.kinds.length];
                int n = 0;
                for (int i = 0; i < way.length; i++) {
                    String on = w.kinds[i].startsWith("^") ? w.kinds[i].substring(1) : w.kinds[i];
                    if (on.isEmpty() || r.floors.contains(on)) { // (not where a miss came down)
                        way[n++] = BlockPos.asLong(w.cells[3 * i] + dx, w.cells[3 * i + 1], w.cells[3 * i + 2] + dz);
                        cells.add(way[n - 1]);
                    }
                }
                ways.add(java.util.Arrays.copyOf(way, n));
            }
            if (here) {
                names.add(r.name);
                for (String f : r.floors) {
                    Block b = kind(f);
                    if (b != null) {
                        floors.add(b);
                    }
                }
            }
        }
        return names.isEmpty() ? null : new Course(floors, cells, ways, names);
    }

    // the blocks round here that any of the ways could be recognised by, found in one go over them
    private static final class Look {
        final Blocks blocks;
        final Map<String, List<long[]>> found = new HashMap<>();

        Look(Blocks blocks, BetterBlockPos from, BetterBlockPos to, List<Recording> all) {
            this.blocks = blocks;
            Map<Block, String> wanted = new HashMap<>();
            int y0 = Integer.MAX_VALUE, y1 = Integer.MIN_VALUE;
            for (Recording r : all) {
                for (Way w : r.ways) {
                    for (String k : rarest(w)) {
                        Block b = kind(k);
                        if (b != null) {
                            wanted.put(b, k);
                        }
                    }
                    for (int i = 1; i < w.cells.length; i += 3) {
                        y0 = Math.min(y0, w.cells[i] - 1);
                        y1 = Math.max(y1, w.cells[i]);
                    }
                }
            }
            y0 = Math.max(y0, Math.min(from.y, to.y) - ROUND);
            y1 = Math.min(y1, Math.max(from.y, to.y) + ROUND);
            for (int x = Math.min(from.x, to.x) - ROUND; x <= Math.max(from.x, to.x) + ROUND; x++) {
                for (int z = Math.min(from.z, to.z) - ROUND; z <= Math.max(from.z, to.z) + ROUND; z++) {
                    for (int y = y0; y <= y1; y++) {
                        Block b = blocks.at(x, y, z);
                        String k = b == null ? null : wanted.get(b);
                        if (k != null) {
                            found.computeIfAbsent(k, q -> new ArrayList<>()).add(new long[]{x, y, z});
                        }
                    }
                }
            }
        }

        // how far it is from where the way was recorded to here (as a BlockPos), Long.MIN_VALUE when it isn't of here
        long place(Way w) {
            for (String k : rarest(w)) {
                Long2IntOpenHashMap votes = new Long2IntOpenHashMap();
                for (long[] f : found.getOrDefault(k, Collections.emptyList())) {
                    for (int i = 0; i < w.kinds.length; i++) {
                        if (w.kinds[i].equals(k) && (footing(w, i) == f[1])) {
                            votes.addTo(BlockPos.asLong((int) f[0] - w.cells[3 * i], 0, (int) f[2] - w.cells[3 * i + 2]), 1);
                        }
                    }
                }
                List<Long> best = new ArrayList<>(votes.keySet());
                best.sort((a, b) -> Integer.compare(votes.get((long) b), votes.get((long) a)));
                for (int c = 0; c < Math.min(CANDIDATES, best.size()); c++) {
                    if (same(w, BlockPos.getX(best.get(c)), BlockPos.getZ(best.get(c)))) {
                        return best.get(c);
                    }
                }
            }
            return Long.MIN_VALUE;
        }

        private boolean same(Way w, int dx, int dz) {
            int step = Math.max(1, w.kinds.length / COMPARED), asked = 0, same = 0;
            for (int i = 0; i < w.kinds.length; i += step) {
                if (w.kinds[i].isEmpty()) {
                    continue;
                }
                Block b = blocks.at(w.cells[3 * i] + dx, footing(w, i), w.cells[3 * i + 2] + dz);
                if (b == null) {
                    continue; // (not loaded)
                }
                asked++;
                same += b == kind(name(w.kinds[i])) ? 1 : 0;
            }
            return asked >= Math.min(FEWEST, w.kinds.length / 2) && same >= SAME * asked;
        }
    }

    // "^name" is in the feet's own cell (a slab, a ladder), "name" in the one under it
    private static int footing(Way w, int i) {
        return w.cells[3 * i + 1] - (w.kinds[i].startsWith("^") ? 0 : 1);
    }

    private static String name(String kind) {
        return kind.startsWith("^") ? kind.substring(1) : kind;
    }

    private static Block kind(String kind) {
        net.minecraft.resources.Identifier id = net.minecraft.resources.Identifier.tryParse(name(kind));
        return id == null ? null : BuiltInRegistries.BLOCK.getOptional(id).orElse(null);
    }

    // the three kinds on the way there are fewest of round the course
    private static List<String> rarest(Way w) {
        List<String> k = new ArrayList<>(new HashSet<>(java.util.Arrays.asList(w.kinds)));
        k.remove("");
        k.sort(java.util.Comparator.comparingInt((String s) -> w.plenty.getOrDefault(name(s), 0)).thenComparing(s -> s));
        return k.subList(0, Math.min(3, k.size()));
    }

    // every recording in the folder, boiled down to its ways and kept that way: the blocks of one are ten megabytes of text
    static synchronized List<Recording> all() {
        List<Recording> had = recordings;
        Path d = dir;
        if (d == null || !Files.isDirectory(d)) {
            return List.of();
        }
        Path file = d.resolveSibling("known-courses.json");
        if (had == null) {
            had = List.of();
            try {
                if (Files.isRegularFile(file)) {
                    had = kept(JsonParser.parseString(Files.readString(file)).getAsJsonObject());
                }
            } catch (IOException | RuntimeException e) {
                System.out.println("KnownCourses: couldn't read " + file + ", going through the recordings again: " + e);
            }
        }
        Map<String, Long> there = new java.util.TreeMap<>();
        try (java.util.stream.Stream<Path> s = Files.list(d)) {
            for (Path p : (Iterable<Path>) s::iterator) {
                String n = p.getFileName().toString();
                if (n.endsWith(".zip")) {
                    there.put(n.substring(0, n.length() - 4), Files.getLastModifiedTime(p).toMillis() ^ Files.size(p));
                } else if (Files.isRegularFile(p.resolve("blocks.json")) && Files.isRegularFile(p.resolve("meta.json"))) {
                    // (still a folder only: being recorded, or never zipped)
                    there.putIfAbsent(n, Files.getLastModifiedTime(p.resolve("blocks.json")).toMillis());
                }
            }
        } catch (IOException | RuntimeException e) {
            return had;
        }
        List<Recording> now = new ArrayList<>();
        boolean changed = false;
        for (Map.Entry<String, Long> e : there.entrySet()) {
            Recording r = null;
            for (Recording h : had) {
                if (h.name.equals(e.getKey()) && h.stamp == e.getValue()) {
                    r = h;
                }
            }
            if (r == null) {
                changed = true;
                r = new Recording();
                r.name = e.getKey();
                r.stamp = e.getValue();
                try {
                    read(d, r);
                } catch (IOException | RuntimeException ex) {
                    System.out.println("KnownCourses: couldn't read " + r.name + ": " + ex); // (and don't try again till it changes)
                }
            }
            now.add(r);
        }
        if (changed || now.size() != had.size()) {
            try {
                Files.writeString(file, toKeep(now).toString());
            } catch (IOException | RuntimeException e) {
                System.out.println("KnownCourses: couldn't keep " + file + ": " + e);
            }
        }
        recordings = now;
        return now;
    }

    // (by hand and not by the fields' names: the release build renames those, two of them the same)
    private static JsonObject toKeep(List<Recording> all) {
        JsonArray rs = new JsonArray();
        for (Recording r : all) {
            JsonArray ways = new JsonArray(), floors = new JsonArray();
            r.floors.forEach(floors::add);
            for (Way w : r.ways) {
                JsonArray cells = new JsonArray(), kinds = new JsonArray();
                for (int c : w.cells) {
                    cells.add(c);
                }
                for (String k : w.kinds) {
                    kinds.add(k);
                }
                JsonObject plenty = new JsonObject();
                w.plenty.forEach(plenty::addProperty);
                JsonObject o = new JsonObject();
                o.add("cells", cells);
                o.add("kinds", kinds);
                o.add("plenty", plenty);
                ways.add(o);
            }
            JsonObject o = new JsonObject();
            o.addProperty("name", r.name);
            o.addProperty("stamp", r.stamp);
            o.add("floors", floors);
            o.add("ways", ways);
            rs.add(o);
        }
        JsonObject o = new JsonObject();
        o.addProperty("version", VERSION);
        o.add("recordings", rs);
        return o;
    }

    private static List<Recording> kept(JsonObject o) {
        List<Recording> all = new ArrayList<>();
        if (!o.has("version") || o.get("version").getAsInt() != VERSION) {
            return all;
        }
        for (JsonElement e : o.getAsJsonArray("recordings")) {
            JsonObject q = e.getAsJsonObject();
            Recording r = new Recording();
            r.name = q.get("name").getAsString();
            r.stamp = q.get("stamp").getAsLong();
            q.getAsJsonArray("floors").forEach(f -> r.floors.add(f.getAsString()));
            for (JsonElement we : q.getAsJsonArray("ways")) {
                JsonObject wo = we.getAsJsonObject();
                JsonArray cells = wo.getAsJsonArray("cells"), kinds = wo.getAsJsonArray("kinds");
                Way w = new Way();
                w.cells = new int[cells.size()];
                w.kinds = new String[kinds.size()];
                for (int i = 0; i < w.cells.length; i++) {
                    w.cells[i] = cells.get(i).getAsInt();
                }
                for (int i = 0; i < w.kinds.length; i++) {
                    w.kinds[i] = kinds.get(i).getAsString();
                }
                wo.getAsJsonObject("plenty").entrySet().forEach(p -> w.plenty.put(p.getKey(), p.getValue().getAsInt()));
                r.ways.add(w);
            }
            all.add(r);
        }
        return all;
    }

    private static void read(Path d, Recording r) throws IOException {
        String trace = RoutesCommand.readEntry(d, r.name, "trace.csv"), text = RoutesCommand.readEntry(d, r.name, "blocks.json");
        if (trace == null || text == null) {
            return;
        }
        List<double[]> ticks = RoutesCommand.parse(trace);
        if (ticks.isEmpty()) {
            return;
        }
        JsonObject o = JsonParser.parseString(text).getAsJsonObject();
        RoutesCommand.floating(ticks, o);
        JsonArray pal = o.getAsJsonArray("palette");
        String[] palette = new String[pal.size()];
        for (int i = 0; i < palette.length; i++) {
            String s = pal.get(i).getAsString();
            palette[i] = s.contains("[") ? s.substring(0, s.indexOf('[')) : s;
        }
        int world = (int) ticks.get(0)[4];
        Long2ObjectOpenHashMap<String> at = new Long2ObjectOpenHashMap<>();
        for (JsonElement e : o.getAsJsonArray("blocks")) {
            JsonArray q = e.getAsJsonArray(); // x, y, z, palette index, world
            if (q.get(4).getAsInt() == world) {
                at.put(BlockPos.asLong(q.get(0).getAsInt(), q.get(1).getAsInt(), q.get(2).getAsInt()), palette[q.get(3).getAsInt()]);
            }
        }
        Map<String, Integer> plenty = new HashMap<>(), stood = new HashMap<>();
        at.values().forEach(k -> plenty.merge(k, 1, Integer::sum));
        for (long[] cells : RouteMemory.waysOf(ticks)) {
            if (cells.length < FEWEST) {
                continue;
            }
            Way w = new Way();
            w.cells = new int[3 * cells.length];
            w.kinds = new String[cells.length];
            for (int i = 0; i < cells.length; i++) {
                int x = BlockPos.getX(cells[i]), y = BlockPos.getY(cells[i]), z = BlockPos.getZ(cells[i]);
                w.cells[3 * i] = x;
                w.cells[3 * i + 1] = y;
                w.cells[3 * i + 2] = z;
                String in = at.get(cells[i]), under = at.get(BlockPos.asLong(x, y - 1, z));
                w.kinds[i] = in != null && holds(in) ? "^" + in : under != null && holds(under) ? under : "";
                if (!w.kinds[i].isEmpty()) {
                    String k = name(w.kinds[i]);
                    stood.merge(k, 1, Integer::sum);
                    w.plenty.put(k, plenty.getOrDefault(k, 0));
                }
            }
            r.ways.add(w);
        }
        // (a cell or two on something there are hundreds of is where they came down when they missed, in a practice mode:
        // see RouteMemory.floorsOf)
        stood.forEach((k, n) -> {
            if (n >= RouteMemory.FLOOR_CELLS || plenty.getOrDefault(k, 0) <= Math.max(RouteMemory.FLOOR_PLENTY, n * RouteMemory.FLOOR_RARE)) {
                r.floors.add(k);
            }
        });
        Collections.sort(r.floors);
    }

    // something to stand on or hang from, going by its name's block
    private static boolean holds(String kind) {
        Block b = kind(kind);
        return b != null && !b.defaultBlockState().isAir() && (!b.defaultBlockState().getCollisionShape(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty() || b.defaultBlockState().is(net.minecraft.tags.BlockTags.CLIMBABLE)
                || b instanceof net.minecraft.world.level.block.LiquidBlock || b instanceof net.minecraft.world.level.block.CarpetBlock);
    }
}
