package baritone.pathing.calc;

import adris.altoclef.util.helpers.ItemFixture;
import baritone.api.BaritoneAPI;
import baritone.api.Settings;
import baritone.api.pathing.goals.GoalBlock;
import baritone.api.utils.BetterBlockPos;
import baritone.pathing.tungsten.CourseScout;
import baritone.pathing.tungsten.SceneryLookPeek;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.registries.BuiltInRegistries;
import org.junit.Assume;
import org.junit.Test;

import java.nio.file.Files;
import java.nio.file.Path;

// a recorded level's blocks put to the course scout, start to finish, with nothing known of the way through it: SCOUT_JSON (a
// level's json), SCOUT_MS (how long it may take), SCOUT_RULES=1 (told what puts you back: the floor's height and the blocks),
// SCOUT_FROM / SCOUT_TO (checkpoints instead of the start and the finish)
public class ScoutDebug {

    @Test
    public void scout() throws Exception {
        String json = System.getenv("SCOUT_JSON");
        Assume.assumeTrue("set SCOUT_JSON", json != null);
        ItemFixture.boot();
        String tables = System.getenv("SCOUT_TABLES"); // (a baritone folder: its jump tables, instead of working them out meanwhile)
        if (System.getenv("SCOUT_RECORDINGS") != null) { // (a recordings folder: a course somebody's recorded, not a new one)
            baritone.behavior.KnownCourses.setDirectory(java.nio.file.Path.of(System.getenv("SCOUT_RECORDINGS")));
        }
        if (tables != null) {
            baritone.pathing.movement.movements.MovementNeo.setTableFile(java.nio.file.Path.of(tables, "neo-table.txt"));
            baritone.pathing.movement.movements.MovementMomentum.setTableFile(java.nio.file.Path.of(tables, "momentum-table.txt"));
        }
        Settings s = BaritoneAPI.getSettings();
        s.allowParkour.value = true;
        s.allowParkourAscend.value = true;
        s.allowNeos.value = true;
        s.allowMomentumJumps.value = true;
        s.allowClimbJumps.value = true;
        s.allowVines.value = true;
        s.allowTungstenJumps.value = true;
        s.allowDiagonalAscend.value = true;
        s.allowDiagonalDescend.value = true;
        s.allowBreak.value = false;
        s.allowPlace.value = false;
        s.considerPotionEffects.value = false;
        s.chatDebug.value = false;
        s.maxFallHeightNoWater.value = Integer.parseInt(System.getenv().getOrDefault("SCOUT_MAX_FALL", "8"));
        JsonObject course = JsonParser.parseString(Files.readString(Path.of(json))).getAsJsonObject();
        baritone.behavior.FallFloor.forget();
        if (System.getenv("SCOUT_RULES") != null) {
            s.avoidBelowY.value = course.get("fallY").getAsInt() + 1;
            for (JsonElement b : course.getAsJsonArray("failBlocks")) {
                baritone.behavior.FallFloor.forbid(BuiltInRegistries.BLOCK.getValue(net.minecraft.resources.Identifier.parse("minecraft:" + b.getAsString())), 4096);
            }
        }
        VineLogPathTest.MapWorld w = new VineLogPathTest.MapWorld();
        for (JsonElement e : course.getAsJsonArray("blocks")) {
            JsonArray b = e.getAsJsonArray();
            w.set(b.get(0).getAsInt(), b.get(1).getAsInt(), b.get(2).getAsInt(),
                    BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, "minecraft:" + b.get(3).getAsString(), false).blockState());
        }
        JsonArray cps = course.getAsJsonArray("checkpoints");
        BetterBlockPos from = at(cps, Integer.parseInt(System.getenv().getOrDefault("SCOUT_FROM", "0")));
        BetterBlockPos to = at(cps, Integer.parseInt(System.getenv().getOrDefault("SCOUT_TO", "" + (cps.size() - 1))));
        if (System.getenv("SCOUT_HERE") != null) {
            // stood still at a spot on a block, the jump from right there: "x y z  px py pz  tx ty tz"
            for (String go : System.getenv("SCOUT_HERE").split(";")) {
                double[] q = java.util.Arrays.stream(go.trim().split("\\s+")).mapToDouble(Double::parseDouble).toArray();
                VineLogPathTest.Ctx c = new VineLogPathTest.Ctx(w);
                baritone.pathing.tungsten.SafeCollision world = new baritone.pathing.tungsten.SafeCollision(c.bsi);
                baritone.pathing.sim.PlayerSim at = new baritone.pathing.sim.PlayerSim(baritone.pathing.sim.PlayerSim.Params.vanilla(), world);
                at.x = q[3];
                at.y = q[4];
                at.z = q[5];
                at.vy = -0.0784;
                at.onGround = true;
                long t0 = System.nanoTime();
                baritone.pathing.tungsten.TungstenSearch.Plan p = baritone.pathing.tungsten.NeoSearches.fromHere(world, at, new BetterBlockPos((int) q[0], (int) q[1], (int) q[2]),
                        baritone.pathing.tungsten.TungstenJumps.landing(c, new BetterBlockPos((int) q[6], (int) q[7], (int) q[8])));
                System.out.println("SCOUT here " + go.trim() + ": " + (p == null ? "nothing" : p.ticks() + " ticks") + ", " + (System.nanoTime() - t0) / 1_000_000 + " ms");
            }
            return;
        }
        if (System.getenv("SCOUT_SWIM") != null) {
            // the pilot itself, tick by tick, from the middle of nowhere: "px py pz vx vy vz  tx ty tz"
            double[] q = java.util.Arrays.stream(System.getenv("SCOUT_SWIM").trim().split("\\s+")).mapToDouble(Double::parseDouble).toArray();
            VineLogPathTest.Ctx c = new VineLogPathTest.Ctx(w);
            baritone.pathing.sim.PlayerSim at = new baritone.pathing.sim.PlayerSim(baritone.pathing.sim.PlayerSim.Params.vanilla(), new baritone.pathing.tungsten.SafeCollision(c.bsi));
            at.x = q[0];
            at.y = q[1];
            at.z = q[2];
            at.vx = q[3];
            at.vy = q[4];
            at.vz = q[5];
            baritone.pathing.tungsten.JumpPilot pilot = new baritone.pathing.tungsten.JumpPilot(
                    baritone.pathing.tungsten.TungstenJumps.landing(c, new BetterBlockPos((int) q[6], (int) q[7], (int) q[8])), at.x, at.z, baritone.pathing.tungsten.JumpPolicy.Variant.EDGE);
            for (int t = 0; t < 400; t++) {
                baritone.pathing.tungsten.JumpPilot.Decision d = pilot.tick(at);
                System.out.printf("SCOUT %d (%.3f %.3f %.3f) v(%.3f %.3f %.3f) %s %s%n", t, at.x, at.y, at.z, at.vx, at.vy, at.vz, d.status(), d.keys() == null ? d.why() : d.keys());
                if (d.status() != baritone.pathing.tungsten.JumpPilot.Status.PRESS || !baritone.pathing.tungsten.Keys.step(at, d.keys())) {
                    break;
                }
            }
            return;
        }
        if (System.getenv("SCOUT_GO") != null) {
            // from anywhere to anywhere: "x y z x y z", ';' between several
            for (String go : System.getenv("SCOUT_GO").split(";")) {
                int[] q = java.util.Arrays.stream(go.trim().split("\\s+")).mapToInt(Integer::parseInt).toArray();
                CourseScout.Result r = new CourseScout(new VineLogPathTest.Ctx(w), new BetterBlockPos(q[0], q[1], q[2]), new GoalBlock(q[3], q[4], q[5]), 2, () -> false).search(20_000);
                System.out.println("SCOUT " + go.trim() + ": " + (r.steps() != null ? "a way, " + r.steps().size() + " steps" : r.exhausted() ? "THERE'S NONE" : "OUT OF TIME") + ", " + r.ms() + " ms, " + r.nodes()
                        + " nodes, " + r.rule() + "/" + r.quick() + "/" + r.deep());
            }
            return;
        }
        long ms = Long.parseLong(System.getenv().getOrDefault("SCOUT_MS", "120000"));
        if (System.getenv("SCOUT_EACH") != null) {
            // each checkpoint to the next, on its own
            for (int i = 0; i + 1 < cps.size(); i++) {
                CourseScout.Result r = new CourseScout(new VineLogPathTest.Ctx(w), at(cps, i), new GoalBlock(at(cps, i + 1)), 2, () -> false).search(ms);
                System.out.println("SCOUT " + i + " " + at(cps, i) + " -> " + at(cps, i + 1) + ": " + (r.steps() != null ? "a way, " + r.steps().size() + " steps" : r.exhausted() ? "THERE'S NONE" : "OUT OF TIME")
                        + ", " + r.ms() + " ms, " + r.nodes() + " nodes, " + r.rule() + "/" + r.quick() + "/" + r.deep());
            }
            return;
        }
        CourseScout.Result r = new CourseScout(new VineLogPathTest.Ctx(w), from, new GoalBlock(to), 2, () -> false).search(ms);
        String name = Path.of(json).getFileName().toString().replace(".json", "");
        System.out.println("SCOUT " + name + ": " + (r.steps() != null ? "a way, " + r.steps().size() + " steps" : r.exhausted() ? "there's none" : "out of time") + ", "
                + r.ms() + " ms, " + r.nodes() + " nodes, looked into " + r.rule() + " by the rule, " + r.quick() + " quickly, " + r.deep() + " in full");
        if (r.steps() != null) {
            // how many of its steps are onto what puts you back on this level (the scout isn't told, unless SCOUT_RULES)
            java.util.Set<String> fail = new java.util.HashSet<>();
            course.getAsJsonArray("failBlocks").forEach(b -> fail.add("minecraft:" + b.getAsString()));
            int onto = 0;
            VineLogPathTest.Ctx seen = new VineLogPathTest.Ctx(w);
            StringBuilder what = new StringBuilder();
            for (CourseScout.Step st : r.steps()) {
                String on = BuiltInRegistries.BLOCK.getKey(seen.get(st.to().x, st.to().y - 1, st.to().z).getBlock()).toString();
                if (st.to().y <= course.get("fallY").getAsInt() || fail.contains(on)) {
                    onto++;
                    what.append(' ').append(st.to().x).append(',').append(st.to().y).append(',').append(st.to().z).append(':').append(on.substring(10));
                }
            }
            System.out.println("SCOUT-BAD " + name + ": " + onto + " of " + r.steps().size() + (what.length() > 400 ? what.substring(0, 400) : what));
            SceneryLookPeek peek = new SceneryLookPeek(seen, from, new GoalBlock(to));
            for (CourseScout.Step st : r.steps()) {
                System.out.println("SCOUT   " + peek.say(st) + ' ' + (st.kind() == 0 ? "move  " : st.kind() == 1 ? "jump  " : "bounce ") + st.from().x + " " + st.from().y + " " + st.from().z + " -> "
                        + st.to().x + " " + st.to().y + " " + st.to().z + " " + Math.round(st.cost()) + (st.plan() != null ? " searched, " + st.plan().ticks() + " ticks" : ""));
            }
        }
    }

    private static BetterBlockPos at(JsonArray cps, int i) {
        JsonObject c = cps.get(i).getAsJsonObject();
        return new BetterBlockPos(c.get("x").getAsInt(), c.get("y").getAsInt(), c.get("z").getAsInt());
    }
}
