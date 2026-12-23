package baritone.behavior;

import com.google.gson.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;

// KnownDebug <recordings> <level.json>... : what the recordings make of each level, against the blocks that put you back there
public class KnownDebug {
    public static void main(String[] a) throws Exception {
        adris.altoclef.util.helpers.ItemFixture.boot();
        KnownCourses.setDirectory(Path.of(a[0]));
        long t0 = System.nanoTime();
        for (KnownCourses.Recording r : KnownCourses.all()) {
            StringBuilder b = new StringBuilder();
            for (KnownCourses.Way w : r.ways) b.append(w.kinds.length).append(' ');
            System.out.println("REC " + r.name + ": ways " + b + r.floors.toString().replace("minecraft:", ""));
        }
        System.out.println("REC read in " + (System.nanoTime() - t0) / 1000000 + " ms");
        for (int i = 1; i < a.length; i++) {
            JsonObject o = JsonParser.parseString(Files.readString(Path.of(a[i]))).getAsJsonObject();
            Map<Long, Block> at = new HashMap<>();
            for (JsonElement e : o.getAsJsonArray("blocks")) {
                JsonArray q = e.getAsJsonArray();
                String k = q.get(3).getAsString();
                k = k.contains("[") ? k.substring(0, k.indexOf('[')) : k;
                at.put(BlockPos.asLong(q.get(0).getAsInt(), q.get(1).getAsInt(), q.get(2).getAsInt()), net.minecraft.core.registries.BuiltInRegistries.BLOCK.getValue(net.minecraft.resources.Identifier.withDefaultNamespace(k)));
            }
            JsonArray cp = o.getAsJsonArray("checkpoints");
            JsonObject s = cp.get(0).getAsJsonObject(), g = cp.get(cp.size() - 1).getAsJsonObject();
            // (somewhere else than either was recorded or rebuilt, to be sure it goes by the blocks)
            long t = System.nanoTime();
            KnownCourses.Course c = KnownCourses.at((x, y, z) -> at.getOrDefault(BlockPos.asLong(x - 3000, y, z + 7001), net.minecraft.world.level.block.Blocks.AIR),
                    new baritone.api.utils.BetterBlockPos(s.get("x").getAsInt() + 3000, s.get("y").getAsInt(), s.get("z").getAsInt() - 7001),
                    new baritone.api.utils.BetterBlockPos(g.get("x").getAsInt() + 3000, g.get("y").getAsInt(), g.get("z").getAsInt() - 7001));
            Set<String> fail = new TreeSet<>(), floors = new TreeSet<>();
            for (JsonElement e : o.getAsJsonArray("failBlocks")) fail.add(e.getAsString());
            if (c != null) for (Block b : c.floors()) floors.add(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(b).getPath());
            Set<String> bad = new TreeSet<>(floors);
            bad.retainAll(fail);
            System.out.println("LEVEL " + Path.of(a[i]).getFileName() + " " + (System.nanoTime() - t) / 1000000 + " ms: " + (c == null ? "NOT KNOWN" : c.names() + " " + c.cells().size() + " cells " + floors) + (bad.isEmpty() ? "" : "  PUTS BACK: " + bad));
        }
    }
}
